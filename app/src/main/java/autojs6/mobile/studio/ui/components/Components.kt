package autojs6.mobile.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.ui.theme.StudioColors

@Composable
fun Tag(
    text: String,
    color: Color = StudioColors.Muted,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.08f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun SectionHeader(
    eyebrow: String,
    title: String,
    right: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = eyebrow.uppercase(),
                color = StudioColors.Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                color = StudioColors.Text,
            )
        }
        if (right != null) {
            Text(
                text = right,
                color = StudioColors.Muted,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(150.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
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
        modifier = modifier.fillMaxWidth(),
        color = StudioColors.Panel,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, StudioColors.Line),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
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
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = StudioColors.Lime,
            contentColor = StudioColors.Bg,
            disabledContainerColor = StudioColors.Line,
            disabledContentColor = StudioColors.Muted,
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
    Surface(
        modifier = modifier
            .height(40.dp)
            .clickable(enabled = enabled, onClick = onClick),
        color = Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioColors.Line),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = if (enabled) color else StudioColors.Muted.copy(alpha = 0.5f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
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
        label = label?.let { { Text(it, fontSize = 12.sp) } },
        placeholder = placeholder?.let { { Text(it, color = StudioColors.Muted, fontSize = 13.sp) } },
        singleLine = singleLine,
        minLines = minLines,
        enabled = enabled,
        textStyle = androidx.compose.ui.text.TextStyle(
            color = StudioColors.Text,
            fontSize = 14.sp,
            fontFamily = if (singleLine) FontFamily.SansSerif else FontFamily.SansSerif,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = StudioColors.Lime,
            unfocusedBorderColor = StudioColors.Line,
            focusedLabelColor = StudioColors.Lime,
            unfocusedLabelColor = StudioColors.Muted,
            cursorColor = StudioColors.Lime,
            focusedContainerColor = StudioColors.Panel2,
            unfocusedContainerColor = StudioColors.Panel2,
            disabledContainerColor = StudioColors.Panel,
        ),
        supportingText = supportingText?.let {
            { Text(it, color = StudioColors.Muted, fontSize = 10.sp) }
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
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioColors.Line),
    ) {
        Text(
            text = code.ifBlank { "// 暂无代码" },
            fontFamily = FontFamily.Monospace,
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
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(
                    if (ok) StudioColors.Lime else StudioColors.Orange,
                    RoundedCornerShape(50),
                )
                .border(0.dp, Color.Transparent),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            color = if (ok) StudioColors.Lime else StudioColors.Orange,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun Metric(value: String, label: String, color: Color = StudioColors.Lime) {
    Column {
        Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, color = StudioColors.Muted, fontSize = 10.sp, letterSpacing = 0.8.sp)
    }
}

@Composable
fun KeyValueRow(label: String, value: String, valueColor: Color = StudioColors.Text) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = StudioColors.Muted, fontSize = 12.sp)
        Text(
            value,
            color = valueColor,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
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
        fontSize = 12.sp,
        lineHeight = 18.sp,
        modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
    )
}
