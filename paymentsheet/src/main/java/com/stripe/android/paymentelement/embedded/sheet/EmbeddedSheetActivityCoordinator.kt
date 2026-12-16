package com.stripe.android.paymentelement.embedded.sheet

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.stripe.android.common.ui.PaymentElementActivityResultCaller
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentsheet.PaymentSheet

internal class EmbeddedSheetActivityCoordinator(
    private val activity: EmbeddedSheetActivity,
    initialArgs: EmbeddedActivityArgs,
    private val presentationFactory: EmbeddedSheetPresentationFactory,
) {
    private var state by mutableStateOf(createState(initialArgs))

    val currentArgs: EmbeddedActivityArgs get() = state.args

    val appearance: PaymentSheet.Appearance?
        get() = when (val source = state.args.source) {
            is SheetSource.SelfLoading -> source.configuration.appearance
            is SheetSource.HostLoading -> source.appearance
            is SheetSource.Loaded -> source.configuration.appearance
            SheetSource.Failed -> null
        }

    fun register() {
        state.presentation.register()
    }

    fun canDismiss(): Boolean {
        return state.presentation.canDismiss()
    }

    fun onDismissed() {
        state.presentation.onDismissed()
    }

    @Composable
    fun Content() {
        state.presentation.Content()
    }

    fun handleNewIntent(intent: Intent) {
        val updatedArgs = EmbeddedActivityArgs.fromIntent(intent) ?: return
        val isValidTransition =
            !activity.isFinishing &&
                state.args.source is SheetSource.HostLoading &&
                state.args.launchMode is EmbeddedLaunchMode.PaymentOptions &&
                updatedArgs.source !is SheetSource.HostLoading &&
                updatedArgs.source !is SheetSource.SelfLoading &&
                updatedArgs.launchMode is EmbeddedLaunchMode.PaymentOptions
        if (!isValidTransition) return

        transitionTo(intent, updatedArgs)
    }

    fun onSourceLoaded(source: SheetSource.Loaded) {
        if (activity.isFinishing || state.args.source !is SheetSource.SelfLoading) return

        val updatedArgs = state.args.copy(source = source)
        val intent = Intent(activity.intent).putExtra(EmbeddedActivityArgs.EXTRA_ARGS, updatedArgs)
        transitionTo(intent, updatedArgs)
    }

    private fun transitionTo(intent: Intent, updatedArgs: EmbeddedActivityArgs) {
        activity.intent = intent
        state.presentation.onDestroy()
        state = createState(updatedArgs)
        state.presentation.register()
    }

    private fun createState(args: EmbeddedActivityArgs): State {
        return State(
            args = args,
            presentation = presentationFactory.create(
                activity = activity,
                args = args,
                activityResultCaller = PaymentElementActivityResultCaller(
                    key = "EmbeddedSheetActivity_${args.paymentElementCallbackIdentifier}",
                    registryOwner = activity,
                ),
            ),
        )
    }

    fun onDestroy() {
        state.presentation.onDestroy()
    }

    private data class State(
        val args: EmbeddedActivityArgs,
        val presentation: EmbeddedSheetPresentation,
    )
}
