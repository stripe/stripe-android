package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import FinancialConnectionsGenericInfoScreen
import FinancialConnectionsGenericInfoScreen.Body
import FinancialConnectionsGenericInfoScreen.Body.Entry
import FinancialConnectionsGenericInfoScreen.Footer
import FinancialConnectionsGenericInfoScreen.Footer.GenericInfoAction
import FinancialConnectionsGenericInfoScreen.Header
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.DRAWER_BODY
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.DRAWER_CTA
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.DRAWER_HEADING
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.LINK_CTA
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.LINK_CTA_AFTER_FIRST_CLICK
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.MESSAGE
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_CTA
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_FOLLOW_UP
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_HEADING
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_INSTRUCTIONS
import com.stripe.android.financialconnections.presentation.Async.Loading
import com.stripe.android.financialconnections.presentation.Async.Success

/**
 * Sample server-driven content for the instant microdeposit verification panes, used in previews and tests.
 */
internal object InstantMicrodepositPreviewData {

    fun sendingScreen() = FinancialConnectionsGenericInfoScreen(
        id = "manual_entry_sending_microdeposit_content",
        header = Header(title = "Sending deposits"),
        body = Body(
            entries = listOf(
                Entry.Text(
                    id = "manual_entry_sending_microdeposit_text_body",
                    text = "We're sending 2 small deposits to verify your bank account. " +
                        "This can take up to 2 minutes.",
                ),
            )
        ),
        footer = Footer(
            primaryCta = GenericInfoAction(
                id = "continue",
                label = "Continue",
                action = "manual_entry_amounts_verification_pane",
            ),
        ),
    )

    fun sendingState() = ManualEntrySendingMicrodepositState(
        payload = Success(ManualEntrySendingMicrodepositState.Payload.from(sendingScreen())),
    )

    fun amountsVerificationScreen() = FinancialConnectionsGenericInfoScreen(
        id = "manual_entry_verify_amounts_content",
        header = Header(title = "Verify your bank account"),
        body = Body(
            entries = listOf(
                Entry.Text(
                    id = MESSAGE,
                    text = "We sent 2 small deposits to your bank account ending in 8880. " +
                        "Confirm the amounts below.",
                ),
                Entry.Text(id = DRAWER_HEADING, text = "Having trouble?"),
                Entry.Text(
                    id = DRAWER_BODY,
                    text = "The deposits were sent at 3:55 PM PDT and can take a couple of minutes to arrive " +
                        "in your bank account. You may need to log out and log back in to your banking portal " +
                        "to refresh your transactions.",
                ),
                Entry.Text(id = DRAWER_CTA, text = "OK"),
                Entry.Text(id = LINK_CTA, text = "Having trouble?"),
                Entry.Text(id = LINK_CTA_AFTER_FIRST_CLICK, text = "Still having trouble?"),
                Entry.Text(id = STILL_HAVING_TROUBLE_HEADING, text = "Still having trouble?"),
                Entry.Text(
                    id = STILL_HAVING_TROUBLE_INSTRUCTIONS,
                    text = "Wait 1–2 minutes for 2 deposits to appear in your bank account. You may need to " +
                        "log out and log back in to your banking portal to refresh your transactions.",
                ),
                Entry.Text(
                    id = STILL_HAVING_TROUBLE_FOLLOW_UP,
                    text = "If you don't see the deposits, return to Galtee to finish up. You'll receive an " +
                        "email with instructions to verify another way within 1–2 business days.",
                ),
                Entry.Text(id = STILL_HAVING_TROUBLE_CTA, text = "Verify later"),
            )
        ),
        footer = Footer(
            primaryCta = GenericInfoAction(id = "action", label = "Verify"),
        ),
    )

    fun havingTroubleContent(stillHavingTrouble: Boolean) = requireNotNull(
        ManualEntryHavingTroubleState.Content.from(
            screen = amountsVerificationScreen(),
            stillHavingTrouble = stillHavingTrouble,
        )
    )

    fun failedScreen(failureType: FailureType): FinancialConnectionsGenericInfoScreen {
        val (title, message, cta, action) = when (failureType) {
            FailureType.DeferredVerification -> FailedCopy(
                title = "Verify your bank account later",
                message = "Return to Galtee to finish up. We'll send a small deposit to your bank account in " +
                    "1–2 business days, then email you instructions. Your payment completes once you confirm " +
                    "the amount.",
                cta = "Back to Galtee",
                action = null,
            )
            FailureType.SendingFailure -> FailedCopy(
                title = "Instant deposit failed",
                message = "We're initiating new micro-deposits. Next, return to Galtee to finish up. You can " +
                    "expect an email with instructions within 1-2 business days.",
                cta = "Back to Galtee",
                action = null,
            )
            FailureType.VerificationFailure,
            FailureType.Unknown -> FailedCopy(
                title = "We couldn't verify this account",
                message = "You've reached the maximum number of verification attempts. Connect a different " +
                    "bank account to continue.",
                cta = "Connect another account",
                action = "manual_entry",
            )
        }
        return FinancialConnectionsGenericInfoScreen(
            id = "manual_entry_failed_content",
            header = Header(title = title),
            body = Body(
                entries = listOf(
                    Entry.Text(id = "manual_entry_failed_body", text = message),
                    Entry.Text(id = FAILED_PANE_FAILURE_TYPE_ENTRY_ID, text = failureType.value),
                )
            ),
            footer = Footer(
                primaryCta = GenericInfoAction(id = "try_again", label = cta, action = action),
            ),
        )
    }

    private data class FailedCopy(
        val title: String,
        val message: String,
        val cta: String,
        val action: String?,
    )
}

internal data class ManualEntryAmountsVerificationPreviewState(
    val state: ManualEntryAmountsVerificationState,
    val firstAmount: String,
    val secondAmount: String,
)

internal class ManualEntryAmountsVerificationPreviewParameterProvider :
    PreviewParameterProvider<ManualEntryAmountsVerificationPreviewState> {

    private val payload = ManualEntryAmountsVerificationState.Payload.from(
        InstantMicrodepositPreviewData.amountsVerificationScreen()
    )

    override val values = sequenceOf(
        // Empty form.
        ManualEntryAmountsVerificationPreviewState(
            state = ManualEntryAmountsVerificationState(payload = Success(payload)),
            firstAmount = "",
            secondAmount = "",
        ),
        // Filled in, submitting.
        ManualEntryAmountsVerificationPreviewState(
            state = ManualEntryAmountsVerificationState(
                payload = Success(payload),
                verifyMicrodeposit = Loading(),
            ),
            firstAmount = "13",
            secondAmount = "25",
        ),
        // Incorrect amounts, after opening the troubleshooting drawer.
        ManualEntryAmountsVerificationPreviewState(
            state = ManualEntryAmountsVerificationState(
                payload = Success(payload),
                errorMessage = "Invalid amounts. 2 verification attempts remaining.",
                havingTroubleClicks = 1,
            ),
            firstAmount = "13",
            secondAmount = "25",
        ),
    )
}

internal class ManualEntryFailedPreviewParameterProvider : PreviewParameterProvider<ManualEntryFailedState> {
    override val values = sequenceOf(
        FailureType.DeferredVerification,
        FailureType.SendingFailure,
        FailureType.VerificationFailure,
    ).map { failureType ->
        ManualEntryFailedState(
            payload = Success(
                ManualEntryFailedState.Payload.from(InstantMicrodepositPreviewData.failedScreen(failureType))
            ),
        )
    }
}
