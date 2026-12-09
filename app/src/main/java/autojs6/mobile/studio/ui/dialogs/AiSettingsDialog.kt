package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.core.ai.AiProviderKind
import autojs6.mobile.studio.core.ai.AiServiceProfile
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.Callout
import autojs6.mobile.studio.ui.components.CollapsibleSection
import autojs6.mobile.studio.ui.components.StudioDropdown
import autojs6.mobile.studio.ui.components.CardTitle
import autojs6.mobile.studio.ui.components.EmptyState
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.Reveal
import autojs6.mobile.studio.ui.components.StudioSheet
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius
import kotlinx.coroutines.launch

@Composable
fun AiSettingsDialog(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit,
) {
    var showForm by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var clearKey by remember { mutableStateOf(false) }
    var provider by remember { mutableStateOf(AiProviderKind.OPENAI_COMPATIBLE) }
    var localError by remember { mutableStateOf<String?>(null) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun resetForm(profile: AiServiceProfile?) {
        editingId = profile?.id
        name = profile?.name.orEmpty()
        baseUrl = profile?.baseUrl.orEmpty()
        model = profile?.model.orEmpty()
        provider = profile?.provider ?: AiProviderKind.OPENAI_COMPATIBLE
        apiKey = ""
        clearKey = false
        models = emptyList()
        localError = null
        showForm = true
    }

    StudioSheet(
        title = stringResource(if (!showForm) R.string.ai_title else if (editingId == null) R.string.ai_form_add else R.string.ai_form_edit),
        subtitle = stringResource(R.string.ai_caption),
        onDismiss = onDismiss,
        tags = { Tag("BYOK", StudioColors.Lime) },
    ) {
        if (!showForm) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                state.aiIndex.profiles.forEach { profile ->
                    val isDefault = profile.id == state.aiIndex.defaultProfileId
                    Surface(
                        color = StudioColors.Panel2,
                        shape = RoundedCornerShape(StudioRadius.lg),
                        border = BorderStroke(1.dp, if (isDefault) StudioColors.Lime.copy(alpha = 0.5f) else StudioColors.Line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(start = Spacing.md, end = Spacing.md, top = Spacing.md, bottom = Spacing.xs)) {
                            CardTitle(
                                profile.name,
                                trailing = if (isDefault) { { Tag(stringResource(R.string.ai_default), StudioColors.Lime) } } else null,
                            )
                            Text(profile.model, color = StudioColors.Cyan, style = StudioMono.label)
                            Text(
                                profile.baseUrl,
                                color = StudioColors.Faint,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row {
                                if (!isDefault) {
                                    Action(stringResource(R.string.ai_set_default), StudioColors.Lime) { viewModel.setDefaultAiProfile(profile.id) }
                                }
                                Action(stringResource(R.string.ai_edit), StudioColors.Muted) { resetForm(profile) }
                                Action(stringResource(R.string.ai_delete), StudioColors.Red) { viewModel.deleteAiProfile(profile.id) }
                            }
                        }
                    }
                }
            }
            if (state.aiIndex.profiles.isEmpty()) {
                EmptyState(title = stringResource(R.string.ai_empty_title), message = stringResource(R.string.ai_empty), glyph = "✦")
            }
            Spacer(Modifier.height(Spacing.md))
            PrimaryButton(stringResource(R.string.ai_add), { resetForm(null) }, modifier = Modifier.fillMaxWidth())
            CollapsibleSection(stringResource(R.string.section_about), key = "ai_privacy") {
                Text(stringResource(R.string.ai_privacy), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        } else {
            val cloudLabel = stringResource(R.string.ai_provider_cloud)
            val localLabel = stringResource(R.string.ai_provider_local)
            StudioDropdown(
                label = stringResource(R.string.ai_title),
                options = listOf(AiProviderKind.OPENAI_COMPATIBLE, AiProviderKind.LOCAL_OPENAI_COMPATIBLE),
                selected = provider,
                onSelect = { provider = it },
                optionLabel = { if (it == AiProviderKind.LOCAL_OPENAI_COMPATIBLE) localLabel else cloudLabel },
            )
            Spacer(Modifier.height(Spacing.md))
            StudioTextField(name, { name = it }, label = stringResource(R.string.ai_name), placeholder = stringResource(R.string.ai_name_placeholder))
            Spacer(Modifier.height(Spacing.sm))
            StudioTextField(baseUrl, { baseUrl = it }, label = stringResource(R.string.ai_base_url), placeholder = "https://api.example.com/v1", keyboardType = KeyboardType.Uri)
            Spacer(Modifier.height(Spacing.sm))
            StudioTextField(model, { model = it }, label = stringResource(R.string.ai_model), placeholder = "glm-4.6")
            Spacer(Modifier.height(Spacing.sm))
            StudioTextField(
                apiKey,
                { apiKey = it },
                label = stringResource(R.string.ai_key),
                placeholder = if (editingId == null) "sk-…" else stringResource(R.string.ai_key_keep),
                keyboardType = KeyboardType.Password,
            )
            Row(Modifier.heightIn(min = Spacing.touch).padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = clearKey,
                    onCheckedChange = { clearKey = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = StudioColors.Bg,
                        checkedTrackColor = StudioColors.Orange,
                        uncheckedThumbColor = StudioColors.Muted,
                        uncheckedTrackColor = StudioColors.Line,
                    ),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.ai_clear_key), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(Spacing.sm))
            if (editingId != null) {
                GhostButton(stringResource(R.string.ai_fetch_models), {
                    editingId?.let { id ->
                        scope.launch {
                            viewModel.fetchModels(id).onSuccess {
                                models = it
                                localError = if (it.isEmpty()) context.getString(R.string.ai_no_models) else null
                            }.onFailure { localError = it.message }
                        }
                    }
                }, color = StudioColors.Cyan)
            } else {
                Text(stringResource(R.string.ai_save_first), color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Reveal(models.isNotEmpty()) {
                StudioDropdown(
                    label = stringResource(R.string.ai_model),
                    options = models,
                    selected = model.takeIf { it in models },
                    onSelect = { model = it },
                    optionLabel = { it },
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }
            Reveal(localError != null) {
                localError?.let { Callout(it, StudioColors.Red, Modifier.padding(top = Spacing.sm)) }
            }
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                PrimaryButton(
                    stringResource(R.string.projects_save),
                    {
                        viewModel.saveAiProfile(
                            existingId = editingId,
                            name = name,
                            provider = provider,
                            baseUrl = baseUrl,
                            model = model,
                            apiKey = apiKey,
                            clearStoredKey = clearKey,
                        ).onSuccess {
                            showForm = false
                            localError = null
                        }.onFailure {
                            localError = it.message
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                GhostButton(stringResource(R.string.ai_back), {
                    showForm = false
                    localError = null
                })
            }
        }
    }
}

@Composable
private fun Action(label: String, color: Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(Spacing.touch)) {
        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
    }
}
