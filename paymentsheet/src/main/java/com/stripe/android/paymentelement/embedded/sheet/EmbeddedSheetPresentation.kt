package com.stripe.android.paymentelement.embedded.sheet

import android.app.Activity
import androidx.activity.result.ActivityResultCaller
import androidx.compose.runtime.Composable
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.SheetSource

internal interface EmbeddedSheetPresentation {
    fun register()

    fun canDismiss(): Boolean

    fun onDismissed()

    @Composable
    fun Content()

    fun onDestroy()

    interface Factory {
        fun create(
            activity: EmbeddedSheetActivity,
            args: EmbeddedActivityArgs,
            activityResultCaller: ActivityResultCaller,
        ): EmbeddedSheetPresentation
    }

    companion object : EmbeddedSheetPresentationFactory {
        override fun create(
            activity: EmbeddedSheetActivity,
            args: EmbeddedActivityArgs,
            activityResultCaller: ActivityResultCaller,
        ): EmbeddedSheetPresentation {
            return when (val source = args.source) {
                is SheetSource.HostLoading -> LoadingEmbeddedSheetPresentation(
                    activity = activity,
                    initialState = source.initialState,
                )
                is SheetSource.SelfLoading -> FailedEmbeddedSheetPresentation(
                    activity = activity,
                    error = NotImplementedError("Self-loading sheet is not implemented."),
                )
                SheetSource.Failed -> FailedEmbeddedSheetPresentation(
                    activity = activity,
                    error = IllegalStateException("Embedded sheet payment options are unavailable."),
                )
                is SheetSource.Loaded ->
                    EmbeddedSheetViewModel.Factory(source) { args }.createReadyPresentation(
                        activity = activity,
                        args = args,
                        activityResultCaller = activityResultCaller,
                    )
            }
        }
    }
}

internal interface EmbeddedSheetPresentationFactory {
    fun create(
        activity: EmbeddedSheetActivity,
        args: EmbeddedActivityArgs,
        activityResultCaller: ActivityResultCaller,
    ): EmbeddedSheetPresentation
}

internal fun EmbeddedSheetActivity.finishWithResult(result: EmbeddedActivityResult) {
    // Bottom-sheet dismissal can arrive after a selection has already finished the Activity.
    if (isFinishing) {
        return
    }
    setResult(
        Activity.RESULT_OK,
        EmbeddedActivityResult.toIntent(intent, result),
    )
    finish()
}
