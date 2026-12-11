package com.stripe.android.financialconnections.model

import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.ApiKeyFixtures
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Verifies the instant microdeposit verification payloads returned by the backend can be parsed.
 */
@RunWith(RobolectricTestRunner::class)
internal class InstantMicrodepositSerializationTest {

    // Mirrors the production configuration in FinancialConnectionsSheetSharedModule.
    private val json = Json {
        coerceInputValues = true
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    @Test
    fun `attach payment account - parses the instant microdeposit display content`() {
        val paymentAccount = json.decodeFromString(
            LinkAccountSessionPaymentAccount.serializer(),
            """
            {
              "id": "fcsess_123",
              "next_pane": "manual_entry_sending_microdeposit_pane",
              "microdeposit_verification_method": "amounts",
              "display": {
                "manual_entry_sending_microdeposit_pane": {
                  "screen": {
                    "id": "manual_entry_sending_microdeposit_content",
                    "header": { "title": "Sending deposits", "alignment": "center" },
                    "body": {
                      "entries": [
                        { "id": "body", "type": "text", "text": "We're sending 2 small deposits." }
                      ]
                    },
                    "footer": {
                      "primary_cta": {
                        "id": "continue",
                        "label": "Continue",
                        "action": "manual_entry_amounts_verification_pane"
                      }
                    }
                  }
                },
                "manual_entry_failed_pane": {
                  "screen": {
                    "id": "manual_entry_failed_content",
                    "header": { "title": "Verify your bank account later" },
                    "footer": { "primary_cta": { "id": "try_again", "label": "Back to Galtee" } }
                  }
                }
              }
            }
            """.trimIndent()
        )

        assertThat(paymentAccount.nextPane)
            .isEqualTo(FinancialConnectionsSessionManifest.Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE)
        val display = requireNotNull(paymentAccount.display)
        val sendingScreen = requireNotNull(display.manualEntrySendingMicrodepositPane).screen
        assertThat(sendingScreen.header?.title).isEqualTo("Sending deposits")
        assertThat(sendingScreen.footer?.primaryCta?.action).isEqualTo("manual_entry_amounts_verification_pane")
        val failedScreen = requireNotNull(display.manualEntryFailedPane).screen
        assertThat(failedScreen.footer?.primaryCta?.action).isNull()
    }

    @Test
    fun `client update - parses the response even though visual is empty`() {
        val manifest = json.encodeToString(
            FinancialConnectionsSessionManifest.serializer(),
            ApiKeyFixtures.sessionManifest(),
        )

        val response = json.decodeFromString(
            ClientUpdateResponse.serializer(),
            """
            {
              "manifest": $manifest,
              "visual": {},
              "text": {
                "manual_entry_failed_verification_attempt": {
                  "error_message": "Invalid amounts. 2 verification attempts remaining."
                }
              }
            }
            """.trimIndent()
        )

        assertThat(response.text?.manualEntryFailedVerificationAttempt?.errorMessage)
            .isEqualTo("Invalid amounts. 2 verification attempts remaining.")
    }

    @Test
    fun `share networked accounts - parses top-level instant microdeposit display content`() {
        val response = json.decodeFromString(
            ShareNetworkedAccountsResponse.serializer(),
            """
            {
              "next_pane": "manual_entry_sending_microdeposit_pane",
              "display_text": {
                "manual_entry_amounts_verification_pane": {
                  "screen": { "id": "manual_entry_verify_amounts_content", "header": { "title": "Verify" } }
                }
              }
            }
            """.trimIndent()
        )

        val text = requireNotNull(response.display).instantMicrodepositText()
        assertThat(text.manualEntryAmountsVerificationPane?.screen?.header?.title).isEqualTo("Verify")
    }

    @Test
    fun `unsupported instant microdeposit panes fall back to unknown`() {
        val paymentAccount = json.decodeFromString(
            LinkAccountSessionPaymentAccount.serializer(),
            """{ "id": "fcsess_123", "next_pane": "manual_entry_descriptor_code_verification_pane" }"""
        )

        assertThat(paymentAccount.nextPane).isEqualTo(FinancialConnectionsSessionManifest.Pane.UNKNOWN)
    }
}
