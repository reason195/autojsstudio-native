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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.ai.AgentToolStatus
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.MenuAction
import autojs6.mobile.studio.ui.components.OverflowMenu
import autojs6.mobile.studio.ui.components.CardTitle
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Reveal
import autojs6.mobile.studio.ui.components.SectionHeader
import autojs6.mobile.studio.ui.components.StudioCard
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius

@Composable
fun AgentScreen(state: StudioUiState, viewModel: StudioViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenH, vertical = Spacing.screenV),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        SectionHeader(
            eyebrow = stringResource(R.string.agent_eyebrow),
            title = stringResource(R.string.agent_title),
            right = stringResource(R.string.agent_right),
        )

        Reveal(state.agent.autoExecute) {
            Callout(stringResource(R.string.agent_risk), StudioColors.Red)
        }

        StudioCard {
            CardTitle(
                title = stringResource(R.string.agent_auto_title),
                caption = stringResource(R.string.agent_auto_caption),
                trailing = {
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
                },
            )
            Spacer(Modifier.height(Spacing.md))
            StudioTextField(
                value = state.agent.prompt,
                onValueChange = viewModel::setAgentPrompt,
                placeholder = stringResource(R.string.agent_placeholder),
                singleLine = false,
                minLines = 3,
            )
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(
                    text = stringResource(if (state.agent.running) R.string.agent_running else R.string.agent_start),
                    onClick = viewModel::startAgent,
                    enabled = !state.agent.running && state.agent.prompt.isNotBlank(),
                    loading = state.agent.running,
                    modifier = Modifier.weight(1f),
                )
                if (state.agent.running) {
                    GhostButton(stringResource(R.string.agent_stop), viewModel::stopAgent, color = StudioColors.Red)
                }
                OverflowMenu(listOf(MenuAction(stringResource(R.string.agent_clear), viewModel::clearAgentLog, destructive = true)))
            }
            if (state.aiIndex.profiles.isEmpty()) {
                Spacer(Modifier.height(Spacing.sm))
                Text(stringResource(R.string.agent_no_ai), color = StudioColors.Orange, style = MaterialTheme.typography.bodySmall)
            }
            if (state.mcp.connected) {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(
                        R.string.agent_merged,
                        state.mcp.tools.size,
                        stringResource(if (state.native.accessibility) R.string.state_enabled else R.string.state_disabled),
                    ),
                    color = StudioColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (state.agent.messages.isEmpty() && state.agent.logs.isEmpty()) {
            StudioCard {
                EmptyState(
                    title = stringResource(R.string.agent_empty_title),
                    message = stringResource(R.string.agent_empty_message),
                    glyph = "✦",
                )
            }
        }

        state.agent.messages.forEach { message ->
            key(message.id) {
                val isUser = message.role == "user"
                val color = when (message.role) {
                    "user" -> StudioColors.Cyan
                    "assistant" -> StudioColors.Lime
                    else -> StudioColors.Orange
                }
                Row(Modifier.fillMaxWidth()) {
                    if (isUser) Spacer(Modifier.weight(0.12f))
                    Surface(
                        modifier = Modifier.weight(1f),
                        color = color.copy(alpha = 0.07f),
                        shape = RoundedCornerShape(
                            topStart = StudioRadius.lg,
                            topEnd = StudioRadius.lg,
                            bottomStart = if (isUser) StudioRadius.lg else 4.dp,
                            bottomEnd = if (isUser) 4.dp else StudioRadius.lg,
                        ),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.22f)),
                    ) {
                        Column(Modifier.padding(Spacing.md)) {
                            Text(message.role.uppercase(), color = color, style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(Spacing.xs))
                            Text(message.content, color = StudioColors.Text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (!isUser) Spacer(Modifier.weight(0.12f))
                }
            }
        }

        if (state.agent.logs.isNotEmpty()) {
            CollapsibleSection(
                stringResource(R.string.agent_logs_title),
                caption = "${state.agent.logs.size}",
                key = "agent_logs",
            ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            state.agent.logs.forEach { log ->
                val color = when (log.status) {
                    AgentToolStatus.RUNNING -> StudioColors.Cyan
                    AgentToolStatus.OK -> StudioColors.Lime
                    AgentToolStatus.ERROR -> StudioColors.Red
                }
                Surface(
                    color = StudioColors.Panel,
                    shape = RoundedCornerShape(StudioRadius.md),
                    border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
                ) {
                    Column(Modifier.fillMaxWidth().padding(Spacing.md)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(log.name, color = StudioColors.Text, style = StudioMono.code, modifier = Modifier.weight(1f))
                            Tag(log.status.name, color)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.agent_args, log.argumentsText.take(900)),
                            color = StudioColors.Muted,
                            style = StudioMono.label,
                        )
                        val detail = log.resultText ?: log.error
                        if (!detail.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                detail.take(1400),
                                color = if (log.status == AgentToolStatus.ERROR) StudioColors.Red else StudioColors.Cyan,
                                style = StudioMono.label,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            }
            }
            }
        }

        Spacer(Modifier.height(Spacing.md))
    }
}
