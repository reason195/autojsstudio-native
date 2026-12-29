package autojs6.mobile.studio.core.model

/** Built-in starter projects shown under "从模板新建". */
object ProjectTemplates {

    data class Template(
        val id: String,
        val title: String,
        val subtitle: String,
        val project: Project,
    )

    private fun project(id: String, name: String, vararg root: Block): Project = Project(
        id = id,
        name = name,
        targetVersion = TARGET_AUTOJS_VERSION,
        runtime = TARGET_RUNTIME,
        root = root.toList(),
        modules = emptyList(),
    )

    val all: List<Template> = listOf(
        Template(
            id = "template-checkin",
            title = "每日签到",
            subtitle = "等待无障碍 → 点击签到 → 停留后返回",
            project = project(
                "template-checkin",
                "每日签到",
                Block(id = "a11y", type = BlockType.WAIT_FOR_ACCESSIBILITY),
                Block(
                    id = "open",
                    type = BlockType.CLICK_SELECTOR,
                    params = mapOf("text" to jsonText("签到"), "timeout" to jsonNumber(5000)),
                ),
                Block(id = "stay", type = BlockType.SLEEP, params = mapOf("ms" to jsonNumber(3000))),
                Block(id = "back", type = BlockType.BACK),
            ),
        ),
        Template(
            id = "template-timer",
            title = "定时确认",
            subtitle = "保持常亮 → 等待 → 点击确认按钮",
            project = project(
                "template-timer",
                "定时确认",
                Block(id = "awake", type = BlockType.KEEP_AWAKE, params = mapOf("ms" to jsonNumber(60_000))),
                Block(id = "wait", type = BlockType.SLEEP, params = mapOf("ms" to jsonNumber(5000))),
                Block(
                    id = "confirm",
                    type = BlockType.CLICK_SELECTOR,
                    params = mapOf("text" to jsonText("确定"), "timeout" to jsonNumber(2000)),
                ),
            ),
        ),
        Template(
            id = "template-loop-click",
            title = "自动点击循环",
            subtitle = "有界循环内点击坐标并延时（10 次）",
            project = project(
                "template-loop-click",
                "自动点击循环",
                Block(id = "a11y", type = BlockType.WAIT_FOR_ACCESSIBILITY),
                Block(
                    id = "loop",
                    type = BlockType.WHILE_GUARD,
                    params = mapOf(
                        "condition" to jsonText("true"),
                        "max" to jsonNumber(10),
                        "interval" to jsonNumber(500),
                    ),
                    body = listOf(
                        Block(
                            id = "tap",
                            type = BlockType.CLICK_POINT,
                            params = mapOf(
                                "x" to jsonNumber(540),
                                "y" to jsonNumber(1200),
                                "longPressMs" to jsonNumber(0),
                            ),
                        ),
                        Block(id = "sleep", type = BlockType.SLEEP, params = mapOf("ms" to jsonNumber(500))),
                    ),
                ),
            ),
        ),
        Template(
            id = "template-skip-ad",
            title = "跳过开屏广告",
            subtitle = "等待无障碍 → 查找“跳过” → 返回",
            project = project(
                "template-skip-ad",
                "跳过开屏广告",
                Block(id = "a11y", type = BlockType.WAIT_FOR_ACCESSIBILITY),
                Block(
                    id = "skip",
                    type = BlockType.CLICK_SELECTOR,
                    params = mapOf("desc" to jsonText("跳过"), "timeout" to jsonNumber(2000)),
                ),
                Block(id = "wait", type = BlockType.SLEEP, params = mapOf("ms" to jsonNumber(1500))),
                Block(id = "back", type = BlockType.BACK),
            ),
        ),
        Template(
            id = "template-form",
            title = "表单自动填写",
            subtitle = "等待无障碍 → 输入文本 → 点击提交",
            project = project(
                "template-form",
                "表单自动填写",
                Block(id = "a11y", type = BlockType.WAIT_FOR_ACCESSIBILITY),
                Block(
                    id = "input",
                    type = BlockType.SET_TEXT_SELECTOR,
                    params = mapOf(
                        "input" to jsonText("示例文本"),
                        "className" to jsonText("android.widget.EditText"),
                        "timeout" to jsonNumber(3000),
                    ),
                ),
                Block(
                    id = "submit",
                    type = BlockType.CLICK_SELECTOR,
                    params = mapOf("text" to jsonText("提交"), "timeout" to jsonNumber(3000)),
                ),
            ),
        ),
    )

    fun byId(id: String): Template? = all.firstOrNull { it.id == id }
}
