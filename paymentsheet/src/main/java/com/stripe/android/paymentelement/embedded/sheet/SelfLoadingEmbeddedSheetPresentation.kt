package com.stripe.android.paymentelement.embedded.sheet

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.stripe.android.common.ui.BottomSheetLoadingIndicator
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentsheet.ui.SHEET_LOADING_TEST_TAG
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class SelfLoadingEmbeddedSheetPresentation(
    private val activity: EmbeddedSheetActivity,
    private val viewModel: SelfLoadingSheetViewModel,
) : EmbeddedSheetPresentation {
    private var backCallback: OnBackPressedCallback? = null
    private var stateJob: Job? = null

    override fun register() {
        backCallback = activity.onBackPressedDispatcher.addCallback {
            cancel()
        }
        stateJob = activity.lifecycleScope.launch {
            // Wait until started so the sheet transition never races activity recreation.
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    when (state) {
                        SelfLoadingSheetViewModel.State.Loading -> Unit
                        is SelfLoadingSheetViewModel.State.Loaded -> {
                            viewModel.onLoadedSourceHandedOff()
                            activity.onSheetSourceLoaded(state.source)
                        }
                        is SelfLoadingSheetViewModel.State.Failed -> activity.finishWithResult(
                            EmbeddedActivityResult.Error(
                                error = state.error,
                                launchMode = EmbeddedLaunchMode.PaymentOptions,
                            )
                        )
                    }
                }
            }
        }
    }

    override fun canDismiss(): Boolean = true

    override fun onDismissed() {
        cancel()
    }

    @Composable
    override fun Content() {
        BottomSheetLoadingIndicator(
            modifier = Modifier.testTag(SHEET_LOADING_TEST_TAG),
        )
    }

    override fun onDestroy() {
        stateJob?.cancel()
        backCallback?.remove()
    }

    private fun cancel() {
        if (activity.isFinishing) return
        viewModel.onUserCancelled()
        activity.finishWithResult(
            EmbeddedActivityResult.Cancelled(
                synced = SheetSyncedState(
                    customerState = null,
                    linkAccountInfo = LinkAccountUpdate.Value(account = null),
                    previousNewSelections = Bundle(),
                ),
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )
    }

    companion object {
        fun create(
            activity: EmbeddedSheetActivity,
            args: EmbeddedActivityArgs,
            source: SheetSource.SelfLoading,
        ): SelfLoadingEmbeddedSheetPresentation {
            val factory = SelfLoadingSheetViewModel.Factory(argsSupplier = { args }, source = source)
            val viewModel = ViewModelProvider(activity, factory)[SelfLoadingSheetViewModel::class.java]
            return SelfLoadingEmbeddedSheetPresentation(
                activity = activity,
                viewModel = viewModel,
            )
        }
    }
}
