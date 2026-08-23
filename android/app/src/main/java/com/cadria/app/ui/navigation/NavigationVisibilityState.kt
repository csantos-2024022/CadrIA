package com.cadria.app.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class NavigationVisibilityState(initiallyVisible: Boolean = true) {
    var isVisible by mutableStateOf(initiallyVisible)
        private set
    var keyboardVisible by mutableStateOf(false)
        private set
    var interactionVersion by mutableIntStateOf(0)
        private set

    fun onInteraction() {
        interactionVersion++
        if (!keyboardVisible) isVisible = true
    }

    fun onKeyboardVisibilityChanged(visible: Boolean) {
        if (keyboardVisible == visible) return
        keyboardVisible = visible
        interactionVersion++
        isVisible = !visible
    }

    fun hideAfterInactivity(version: Int) {
        if (!keyboardVisible && version == interactionVersion) isVisible = false
    }
}
