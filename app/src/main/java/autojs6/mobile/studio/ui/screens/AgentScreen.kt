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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.core.ai.AgentToolStatus
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.EmptyHint
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors

@Composable
fun AgentScreen(state: StudioUiState, viewModel: StudioViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            eyebrow = "04 / AI 设备助手",
            title = "让模型直接操作手机",
            right = "原生 + 远程工具",
        )

        if (state.agent.autoExecute) {
            Surface(
                color = StudioColors.Red.copy(alpha = 0.08f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, StudioColors.Red.copy(alpha = 0.35f)),
            ) {
                Text(
                    "高风险：开启后 AI 可连续调用点击、输入、滑动、截图、文件写入与远程 script_* 工具，不会逐次弹窗确认。请只在你授权的测试设备上使用，并随时可按“停止”。",
                    color = StudioColors.Red,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        StudioCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("自动执行工具", color = StudioColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "关闭时只进行纯文本对话，不向模型提供任何工具。",
                        color = StudioColors.Muted,
                        fontSize = 10.sp,
                    )
                }
                Switch(
                    checked = state.agent.autoExecute,
                    onCheckedChange = viewModel::setAutoExecute,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = StudioColors.Bg,
                        checkedTrackColor = StudioColors.Lime,
                        uncheckedThumbColor = StudioColors.Muted,
                        uncheckedTrackColor = StudioColors.Line,
                    ),
                )
            }
            Spacer(Modifier.height(10.dp))
            StudioTextField(
                value = state.agent.prompt,
                onValueChange = viewModel::setAgentPrompt,
                placeholder = "例如：查看当前屏幕，找到“签到”并点击，然后告诉我结果。",
                singleLine = false,
                minLines = 3,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = if (state.agent.running) "执行中…" else "开始执行",
                    onClick = viewModel::startAgent,
                    enabled = !state.agent.running && state.agent.prompt.isNotBlank(),
                    modifier = Modifier.weight(1f),
                )
                if (state.agent.running) {
                    GhostButton("停止", viewModel::stopAgent, color = StudioColors.Red)
                }
                GhostButton("清空", viewModel::clearAgentLog)
            }
            if (state.aiIndex.profiles.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "尚未配置 AI 服务；请先在顶部“AI”设置中添加模型。",
                    color = StudioColors.Orange,
                    fontSize = 10.sp,
                )
            }
            if (state.mcp.connected) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "已合并 ${state.mcp.tools.size} 个远程 MCP 工具与 ${state.native.accessibility.let { if (it) "已启用" else "未启用" }}的无障碍原生工具。",
                    color = StudioColors.Muted,
                    fontSize = 10.sp,
                )
            }
        }

        if (state.agent.messages.isEmpty() && state.agent.logs.isEmpty()) {
            StudioCard { EmptyHint("尚无对话。模型执行前会先读取设备信息/控件树，再决定动作；所有工具调用都会记录在这里。") }
        }

        state.agent.messages.forEach { message ->
            val color = when (message.role) {
                "user" -> StudioColors.Cyan
                "assistant" -> StudioColors.Lime
                else -> StudioColors.Orange
            }
            Surface(
                color = color.copy(alpha = 0.06f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, color.copy(alpha = 0.25f)),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        message.role.uppercase(),
                        color = color,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        message.content,
                        color = StudioColors.Text,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }

        if (state.agent.logs.isNotEmpty()) {
            Text(
                "工具调用日志",
                color = StudioColors.Text,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            state.agent.logs.forEach { log ->
                val color = when (log.status) {
                    AgentToolStatus.RUNNING -> StudioColors.Cyan
                    AgentToolStatus.OK -> StudioColors.Lime
                    AgentToolStatus.ERROR -> StudioColors.Red
                }
                Surface(
                    color = StudioColors.Panel,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                log.name,
                                color = StudioColors.Text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Tag(log.status.name, color)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "参数 " + log.argumentsText.take(900),
                            color = StudioColors.Muted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            lineHeight = 14.sp,
                        )
                        val detail = log.resultText ?: log.error
                        if (!detail.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                detail.take(1400),
                                color = if (log.status == AgentToolStatus.ERROR) StudioColors.Red else StudioColors.Cyan,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                lineHeight = 14.sp,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}
