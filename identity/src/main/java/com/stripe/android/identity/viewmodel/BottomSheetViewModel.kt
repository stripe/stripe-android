package com.stripe.android.identity.viewmodel

import androidx.lifecycle.ViewModel
import com.stripe.android.identity.networking.models.VerificationPageStaticContentBottomSheetContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * ViewModel to control if a bottomsheet should show.
 */
internal class BottomSheetViewModel : ViewModel() {

    /**
     * [onLineClick] makes each line a tappable option and receives the line's index.
     */
    data class BottomSheetState(
        val shouldShow: Boolean,
        val content: VerificationPageStaticContentBottomSheetContent?,
        val onLineClick: ((Int) -> Unit)?
    )

    private val _bottomSheetState: MutableStateFlow<BottomSheetState> = MutableStateFlow(INITIAL_STATE)
    val bottomSheetState: StateFlow<BottomSheetState> =
        _bottomSheetState

    fun showBottomSheet(
        bottomSheetContent: VerificationPageStaticContentBottomSheetContent,
        onLineClick: ((Int) -> Unit)?
    ) {
        _bottomSheetState.update {
            BottomSheetState(shouldShow = true, content = bottomSheetContent, onLineClick = onLineClick)
        }
    }

    fun dismissBottomSheet() {
        // Keep the content mounted until the sheet finishes its hide animation.
        _bottomSheetState.update { it.copy(shouldShow = false) }
    }

    fun onBottomSheetHidden() {
        _bottomSheetState.update { INITIAL_STATE }
    }

    companion object {
        val INITIAL_STATE = BottomSheetState(shouldShow = false, content = null, onLineClick = null)
    }
}
