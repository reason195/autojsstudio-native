package autojs6.mobile.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import autojs6.mobile.studio.R
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors
import autojs6.mobile.studio.ui.theme.StudioMono
import autojs6.mobile.studio.ui.theme.StudioRadius
import kotlinx.coroutines.launch

private val TOKEN_REGEX = Regex(
    "(//.*$)|" +
        "(\"(?:\\\\.|[^\"\\\\])*\")|" +
        "('(?:\\\\.|[^'\\\\])*')|" +
        "(`(?:\\\\.|[^`\\\\])*`)|" +
        "(\\b\\d+(?:\\.\\d+)?\\b)|" +
        "(\\b(?:const|let|var|function|return|if|else|for|of|while|try|catch|finally|throw|new|async|await|true|false|null|undefined|break|continue)\\b)",
)

/** Very light JS highlighting: comments, strings, numbers and keywords only. */
internal fun highlightJsLine(line: String): AnnotatedString = buildAnnotatedString {
    append(line)
    TOKEN_REGEX.findAll(line).forEach { match ->
        val color = when {
            match.groups[1] != null -> StudioColors.Faint
            match.groups[2] != null || match.groups[3] != null || match.groups[4] != null -> StudioColors.Lime
            match.groups[5] != null -> StudioColors.Orange
            match.groups[6] != null -> StudioColors.Cyan
            else -> null
        }
        if (color != null) {
            addStyle(SpanStyle(color = color), match.range.first, match.range.last + 1)
        }
    }
}

/**
 * Scrollable code viewer with line numbers, light JS highlighting, search and
 * jump-to-match. Clicking a line reports its 1-based number so callers can
 * locate the owning block.
 */
@Composable
fun CodeViewer(
    code: String,
    modifier: Modifier = Modifier,
    lineBlocks: List<String?> = emptyList(),
    highlightBlockId: String? = null,
    initialLine: Int? = null,
    maxHeight: Dp? = null,
    onLineClick: ((Int) -> Unit)? = null,
) {
    val normalized = remember(code) { code.removeSuffix("\n") }
    val lines = remember(normalized) { if (normalized.isEmpty()) emptyList() else normalized.split("\n") }
    var query by remember { mutableStateOf("") }
    var matchIndex by remember { mutableIntStateOf(0) }
    val matches = remember(lines, query) {
        if (query.isBlank()) emptyList()
        else lines.indices.filter { lines[it].contains(query, ignoreCase = true) }
    }
    val highlighted = remember(lineBlocks, highlightBlockId) {
        if (highlightBlockId == null) emptySet()
        else lineBlocks.mapIndexedNotNull { index, owner -> if (owner == highlightBlockId) index else null }.toSet()
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = ((initialLine ?: 1) - 1).coerceAtLeast(0),
    )
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StudioColors.Bg,
        shape = RoundedCornerShape(StudioRadius.md),
        border = BorderStroke(1.dp, StudioColors.Line),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                StudioTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        matchIndex = 0
                    },
                    placeholder = stringResource(R.string.codeviewer_search_hint),
                    modifier = Modifier.weight(1f),
                )
                if (query.isNotBlank()) {
                    Text(
                        if (matches.isEmpty()) "0/0" else "${matchIndex + 1}/${matches.size}",
                        color = StudioColors.Muted,
                        style = StudioMono.label,
                    )
                    GhostButton(
                        stringResource(R.string.codeviewer_prev),
                        onClick = {
                            if (matches.isNotEmpty()) {
                                matchIndex = (matchIndex - 1 + matches.size) % matches.size
                                scope.launch { listState.animateScrollToItem(matches[matchIndex]) }
                            }
                        },
                        enabled = matches.isNotEmpty(),
                    )
                    GhostButton(
                        stringResource(R.string.codeviewer_next),
                        onClick = {
                            if (matches.isNotEmpty()) {
                                matchIndex = (matchIndex + 1) % matches.size
                                scope.launch { listState.animateScrollToItem(matches[matchIndex]) }
                            }
                        },
                        enabled = matches.isNotEmpty(),
                    )
                }
            }
            Box(
                modifier = if (maxHeight != null) Modifier.fillMaxWidth().heightIn(max = maxHeight) else Modifier.fillMaxWidth(),
            ) {
                if (lines.isEmpty()) {
                    Text(
                        stringResource(R.string.code_empty),
                        color = StudioColors.Muted,
                        style = StudioMono.label,
                        modifier = Modifier.padding(14.dp),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = Spacing.xs),
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val lineNumber = index + 1
                            val isMatch = query.isNotBlank() && line.contains(query, ignoreCase = true)
                            val isHighlight = index in highlighted
                            val background = when {
                                isHighlight -> StudioColors.Lime.copy(alpha = 0.12f)
                                isMatch -> StudioColors.Orange.copy(alpha = 0.10f)
                                else -> Color.Transparent
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(background)
                                    .then(
                                        if (onLineClick != null) {
                                            Modifier.clickable { onLineClick(lineNumber) }
                                        } else Modifier,
                                    )
                                    .padding(horizontal = 8.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    lineNumber.toString(),
                                    color = StudioColors.Faint,
                                    style = StudioMono.label,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(34.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = highlightJsLine(line.ifEmpty { " " }),
                                    style = StudioMono.code,
                                    fontSize = 11.sp,
                                    lineHeight = 17.sp,
                                    color = StudioColors.Text,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
