package com.hermes.dashboard.monitoring

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MonitorLifecycleEffectTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pollingActivationFollowsForegroundLifecycle() {
        val owner = TestLifecycleOwner()
        val activeStates = mutableListOf<Boolean>()

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                MonitorLifecycleEffect { activeStates += it }
            }
        }

        composeRule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
        composeRule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }

        assertEquals(listOf(true, false), activeStates)
    }
}

private class TestLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry.createUnsafe(this).apply {
        handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override val lifecycle: Lifecycle = registry
}
