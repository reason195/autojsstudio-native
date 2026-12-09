package autojs6.mobile.studio.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

const val TARGET_AUTOJS_VERSION = "6.8.0+"
const val TARGET_RUNTIME = "Rhino 2.0.0-SNAPSHOT"
const val PROJECT_SCHEMA_VERSION = 1

@Serializable
enum class BlockType(val wireName: String) {
    @SerialName("waitForAccessibility")
    WAIT_FOR_ACCESSIBILITY("waitForAccessibility"),

    @SerialName("sleep")
    SLEEP("sleep"),

    @SerialName("keepAwake")
    KEEP_AWAKE("keepAwake"),

    @SerialName("back")
    BACK("back"),

    @SerialName("home")
    HOME("home"),

    @SerialName("intent")
    INTENT("intent"),

    @SerialName("clickSelector")
    CLICK_SELECTOR("clickSelector"),

    @SerialName("swipe")
    SWIPE("swipe"),

    @SerialName("ocr")
    OCR("ocr"),

    @SerialName("findColor")
    FIND_COLOR("findColor"),

    @SerialName("findMultiColors")
    FIND_MULTI_COLORS("findMultiColors"),

    @SerialName("barcodeDetectAll")
    BARCODE_DETECT_ALL("barcodeDetectAll"),

    @SerialName("yoloDetect")
    YOLO_DETECT("yoloDetect"),

    @SerialName("if")
    IF("if"),

    @SerialName("forOf")
    FOR_OF("forOf"),

    @SerialName("whileGuard")
    WHILE_GUARD("whileGuard"),

    @SerialName("tryCatch")
    TRY_CATCH("tryCatch"),

    @SerialName("flow")
    FLOW("flow"),

    @SerialName("mailSend")
    MAIL_SEND("mailSend"),

    @SerialName("rawJs")
    RAW_JS("rawJs"),

    @SerialName("longClickSelector")
    LONG_CLICK_SELECTOR("longClickSelector"),

    @SerialName("setTextSelector")
    SET_TEXT_SELECTOR("setTextSelector"),

    @SerialName("waitForSelector")
    WAIT_FOR_SELECTOR("waitForSelector"),

    @SerialName("clickPoint")
    CLICK_POINT("clickPoint"),
    ;

    companion object {
        fun fromWireName(value: String): BlockType? = entries.firstOrNull { it.wireName == value }
    }
}

@Serializable
data class Block(
    val id: String,
    val type: BlockType,
    val params: Map<String, JsonElement> = emptyMap(),
    val body: List<Block>? = null,
    @SerialName("else") val elseBlocks: List<Block>? = null,
    @SerialName("catch") val catchBlocks: List<Block>? = null,
)

@Serializable
data class ProjectModule(
    val name: String,
    val params: List<String>? = null,
    val blocks: List<Block> = emptyList(),
)

@Serializable
data class Project(
    val id: String,
    val name: String,
    val targetVersion: String = TARGET_AUTOJS_VERSION,
    val runtime: String = TARGET_RUNTIME,
    val root: List<Block> = emptyList(),
    val modules: List<ProjectModule> = emptyList(),
)

@Serializable
enum class PluginState {
    @SerialName("available") AVAILABLE,
    @SerialName("missing") MISSING,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
data class DevicePlugins(
    val ocr: PluginState = PluginState.UNKNOWN,
    val opencv: PluginState = PluginState.UNKNOWN,
    val barcode: PluginState = PluginState.UNKNOWN,
    val yolo: PluginState = PluginState.UNKNOWN,
    val flow: PluginState = PluginState.UNKNOWN,
    val mail: PluginState = PluginState.UNKNOWN,
    val docs: PluginState = PluginState.UNKNOWN,
) {
    fun stateOf(name: String): PluginState = when (name.lowercase()) {
        "ocr" -> ocr
        "opencv" -> opencv
        "barcode" -> barcode
        "yolo" -> yolo
        "flow" -> flow
        "mail" -> mail
        "docs" -> docs
        else -> PluginState.UNKNOWN
    }
}

@Serializable
enum class DiagnosticSeverity {
    @SerialName("ERROR") ERROR,
    @SerialName("WARN") WARN,
}

@Serializable
data class Diagnostic(
    val severity: DiagnosticSeverity,
    val code: String,
    val message: String,
    val line: Int? = null,
    val fix: String? = null,
)

fun Block.stringParam(key: String, fallback: String = ""): String =
    (params[key] as? JsonPrimitive)?.contentOrNull ?: fallback

fun Block.longParam(key: String, fallback: Long): Long =
    (params[key] as? JsonPrimitive)?.longOrNull ?: fallback

fun Block.booleanParam(key: String, fallback: Boolean): Boolean =
    (params[key] as? JsonPrimitive)?.booleanOrNull ?: fallback

fun Block.paramText(key: String): String =
    (params[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

fun jsonText(value: String): JsonElement = JsonPrimitive(value)

fun jsonNumber(value: Number): JsonElement = JsonPrimitive(value)

fun jsonBoolean(value: Boolean): JsonElement = JsonPrimitive(value)

fun newBlankProject(id: String, name: String): Project = Project(
    id = id,
    name = name,
    targetVersion = TARGET_AUTOJS_VERSION,
    runtime = TARGET_RUNTIME,
    root = emptyList(),
    modules = emptyList(),
)
