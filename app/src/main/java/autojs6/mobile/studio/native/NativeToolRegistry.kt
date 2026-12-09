package autojs6.mobile.studio.native

import android.content.Context
import android.graphics.Bitmap
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import autojs6.mobile.studio.BuildConfig
import autojs6.mobile.studio.core.mcp.McpTool
import autojs6.mobile.studio.native.accessibility.NodeSnapshot
import autojs6.mobile.studio.native.accessibility.StudioAccessibilityService
import autojs6.mobile.studio.native.capture.CaptureBridge
import autojs6.mobile.studio.native.overlay.OverlayService
import autojs6.mobile.studio.native.saf.SafWorkspace
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Native Android capabilities exposed with MCP-style tool definitions so the
 * same AI agent can call either local native tools or remote Bridge tools.
 */
class NativeToolRegistry(
    private val context: Context,
    private val saf: SafWorkspace,
) {

    private data class Definition(
        val name: String,
        val description: String,
        val schema: JsonObject,
        val handler: suspend (JsonObject) -> JsonElement,
    )

    private val definitions: List<Definition> = listOf(
        Definition(
            "native_device_info",
            "Read this app's native capability status, Android device model and battery. Does not require the remote Bridge.",
            schema(emptyList(), emptyList()),
        ) { deviceInfo() },

        Definition(
            "native_ui_dump",
            "Dump the current window's accessibility node tree. Requires the user to enable Studio's accessibility service.",
            schema(
                listOf(
                    "maxDepth" to intProp("Tree depth, 1-20 (1-40 when tree=true)"),
                    "maxNodes" to intProp("Maximum nodes, 1-200 (1-2000 when tree=true)"),
                    "tree" to boolProp("true: structured dump with parentIndex/indexInParent for every node (inspector)"),
                ),
            ),
        ) { args ->
            val service = accessibility()
            val nodes = if (args.bool("tree", false)) {
                service.dumpTree(
                    maxDepth = args.int("maxDepth", 20),
                    maxNodes = args.int("maxNodes", 600),
                )
            } else {
                service.dumpNodes(
                    maxDepth = args.int("maxDepth", 12),
                    maxNodes = args.int("maxNodes", 80),
                )
            }
            buildJsonObject {
                val truncated = service.lastQueryTimedOut()
                put("package", service.currentPackage() ?: "")
                put("nodes", nodesToJson(nodes))
                put("truncated", truncated)
            }
        },

        Definition(
            "native_ui_find",
            "Find accessibility nodes by text, content description, view id or class name. Returns bounds and flags.",
            schema(
                listOf(
                    "text" to stringProp("Text contains"),
                    "desc" to stringProp("Content description contains"),
                    "viewId" to stringProp("Resource id contains"),
                    "className" to stringProp("Class name contains"),
                ),
            ),
        ) { args ->
            val text = args.string("text")
            val desc = args.string("desc")
            val viewId = args.string("viewId")
            val className = args.string("className")
            if (text == null && desc == null && viewId == null && className == null) {
                throw IllegalArgumentException("至少提供 text、desc、viewId 或 className 之一。")
            }
            val nodes = accessibility().findNodes(text, desc, viewId, className)
            buildJsonObject { put("nodes", nodesToJson(nodes)) }
        },

        Definition(
            "native_ui_click",
            "Click an accessibility node matched by text/desc/viewId, or tap screen coordinates. Uses coordinate fallback when no clickable node exists.",
            schema(
                listOf(
                    "text" to stringProp("Text contains"),
                    "desc" to stringProp("Content description contains"),
                    "viewId" to stringProp("Resource id contains"),
                    "x" to intProp("Screen x coordinate for a raw tap"),
                    "y" to intProp("Screen y coordinate for a raw tap"),
                ),
            ),
        ) { args ->
            val x = args.intOrNull("x")
            val y = args.intOrNull("y")
            if ((x == null) != (y == null)) throw IllegalArgumentException("x 与 y 必须同时提供。")
            if (x != null && y != null && (x < 0 || y < 0)) throw IllegalArgumentException("坐标不能为负数：($x, $y)。")
            if (x == null && args.string("text") == null && args.string("desc") == null && args.string("viewId") == null) {
                throw IllegalArgumentException("请提供 text、desc、viewId 之一，或同时提供 x、y。")
            }
            val ok = if (x != null && y != null) {
                accessibility().tap(x.toFloat(), y.toFloat())
            } else {
                accessibility().clickByQuery(
                    text = args.string("text"),
                    description = args.string("desc"),
                    viewId = args.string("viewId"),
                )
            }
            buildJsonObject { put("ok", ok) }
        },

        Definition(
            "native_ui_set_text",
            "Set text on an editable accessibility node matching target text, or the first editable node.",
            schema(
                listOf(
                    "text" to stringProp("New text"),
                    "target" to stringProp("Existing text/description/id to locate the field"),
                ),
                required = listOf("text"),
            ),
        ) { args ->
            // Empty string is allowed (clears the field); do not trim user text.
            val text = (args["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw IllegalArgumentException("缺少 text。")
            val ok = accessibility().setTextByQuery(args.string("target"), text)
            buildJsonObject { put("ok", ok) }
        },

        Definition(
            "native_ui_scroll",
            "Scroll the first scrollable node forward or backward.",
            schema(listOf("forward" to boolProp("true for forward, false for backward"))),
        ) { args ->
            val forward = args.bool("forward", true)
            buildJsonObject { put("ok", accessibility().scroll(forward)) }
        },

        Definition(
            "native_ui_back",
            "Perform the accessibility global BACK action.",
            schema(emptyList(), emptyList()),
        ) { buildJsonObject { put("ok", accessibility().globalBack()) } },

        Definition(
            "native_ui_home",
            "Perform the accessibility global HOME action.",
            schema(emptyList(), emptyList()),
        ) { buildJsonObject { put("ok", accessibility().globalHome()) } },

        Definition(
            "native_screen_capture",
            "Capture the current screen with MediaProjection and save a PNG to app cache. Returns the file path and dimensions.",
            schema(listOf("scale" to numberProp("Optional scale 0.1-1.0"))),
        ) { args ->
            val scale = args.double("scale", 1.0)
            if (scale.isNaN() || scale < 0.1 || scale > 1.0) throw IllegalArgumentException("scale 需在 0.1–1.0 之间，实际为 $scale。")
            val bitmap = capture() ?: throw IllegalStateException(CAPTURE_UNAVAILABLE)
            val scaled = if (scale < 0.999) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true,
                ).also { bitmap.recycle() }
            } else {
                bitmap
            }
            val file = savePng(scaled)
            buildJsonObject {
                put("path", file.absolutePath)
                put("width", scaled.width)
                put("height", scaled.height)
            }.also { scaled.recycle() }
        },

        Definition(
            "native_screen_pick_color",
            "Capture the screen and sample the pixel at screen coordinates. Returns #RRGGBB.",
            schema(
                listOf("x" to intProp("Screen x"), "y" to intProp("Screen y")),
                required = listOf("x", "y"),
            ),
        ) { args ->
            val x = args.int("x", -1)
            val y = args.int("y", -1)
            if (x < 0 || y < 0) throw IllegalArgumentException("坐标不能为负数：($x, $y)。")
            val bitmap = capture() ?: throw IllegalStateException(CAPTURE_UNAVAILABLE)
            try {
                if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) {
                    throw IllegalArgumentException("坐标超出截图范围 ${bitmap.width}×${bitmap.height}。")
                }
                val color = bitmap.getPixel(x, y)
                buildJsonObject {
                    put("hex", String.format(Locale.US, "#%06X", 0xFFFFFF and color))
                    put("x", x)
                    put("y", y)
                    put("alpha", color ushr 24)
                }
            } finally {
                bitmap.recycle()
            }
        },

        Definition(
            "native_screen_crop",
            "Capture the screen, crop a rectangle and save a PNG. Coordinates are screen pixels.",
            schema(
                listOf(
                    "x" to intProp("Left"),
                    "y" to intProp("Top"),
                    "width" to intProp("Width"),
                    "height" to intProp("Height"),
                ),
                required = listOf("x", "y", "width", "height"),
            ),
        ) { args ->
            val reqX = args.int("x", -1)
            val reqY = args.int("y", -1)
            val reqW = args.int("width", 0)
            val reqH = args.int("height", 0)
            if (reqX < 0 || reqY < 0) throw IllegalArgumentException("x、y 不能为负数：($reqX, $reqY)。")
            if (reqW <= 0 || reqH <= 0) throw IllegalArgumentException("width、height 必须为正整数：${reqW}×${reqH}。")
            val bitmap = capture() ?: throw IllegalStateException(CAPTURE_UNAVAILABLE)
            try {
                if (reqX >= bitmap.width || reqY >= bitmap.height) {
                    throw IllegalArgumentException("起点 ($reqX, $reqY) 超出截图范围 ${bitmap.width}×${bitmap.height}。")
                }
                val x = reqX
                val y = reqY
                val width = reqW.coerceAtMost(bitmap.width - x)
                val height = reqH.coerceAtMost(bitmap.height - y)
                val cropped = Bitmap.createBitmap(bitmap, x, y, width, height)
                val file = savePng(cropped)
                buildJsonObject {
                    put("path", file.absolutePath)
                    put("width", width)
                    put("height", height)
                }.also { cropped.recycle() }
            } finally {
                bitmap.recycle()
            }
        },

        Definition(
            "native_saf_list",
            "List files in the user-selected SAF folder.",
            schema(emptyList(), emptyList()),
        ) {
            val root = saf.displayName() ?: throw IllegalStateException("尚未选择 SAF 工作区。")
            buildJsonObject {
                put("folder", root)
                put("files", buildJsonArray {
                    saf.list().forEach { entry ->
                        add(buildJsonObject {
                            put("name", entry.name)
                            put("size", entry.size)
                            put("lastModified", entry.lastModified)
                        })
                    }
                })
            }
        },

        Definition(
            "native_saf_read",
            "Read a UTF-8 text file (max 1 MB) from the selected SAF folder.",
            schema(listOf("name" to stringProp("File name")), required = listOf("name")),
        ) { args ->
            val name = args.string("name") ?: throw IllegalArgumentException("缺少 name。")
            buildJsonObject {
                put("name", name)
                put("content", saf.read(name))
            }
        },

        Definition(
            "native_saf_write",
            "Create or overwrite a UTF-8 text file in the selected SAF folder.",
            schema(
                listOf(
                    "name" to stringProp("File name, e.g. checkin.js"),
                    "content" to stringProp("Full file content"),
                ),
                required = listOf("name", "content"),
            ),
        ) { args ->
            val name = args.string("name") ?: throw IllegalArgumentException("缺少 name。")
            val content = args.string("content") ?: throw IllegalArgumentException("缺少 content。")
            if (content.length > 500_000) throw IllegalArgumentException("文件内容超过 500 KB 限制。")
            buildJsonObject {
                put("uri", saf.write(name, content))
                put("name", name)
            }
        },
    )

    fun tools(): List<McpTool> = definitions.map {
        McpTool(name = it.name, description = it.description, inputSchema = it.schema)
    }

    suspend fun execute(name: String, args: JsonObject): JsonElement {
        val definition = definitions.firstOrNull { it.name == name }
            ?: throw IllegalArgumentException(
                "本机工具不存在：$name。可用工具：${definitions.joinToString { it.name }}",
            )
        validate(definition, args)
        return try {
            definition.handler(args)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("$name 参数错误：${e.message}", e)
        } catch (e: SecurityException) {
            throw IllegalStateException("$name 被系统拒绝：${e.message ?: "权限不足"}", e)
        } catch (e: OutOfMemoryError) {
            throw IllegalStateException("$name 内存不足；请降低 scale 或缩小区域后重试。", e)
        }
    }

    /** Validate args against the declared schema: unknown keys, required keys, primitive types. */
    private fun validate(definition: Definition, args: JsonObject) {
        val props = definition.schema["properties"] as? JsonObject ?: JsonObject(emptyMap())
        val required = (definition.schema["required"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .orEmpty()
        val unknown = args.keys - props.keys
        if (unknown.isNotEmpty()) {
            throw IllegalArgumentException(
                "${definition.name} 不支持参数 ${unknown.joinToString()}；可用参数：${props.keys.joinToString().ifEmpty { "无" }}",
            )
        }
        required.forEach { key ->
            val value = args[key]
            if (value == null || value is JsonNull) {
                throw IllegalArgumentException("${definition.name} 缺少必填参数 $key。")
            }
        }
        args.forEach { (key, value) ->
            if (value is JsonNull) return@forEach
            val type = ((props[key] as? JsonObject)?.get("type") as? JsonPrimitive)?.contentOrNull
            val primitive = value as? JsonPrimitive
            val content = primitive?.contentOrNull
            val ok = when (type) {
                "string" -> primitive?.isString == true
                "integer" -> content?.toDoubleOrNull()?.let { it.isFinite() && it == Math.floor(it) && kotlin.math.abs(it) <= Int.MAX_VALUE } == true
                "number" -> content?.toDoubleOrNull()?.isFinite() == true
                "boolean" -> content == "true" || content == "false"
                else -> true
            }
            if (!ok) {
                val actual = when {
                    primitive == null -> value::class.simpleName ?: "object"
                    primitive.isString -> "字符串 \"${content.orEmpty().take(40)}\""
                    else -> content.orEmpty()
                }
                throw IllegalArgumentException("${definition.name} 参数 $key 应为 $type，实际为 $actual。")
            }
        }
    }

    private suspend fun capture(): Bitmap? = CaptureBridge.capture()

    private fun accessibility(): StudioAccessibilityService =
        StudioAccessibilityService.instance
            ?: throw IllegalStateException("无障碍服务未启用。请到系统设置 → 无障碍中启用 AutoJs6 Studio 控件服务。")

    private fun deviceInfo(): JsonObject = buildJsonObject {
        put("device", buildJsonObject {
            put("manufacturer", Build.MANUFACTURER)
            put("model", Build.MODEL)
            put("androidVersion", Build.VERSION.RELEASE)
            put("sdk", Build.VERSION.SDK_INT)
        })
        put("app", buildJsonObject {
            put("package", context.packageName)
            put("version", BuildConfig.VERSION_NAME)
        })
        val battery = context.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (battery != null && battery in 0..100) put("battery", battery)
        put("native", buildJsonObject {
            put("accessibility", StudioAccessibilityService.isConnected())
            put("screenCapture", CaptureBridge.isActive())
            put("overlayPermission", Settings.canDrawOverlays(context))
            put("overlayRunning", OverlayService.isRunning())
            put("safFolder", saf.displayName() ?: "")
        })
    }

    private fun nodesToJson(nodes: List<NodeSnapshot>): JsonArray = buildJsonArray {
        nodes.forEach { node ->
            add(buildJsonObject {
                put("text", node.text)
                put("desc", node.description)
                put("viewId", node.viewId)
                put("className", node.className)
                put("package", node.packageName)
                put("bounds", buildJsonArray {
                    add(JsonPrimitive(node.bounds.left))
                    add(JsonPrimitive(node.bounds.top))
                    add(JsonPrimitive(node.bounds.right))
                    add(JsonPrimitive(node.bounds.bottom))
                })
                put("clickable", node.clickable)
                put("editable", node.editable)
                put("scrollable", node.scrollable)
                put("depth", node.depth)
                put("indexInParent", node.indexInParent)
                put("parentIndex", node.parentIndex)
                put("longClickable", node.longClickable)
            })
        }
    }

    private fun savePng(bitmap: Bitmap): File {
        val directory = File(context.cacheDir, "shots").apply { mkdirs() }
        val file = File(directory, "shot_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            ?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.intOrNull(key: String): Int? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        primitive.intOrNull?.let { return it }
        // Models sometimes send 100.0 or "100" for integers; validate() already checked it is whole.
        return primitive.contentOrNull?.toDoubleOrNull()?.takeIf { it == Math.floor(it) }?.toInt()
    }

    private fun JsonObject.int(key: String, fallback: Int): Int =
        intOrNull(key) ?: fallback

    private fun JsonObject.double(key: String, fallback: Double): Double =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: fallback

    private fun JsonObject.bool(key: String, fallback: Boolean): Boolean =
        (this[key] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() } ?: fallback

    private companion object {
        const val CAPTURE_UNAVAILABLE = "屏幕捕获未授权或截图超时。请在设备页授权屏幕捕获后重试。"
    }

    private fun stringProp(description: String = ""): JsonObject = buildJsonObject {
        put("type", "string")
        if (description.isNotEmpty()) put("description", description)
    }

    private fun intProp(description: String = ""): JsonObject = buildJsonObject {
        put("type", "integer")
        if (description.isNotEmpty()) put("description", description)
    }

    private fun numberProp(description: String = ""): JsonObject = buildJsonObject {
        put("type", "number")
        if (description.isNotEmpty()) put("description", description)
    }

    private fun boolProp(description: String = ""): JsonObject = buildJsonObject {
        put("type", "boolean")
        if (description.isNotEmpty()) put("description", description)
    }

    private fun schema(
        properties: List<Pair<String, JsonObject>>,
        required: List<String> = emptyList(),
    ): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            properties.forEach { (key, value) -> put(key, value) }
        })
        if (required.isNotEmpty()) {
            put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
        }
        put("additionalProperties", false)
    }
}

