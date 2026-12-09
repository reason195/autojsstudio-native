package autojs6.mobile.studio

import autojs6.mobile.studio.core.inspector.InspectorAction
import autojs6.mobile.studio.core.inspector.InspectorTreeParser
import autojs6.mobile.studio.core.inspector.SelectorGenerator
import autojs6.mobile.studio.core.inspector.SelectorStrategy
import autojs6.mobile.studio.core.model.BlockType
import autojs6.mobile.studio.core.model.stringParam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectorTest {
    private val flat = """
        {"package":"com.app","truncated":false,"nodes":[
          {"className":"android.widget.FrameLayout","bounds":[0,0,1080,2340],"depth":0},
          {"className":"android.widget.Button","viewId":"com.app:id/ok","text":"确定","bounds":[100,200,300,300],"clickable":true,"depth":1},
          {"className":"android.widget.TextView","text":"标题","bounds":[0,0,1080,100],"depth":1},
          {"className":"android.widget.TextView","text":"标题","bounds":[0,100,1080,200],"depth":1},
          {"className":"android.view.View","bounds":"[500,500][700,900]","depth":2}
        ]}
    """.trimIndent()

    @Test fun parsesFlatDumpWithHierarchy() {
        val tree = InspectorTreeParser.parse(flat)
        assertEquals(5, tree.nodes.size)
        assertEquals("com.app", tree.packageName)
        assertEquals(1, tree.roots.size)
        assertEquals(listOf(1, 2, 3), tree.nodes[0].childIndices)
        assertEquals(1, tree.nodes[2].indexInParent)
        assertEquals(2, tree.nodes[3].indexInParent)
        assertEquals(500, tree.nodes[4].bounds.left)
        assertEquals(900, tree.nodes[4].bounds.bottom)
    }

    @Test fun parsesNestedMcpWrapped() {
        val inner = "{\\\"root\\\":{\\\"class\\\":\\\"A\\\",\\\"children\\\":[{\\\"class\\\":\\\"B\\\",\\\"desc\\\":\\\"关闭\\\",\\\"bounds\\\":{\\\"left\\\":1,\\\"top\\\":2,\\\"right\\\":3,\\\"bottom\\\":4}}]}}"
        val tree = InspectorTreeParser.parse("{\"content\":[{\"type\":\"text\",\"text\":\"$inner\"}]}")
        assertEquals(2, tree.nodes.size)
        assertEquals("关闭", tree.nodes[1].desc)
        assertEquals(0, tree.nodes[1].parentIndex)
        assertEquals(3, tree.nodes[1].bounds.right)
    }

    @Test fun prefersUniqueIdAndEmitsClickSelectorBlock() {
        val tree = InspectorTreeParser.parse(flat)
        val s = SelectorGenerator.script(tree, tree.nodes[1], InspectorAction.CLICK)!!
        assertEquals(SelectorStrategy.ID, s.candidate.strategy)
        assertEquals("id(\"ok\").findOne(3000).click();", s.code)
        assertEquals(BlockType.CLICK_SELECTOR, s.blocks.single().type)
        assertEquals("ok", s.blocks.single().stringParam("id"))
    }

    @Test fun duplicateTextFallsBackToClassDepthIndex() {
        val tree = InspectorTreeParser.parse(flat)
        val best = SelectorGenerator.best(tree, tree.nodes[3])!!
        assertEquals(SelectorStrategy.CLASS_DEPTH_INDEX, best.strategy)
        assertTrue(best.expression.contains(".depth(1).indexInParent(2)"))
        val s = SelectorGenerator.script(tree, tree.nodes[3], InspectorAction.WAIT_FOR)!!
        assertEquals(BlockType.WAIT_FOR_SELECTOR, s.blocks.single().type)
        assertEquals("android.widget.TextView", s.blocks.single().stringParam("className"))
    }

    @Test fun anonymousNodeUsesBoundsCenter() {
        val tree = InspectorTreeParser.parse("{\"nodes\":[{\"bounds\":[0,0,100,200]}]}")
        val s = SelectorGenerator.script(tree, tree.nodes[0], InspectorAction.LONG_CLICK)!!
        assertEquals(SelectorStrategy.COORDINATES, s.candidate.strategy)
        assertEquals("press(50, 100, 600);", s.code)
        assertEquals(BlockType.CLICK_POINT, s.blocks.single().type)
        assertEquals("600", s.blocks.single().stringParam("longPressMs"))
    }

    @Test fun setTextEscapesAndWaitHasTimeout() {
        val tree = InspectorTreeParser.parse(flat)
        val node = tree.nodes[1]
        val set = SelectorGenerator.script(tree, node, InspectorAction.SET_TEXT, "a\"b\n")!!
        assertEquals("id(\"ok\").findOne(3000).setText(\"a\\\"b\\n\");", set.code)
        assertEquals(BlockType.SET_TEXT_SELECTOR, set.blocks.single().type)
        assertEquals("a\"b\n", set.blocks.single().stringParam("input"))
        val wait = SelectorGenerator.script(tree, node, InspectorAction.WAIT_FOR, timeoutMs = 5000)!!
        assertTrue(wait.code.startsWith("if (!id(\"ok\").findOne(5000))"))
    }

    @Test fun hitTestPicksSmallest() {
        val tree = InspectorTreeParser.parse(flat)
        assertEquals(1, tree.hitTest(150, 250)?.index)
        assertEquals(4, tree.hitTest(600, 600)?.index)
        assertNotNull(tree.hitTest(5, 5))
        assertEquals(2, tree.search("标题").size)
    }
}
