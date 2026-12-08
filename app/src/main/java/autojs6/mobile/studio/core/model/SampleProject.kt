package autojs6.mobile.studio.core.model

object SampleProject {
    val project: Project = Project(
        id = "checkin-flow",
        name = "频道签到与弹窗处理",
        targetVersion = TARGET_AUTOJS_VERSION,
        runtime = TARGET_RUNTIME,
        root = listOf(
            Block(id = "accessibility", type = BlockType.WAIT_FOR_ACCESSIBILITY),
            Block(
                id = "open-checkin",
                type = BlockType.CLICK_SELECTOR,
                params = mapOf(
                    "text" to jsonText("签到"),
                    "timeout" to jsonNumber(5000),
                ),
            ),
            Block(
                id = "read-timer",
                type = BlockType.OCR,
                params = mapOf("engine" to jsonText("rapid")),
            ),
            Block(
                id = "wait-view",
                type = BlockType.SLEEP,
                params = mapOf("ms" to jsonNumber(15000)),
            ),
            Block(
                id = "close-popup",
                type = BlockType.CLICK_SELECTOR,
                params = mapOf(
                    "desc" to jsonText("关闭"),
                    "timeout" to jsonNumber(2000),
                ),
            ),
        ),
        modules = emptyList(),
    )

    fun fresh(id: String, name: String): Project = project.copy(
        id = id,
        name = name,
        root = project.root.map { it },
        modules = emptyList(),
    )
}
