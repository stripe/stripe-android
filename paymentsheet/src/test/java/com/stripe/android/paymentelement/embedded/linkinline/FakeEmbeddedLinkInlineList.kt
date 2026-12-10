package com.stripe.android.paymentelement.embedded.linkinline

import app.cash.turbine.Turbine
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeEmbeddedLinkInlineList(
    initialListOptions: EmbeddedLinkInlineListOptions = EmbeddedLinkInlineListOptions.Disabled,
    initialCard: EmbeddedLinkInlineCardUi? = null,
) : EmbeddedLinkInlineList {
    override val listOptions = MutableStateFlow(initialListOptions)
    override val card = MutableStateFlow(initialCard)

    val codeTappedCalls = Turbine<Unit>()
    val closeCalls = Turbine<Unit>()
    val switchAccountCalls = Turbine<Unit>()
    val actionCalls = Turbine<EmbeddedLinkInlineCardState.Action>()

    override fun onCodeTapped() {
        codeTappedCalls.add(Unit)
    }

    override fun onClose() {
        closeCalls.add(Unit)
    }

    override fun onSwitchAccount() {
        switchAccountCalls.add(Unit)
    }

    override fun onAction(action: EmbeddedLinkInlineCardState.Action) {
        actionCalls.add(action)
    }

    fun ensureAllEventsConsumed() {
        codeTappedCalls.ensureAllEventsConsumed()
        closeCalls.ensureAllEventsConsumed()
        switchAccountCalls.ensureAllEventsConsumed()
        actionCalls.ensureAllEventsConsumed()
    }
}
