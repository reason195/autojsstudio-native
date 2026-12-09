package autojs6.mobile.studio

import autojs6.mobile.studio.core.codegen.CodeGen
import autojs6.mobile.studio.core.diagnose.Diagnose
import autojs6.mobile.studio.core.model.DevicePlugins
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.core.model.PluginState
import autojs6.mobile.studio.core.model.SampleProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnoseTest {

    private fun codes(code: String, plugins: DevicePlugins = DevicePlugins()) =
        Diagnose.diagnose(code, plugins).map { it.code }

    @Test
    fun constReassignmentReportsLineAndFix() {
        val d = Diagnose.diagnose("const a = 1;\na += 2;", DevicePlugins()).single()
        assertEquals(Diagnose.Codes.CONST_REASSIGN, d.code)
        assertEquals(2, d.line)
        assertNotNull(d.fix)
    }

    @Test
    fun arrowFunctionsAndComparisonsAreNotReassignments() {
        val code = "const f = 1;\nlist.map(f => f + 1);\nif (f == 2 || f === 3) {}"
        assertTrue(Diagnose.Codes.CONST_REASSIGN !in codes(code))
    }

    @Test
    fun laterLetDeclarationStopsTracking() {
        assertTrue(codes("function a() { const x = 1; }\nfunction b() { let x;\n x = 2; }").isEmpty())
    }

    @Test
    fun stringsAndCommentsNeverTriggerRules() {
        val code = "console.log(\"while (true) eval( new Function(\");\n// for (;;) {}\n/* ocr.rapid */"
        assertTrue(codes(code).isEmpty())
    }

    @Test
    fun loopWithBreakFarBelowHeaderIsNotReported() {
        val filler = (1..40).joinToString("\n") { "  log($it);" }
        assertTrue(codes("while (true) {\n$filler\n  break;\n}").isEmpty())
    }

    @Test
    fun loopWithoutExitIsReported() {
        val d = Diagnose.diagnose("let a = 0;\nfor (;;) {\n  a++;\n}\nbreak;", DevicePlugins()).single()
        assertEquals(Diagnose.Codes.UNBOUNDED_LOOP, d.code)
        assertEquals(2, d.line)
    }

    @Test
    fun findOneWithoutTimeoutAndEmptyCatchAreWarned() {
        val result = codes("text(\"x\").findOne();\ntry { a(); } catch (e) { }")
        assertTrue(Diagnose.Codes.FIND_ONE_NO_TIMEOUT in result)
        assertTrue(Diagnose.Codes.EMPTY_CATCH in result)
    }

    @Test
    fun pluginDiagnosticsCarryLineNumbers() {
        val d = Diagnose.diagnose("let a = 1;\nocr.rapid.recognizeText(img);", DevicePlugins(ocr = PluginState.MISSING)).single()
        assertEquals(Diagnose.Codes.PLUGIN_MISSING, d.code)
        assertEquals(2, d.line)
    }

    @Test
    fun propertyAccessIsNotPluginUse() {
        assertTrue(codes("result.ocr.value;").isEmpty())
    }

    @Test
    fun generatedSampleHasNoErrors() {
        val code = CodeGen.generateCode(SampleProject.project)
        val diagnostics = Diagnose.diagnose(code, DevicePlugins())
        assertTrue(diagnostics.toString(), diagnostics.none { it.severity == DiagnosticSeverity.ERROR })
    }
}
