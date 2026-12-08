package autojs6.mobile.studio.core.mcp

import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.PluginState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

data class DeviceSummary(
    val model: String? = null,
    val manufacturer: String? = null,
    val androidVersion: String? = null,
    val sdk: Int? = null,
    val batteryLevel: Int? = null,
    val charging: Boolean? = null,
    val temperature: Double? = null,
    val autojsVersion: String? = null,
    val accessibility: Boolean? = null,
) {
    fun line(): String = listOfNotNull(
        manufacturer?.takeIf { it.isNotBlank() },
        model?.takeIf { it.isNotBlank() },
        androidVersion?.let { "Android $it" },
        sdk?.let { "API $it" },
        batteryLevel?.let { "电量 $it%" },
        charging?.let { if (it) "充电中" else "未充电" },
        temperature?.let { "%.1f°C".format(it) },
        autojsVersion?.let { "AutoJs6 $it" },
    ).joinToString(" · ")
}

/**
 * Parses only explicit fields from a Bridge response. Missing fields stay
 * unknown; a plugin is never marked missing just because it was not listed.
 */
object DeviceInfoParser {

    private val json = Json { ignoreUnknownKeys = true }
    private val pluginNames = listOf("ocr", "opencv", "barcode", "yolo", "flow", "mail", "docs")
    private val aliases = mapOf(
        "ocr" to setOf("ocr", "ocrplugin", "mlkitocr", "textrecognition"),
        "opencv" to setOf("opencv", "opencvplugin", "cvplugin"),
        "barcode" to setOf("barcode", "barcodeplugin", "zxing", "qrcodeplugin"),
        "yolo" to setOf("yolo", "yoloplugin", "onnx", "onnxplugin"),
        "flow" to setOf("flow", "flowplugin", "automator", "automationplugin"),
        "mail" to setOf("mail", "mailplugin", "email", "emailplugin"),
        "docs" to setOf("docs", "docsplugin", "document", "documentplugin"),
    )

    fun parsePlugins(value: JsonElement): DevicePlugins {
        val found = mutableMapOf<String, PluginState>()
        val visited = mutableSetOf<JsonElement>()

        fun pluginFor(key: String): String? {
            val normalized = normalize(key)
            return pluginNames.firstOrNull { name -> aliases.getValue(name).any { normalize(it) == normalized } }
        }

        fun visit(node: JsonElement, depth: Int) {
            if (depth > 8 || node in visited) return
            when (node) {
                is JsonPrimitive -> {
                    if (node.isString) {
                        val text = node.contentOrNull.orEmpty().trim()
                        if ((text.startsWith("{") && text.endsWith("}")) ||
                            (text.startsWith("[") && text.endsWith("]"))
                        ) {
                            runCatching { json.parseToJsonElement(text) }.getOrNull()?.let { visit(it, depth + 1) }
                        }
                    }
                }

                is JsonArray -> node.forEach { item ->
                    if (item is JsonPrimitive && item.isString) {
                        pluginFor(item.contentOrNull.orEmpty())?.let { found[it] = PluginState.AVAILABLE }
                    }
                    visit(item, depth + 1)
                }

                is JsonObject -> {
                    visited += node
                    node.forEach { (key, child) ->
                        pluginFor(key)?.let { plugin ->
                            normalizeState(child)?.let { found[plugin] = it }
                        }
                    }
                    val entryName = listOf("name", "id", "plugin", "pluginName")
                        .firstNotNullOfOrNull { key -> (node[key] as? JsonPrimitive)?.contentOrNull }
                    if (entryName != null) {
                        pluginFor(entryName)?.let { plugin ->
                            val state = normalizeState(node)
                                ?: if (node["version"] is JsonPrimitive) PluginState.AVAILABLE else null
                            if (state != null) found[plugin] = state
                        }
                    }
                    listOf(
                        "plugins", "plugin", "pluginStatus", "pluginStatuses", "pluginInventory",
                        "inventory", "extensions", "addons", "structuredContent", "content",
                        "text", "data", "result", "device", "info",
                    ).forEach { key ->
                        node[key]?.let { visit(it, depth + 1) }
                    }
                }
            }
        }

        visit(value, 0)
        return DevicePlugins(
            ocr = found["ocr"] ?: PluginState.UNKNOWN,
            opencv = found["opencv"] ?: PluginState.UNKNOWN,
            barcode = found["barcode"] ?: PluginState.UNKNOWN,
            yolo = found["yolo"] ?: PluginState.UNKNOWN,
            flow = found["flow"] ?: PluginState.UNKNOWN,
            mail = found["mail"] ?: PluginState.UNKNOWN,
            docs = found["docs"] ?: PluginState.UNKNOWN,
        )
    }

    fun parseSummary(value: JsonElement): DeviceSummary {
        var result = DeviceSummary()
        fun visit(node: JsonElement, depth: Int) {
            if (depth > 8) return
            when (node) {
                is JsonPrimitive -> {
                    if (node.isString) {
                        val text = node.contentOrNull.orEmpty().trim()
                        if (text.startsWith("{") || text.startsWith("[")) {
                            runCatching { json.parseToJsonElement(text) }.getOrNull()?.let { visit(it, depth + 1) }
                        }
                    }
                }

                is JsonArray -> node.forEach { visit(it, depth + 1) }

                is JsonObject -> node.forEach { (key, child) ->
                    val normalized = normalize(key)
                    val primitive = child as? JsonPrimitive
                    val text = primitive?.contentOrNull
                    when {
                        normalized in setOf("model", "devicemodel", "phonemodel") && text != null ->
                            result = result.copy(model = result.model ?: text)
                        normalized in setOf("manufacturer", "brand", "vendor") && text != null ->
                            result = result.copy(manufacturer = result.manufacturer ?: text)
                        normalized in setOf("androidversion", "release") && text != null ->
                            result = result.copy(androidVersion = result.androidVersion ?: text)
                        normalized in setOf("sdk", "sdkint", "apilevel", "api") && primitive != null ->
                            result = result.copy(sdk = result.sdk ?: primitive.intOrNull)
                        normalized in setOf("battery", "batterylevel", "level", "percentage", "electricity") && primitive != null ->
                            result = result.copy(batteryLevel = result.batteryLevel ?: primitive.intOrNull)
                        normalized in setOf("charging", "ischarging", "plugged") && primitive != null ->
                            result = result.copy(charging = result.charging ?: primitive.booleanOrNull)
                        normalized in setOf("temperature", "temp", "batterytemperature") && primitive != null ->
                            result = result.copy(temperature = result.temperature ?: primitive.doubleOrNull)
                        normalized in setOf("autojsversion", "autojs") && text != null ->
                            result = result.copy(autojsVersion = result.autojsVersion ?: text)
                        normalized in setOf("accessibility", "accessibilityenabled", "accessibilityservice") && primitive != null ->
                            result = result.copy(accessibility = result.accessibility ?: primitive.booleanOrNull)
                    }
                    visit(child, depth + 1)
                }
            }
        }
        visit(value, 0)
        return result
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun normalizeState(value: JsonElement): PluginState? {
        if (value is JsonPrimitive) {
            if (!value.isString) {
                return value.booleanOrNull?.let { if (it) PluginState.AVAILABLE else PluginState.MISSING }
            }
            val state = (value.contentOrNull ?: "").trim().lowercase().replace(Regex("[\\s-]+"), "_")
            return when (state) {
                "available", "installed", "ready", "enabled", "active", "present", "ok", "loaded", "true" ->
                    PluginState.AVAILABLE
                "missing", "not_installed", "uninstalled", "disabled", "absent", "unavailable", "not_found", "none", "false" ->
                    PluginState.MISSING
                else -> null
            }
        }
        if (value is JsonObject) {
            listOf("available", "installed", "enabled", "present", "loaded").forEach { key ->
                (value[key] as? JsonPrimitive)?.booleanOrNull?.let {
                    return if (it) PluginState.AVAILABLE else PluginState.MISSING
                }
            }
            listOf("status", "state", "availability").forEach { key ->
                value[key]?.let { normalizeState(it) }?.let { return it }
            }
            if (value["version"] != null || value["path"] != null) return PluginState.AVAILABLE
        }
        return null
    }
}
