package com.stripe.android.ui.core.elements

import android.content.Context
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.stripe.android.DefaultCardFundingFilter
import com.stripe.android.cards.DefaultCardAccountRangeRepositoryFactory
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.ui.core.ApiKeyFixtures
import com.stripe.android.ui.core.FormUI
import com.stripe.android.ui.core.R
import com.stripe.android.ui.core.elements.events.LocalCardNumberCompletedEventReporter
import com.stripe.android.uicore.elements.FormFieldId
import com.stripe.android.uicore.elements.SectionElement
import com.stripe.paymentelementtestpages.BillingDetailsPage
import com.stripe.paymentelementtestpages.FormPage
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test

@RunWith(RobolectricTestRunner::class)
internal class CardDetailsSectionElementUITest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @Test
    fun `inline content hides card and billing fields but keeps the title and action`() {
        val cardAction = FakeCardDetailsAction()
        runScenario(cardDetailsAction = cardAction) {
            val form = FormPage(composeTestRule)
            val fields = listOf(
                form.cardNumber,
                form.expirationDate,
                composeTestRule.onNodeWithText(context.getString(R.string.stripe_billing_details)),
                BillingDetailsPage(composeTestRule).country,
            )
            fields.forEach { it.assertIsDisplayed() }
            form.cardNumber.performTextReplacement("4242")

            composeTestRule.runOnIdle { cardAction.visible = true }

            composeTestRule.onNodeWithText("Inline action").assertIsDisplayed()
            composeTestRule.onNodeWithText(
                context.getString(R.string.stripe_paymentsheet_add_payment_method_card_information)
            ).assertIsDisplayed()
            composeTestRule.onNodeWithText("Header action").assertIsDisplayed()
            fields.forEach { it.assertDoesNotExist() }

            composeTestRule.runOnIdle { cardAction.visible = false }
            fields.forEach { it.assertIsDisplayed() }
            form.cardNumber.assertTextContains("4242")
        }
    }

    @Test
    fun `section header remains while scanned card pill is shown`() {
        runScenario(cardDetailsAction = null) {
            val cardInformation = context.getString(
                R.string.stripe_paymentsheet_add_payment_method_card_information
            )
            val clearScannedCard = context.getString(
                R.string.stripe_scanned_card_pill_clear_content_description
            )

            composeTestRule.onNodeWithText(cardInformation).assertIsDisplayed()

            controller.onScannedCard(
                ScannedCardDetails.Validated(
                    cardNumber = "4242424242424242",
                    expirationYear = 2030,
                    expirationMonth = 6,
                )
            )
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText(cardInformation).assertIsDisplayed()
            composeTestRule.onNodeWithText("Expires 06/30").assertIsDisplayed()

            composeTestRule.onNodeWithContentDescription(clearScannedCard).performClick()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText(cardInformation).assertIsDisplayed()
        }
    }

    private class FakeCardDetailsAction : CardDetailsAction {
        var visible by mutableStateOf(false)
        override val isInlineContentVisible: Boolean
            @Composable
            get() = visible

        @Composable
        override fun Content(enabled: Boolean, onScannedCard: (ScannedCardDetails) -> Unit) {
            Text("Header action")
        }

        @Composable
        override fun InlineContent(enabled: Boolean) {
            if (visible) Text("Inline action")
        }
    }

    private fun runScenario(
        cardDetailsAction: CardDetailsAction?,
        block: suspend Scenario.() -> Unit
    ) = runTest {
        val card = CardDetailsSectionElement(
            identifier = FormFieldId.Generic("card_details"),
            cardAccountRangeRepositoryFactory = DefaultCardAccountRangeRepositoryFactory(
                context = context,
                publishableKeySupplier = { ApiKeyFixtures.FAKE_PUBLISHABLE_KEY },
            ),
            initialValues = emptyMap(),
            coroutineScope = backgroundScope,
            cardFundingFilter = DefaultCardFundingFilter,
            cardDetailsAction = cardDetailsAction,
        )
        val billing = SectionElement.wrap(
            BillingAddressElement(
                identifier = FormFieldId.Generic("credit_billing"),
                autocompleteAddressInteractorFactory = null,
                sameAsShippingElement = null,
                shippingValuesMap = null,
                addressCollectionMode = BillingAddressCollectionMode.Full,
            ),
            R.string.stripe_billing_details.resolvableString,
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalCardNumberCompletedEventReporter provides { },
            ) {
                FormUI(
                    enabled = true,
                    elements = listOf(card, billing),
                    hiddenIdentifiers = emptySet(),
                    lastTextFieldIdentifier = FormFieldId.PostalCode
                )
            }
        }

        Scenario(card.controller).block()
    }

    private data class Scenario(
        val controller: CardDetailsSectionController,
    )
}
