package autojs6.mobile.studio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.core.model.DiagnosticSeverity
import autojs6.mobile.studio.core.model.PluginState
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.components.DividerLine
import autojs6.mobile.studio.ui.components.EmptyHint
import autojs6.mobile.studio.ui.components.Metric
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors

@Composable
fun DiagnosticsScreen(state: StudioUiState) {
    val errors = state.diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
    val warnings = state.diagnostics.count { it.severity == DiagnosticSeverity.WARN }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            eyebrow = "03 / 诊断",
            title = "静态检查，不冒充真机",
            right = "Acorn 级 AST 已退役；Kotlin 版为有边界文本/控制流规则",
        )

        StudioCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Metric(errors.toString(), "ERROR", if (errors > 0) StudioColors.Red else StudioColors.Lime)
                Metric(warnings.toString(), "WARN", if (warnings > 0) StudioColors.Orange else StudioColors.Lime)
                Metric(state.diagnostics.size.toString(), "总条目", StudioColors.Cyan)
                Metric(
                    listOf(
                        state.plugins.ocr,
                        state.plugins.opencv,
                        state.plugins.barcode,
                        state.plugins.yolo,
                        state.plugins.flow,
                        state.plugins.mail,
                        state.plugins.docs,
                    ).count { it == PluginState.AVAILABLE }.toString(),
                    "插件可用",
                    StudioColors.Lime,
                )
            }
            Spacer(Modifier.height(10.dp))
            EmptyHint(
                "这里只报告能从生成文本中证明的问题：const 重赋值、无 break 的恒真循环、插件缺失、截图未回收、eval/new Function。它不等同于 Rhino AST、类型检查或设备运行结果。",
            )
        }

        StudioCard {
            Text("插件状态（来自 MCP device_info）", fontWeight = FontWeight.Bold, color = StudioColors.Text, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            val plugins = listOf(
                "OCR" to state.plugins.ocr,
                "OpenCV" to state.plugins.opencv,
                "Barcode" to state.plugins.barcode,
                "YOLO" to state.plugins.yolo,
                "Flow" to state.plugins.flow,
                "Mail" to state.plugins.mail,
                "Docs" to state.plugins.docs,
            )
            plugins.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { (name, status) ->
                        Row(modifier = Modifier.weight(1f)) {
                            Tag(
                                text = "$name ${pluginLabel(status)}",
                                color = when (status) {
                                    PluginState.AVAILABLE -> StudioColors.Lime
                                    PluginState.MISSING -> StudioColors.Red
                                    PluginState.UNKNOWN -> StudioColors.Muted
                                },
                            )
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "“未知”表示 Bridge 没有返回该插件字段，不代表插件缺失。",
                color = StudioColors.Muted,
                fontSize = 10.sp,
            )
        }

        if (state.diagnostics.isEmpty()) {
            StudioCard {
                Text("没有发现可静态证明的问题", color = StudioColors.Lime, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "这并不证明脚本能在 AutoJs6 6.8.x / Rhino 上运行。设备 API、插件与坐标仍需真机验证。",
                    color = StudioColors.Muted,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                )
            }
        } else {
            state.diagnostics.forEach { diagnostic ->
                val color = if (diagnostic.severity == DiagnosticSeverity.ERROR) StudioColors.Red else StudioColors.Orange
                Surface(
                    color = StudioColors.Panel,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(13.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Tag(diagnostic.severity.name, color)
                            Tag(diagnostic.code, StudioColors.Muted)
                            if (diagnostic.line != null) {
                                Tag("L${diagnostic.line}", StudioColors.Cyan)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            diagnostic.message,
                            color = StudioColors.Text,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                        if (!diagnostic.fix.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Row {
                                Text("修复：", color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    diagnostic.fix,
                                    color = StudioColors.Muted,
                                    fontSize = 10.sp,
                                    lineHeight = 15.sp,
                                    fontFamily = FontFamily.SansSerif,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

private fun pluginLabel(state: PluginState): String = when (state) {
    PluginState.AVAILABLE -> "可用"
    PluginState.MISSING -> "缺失"
    PluginState.UNKNOWN -> "未知"
}
