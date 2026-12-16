package com.stripe.android.uicore

import androidx.annotation.RestrictTo
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class FormScrollContext(
    val scrollState: ScrollState,
    private val viewportTopYState: MutableIntState,
) {
    val viewportTopY: Int get() = viewportTopYState.intValue

    private var focusedLastTextFieldTopY by mutableStateOf<(() -> Int)?>(null)

    /**
     * Whether the last text field of the form currently has focus. Backed by snapshot state, so it can be observed.
     */
    val isLastTextFieldFocused: Boolean get() = focusedLastTextFieldTopY != null

    /**
     * @param topYInRoot Provides the current top position of the text field in root coordinates. The same instance
     * must be passed to [onLastTextFieldUnfocused].
     */
    fun onLastTextFieldFocused(topYInRoot: () -> Int) {
        focusedLastTextFieldTopY = topYInRoot
    }

    fun onLastTextFieldUnfocused(topYInRoot: () -> Int) {
        if (focusedLastTextFieldTopY === topYInRoot) {
            focusedLastTextFieldTopY = null
        }
    }

    /**
     * Scrolls down to reveal the content below the focused last text field (e.g. the primary button), without
     * scrolling the text field itself out of the viewport.
     */
    suspend fun revealContentBelowLastTextField() {
        val topYInRoot = focusedLastTextFieldTopY ?: return
        val furthestScrollKeepingFieldVisible = scrollState.value + topYInRoot() - viewportTopY
        val target = minOf(scrollState.maxValue, furthestScrollKeepingFieldVisible)
        if (target > scrollState.value) {
            scrollState.animateScrollTo(target)
        }
    }
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
val LocalFormScrollContext = staticCompositionLocalOf<FormScrollContext?> { null }
