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
                    "maxDepth" to intProp("Tree depth, 1-20"),
                    "maxNodes" to intProp("Maximum nodes, 1-200"),
                ),
            ),
        ) { args ->
            val service = accessibility()
            val nodes = service.dumpNodes(
                maxDepth = args.int("maxDepth", 12),
                maxNodes = args.int("maxNodes", 80),
            )
            buildJsonObject {
                put("package", service.currentPackage() ?: "")
                put("nodes", nodesToJson(nodes))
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
            val text = args.string("text") ?: throw IllegalArgumentException("缺少 text。")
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
            val bitmap = capture() ?: throw IllegalStateException("屏幕捕获未授权或截图超时。")
            val scale = args.double("scale", 1.0).coerceIn(0.1, 1.0)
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
            val bitmap = capture() ?: throw IllegalStateException("屏幕捕获未授权或截图超时。")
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
            val bitmap = capture() ?: throw IllegalStateException("屏幕捕获未授权或截图超时。")
            try {
                val x = args.int("x", 0).coerceIn(0, bitmap.width - 1)
                val y = args.int("y", 0).coerceIn(0, bitmap.height - 1)
                val width = args.int("width", 1).coerceIn(1, bitmap.width - x)
                val height = args.int("height", 1).coerceIn(1, bitmap.height - y)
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
            ?: throw IllegalArgumentException("本机工具不存在：$name")
        return definition.handler(args)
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

    private fun JsonObject.intOrNull(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.int(key: String, fallback: Int): Int =
        intOrNull(key) ?: fallback

    private fun JsonObject.double(key: String, fallback: Double): Double =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: fallback

    private fun JsonObject.bool(key: String, fallback: Boolean): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: fallback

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
