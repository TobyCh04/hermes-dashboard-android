package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Test

class CollapsibleListTest {

    @Test
    fun shortListsAreNotTruncated() {
        val items = (1..3).toList()
        assertEquals(items, items.collapsiblePreview(expanded = false, previewCount = LIST_PREVIEW_COUNT))
    }

    @Test
    fun boundaryListExactlyAtPreviewStaysWhole() {
        val items = (1..3).toList()
        assertEquals(items, items.collapsiblePreview(expanded = false, previewCount = DEPENDENCY_PREVIEW_COUNT))
    }

    @Test
    fun longListsCollapseToPreviewAndExpandFullyWithoutMutatingSource() {
        val items = (1..25).toList()

        assertEquals((1..3).toList(), items.collapsiblePreview(false, LIST_PREVIEW_COUNT))
        assertEquals(items, items.collapsiblePreview(true, LIST_PREVIEW_COUNT))
        assertEquals(25, items.size)
    }
}
