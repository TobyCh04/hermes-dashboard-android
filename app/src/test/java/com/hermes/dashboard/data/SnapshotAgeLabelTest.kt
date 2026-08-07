package com.hermes.dashboard.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotAgeLabelTest {
    @Test
    fun cacheLabelNamesTheSourceAndAge() {
        assertEquals(
            "Projects cached 4m ago • Refreshing • Stale",
            snapshotAgeLabel(
                label = "Projects",
                source = SnapshotSource.CACHE,
                capturedAtMillis = 1_000L,
                nowMillis = 241_000L,
                refreshing = true,
                stale = true,
            ),
        )
    }

    @Test
    fun liveLabelCannotBeMistakenForCachedData() {
        assertEquals(
            "Cron live just now",
            snapshotAgeLabel(
                label = "Cron",
                source = SnapshotSource.LIVE,
                capturedAtMillis = 10_000L,
                nowMillis = 10_500L,
            ),
        )
    }
}
