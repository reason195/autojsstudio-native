package autojs6.mobile.studio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import autojs6.mobile.studio.ui.theme.Spacing
import autojs6.mobile.studio.ui.theme.StudioColors

/** Shared modal bottom sheet: tags row, title, optional subtitle, scrollable body. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    tags: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioColors.Panel,
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg),
        ) {
            if (tags != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) { tags() }
                Spacer(Modifier.height(Spacing.sm))
            }
            Text(
                title,
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(subtitle, color = StudioColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(Spacing.md))
            content()
            Spacer(Modifier.height(Spacing.xl))
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}
