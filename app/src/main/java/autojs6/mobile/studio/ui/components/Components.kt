package autojs6.mobile.studio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius

@Composable
fun Tag(
    text: String,
    color: Color = StudioColors.Muted,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.10f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.30f)),
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun SectionHeader(
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier,
    right: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(bottom = Spacing.xxs),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 14.dp, height = 2.dp)
                        .background(StudioColors.Lime, RoundedCornerShape(1.dp)),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = eyebrow.uppercase(),
                    color = StudioColors.Muted,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.4.sp,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = StudioColors.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (right != null) {
            Text(
                text = right,
                color = StudioColors.Muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp).padding(start = Spacing.md),
                textAlign = TextAlign.End,
            )
        }
    }
}

/** Small title row used inside cards: title + optional caption + optional trailing slot. */
@Composable
fun CardTitle(
    title: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = StudioColors.Text,
                modifier = Modifier.semantics { heading() },
            )
            if (caption != null) {
                Text(caption, style = MaterialTheme.typography.bodySmall, color = StudioColors.Muted)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(Spacing.sm))
            trailing()
        }
    }
}

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    fill: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = (if (fill) modifier.fillMaxWidth() else modifier),
        color = StudioColors.Panel,
        shape = RoundedCornerShape(StudioRadius.xl),
        border = BorderStroke(1.dp, StudioColors.Line),
    ) {
        Column(
            modifier = Modifier.animateContentSize().padding(Spacing.lg),
            content = content,
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = Spacing.touch),
        enabled = enabled,
        shape = RoundedCornerShape(StudioRadius.md),
        colors = ButtonDefaults.buttonColors(
            containerColor = StudioColors.Lime,
            contentColor = StudioColors.Bg,
            disabledContainerColor = StudioColors.Panel3,
            disabledContentColor = StudioColors.Muted,
        ),
        contentPadding = PaddingValues(horizontal = Spacing.lg),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = StudioColors.Muted,
            )
            Spacer(Modifier.width(Spacing.sm))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = StudioColors.Muted,
) {
    val contentColor by animateColorAsState(
        if (enabled) color else StudioColors.Faint,
        label = "ghostContent",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Spacing.touch),
        color = if (color == StudioColors.Muted) Color.Transparent else color.copy(alpha = 0.06f),
        contentColor = contentColor,
        shape = RoundedCornerShape(StudioRadius.md),
        border = BorderStroke(
            1.dp,
            if (enabled && color != StudioColors.Muted) color.copy(alpha = 0.35f) else StudioColors.Line,
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
    supportingText: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = label?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        placeholder = placeholder?.let { { Text(it, color = StudioColors.Faint, style = MaterialTheme.typography.bodyMedium) } },
        singleLine = singleLine,
        minLines = minLines,
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = StudioColors.Text, fontSize = 14.sp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(StudioRadius.md),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = StudioColors.Lime,
            unfocusedBorderColor = StudioColors.Line,
            disabledBorderColor = StudioColors.Line.copy(alpha = 0.5f),
            focusedLabelColor = StudioColors.Lime,
            unfocusedLabelColor = StudioColors.Muted,
            cursorColor = StudioColors.Lime,
            focusedContainerColor = StudioColors.Panel2,
            unfocusedContainerColor = StudioColors.Panel2,
            disabledContainerColor = StudioColors.Panel,
            disabledTextColor = StudioColors.Muted,
        ),
        supportingText = supportingText?.let {
            { Text(it, color = StudioColors.Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Normal) }
        },
    )
}

@Composable
fun CodeBlock(
    code: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 16,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StudioColors.Bg,
        shape = RoundedCornerShape(StudioRadius.md),
        border = BorderStroke(1.dp, StudioColors.Line),
    ) {
        Text(
            text = code.ifBlank { stringResource(R.string.code_empty) },
            style = StudioMono.code,
            fontSize = 11.sp,
            lineHeight = 17.sp,
            color = StudioColors.Cyan,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
fun StatusDot(ok: Boolean, text: String, modifier: Modifier = Modifier) {
    val color by animateColorAsState(if (ok) StudioColors.Lime else StudioColors.Orange, label = "statusDot")
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(6.dp).background(color, CircleShape))
        }
        Spacer(Modifier.width(6.dp))
        Text(text = text, color = color, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun Metric(value: String, label: String, color: Color = StudioColors.Lime) {
    Column {
        Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif)
        Text(label, color = StudioColors.Muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Normal)
    }
}

@Composable
fun KeyValueRow(label: String, value: String, valueColor: Color = StudioColors.Text) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
        Text(
            value,
            color = valueColor,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.padding(start = 18.dp),
        )
    }
}

@Composable
fun DividerLine(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(StudioColors.Line),
    )
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = StudioColors.Muted,
        style = MaterialTheme.typography.bodySmall,
        lineHeight = 18.sp,
        modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
    )
}

/** Centered empty state with glyph, title, message and optional action. */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    glyph: String = "◇",
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.xl, horizontal = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).background(StudioColors.Panel2, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, color = StudioColors.Lime, fontSize = 22.sp)
        }
        Spacer(Modifier.height(Spacing.md))
        Text(title, style = MaterialTheme.typography.titleSmall, color = StudioColors.Text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.xs))
        Text(message, style = MaterialTheme.typography.bodySmall, color = StudioColors.Muted, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(Spacing.md))
            GhostButton(actionText, onAction, color = StudioColors.Lime)
        }
    }
}

/** Inline loading row. */
@Composable
fun LoadingState(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), color = StudioColors.Lime, strokeWidth = 2.dp)
        Spacer(Modifier.width(Spacing.sm))
        Text(text, style = MaterialTheme.typography.bodySmall, color = StudioColors.Muted)
    }
}

/** Tinted callout with optional trailing actions. */
@Composable
fun Callout(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = color.copy(alpha = 0.08f),
        shape = RoundedCornerShape(StudioRadius.lg),
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(width = 3.dp, height = 28.dp).background(color, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(Spacing.md))
            Text(
                text,
                color = color,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).padding(vertical = Spacing.xs),
            )
            if (actions != null) {
                Spacer(Modifier.width(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { actions() }
            }
        }
    }
}

/** Animated show/hide wrapper with consistent motion. */
@Composable
fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) { content() }
}

/** Icon-like glyph button with a 48dp touch target and a content description. */
@Composable
fun GlyphButton(
    glyph: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = StudioColors.Muted,
    buttonSize: androidx.compose.ui.unit.Dp = Spacing.touch,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(buttonSize)
            .semantics { this.contentDescription = contentDescription; this.role = Role.Button },
        color = Color.Transparent,
        shape = CircleShape,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                glyph,
                color = if (enabled) color else StudioColors.Line,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
