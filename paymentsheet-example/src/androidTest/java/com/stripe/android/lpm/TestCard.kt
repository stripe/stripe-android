package com.stripe.android.lpm

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.example.playground.settings.AllowedPaymentMethodTypesSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.AutomaticPaymentMethodsSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CheckoutMode
import com.stripe.android.paymentsheet.example.playground.settings.CheckoutModeSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CollectAddressSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CollectEmailSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CollectNameSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CollectPhoneSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerSessionOnBehalfOfSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerSessionSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerType
import com.stripe.android.paymentsheet.example.playground.settings.DefaultBillingAddress
import com.stripe.android.paymentsheet.example.playground.settings.DefaultBillingAddressSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.ExcludedPaymentMethodTypesSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.GooglePayMode
import com.stripe.android.paymentsheet.example.playground.settings.GooglePaySettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.InitializationType
import com.stripe.android.paymentsheet.example.playground.settings.InitializationTypeSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.PaymentMethodOptionsSetupFutureUsageOverrideSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.SupportedPaymentMethodsSettingsDefinition
import com.stripe.android.paymentsheet.example.samples.ui.shared.PAYMENT_METHOD_SELECTOR_TEST_TAG
import com.stripe.android.paymentsheet.ui.SAVED_PAYMENT_OPTION_TEST_TAG
import com.stripe.android.test.core.DEFAULT_UI_TIMEOUT
import com.stripe.android.test.core.FieldPopulator
import com.stripe.android.test.core.FieldPopulator.AddressEntryMode
import com.stripe.android.test.core.TestParameters
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestCard : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "card",
        authorizationAction = null,
    ).copy(
        saveForFutureUseCheckboxVisible = true,
    )

    @Test
    fun testCard() {
        testDriver.confirmNewOrGuestComplete(
            testParameters,
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )
    }

    @Test
    fun testCardWithAllowedPaymentMethodTypes() {
        testDriver.confirmNewOrGuestComplete(
            testParameters.copyPlaygroundSettings { settings ->
                settings[MerchantSettingsDefinition] = Merchant.US
                settings[CurrencySettingsDefinition] = Currency.USD
                settings[InitializationTypeSettingsDefinition] = InitializationType.DeferredClientSideConfirmation
                settings[SupportedPaymentMethodsSettingsDefinition] = listOf(
                    PaymentMethod.Type.Card,
                    PaymentMethod.Type.CashAppPay,
                ).joinToString(",") { it.code }
                settings[AllowedPaymentMethodTypesSettingsDefinition] = true
            },
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )
    }

    @Test
    fun testCardWithExcludedPaymentMethodTypes() {
        testDriver.confirmNewOrGuestComplete(
            testParameters.copyPlaygroundSettings { settings ->
                settings[MerchantSettingsDefinition] = Merchant.US
                settings[CurrencySettingsDefinition] = Currency.USD
                settings[InitializationTypeSettingsDefinition] = InitializationType.DeferredClientSideConfirmation
                settings[AutomaticPaymentMethodsSettingsDefinition] = true
                settings[ExcludedPaymentMethodTypesSettingsDefinition] = PaymentMethod.Type.CashAppPay.code
            },
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )
    }

    @Test
    fun testCardWithCustomBillingDetailsCollection() {
        testDriver.confirmNewOrGuestComplete(
            testParameters.copyPlaygroundSettings { settings ->
                settings[DefaultBillingAddressSettingsDefinition] = DefaultBillingAddress.Off
                settings[CollectNameSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always
                settings[CollectEmailSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always
                settings[CollectPhoneSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always
                settings[CollectAddressSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full
            },
            values = FieldPopulator.Values(
                addressEntryMode = AddressEntryMode.InlineAutocomplete,
            ),
            populateCustomLpmFields = {
                populateCardDetails()
                populateEmail()
                populateName("Name on card")
                populateAddress()
                populatePhoneNumber()
            },
        )
    }

    @Test
    fun testCardWithCustomBillingDetailsCollectionWithDefaults() {
        testDriver.confirmNewOrGuestComplete(
            testParameters.copyPlaygroundSettings { settings ->
                settings[DefaultBillingAddressSettingsDefinition] = DefaultBillingAddress.On
                settings[CollectNameSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always
                settings[CollectEmailSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always
                settings[CollectPhoneSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always
                settings[CollectAddressSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full
            },
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )
    }

    @Test
    fun testCardWithAutocompleteBillingAddressInCustomFlow() {
        testDriver.confirmCustomAndBuy(
            testParameters.copy(
                saveForFutureUseCheckboxVisible = false,
            ).copyPlaygroundSettings { settings ->
                settings[CustomerSettingsDefinition] = CustomerType.GUEST
                settings[MerchantSettingsDefinition] = Merchant.US
                settings[CurrencySettingsDefinition] = Currency.USD
                settings[DefaultBillingAddressSettingsDefinition] = DefaultBillingAddress.Off
                settings[CollectAddressSettingsDefinition] =
                    PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full
            },
            values = FieldPopulator.Values(),
            populateCustomLpmFields = {
                populateCardDetails()
                populateAddressFromSuggestion(
                    query = "354 Oyster Point",
                    suggestion = "354 Oyster Point Boulevard",
                )
            },
        )
    }

    /*
     * TODO(samer-stripe): Once we update `PaymentResult` to return a `StripeIntent`, update the test
     *  to check against the payment method IDs rather than the last 4 digits.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testDefaultSavedPaymentMethodUsedAfterSingleSave() {
        val cardNumber = "6011111111111117"
        val testParameters = testParameters.copy(
            saveCheckboxValue = true,
        )

        val state = testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = cardNumber,
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        testDriver.confirmCompleteWithDefaultSavedPaymentMethod(
            customerId = state?.customerId(),
            testParameters = testParameters,
            beforeBuyAction = { selectors ->
                selectors.composeTestRule.waitUntilExactlyOneExists(
                    matcher = hasTestTag(SAVED_PAYMENT_OPTION_TEST_TAG)
                        .and(isSelected())
                        .and(hasText(cardNumber.takeLast(4), substring = true)),
                    timeoutMillis = DEFAULT_UI_TIMEOUT.inWholeMilliseconds
                )
            },
        )
    }

    /*
     * TODO(samer-stripe): Once we update `PaymentResult` to return a `StripeIntent`, update the test
     *  to check against the payment method IDs rather than the last 4 digits.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testDefaultSavedPaymentMethodUsedAfterMultipleSaves() {
        val firstCardNumber = "6011111111111117"
        val secondCardNumber = "6011000990139424"

        val testParameters = testParameters.copy(
            saveCheckboxValue = true,
        )

        val state = testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = firstCardNumber,
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        testDriver.confirmExistingComplete(
            customerId = state?.customerId(),
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = secondCardNumber,
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        testDriver.confirmCompleteWithDefaultSavedPaymentMethod(
            customerId = state?.customerId(),
            testParameters = testParameters,
            beforeBuyAction = { selectors ->
                selectors.composeTestRule.waitUntilExactlyOneExists(
                    matcher = hasTestTag(SAVED_PAYMENT_OPTION_TEST_TAG)
                        .and(isSelected())
                        .and(hasText(secondCardNumber.takeLast(4), substring = true)),
                    timeoutMillis = DEFAULT_UI_TIMEOUT.inWholeMilliseconds
                )
            },
        )
    }

    /*
     * TODO(samer-stripe): Once we update `PaymentResult` to return a `StripeIntent`, update the test
     *  to check against the payment method IDs rather than the last 4 digits.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testDefaultSavedPaymentMethodUsedAfterSingleSaveInCustomFlow() {
        val cardNumber = "6011111111111117"

        val testParameters = testParameters.copy(
            saveCheckboxValue = true,
        )

        val state = testDriver.confirmCustomAndBuy(
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = cardNumber,
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        testDriver.confirmCustomWithDefaultSavedPaymentMethod(
            customerId = state?.customerId(),
            testParameters = testParameters,
            beforeBuyAction = { selectors ->
                selectors.composeTestRule.waitUntilExactlyOneExists(
                    matcher = hasTestTag(PAYMENT_METHOD_SELECTOR_TEST_TAG)
                        .and(hasText(cardNumber.takeLast(4), substring = true)),
                    timeoutMillis = DEFAULT_UI_TIMEOUT.inWholeMilliseconds
                )
            },
        )
    }

    /*
     * TODO(samer-stripe): Once we update `PaymentResult` to return a `StripeIntent`, update the test
     *  to check against the payment method IDs rather than the last 4 digits.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testDefaultSavedPaymentMethodUsedAfterMultipleSavesInCustomFlow() {
        val cardNumber = "6011111111111117"
        val secondCardNumber = "6011000990139424"

        val testParameters = testParameters.copy(
            saveCheckboxValue = true,
        )

        val state = testDriver.confirmCustomAndBuy(
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = cardNumber,
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        val customerId = state?.customerId()

        testDriver.confirmCustomAndBuy(
            customerId = customerId,
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = secondCardNumber,
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        testDriver.confirmCustomWithDefaultSavedPaymentMethod(
            customerId = customerId,
            testParameters = testParameters,
            beforeBuyAction = { selectors ->
                selectors.composeTestRule.waitUntilExactlyOneExists(
                    matcher = hasTestTag(PAYMENT_METHOD_SELECTOR_TEST_TAG)
                        .and(hasText(secondCardNumber.takeLast(4), substring = true)),
                    timeoutMillis = DEFAULT_UI_TIMEOUT.inWholeMilliseconds
                )
            },
        )
    }

    @Test
    fun testCardWithCvcRecollectionComplete() {
        val testParameters = testParameters.copy(saveCheckboxValue = true)

        val state = testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = "6011111111111117",
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        testDriver.confirmCompleteWithSavePaymentMethodAndCvcRecollection(
            customerId = state?.customerId(),
            testParameters = testParameters
        )
    }

    @Test
    fun testCardWithCvcRecollectionCustom() {
        val testParameters = testParameters.copy(saveCheckboxValue = true)

        val state = testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
            values = FieldPopulator.Values(
                cardNumber = "6011111111111117",
            ),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        testDriver.confirmCustomWithSavePaymentMethodAndCvcRecollection(
            customerId = state?.customerId(),
            testParameters = testParameters
        )
    }

    @Test
    fun testCardWithCardBrandChoiceComplete() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[MerchantSettingsDefinition] = Merchant.FR
            },
            values = FieldPopulator.Values(
                cardNumber = "4000002500001001"
            ),
            populateCustomLpmFields = {
                populateCardDetails()
                selectCardBrand("Cartes Bancaires")
            }
        )
    }

    @Test
    fun testCardWithCardBrandChoiceCustom() {
        testDriver.confirmCustom(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[MerchantSettingsDefinition] = Merchant.FR
            },
            values = FieldPopulator.Values(
                cardNumber = "4000002500001001"
            ),
            populateCustomLpmFields = {
                populateCardDetails()
                selectCardBrand("Cartes Bancaires")
            }
        )
    }

    /**
     * Tests that save checkbox SFU (which is still present when customer session is enabled) does not override
     * PMO SFU.
     */
    @Test
    fun testCardWithPmoSfuAndCustomerSession() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[PaymentMethodOptionsSetupFutureUsageOverrideSettingsDefinition] = "card:off_session"
                settings[CustomerSessionSettingsDefinition] = true
                settings[CustomerSettingsDefinition] = CustomerType.NEW
            },
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testCardWithPmoSfu() {
        val state = testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[PaymentMethodOptionsSetupFutureUsageOverrideSettingsDefinition] = "card:off_session"
                settings[CustomerSettingsDefinition] = CustomerType.NEW
            }.copy(saveForFutureUseCheckboxVisible = false),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        // Verify card was save and re-displays
        testDriver.confirmCompleteWithDefaultSavedPaymentMethod(
            customerId = state?.customerId(),
            testParameters = testParameters,
            beforeBuyAction = { selectors ->
                selectors.composeTestRule.waitUntilExactlyOneExists(
                    matcher = hasTestTag(SAVED_PAYMENT_OPTION_TEST_TAG)
                        .and(isSelected())
                        .and(hasText("4242", substring = true)),
                    timeoutMillis = DEFAULT_UI_TIMEOUT.inWholeMilliseconds
                )
            },
        )
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun testCardWithPmoSfuDeferred() {
        val state = testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[PaymentMethodOptionsSetupFutureUsageOverrideSettingsDefinition] = "card:off_session"
                settings[CustomerSettingsDefinition] = CustomerType.NEW
                settings[InitializationTypeSettingsDefinition] = InitializationType.DeferredClientSideConfirmation
                settings[CheckoutModeSettingsDefinition] = CheckoutMode.PAYMENT
            }.copy(saveForFutureUseCheckboxVisible = false),
            populateCustomLpmFields = {
                populateCardDetails()
            },
        )

        // Verify card was save and re-displays
        testDriver.confirmCompleteWithDefaultSavedPaymentMethod(
            customerId = state?.customerId(),
            testParameters = testParameters,
            beforeBuyAction = { selectors ->
                selectors.composeTestRule.waitUntilExactlyOneExists(
                    matcher = hasTestTag(SAVED_PAYMENT_OPTION_TEST_TAG)
                        .and(isSelected())
                        .and(hasText("4242", substring = true)),
                    timeoutMillis = DEFAULT_UI_TIMEOUT.inWholeMilliseconds
                )
            },
        )
    }

    @Test
    fun testCardWithOBO_UseCartesBancaires() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[GooglePaySettingsDefinition] = GooglePayMode.Off
                settings[MerchantSettingsDefinition] = Merchant.US
                settings[CustomerSessionOnBehalfOfSettingsDefinition] =
                    CustomerSessionOnBehalfOfSettingsDefinition.OnBehalfOf.FR_CONNECTED_ACCOUNT
                settings[CustomerSessionSettingsDefinition] = true
                settings[CurrencySettingsDefinition] = Currency.EUR

                settings[SupportedPaymentMethodsSettingsDefinition] = "card"

                settings[CheckoutModeSettingsDefinition] = CheckoutMode.PAYMENT
            },
            populateCustomLpmFields = {
                populateCardBrandChoiceCardDetails("Cartes Bancaires")
            },
        )
    }
}
