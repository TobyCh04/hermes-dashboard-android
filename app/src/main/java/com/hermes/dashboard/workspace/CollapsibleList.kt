package com.hermes.dashboard.workspace

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** Default number of entries shown before a long list collapses behind a toggle. */
const val LIST_PREVIEW_COUNT = 3

/** Chunky evidence cards collapse to the same three-item preview as every other list. */
const val EVIDENCE_PREVIEW_COUNT = 3

/** Dependency pickers stay compact while retaining an explicit Show all action. */
const val DEPENDENCY_PREVIEW_COUNT = 3

/**
 * Returns the visible slice of a collapsible list: the full list when [expanded]
 * or when it does not overflow [previewCount], otherwise the first [previewCount].
 */
fun <T> List<T>.collapsiblePreview(expanded: Boolean, previewCount: Int): List<T> =
    if (expanded || size <= previewCount) this else take(previewCount)

/**
 * Toggle shown under a collapsed list. Renders nothing when the list does not
 * overflow, so callers can place it unconditionally after the visible items.
 */
@Composable
fun CollapsibleListToggle(
    totalCount: Int,
    previewCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "collapsible_list_toggle",
) {
    if (totalCount <= previewCount) return
    TextButton(
        onClick = onToggle,
        modifier = modifier.testTag(tag),
    ) {
        Text(
            text = if (expanded) "Show less" else "Show all ($totalCount)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
