package com.stripe.android.financialconnections.example.simulation

import org.json.JSONArray
import org.json.JSONObject

/**
 * Server-driven content for the instant microdeposit verification panes, mirroring what the backend returns.
 */
internal object InstantMicrodepositsSimulatedContent {

    fun attachDisplay(last4: String): JSONObject = JSONObject()
        .put(
            "manual_entry_sending_microdeposit_pane",
            pane(
                screen(
                    id = "manual_entry_sending_microdeposit_content",
                    title = "Sending deposits",
                    entries = listOf(
                        textEntry(
                            id = "manual_entry_sending_microdeposit_text_body",
                            text = "We're sending 2 small deposits to verify your bank account. " +
                                "This can take up to 2 minutes.",
                        ),
                    ),
                    cta = cta(id = "continue", label = "Continue", action = "manual_entry_amounts_verification_pane"),
                )
            )
        )
        .put("manual_entry_amounts_verification_pane", pane(amountsVerificationScreen(last4)))
        .put("manual_entry_failed_pane", pane(failedScreen(FailureType.DeferredVerification)))

    fun failedPaneText(failureType: FailureType): JSONObject = JSONObject()
        .put("manual_entry_failed_pane", pane(failedScreen(failureType)))

    fun failedVerificationAttemptText(attemptsRemaining: Int): JSONObject = JSONObject()
        .put(
            "manual_entry_failed_verification_attempt",
            JSONObject().put(
                "error_message",
                "Invalid amounts. $attemptsRemaining verification " +
                    "${if (attemptsRemaining == 1) "attempt" else "attempts"} remaining.",
            )
        )

    fun successText(): JSONObject = JSONObject()
        .put(
            "success_pane",
            JSONObject()
                .put("caption", "Success")
                .put("sub_caption", "Your bank account was verified. Next, return to the merchant to finish up."),
        )

    private fun amountsVerificationScreen(last4: String) = screen(
        id = "manual_entry_verify_amounts_content",
        title = "Verify your bank account",
        entries = listOf(
            textEntry(
                id = "manual_entry_verify_amounts_text_body",
                text = "We sent 2 small deposits to your bank account ending in $last4. Confirm the amounts below.",
            ),
            textEntry(id = "manual_entry_verify_descriptor_code_drawer_heading", text = "Having trouble?"),
            textEntry(
                id = "manual_entry_verify_descriptor_code_drawer_body",
                text = "The deposits were just sent and can take a couple of minutes to arrive in your bank " +
                    "account. You may need to log out and log back in to your banking portal to refresh " +
                    "your transactions.",
            ),
            textEntry(id = "manual_entry_verify_descriptor_code_drawer_cta", text = "OK"),
            textEntry(id = "manual_entry_verify_descriptor_code_link_cta", text = "Having trouble?"),
            textEntry(id = "manual_entry_verify_descriptor_code_cta_after_first_click", text = "Still having trouble?"),
            textEntry(
                id = "manual_entry_verify_amounts_still_having_trouble_drawer_heading",
                text = "Still having trouble?",
            ),
            textEntry(
                id = "manual_entry_verify_amounts_still_having_trouble_drawer_instructions",
                text = "Wait 1–2 minutes for 2 deposits to appear in your bank account. You may need to log out " +
                    "and log back in to your banking portal to refresh your transactions.",
            ),
            textEntry(
                id = "manual_entry_verify_amounts_still_having_trouble_drawer_follow_up",
                text = "If you don't see the deposits, return to the merchant to finish up. You'll receive an " +
                    "email with instructions to verify another way within 1–2 business days.",
            ),
            textEntry(id = "manual_entry_verify_amounts_still_having_trouble_drawer_cta", text = "Verify later"),
        ),
        cta = cta(id = "action", label = "Verify", action = null),
    )

    private fun failedScreen(failureType: FailureType): JSONObject {
        val (title, message, ctaLabel, action) = when (failureType) {
            FailureType.DeferredVerification -> FailedCopy(
                title = "Verify your bank account later",
                message = "Return to the merchant to finish up. We'll send a small deposit to your bank account " +
                    "in 1–2 business days, then email you instructions.",
                cta = "Done",
                action = null,
            )
            FailureType.SendingFailure -> FailedCopy(
                title = "Instant deposit failed",
                message = "We're initiating new micro-deposits. Next, return to the merchant to finish up. You " +
                    "can expect an email with instructions within 1–2 business days.",
                cta = "Done",
                action = null,
            )
            FailureType.VerificationFailure -> FailedCopy(
                title = "We couldn't verify this account",
                message = "You've reached the maximum number of verification attempts. Connect a different bank " +
                    "account to continue.",
                cta = "Connect another account",
                action = "manual_entry",
            )
        }
        return screen(
            id = "manual_entry_failed_content",
            title = title,
            entries = listOf(
                textEntry(id = "manual_entry_failed_body", text = message),
                textEntry(id = "manual_entry_failed_failure_type", text = failureType.value),
            ),
            cta = cta(id = "try_again", label = ctaLabel, action = action),
        )
    }

    private fun pane(screen: JSONObject) = JSONObject().put("screen", screen)

    private fun screen(
        id: String,
        title: String,
        entries: List<JSONObject>,
        cta: JSONObject,
    ) = JSONObject()
        .put("id", id)
        .put("header", JSONObject().put("title", title).put("alignment", "center"))
        .put("body", JSONObject().put("entries", JSONArray(entries)))
        .put("footer", JSONObject().put("primary_cta", cta))

    private fun textEntry(id: String, text: String) = JSONObject()
        .put("id", id)
        .put("type", "text")
        .put("text", text)

    private fun cta(id: String, label: String, action: String?) = JSONObject()
        .put("id", id)
        .put("label", label)
        .apply { action?.let { put("action", it) } }

    enum class FailureType(val value: String) {
        DeferredVerification("deferred_verification"),
        SendingFailure("sending_failure"),
        VerificationFailure("verification_failure"),
    }

    private data class FailedCopy(
        val title: String,
        val message: String,
        val cta: String,
        val action: String?,
    )
}
