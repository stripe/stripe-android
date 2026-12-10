package com.stripe.android.paymentelement.embedded.linkinline

import androidx.compose.runtime.Immutable
import com.stripe.android.model.LinkBrand
import com.stripe.android.uicore.elements.OTPElement
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.flow.StateFlow

/**
 * What the Embedded Payment Element's list of payment methods needs from inline Link verification.
 */
internal interface EmbeddedLinkInlineList {
    val listOptions: StateFlow<EmbeddedLinkInlineListOptions>

    /**
     * The card to show in place of the Link row, or null.
     */
    val card: StateFlow<EmbeddedLinkInlineCardUi?>

    fun onCodeTapped()

    fun onClose()

    fun onSwitchAccount()

    fun onAction(action: EmbeddedLinkInlineCardState.Action)

    /**
     * For lists without inline Link verification.
     */
    object Disabled : EmbeddedLinkInlineList {
        override val listOptions: StateFlow<EmbeddedLinkInlineListOptions> =
            stateFlowOf(EmbeddedLinkInlineListOptions.Disabled)

        override val card: StateFlow<EmbeddedLinkInlineCardUi?> = stateFlowOf(null)

        override fun onCodeTapped() = Unit

        override fun onClose() = Unit

        override fun onSwitchAccount() = Unit

        override fun onAction(action: EmbeddedLinkInlineCardState.Action) = Unit
    }
}

@Immutable
internal data class EmbeddedLinkInlineCardUi(
    val state: EmbeddedLinkInlineCardState,
    val otpElement: OTPElement,
    val linkBrand: LinkBrand,
)
