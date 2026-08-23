package com.cadria.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationVisibilityStateTest {
    @Test
    fun `exposes the four sections in navigation order`() {
        assertEquals(
            listOf("Chat", "Funciones", "Memoria", "Ajustes"),
            AppSection.entries.map { it.title },
        )
    }

    @Test
    fun `matching inactivity version hides navigation`() {
        val state = NavigationVisibilityState()
        val version = state.interactionVersion
        state.hideAfterInactivity(version)
        assertFalse(state.isVisible)
    }

    @Test
    fun `interaction shows navigation and invalidates old timeout`() {
        val state = NavigationVisibilityState()
        val oldVersion = state.interactionVersion
        state.hideAfterInactivity(oldVersion)
        state.onInteraction()
        state.hideAfterInactivity(oldVersion)
        assertTrue(state.isVisible)
    }

    @Test
    fun `keyboard always hides navigation and blocks interactions`() {
        val state = NavigationVisibilityState()
        state.onKeyboardVisibilityChanged(true)
        state.onInteraction()
        assertTrue(state.keyboardVisible)
        assertFalse(state.isVisible)
    }

    @Test
    fun `closing keyboard reveals navigation for a new timeout window`() {
        val state = NavigationVisibilityState()
        state.onKeyboardVisibilityChanged(true)
        state.onKeyboardVisibilityChanged(false)
        assertFalse(state.keyboardVisible)
        assertTrue(state.isVisible)
    }
}
