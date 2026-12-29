package autojs6.mobile.studio

import autojs6.mobile.studio.core.block.BlockTreeOps
import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.newBlankProject
import autojs6.mobile.studio.core.record.RecordedEvent
import autojs6.mobile.studio.core.record.RecorderConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderTest {

    @Test
    fun clickUsesIdThenDescThenTextSelectorPriority() {
        val withId = RecordedEvent(
            kind = RecordedEvent.CLICK, packageName = "com.example",
            text = "签到", description = "签到按钮", viewId = "com.example:id/btn_checkin",
            centerX = 540, centerY = 1200,
        )
        val r1 = RecorderConverter.convert(listOf(withId))
        assertEquals(1, r1.total)
        assertEquals(BlockType.CLICK_SELECTOR, r1.blocks[0].type)
        assertEquals(BlockTreeOps.describe(r1.blocks[0]).second, "id btn_checkin")

        val descOnly = withId.copy(viewId = "")
        val r2 = RecorderConverter.convert(listOf(descOnly))
        assertEquals("desc 签到按钮", BlockTreeOps.describe(r2.blocks[0]).second)

        val textOnly = descOnly.copy(description = "")
        val r3 = RecorderConverter.convert(listOf(textOnly))
        assertEquals("text 签到", BlockTreeOps.describe(r3.blocks[0]).second)
    }

    @Test
    fun clickWithoutSelectorFallsBackToCoordinatesAndSkipsOrigin() {
        val coord = RecordedEvent(kind = RecordedEvent.CLICK, centerX = 300, centerY = 900)
        val r = RecorderConverter.convert(listOf(coord))
        assertEquals(BlockType.CLICK_POINT, r.blocks[0].type)
        assertEquals("300,900", BlockTreeOps.describe(r.blocks[0]).second)

        val origin = RecordedEvent(kind = RecordedEvent.CLICK)
        val r2 = RecorderConverter.convert(listOf(origin))
        assertEquals(0, r2.total)
        assertEquals(1, r2.skipped)
    }

    @Test
    fun longClickAndSetTextAndBackAndScrollConvert() {
        val longClick = RecordedEvent(
            kind = RecordedEvent.LONG_CLICK, text = "删除", centerX = 100, centerY = 200,
        )
        val setText = RecordedEvent(
            kind = RecordedEvent.SET_TEXT, viewId = "com.example:id/input", text = "hello",
        )
        val scroll = RecordedEvent(
            kind = RecordedEvent.SCROLL, fromX = 540, fromY = 1500, toX = 540, toY = 600, durationMs = 450,
        )
        val back = RecordedEvent(kind = RecordedEvent.BACK)
        val r = RecorderConverter.convert(listOf(longClick, setText, scroll, back))
        assertEquals(4, r.total)
        assertEquals(BlockType.LONG_CLICK_SELECTOR, r.blocks[0].type)
        assertEquals(BlockType.SET_TEXT_SELECTOR, r.blocks[1].type)
        assertEquals(BlockType.SWIPE, r.blocks[2].type)
        assertEquals(BlockType.BACK, r.blocks[3].type)
    }

    @Test
    fun adjacentSameTargetSetTextMergesToLastValue() {
        val first = RecordedEvent(kind = RecordedEvent.SET_TEXT, viewId = "com.x:id/in", text = "h")
        val second = first.copy(text = "hello")
        val other = RecordedEvent(kind = RecordedEvent.SET_TEXT, viewId = "com.x:id/other", text = "world")
        val r = RecorderConverter.convert(listOf(first, second, other))
        assertEquals(2, r.total)
        assertEquals(BlockType.SET_TEXT_SELECTOR, r.blocks[0].type)
        assertTrue(CodeGen.generateCode(RecorderConverter.appendTo(newBlankProject("p", "p"), r.blocks)).contains("hello"))
    }

    @Test
    fun windowSwitchDedupesAndGeneratesWait() {
        val w1 = RecordedEvent(kind = RecordedEvent.WINDOW, packageName = "com.a")
        val w2 = RecordedEvent(kind = RecordedEvent.WINDOW, packageName = "com.a")
        val w3 = RecordedEvent(kind = RecordedEvent.WINDOW, packageName = "com.b")
        val r = RecorderConverter.convert(listOf(w1, w2, w3))
        assertEquals(2, r.total)
        assertTrue(r.blocks.all { it.type == BlockType.SLEEP })
    }

    @Test
    fun homeEventConvertsToHomeBlock() {
        val home = RecordedEvent(kind = RecordedEvent.HOME, packageName = "com.meizu.flyme.launcher")
        val r = RecorderConverter.convert(listOf(home))
        assertEquals(1, r.total)
        assertEquals(0, r.skipped)
        assertEquals(BlockType.HOME, r.blocks[0].type)
        val project = RecorderConverter.appendTo(newBlankProject("p", "p"), r.blocks)
        assertTrue(CodeGen.generateCode(project).contains("home();"))
    }

    @Test
    fun convertedBlocksGenerateValidCodeAndAppend() {
        val events = listOf(
            RecordedEvent(kind = RecordedEvent.WINDOW, packageName = "com.jd"),
            RecordedEvent(kind = RecordedEvent.CLICK, text = "签到", centerX = 540, centerY = 800),
            RecordedEvent(kind = RecordedEvent.SET_TEXT, viewId = "com.jd:id/search", text = "京东"),
            RecordedEvent(kind = RecordedEvent.BACK),
        )
        val r = RecorderConverter.convert(events)
        val project = RecorderConverter.appendTo(newBlankProject("p1", "录制测试"), r.blocks)
        assertEquals(4, BlockTreeOps.countProjectBlocks(project))
        val code = CodeGen.generateCode(project)
        assertTrue(code.contains("async function main()"))
        assertTrue(code.contains("sleep(1200);"))
    }

    @Test
    fun consecutiveDuplicateGesturesAreDeduped() {
        val scroll = RecordedEvent(
            kind = RecordedEvent.SCROLL, fromX = 540, fromY = 1500, toX = 540, toY = 600, durationMs = 450,
        )
        val click = RecordedEvent(kind = RecordedEvent.CLICK, text = "确定", centerX = 540, centerY = 1200)
        val deduped = RecorderConverter.convert(listOf(scroll, scroll.copy(atMs = 10), scroll.copy(atMs = 20), click, click.copy(atMs = 5)))
        assertEquals(2, deduped.total)
        assertEquals(3, deduped.skipped)

        // 不同手势不合并：同参数滚动隔一个点击后再次出现仍生成。
        val separated = RecorderConverter.convert(listOf(scroll, click, scroll))
        assertEquals(3, separated.total)
    }

    @Test
    fun zeroScrollAndUnknownKindAreSkippedAndBlockCountCapped() {
        val zeroScroll = RecordedEvent(
            kind = RecordedEvent.SCROLL, fromX = 10, fromY = 10, toX = 10, toY = 10,
        )
        val unknown = RecordedEvent(kind = "HOVER")
        val r = RecorderConverter.convert(listOf(zeroScroll, unknown))
        assertEquals(0, r.total)
        assertEquals(2, r.skipped)

        val many = List(600) { RecordedEvent(kind = RecordedEvent.BACK) }
        val capped = RecorderConverter.convert(many)
        assertEquals(RecorderConverter.MAX_BLOCKS, capped.total)
    }
}
