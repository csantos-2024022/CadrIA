package com.cadria.app.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

const val NAVIGATION_AUTO_HIDE_MILLIS = 4_500L

@Composable
fun CadrIANavigationHost(
    chat: @Composable () -> Unit,
    functions: @Composable () -> Unit,
    memory: @Composable () -> Unit,
    settings: @Composable () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = AppSection.CHAT.ordinal, pageCount = { AppSection.entries.size })
    val visibility = remember { NavigationVisibilityState() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val keyboardVisible = WindowInsets.ime.getBottom(density) > 0

    LaunchedEffect(keyboardVisible) { visibility.onKeyboardVisibilityChanged(keyboardVisible) }
    LaunchedEffect(visibility.interactionVersion, visibility.keyboardVisible) {
        if (!visibility.keyboardVisible) {
            val version = visibility.interactionVersion
            delay(NAVIGATION_AUTO_HIDE_MILLIS)
            visibility.hideAfterInactivity(version)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling -> if (scrolling) visibility.onInteraction() }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { visibility.onInteraction() }
    }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = AppSection.entries.lastIndex,
            key = { AppSection.entries[it].name },
        ) { page ->
            when (AppSection.entries[page]) {
                AppSection.CHAT -> chat()
                AppSection.FUNCTIONS -> functions()
                AppSection.MEMORY -> memory()
                AppSection.SETTINGS -> settings()
            }
        }

        AnimatedVisibility(
            visible = visibility.isVisible && !keyboardVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .offset(y = if (pagerState.currentPage == AppSection.CHAT.ordinal) (-88).dp else (-16).dp),
            enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 3 } + scaleIn(tween(260), initialScale = .96f),
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 3 } + scaleOut(tween(220), targetScale = .97f),
        ) {
            FloatingNavigationBar(
                selected = AppSection.entries[pagerState.currentPage],
                onSelected = { section ->
                    visibility.onInteraction()
                    scope.launch { pagerState.animateScrollToPage(section.ordinal) }
                },
            )
        }
    }
}
