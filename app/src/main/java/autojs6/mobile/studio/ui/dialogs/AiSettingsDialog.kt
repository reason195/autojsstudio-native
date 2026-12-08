package autojs6.mobile.studio.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import autojs6.mobile.studio.core.ai.AiProviderKind
import autojs6.mobile.studio.core.ai.AiServiceProfile
import autojs6.mobile.studio.ui.StudioUiState
import autojs6.mobile.studio.ui.StudioViewModel
import autojs6.mobile.studio.ui.components.EmptyHint
import autojs6.mobile.studio.ui.components.GhostButton
import autojs6.mobile.studio.ui.components.PrimaryButton
import autojs6.mobile.studio.ui.components.StudioTextField
import autojs6.mobile.studio.ui.components.Tag
import autojs6.mobile.studio.ui.theme.StudioColors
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

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = StudioColors.Panel,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioColors.Line),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("AI 服务", color = StudioColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "BYOK · API Key 由 Android Keystore 加密保存",
                            color = StudioColors.Muted,
                            fontSize = 10.sp,
                        )
                    }
                    GhostButton("关闭", onDismiss)
                }
                Spacer(Modifier.height(12.dp))

                if (!showForm) {
                    state.aiIndex.profiles.forEach { profile ->
                        val isDefault = profile.id == state.aiIndex.defaultProfileId
                        Surface(
                            color = StudioColors.Panel2,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isDefault) StudioColors.Lime.copy(alpha = 0.5f) else StudioColors.Line,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        profile.name,
                                        color = StudioColors.Text,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isDefault) Tag("默认", StudioColors.Lime)
                                }
                                Text(
                                    profile.model,
                                    color = StudioColors.Cyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                )
                                Text(
                                    profile.baseUrl,
                                    color = StudioColors.Muted,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (!isDefault) {
                                        Action("设为默认", StudioColors.Lime) {
                                            viewModel.setDefaultAiProfile(profile.id)
                                        }
                                    }
                                    Action("编辑", StudioColors.Muted) { resetForm(profile) }
                                    Action("删除", StudioColors.Red) {
                                        viewModel.deleteAiProfile(profile.id)
                                    }
                                }
                            }
                        }
                    }

                    if (state.aiIndex.profiles.isEmpty()) {
                        EmptyHint(
                            "还没有服务。可添加任意 OpenAI 兼容 /chat/completions 服务；本地或局域网服务允许 HTTP，远程服务必须 HTTPS。",
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("＋ 添加 AI 服务", { resetForm(null) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "云端模型会收到你提交的提示词与当前积木草稿，并可能按其服务条款计费。API Key 不经过本项目服务端，也不写入项目库。",
                        color = StudioColors.Muted,
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                } else {
                    Text(
                        if (editingId == null) "添加 AI 服务" else "编辑 AI 服务",
                        color = StudioColors.Text,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProviderChip(
                            "云端 OpenAI 兼容",
                            provider == AiProviderKind.OPENAI_COMPATIBLE,
                        ) { provider = AiProviderKind.OPENAI_COMPATIBLE }
                        ProviderChip(
                            "本地 / 局域网",
                            provider == AiProviderKind.LOCAL_OPENAI_COMPATIBLE,
                        ) { provider = AiProviderKind.LOCAL_OPENAI_COMPATIBLE }
                    }
                    Spacer(Modifier.height(10.dp))
                    StudioTextField(name, { name = it }, label = "名称", placeholder = "例如 本地 GLM")
                    Spacer(Modifier.height(8.dp))
                    StudioTextField(
                        baseUrl,
                        { baseUrl = it },
                        label = "基础地址",
                        placeholder = "https://api.example.com/v1",
                        keyboardType = KeyboardType.Uri,
                    )
                    Spacer(Modifier.height(8.dp))
                    StudioTextField(model, { model = it }, label = "模型", placeholder = "glm-4.6")
                    Spacer(Modifier.height(8.dp))
                    StudioTextField(
                        apiKey,
                        { apiKey = it },
                        label = "API Key（留空保留旧值）",
                        placeholder = if (editingId == null) "sk-…" else "不修改则留空",
                        keyboardType = KeyboardType.Password,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "清除已保存的 Key（仅输入新 Key 时生效）",
                            color = StudioColors.Muted,
                            fontSize = 10.sp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (editingId != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton("从服务拉取模型", {
                                editingId?.let { id ->
                                    scope.launch {
                                        viewModel.fetchModels(id).onSuccess {
                                            models = it
                                            localError = if (it.isEmpty()) "服务未返回模型列表。" else null
                                        }.onFailure { localError = it.message }
                                    }
                                }
                            }, color = StudioColors.Cyan)
                        }
                    } else {
                        Text(
                            "保存后可拉取 /models 并选择模型。",
                            color = StudioColors.Muted,
                            fontSize = 9.sp,
                        )
                    }
                    if (models.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Column {
                            models.take(12).forEach { item ->
                                Text(
                                    item,
                                    color = if (item == model) StudioColors.Lime else StudioColors.Cyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { model = item }
                                        .padding(vertical = 3.dp),
                                )
                            }
                        }
                    }

                    localError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = StudioColors.Red, fontSize = 10.sp, lineHeight = 15.sp)
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            "保存",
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
                        GhostButton("返回", {
                            showForm = false
                            localError = null
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) StudioColors.Lime.copy(alpha = 0.12f) else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) StudioColors.Lime else StudioColors.Line),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            color = if (selected) StudioColors.Lime else StudioColors.Muted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Action(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}
