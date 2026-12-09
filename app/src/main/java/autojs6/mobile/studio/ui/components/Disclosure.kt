package autojs6.mobile.studio.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioRadius

/**
 * Collapsible section: arrow header row + animated body. Collapsed by default.
 * [key] keeps expansion state across recompositions/config changes.
 */
@Composable
fun CollapsibleSection(
    title: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    initiallyExpanded: Boolean = false,
    key: String = title,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(key) { mutableStateOf(initiallyExpanded) }
    val rotation by animateFloatAsState(if (expanded) 90f else 0f, label = "chevron")
    val stateText = stringResource(if (expanded) R.string.inspector_collapse else R.string.inspector_expand)
    Column(modifier.fillMaxWidth().animateContentSize()) {
        Surface(
            onClick = { expanded = !expanded },
            color = Color.Transparent,
            shape = RoundedCornerShape(StudioRadius.md),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Spacing.touch)
                .semantics { role = Role.Button; stateDescription = stateText },
        ) {
            Row(Modifier.padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Text("›", color = StudioColors.Muted, fontSize = 18.sp, modifier = Modifier.rotate(rotation).padding(horizontal = Spacing.xs))
                Spacer(Modifier.width(Spacing.sm))
                Column(Modifier.weight(1f)) {
                    Text(title, color = StudioColors.Text, style = MaterialTheme.typography.titleSmall)
                    if (caption != null && !expanded) {
                        Text(caption, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (trailing != null) trailing()
            }
        }
        Reveal(expanded) {
            Column(Modifier.padding(top = Spacing.xs, bottom = Spacing.sm)) { content() }
        }
    }
}

/** Single-choice dropdown (ExposedDropdownMenuBox, read-only field). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> StudioDropdown(
    label: String,
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    optionLabel: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "—",
    optionCaption: ((T) -> String?)? = null,
) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = open && enabled,
        onExpandedChange = { if (enabled) open = it },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = selected?.let(optionLabel) ?: placeholder,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label, style = MaterialTheme.typography.bodySmall) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = StudioColors.Text),
            shape = RoundedCornerShape(StudioRadius.md),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = StudioColors.Lime,
                unfocusedBorderColor = StudioColors.Line,
                focusedLabelColor = StudioColors.Lime,
                unfocusedLabelColor = StudioColors.Muted,
                focusedContainerColor = StudioColors.Panel2,
                unfocusedContainerColor = StudioColors.Panel2,
                disabledContainerColor = StudioColors.Panel,
                focusedTrailingIconColor = StudioColors.Lime,
                unfocusedTrailingIconColor = StudioColors.Muted,
            ),
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled),
        )
        ExposedDropdownMenu(
            expanded = open && enabled,
            onDismissRequest = { open = false },
            containerColor = StudioColors.Panel2,
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(optionLabel(option), color = if (isSelected) StudioColors.Lime else StudioColors.Text, style = MaterialTheme.typography.bodyMedium)
                            optionCaption?.invoke(option)?.let {
                                Text(it, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    },
                    onClick = { open = false; onSelect(option) },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/** One overflow menu item. */
data class MenuAction(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
)

/** ⋮ overflow menu for secondary actions (48dp touch target). Hidden when no actions. */
@Composable
fun OverflowMenu(actions: List<MenuAction>, modifier: Modifier = Modifier) {
    if (actions.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        GlyphButton("⋮", stringResource(R.string.action_more), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = StudioColors.Panel2) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = {
                        Text(
                            action.label,
                            color = when {
                                !action.enabled -> StudioColors.Faint
                                action.destructive -> StudioColors.Red
                                else -> StudioColors.Text
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    enabled = action.enabled,
                    onClick = { open = false; action.onClick() },
                )
            }
        }
    }
}
