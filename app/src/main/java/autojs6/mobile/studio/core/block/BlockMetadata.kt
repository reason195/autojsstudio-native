package autojs6.mobile.studio.core.block

import autojs6.mobile.studio.core.model.BlockType

enum class BlockCategory { LINEAR, CONTROL, READONLY }

enum class BlockSlot(val wireName: String) {
    BODY("body"),
    ELSE("else"),
    CATCH("catch"),
}

enum class FieldKind { TEXT, NUMBER }

data class BlockParamField(
    val key: String,
    val label: String,
    val kind: FieldKind,
    val placeholder: String = "",
    val helper: String = "",
)

data class BlockMetadata(
    val type: BlockType,
    val title: String,
    val subtitle: String,
    val category: BlockCategory,
    val editable: Boolean,
    val slots: List<BlockSlot>,
    val fields: List<BlockParamField>,
)

object BlockMetadataCatalog {

    private val metadata: Map<BlockType, BlockMetadata> = listOf(
        BlockMetadata(
            BlockType.WAIT_FOR_ACCESSIBILITY, "等待无障碍服务", "权限 / 设备前置",
            BlockCategory.LINEAR, true, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.SLEEP, "延时等待", "毫秒等待",
            BlockCategory.LINEAR, true, emptyList(),
            listOf(BlockParamField("ms", "等待毫秒 (ms)", FieldKind.NUMBER, "1000")),
        ),
        BlockMetadata(
            BlockType.BACK, "返回上一页", "系统导航操作",
            BlockCategory.LINEAR, true, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.HOME, "回到桌面", "系统导航操作",
            BlockCategory.LINEAR, true, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.INTENT, "打开链接 Intent", "VIEW Action",
            BlockCategory.LINEAR, true, emptyList(),
            listOf(
                BlockParamField("url", "目标 URL (http/https)", FieldKind.TEXT, "https://example.com"),
            ),
        ),
        BlockMetadata(
            BlockType.CLICK_SELECTOR, "定位并点击控件", "无障碍优先 · 坐标回退",
            BlockCategory.LINEAR, true, emptyList(),
            listOf(
                BlockParamField("text", "控件文本 (text)", FieldKind.TEXT, "签到"),
                BlockParamField("id", "控件 ID (可选，优先)", FieldKind.TEXT, "com.app:id/btn"),
                BlockParamField("desc", "无障碍描述 (desc，可选)", FieldKind.TEXT, "关闭"),
                BlockParamField("className", "类名 (className，可选)", FieldKind.TEXT, "android.widget.Button"),
                BlockParamField("depth", "深度 (depth，可选)", FieldKind.NUMBER, ""),
                BlockParamField("indexInParent", "父内序号 (可选)", FieldKind.NUMBER, ""),
                BlockParamField("timeout", "查找超时 (ms)", FieldKind.NUMBER, "3000"),
            ),
        ),
        BlockMetadata(
            BlockType.LONG_CLICK_SELECTOR, "定位并长按控件", "无障碍 longClick",
            BlockCategory.LINEAR, true, emptyList(), selectorFields(),
        ),
        BlockMetadata(
            BlockType.SET_TEXT_SELECTOR, "定位并输入文本", "无障碍 setText",
            BlockCategory.LINEAR, true, emptyList(),
            listOf(BlockParamField("input", "要输入的文本", FieldKind.TEXT, "hello")) + selectorFields(),
        ),
        BlockMetadata(
            BlockType.WAIT_FOR_SELECTOR, "等待控件出现", "超时则抛出错误",
            BlockCategory.LINEAR, true, emptyList(), selectorFields(),
        ),
        BlockMetadata(
            BlockType.CLICK_POINT, "点击坐标", "坐标点击 / 长按",
            BlockCategory.LINEAR, true, emptyList(),
            listOf(
                BlockParamField("x", "X", FieldKind.NUMBER, "540"),
                BlockParamField("y", "Y", FieldKind.NUMBER, "1200"),
                BlockParamField("longPressMs", "长按毫秒 (0 = 点击)", FieldKind.NUMBER, "0"),
            ),
        ),
        BlockMetadata(
            BlockType.SWIPE, "滑动手势", "坐标滑动",
            BlockCategory.LINEAR, true, emptyList(),
            listOf(
                BlockParamField("x1", "起点 X1", FieldKind.NUMBER, "500"),
                BlockParamField("y1", "起点 Y1", FieldKind.NUMBER, "1500"),
                BlockParamField("x2", "终点 X2", FieldKind.NUMBER, "500"),
                BlockParamField("y2", "终点 Y2", FieldKind.NUMBER, "600"),
                BlockParamField("duration", "时长 (ms)", FieldKind.NUMBER, "450"),
            ),
        ),
        BlockMetadata(
            BlockType.IF, "条件分支 (if / else)", "嵌套槽位：body / else",
            BlockCategory.CONTROL, true, listOf(BlockSlot.BODY, BlockSlot.ELSE),
            listOf(
                BlockParamField(
                    "condition", "条件表达式", FieldKind.TEXT, "ready",
                    "只允许标识符、字面量、属性访问和布尔/比较/算术运算，不允许函数调用。",
                ),
            ),
        ),
        BlockMetadata(
            BlockType.FOR_OF, "遍历列表 (for ... of)", "嵌套槽位：body",
            BlockCategory.CONTROL, true, listOf(BlockSlot.BODY),
            listOf(
                BlockParamField("item", "循环变量名", FieldKind.TEXT, "item"),
                BlockParamField("list", "列表变量或 JSON 数组", FieldKind.TEXT, "[\"a\", \"b\"]"),
            ),
        ),
        BlockMetadata(
            BlockType.WHILE_GUARD, "有界循环 (whileGuard)", "带最大次数与间隔 · body",
            BlockCategory.CONTROL, true, listOf(BlockSlot.BODY),
            listOf(
                BlockParamField("condition", "循环条件", FieldKind.TEXT, "!done"),
                BlockParamField("max", "最大次数 (1-100)", FieldKind.NUMBER, "10"),
                BlockParamField("interval", "每次间隔 (ms, ≥100)", FieldKind.NUMBER, "500"),
            ),
        ),
        BlockMetadata(
            BlockType.TRY_CATCH, "异常捕获 (try / catch)", "嵌套槽位：body / catch",
            BlockCategory.CONTROL, true, listOf(BlockSlot.BODY, BlockSlot.CATCH),
            listOf(BlockParamField("error", "异常变量名", FieldKind.TEXT, "error")),
        ),
        BlockMetadata(
            BlockType.KEEP_AWAKE, "保持屏幕常亮", "只读保留块 · 需真机确认",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.OCR, "读取屏幕文字 (OCR)", "插件只读块 · 自动回收截图",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.FIND_COLOR, "单点找色", "图像只读块 · 自动回收截图",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.FIND_MULTI_COLORS, "多点找色", "图像只读块 · 自动回收截图",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.BARCODE_DETECT_ALL, "条码识别", "插件只读块",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.YOLO_DETECT, "YOLO 目标检测", "插件只读块 · 需 Provider",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.FLOW, "Flow 链式等待点击", "6.8+ 插件只读块",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.MAIL_SEND, "发送邮件", "插件只读块",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
        BlockMetadata(
            BlockType.RAW_JS, "原始 JS 片段", "只读保留块",
            BlockCategory.READONLY, false, emptyList(), emptyList(),
        ),
    ).associateBy { it.type }

    private fun selectorFields(): List<BlockParamField> = listOf(
        BlockParamField("id", "控件 ID (优先)", FieldKind.TEXT, "btn_ok"),
        BlockParamField("text", "控件文本 (text)", FieldKind.TEXT, "确定"),
        BlockParamField("desc", "无障碍描述 (desc)", FieldKind.TEXT, ""),
        BlockParamField("className", "类名 (className)", FieldKind.TEXT, ""),
        BlockParamField("depth", "深度 (depth)", FieldKind.NUMBER, ""),
        BlockParamField("indexInParent", "父内序号", FieldKind.NUMBER, ""),
        BlockParamField("timeout", "查找超时 (ms)", FieldKind.NUMBER, "3000"),
    )

    val editableTypes: List<BlockType> =
        metadata.values.filter { it.editable }.map { it.type }

    fun of(type: BlockType): BlockMetadata =
        metadata[type] ?: BlockMetadata(
            type, type.wireName, "未知积木", BlockCategory.READONLY, false, emptyList(), emptyList(),
        )

    fun isEditable(type: BlockType): Boolean = of(type).editable
}
