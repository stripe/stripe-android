@file:OptIn(com.stripe.android.checkout.CheckoutSessionPreview::class)

package com.stripe.android.link.confirmation

import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutElementsController
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.model.CountryCode
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.LinkPaymentDetails
import com.stripe.android.link.LinkTotalUpdater
import com.stripe.android.link.LinkTotalUpdaterFactory
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.FakeLinkAccountManager
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.Address
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.model.ConsumerSession
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.model.PassiveCaptchaParamsFactory
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethod.Type.USBankAccount
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodOptionsParams
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.paymentelement.bootstrap.FakeBootstrappable
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.FakeConfirmationHandler
import com.stripe.android.paymentelement.confirmation.MutableConfirmationMetadata
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.paymentelement.confirmation.intent.CheckoutSessionResponseKey
import com.stripe.android.paymentelement.confirmation.link.LinkPassthroughConfirmationOption
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import com.stripe.android.testing.FakeLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@Suppress("LargeClass")
internal class DefaultLinkConfirmationHandlerTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val logoutScope = CoroutineScope(StandardTestDispatcher(dispatcher.scheduler))
    private val linkAccountManager = FakeLinkAccountManager()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun cleanup() {
        logoutScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `successful confirmation yields success result`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        confirmationHandler.startTurbine.awaitItem().assertConfirmationArgs(
            configuration = configuration,
            linkAccount = TestFactory.LINK_ACCOUNT,
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            cvc = CVC,
            billingDetails = PaymentMethod.BillingDetails(
                address = Address(
                    postalCode = "12312",
                    country = "US",
                ),
            ),
            allowRedisplay = PaymentMethod.AllowRedisplay.UNSPECIFIED,
        )
        testScheduler.runCurrent()
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `successful Checkout Session confirmation preserves the confirmed intent and session`() =
        testCheckoutSessionConfirmation(useLinkPaymentDetails = false)

    @Test
    fun `successful Checkout Session confirmation with LinkPaymentDetails preserves intent and session`() =
        testCheckoutSessionConfirmation(useLinkPaymentDetails = true)

    private fun testCheckoutSessionConfirmation(useLinkPaymentDetails: Boolean) = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        )
        val initialSession = CheckoutSessionResponseFactory.create().withIntent(configuration.stripeIntent)
        val integrationMetadata = IntegrationMetadata.CheckoutSession(
            instancesKey = "instances_key",
            checkoutSessionResponse = initialSession,
            collectedEmail = null,
        )
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            configuration = configuration,
            confirmationHandler = confirmationHandler,
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = configuration.stripeIntent,
                integrationMetadata = integrationMetadata,
            ),
        )
        val confirmedIntent = PaymentIntentFixtures.PI_SUCCEEDED
        val confirmedSession = initialSession.withIntent(confirmedIntent)
        confirmationHandler.awaitResultTurbine.add(
            ConfirmationHandler.Result.Succeeded(
                intent = confirmedIntent,
                metadata = MutableConfirmationMetadata().apply {
                    set(CheckoutSessionResponseKey, confirmedSession)
                },
            )
        )

        val result = if (useLinkPaymentDetails) {
            handler.confirm(
                paymentDetails = TestFactory.LINK_NEW_PAYMENT_DETAILS,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = CVC,
                billingPhone = null,
            )
        } else {
            handler.confirm(
                paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = CVC,
                billingPhone = null,
            )
        } as Result.Succeeded

        assertThat(result.intent).isEqualTo(confirmedIntent)
        assertThat(result.checkoutSessionResponse).isEqualTo(confirmedSession)
        val args = confirmationHandler.startTurbine.awaitItem()
        assertThat(args.intent).isEqualTo(configuration.stripeIntent)
        assertThat(args.paymentMethodMetadata.integrationMetadata).isEqualTo(integrationMetadata)
        confirmationHandler.validate()
        testScheduler.runCurrent()
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `confirmation stops when the total changed for the billing address`() = runTest(dispatcher) {
        val taxRegionUpdates = Turbine<CheckoutElementsController.Address.State?>()
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            linkTotalUpdater = LinkTotalUpdaterFactory.create(
                initialCheckoutSessionResponse = automaticTaxSession(amount = 1000L),
            ) { _, address ->
                taxRegionUpdates.add(address)
                kotlin.Result.success(automaticTaxSession(amount = 1100L))
            },
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(
            Result.Failed(R.string.stripe_link_total_updated_for_billing_address.resolvableString)
        )
        assertThat(taxRegionUpdates.awaitItem()?.postalCode).isEqualTo("12312")
        confirmationHandler.startTurbine.expectNoEvents()
        taxRegionUpdates.ensureAllEventsConsumed()
        testScheduler.runCurrent()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `confirmation fails when the total can't be updated`() = runTest(dispatcher) {
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            linkTotalUpdater = LinkTotalUpdaterFactory.create(
                initialCheckoutSessionResponse = automaticTaxSession(amount = 1000L),
            ) { _, _ ->
                kotlin.Result.failure(APIConnectionException())
            },
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isInstanceOf(Result.Failed::class.java)
        confirmationHandler.startTurbine.expectNoEvents()
    }

    @Test
    fun `confirmation uses the latest checkout session when the total is unchanged`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION
        val initialSession = automaticTaxSession(amount = 1000L)
        val updatedSession = automaticTaxSession(amount = 1000L).copy(configId = "updated")
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            configuration = configuration,
            confirmationHandler = confirmationHandler,
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = configuration.stripeIntent,
                passiveCaptchaParams = PASSIVE_CAPTCHA_PARAMS,
                integrationMetadata = IntegrationMetadata.CheckoutSession(
                    instancesKey = "DefaultLinkConfirmationHandlerTest",
                    checkoutSessionResponse = initialSession,
                    collectedEmail = null,
                ),
            ),
            linkTotalUpdater = LinkTotalUpdaterFactory.create(
                initialCheckoutSessionResponse = initialSession,
            ) { _, _ ->
                kotlin.Result.success(updatedSession)
            },
        )
        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(intent = configuration.stripeIntent)
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(
            Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null)
        )
        val integrationMetadata = confirmationHandler.startTurbine.awaitItem()
            .paymentMethodMetadata.integrationMetadata as IntegrationMetadata.CheckoutSession
        assertThat(integrationMetadata.checkoutSessionResponse).isEqualTo(updatedSession)
    }

    @Test
    fun `confirm forwards statusBarColor to confirmation args`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration,
            statusBarColor = 0x00FF00,
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(confirmationHandler.startTurbine.awaitItem().statusBarColor).isEqualTo(0x00FF00)
    }

    @Test
    fun `successful confirmation yields success result with setup intent`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = SetupIntentFixtures.SI_SUCCEEDED
        )
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = null,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        confirmationHandler.startTurbine.awaitItem().assertConfirmationArgs(
            configuration = configuration,
            linkAccount = TestFactory.LINK_ACCOUNT,
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            cvc = null,
            billingDetails = PaymentMethod.BillingDetails(
                address = Address(
                    postalCode = "12312",
                    country = "US",
                ),
            ),
            allowRedisplay = PaymentMethod.AllowRedisplay.LIMITED,
        )
    }

    @Test
    fun `failed confirmation yields failed result`() = runTest(dispatcher) {
        val error = Throwable("oops")
        val errorMessage = "Something went wrong".resolvableString

        val confirmationHandler = FakeConfirmationHandler()
        val logger = FakeLogger()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            logger = logger
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Failed(
                cause = error,
                message = errorMessage,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction()
            )
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Failed(errorMessage))
        assertThat(logger.errorLogs)
            .containsExactly("DefaultLinkConfirmationHandler: Failed to confirm payment" to error)
        testScheduler.runCurrent()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `canceled confirmation yields canceled result`() = runTest(dispatcher) {
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Canceled(ConfirmationHandler.Result.Canceled.Action.None)
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Canceled)
        testScheduler.runCurrent()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `null confirmation yields failed result`() = runTest(dispatcher) {
        val confirmationHandler = FakeConfirmationHandler()
        val logger = FakeLogger()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            logger = logger
        )

        confirmationHandler.awaitResultTurbine.add(null)

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Failed(R.string.stripe_something_went_wrong.resolvableString))
        assertThat(logger.errorLogs)
            .containsExactly("DefaultLinkConfirmationHandler: Payment confirmation returned null" to null)
    }

    @Test
    fun `confirm with New LinkPaymentDetails calls uses correct confirmation args`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.LINK_NEW_PAYMENT_DETAILS,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        confirmationHandler.startTurbine.awaitItem().assertConfirmationArgs(
            configuration = configuration,
            linkAccount = TestFactory.LINK_ACCOUNT,
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            cvc = CVC,
            billingDetails = PaymentMethod.BillingDetails(
                address = Address(
                    postalCode = "12312",
                    country = "US",
                ),
            ),
            allowRedisplay = PaymentMethod.AllowRedisplay.UNSPECIFIED,
        )
        testScheduler.runCurrent()
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `confirm with saved LinkPaymentDetails creates correct confirmation args`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val savedPaymentDetails = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS
        val result = handler.confirm(
            paymentDetails = savedPaymentDetails,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        confirmationHandler.startTurbine.awaitItem().assertSavedConfirmationArgs(
            configuration = configuration,
            paymentDetails = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS,
            cvc = CVC
        )
        testScheduler.runCurrent()
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `confirm with saved LinkPaymentDetails uses PaymentMethod directly`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val savedPaymentDetailsWithBilling = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS_WITH_BILLING
        val result = handler.confirm(
            paymentDetails = savedPaymentDetailsWithBilling,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        val args = confirmationHandler.startTurbine.awaitItem()

        val option = args.confirmationOption as PaymentMethodConfirmationOption.Saved
        // Verify the PaymentMethod is used directly, not reconstructed
        assertThat(option.paymentMethod).isEqualTo(savedPaymentDetailsWithBilling.paymentMethod)
    }

    @Test
    fun `confirm with saved LinkPaymentDetails in passthrough mode omits CVC`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(passthroughModeEnabled = true)
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        confirmationHandler.startTurbine.awaitItem().assertSavedConfirmationArgs(
            configuration = configuration,
            paymentDetails = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS,
            cvc = null
        )
    }

    @Test
    fun `confirm with card payment details in passthrough mode uses correct confirmation args`() =
        runTest(dispatcher) {
            val configuration = TestFactory.LINK_CONFIGURATION.copy(passthroughModeEnabled = true)
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration
            )

            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            val result = handler.confirm(
                paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = CVC,
                billingPhone = null
            )

            assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))

            val args = confirmationHandler.startTurbine.awaitItem()
            assertThat(args.intent).isEqualTo(configuration.stripeIntent)

            val option = args.confirmationOption as LinkPassthroughConfirmationOption
            assertThat(option.paymentDetailsId).isEqualTo(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.id)
            assertThat(option.expectedPaymentMethodType).isEqualTo(ConsumerPaymentDetails.Card.TYPE)
        }

    @Test
    fun `confirm with unknown payment details in passthrough mode uses correct confirmation args`() =
        runTest(dispatcher) {
            val configuration = TestFactory.LINK_CONFIGURATION.copy(passthroughModeEnabled = true)
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration
            )

            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            val result = handler.confirm(
                paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_GENERIC,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = CVC,
                billingPhone = null
            )

            assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))

            val args = confirmationHandler.startTurbine.awaitItem()
            assertThat(args.intent).isEqualTo(configuration.stripeIntent)

            val option = args.confirmationOption as LinkPassthroughConfirmationOption
            assertThat(option.paymentDetailsId).isEqualTo(TestFactory.CONSUMER_PAYMENT_DETAILS_GENERIC.id)
            assertThat(option.expectedPaymentMethodType).isNull()
        }

    @Test
    fun `confirm with bank account in passthrough mode uses correct confirmation args`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            passthroughModeEnabled = true,
            linkMode = LinkMode.LinkCardBrand
        )
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val bankAccount = TestFactory.CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT

        val result = handler.confirm(
            paymentDetails = bankAccount,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = null,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))

        val args = confirmationHandler.startTurbine.awaitItem()
        assertThat(args.intent).isEqualTo(configuration.stripeIntent)

        val option = args.confirmationOption as LinkPassthroughConfirmationOption
        assertThat(option.paymentDetailsId).isEqualTo(bankAccount.id)
        assertThat(option.expectedPaymentMethodType).isEqualTo(ConsumerPaymentDetails.Card.TYPE)
    }

    @Test
    fun `confirm with bank account and USBankAccount type in passthrough mode uses correct confirmation args`() =
        runTest(dispatcher) {
            val configuration = TestFactory.LINK_CONFIGURATION.copy(
                passthroughModeEnabled = true,
                linkMode = LinkMode.LinkCardBrand,
                stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                    paymentMethodTypes = listOf(USBankAccount.code)
                )
            )
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration
            )

            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            val bankAccount = TestFactory.CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT

            val result = handler.confirm(
                paymentDetails = bankAccount,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = null,
                billingPhone = null
            )

            assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))

            val args = confirmationHandler.startTurbine.awaitItem()
            assertThat(args.intent).isEqualTo(configuration.stripeIntent)

            val option = args.confirmationOption as LinkPassthroughConfirmationOption
            assertThat(option.paymentDetailsId).isEqualTo(bankAccount.id)
            assertThat(option.expectedPaymentMethodType).isEqualTo(ConsumerPaymentDetails.BankAccount.TYPE)
        }

    @Test
    fun `confirm with passthrough payment details in passthrough mode uses correct confirmation args`() =
        runTest(dispatcher) {
            val configuration = TestFactory.LINK_CONFIGURATION.copy(passthroughModeEnabled = true)
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration
            )

            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            val passthroughDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_PASSTHROUGH

            val result = handler.confirm(
                paymentDetails = passthroughDetails,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = null,
                billingPhone = null
            )

            assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))

            val args = confirmationHandler.startTurbine.awaitItem()
            assertThat(args.intent).isEqualTo(configuration.stripeIntent)

            val option = args.confirmationOption as LinkPassthroughConfirmationOption
            assertThat(option.paymentDetailsId).isEqualTo(passthroughDetails.id)
            assertThat(option.expectedPaymentMethodType).isEqualTo(ConsumerPaymentDetails.Card.TYPE)
        }

    @Test
    fun `confirm with passthrough payment details in payment method mode includes billing details`() =
        runTest(dispatcher) {
            val configuration = TestFactory.LINK_CONFIGURATION.copy(passthroughModeEnabled = false)
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration
            )

            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            val passthroughDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_PASSTHROUGH.copy(
                billingEmailAddress = "john@doe.com",
                billingAddress = ConsumerPaymentDetails.BillingAddress(
                    name = "John Doe",
                    line1 = "123 Main Street",
                    line2 = null,
                    postalCode = "12345",
                    locality = "Smalltown",
                    administrativeArea = "CA",
                    countryCode = CountryCode.US,
                )
            )

            val result = handler.confirm(
                paymentDetails = passthroughDetails,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = null,
                billingPhone = "+15555555555",
            )

            assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))

            val args = confirmationHandler.startTurbine.awaitItem()
            assertThat(args.intent).isEqualTo(configuration.stripeIntent)

            val option = args.confirmationOption as PaymentMethodConfirmationOption.New
            assertThat(option.createParams.billingDetails).isEqualTo(
                PaymentMethod.BillingDetails(
                    address = Address(
                        line1 = "123 Main Street",
                        line2 = null,
                        postalCode = "12345",
                        city = "Smalltown",
                        state = "CA",
                        country = "US",
                    ),
                    email = "john@doe.com",
                    name = "John Doe",
                    phone = "+15555555555",
                )
            )
        }

    @Test
    fun `handler without passive captcha params does not include params in confirmation args - new payment method`() =
        runTest(dispatcher) {
            val configuration = TestFactory.LINK_CONFIGURATION
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration,
                passiveCaptchaParams = null
            )

            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            val result = handler.confirm(
                paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = CVC,
                billingPhone = null
            )

            assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
            confirmationHandler.startTurbine.awaitItem().assertConfirmationArgs(
                configuration = configuration,
                linkAccount = TestFactory.LINK_ACCOUNT,
                paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                cvc = CVC,
                billingDetails = PaymentMethod.BillingDetails(
                    address = Address(
                        postalCode = "12312",
                        country = "US",
                    ),
                ),
                allowRedisplay = PaymentMethod.AllowRedisplay.UNSPECIFIED,
                passiveCaptchaParams = null
            )
        }

    @Test
    fun `handler without passive captcha params does not include params in confirmation args - saved payment method`() =
        runTest(dispatcher) {
            val configuration = TestFactory.LINK_CONFIGURATION
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration,
                passiveCaptchaParams = null
            )

            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            val savedPaymentDetails = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS
            val result = handler.confirm(
                paymentDetails = savedPaymentDetails,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = CVC,
                billingPhone = null
            )

            assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
            confirmationHandler.startTurbine.awaitItem().assertSavedConfirmationArgs(
                configuration = configuration,
                paymentDetails = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS,
                cvc = CVC,
                passiveCaptchaParams = null
            )
        }

    @Test
    fun `confirm with Passthrough createdFromNewPaymentMethod true sets newPMTransformedForConfirmation`() =
        testCreatedFromNewPaymentMethodPropagation(createdFromNewPaymentMethod = true)

    @Test
    fun `confirm with Passthrough createdFromNewPaymentMethod false sets newPMTransformedForConfirmation`() =
        testCreatedFromNewPaymentMethodPropagation(createdFromNewPaymentMethod = false)

    private fun testCreatedFromNewPaymentMethodPropagation(
        createdFromNewPaymentMethod: Boolean
    ) = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )

        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        val savedPaymentDetails = TestFactory.LINK_PASSTHROUGH_PAYMENT_DETAILS.copy(
            createdFromNewPaymentMethod = createdFromNewPaymentMethod
        )
        val result = handler.confirm(
            paymentDetails = savedPaymentDetails,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        confirmationHandler.startTurbine.awaitItem().assertSavedConfirmationArgs(
            configuration = configuration,
            paymentDetails = savedPaymentDetails,
            cvc = CVC,
            newPMTransformedForConfirmation = createdFromNewPaymentMethod
        )
    }

    @Test
    fun `verified merchant success does not log out`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(useAttestationEndpointsForLink = true)
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(configuration = configuration, confirmationHandler = confirmationHandler)
        confirmationHandler.awaitResultTurbine.add(
            ConfirmationHandler.Result.Succeeded(intent = configuration.stripeIntent)
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null,
        )

        assertThat(result).isEqualTo(Result.Succeeded(configuration.stripeIntent, checkoutSessionResponse = null))
        confirmationHandler.startTurbine.awaitItem()
        confirmationHandler.validate()
        testScheduler.runCurrent()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `confirmation succeeds while logout is pending`() = runTest(dispatcher) {
        val logoutResult = CompletableDeferred<kotlin.Result<ConsumerSession>>()
        val accountManager = object : FakeLinkAccountManager() {
            override suspend fun logOut(linkAccount: LinkAccount): kotlin.Result<ConsumerSession> {
                super.logOut(linkAccount)
                return logoutResult.await()
            }
        }
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(confirmationHandler = confirmationHandler, linkAccountManager = accountManager)
        confirmationHandler.awaitResultTurbine.add(
            ConfirmationHandler.Result.Succeeded(intent = TestFactory.LINK_CONFIGURATION.stripeIntent)
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.LINK_NEW_PAYMENT_DETAILS,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null,
        )
        testScheduler.runCurrent()

        assertThat(accountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        assertThat(logoutResult.isCompleted).isFalse()
        assertThat(result).isEqualTo(
            Result.Succeeded(TestFactory.LINK_CONFIGURATION.stripeIntent, checkoutSessionResponse = null)
        )
        confirmationHandler.startTurbine.awaitItem()
        confirmationHandler.validate()
        logoutResult.complete(kotlin.Result.success(TestFactory.CONSUMER_SESSION))
        testScheduler.runCurrent()
        accountManager.expectNoLogoutCalls()
    }

    @Test
    fun `logout survives caller cancellation and targets paying account after holder changes`() = runTest(dispatcher) {
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(confirmationHandler = confirmationHandler)
        linkAccountManager.linkAccountHolder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT, null))
        confirmationHandler.awaitResultTurbine.add(
            ConfirmationHandler.Result.Succeeded(intent = TestFactory.LINK_CONFIGURATION.stripeIntent)
        )
        val caller = launch(dispatcher) {
            val result = handler.confirm(
                paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = CVC,
                billingPhone = null,
            )
            assertThat(result).isInstanceOf(Result.Succeeded::class.java)
            awaitCancellation()
        }
        linkAccountManager.expectNoLogoutCalls()
        caller.cancelAndJoin()
        linkAccountManager.expectNoLogoutCalls()
        val replacementAccount = LinkAccount(TestFactory.CONSUMER_SESSION.copy(clientSecret = "replacement_secret"))
        linkAccountManager.linkAccountHolder.set(LinkAccountUpdate.Value(replacementAccount, null))

        testScheduler.runCurrent()

        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        linkAccountManager.expectNoLogoutCalls()
        assertThat(linkAccountManager.linkAccountInfo.value.account).isEqualTo(replacementAccount)
        confirmationHandler.startTurbine.awaitItem()
        confirmationHandler.validate()
    }

    @Test
    fun `logout failure leaves confirmation successful`() = testLogoutFailure(throws = false)

    @Test
    fun `unexpected logout exception leaves confirmation successful`() = testLogoutFailure(throws = true)

    private fun testLogoutFailure(throws: Boolean) = runTest(dispatcher) {
        val error = IllegalStateException("logout failed")
        val accountManager = object : FakeLinkAccountManager() {
            override suspend fun logOut(linkAccount: LinkAccount): kotlin.Result<ConsumerSession> {
                super.logOut(linkAccount)
                if (throws) throw error
                return kotlin.Result.failure(error)
            }
        }
        val confirmationHandler = FakeConfirmationHandler()
        val logger = FakeLogger()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            linkAccountManager = accountManager,
            logger = logger,
        )
        confirmationHandler.awaitResultTurbine.add(
            ConfirmationHandler.Result.Succeeded(intent = TestFactory.LINK_CONFIGURATION.stripeIntent)
        )

        val result = handler.confirm(
            paymentDetails = TestFactory.LINK_NEW_PAYMENT_DETAILS,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = CVC,
            billingPhone = null,
        )
        testScheduler.runCurrent()

        assertThat(result).isEqualTo(
            Result.Succeeded(TestFactory.LINK_CONFIGURATION.stripeIntent, checkoutSessionResponse = null)
        )
        assertThat(accountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        accountManager.expectNoLogoutCalls()
        assertThat(logger.errorLogs).isEmpty()
        confirmationHandler.startTurbine.awaitItem()
        confirmationHandler.validate()
    }

    @Test
    fun `confirm in passthrough mode shares default billing details missing from Link`() = runTest(dispatcher) {
        val configuration = configurationAttachingDefaults().copy(passthroughModeEnabled = true)
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )
        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        handler.confirm(
            paymentDetails = CARD_WITH_COUNTRY_ONLY,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = null,
            billingPhone = null,
        )

        val option = confirmationHandler.startTurbine.awaitItem().confirmationOption
            as LinkPassthroughConfirmationOption
        assertThat(option.billingName).isEqualTo("Jane Doe")
        assertThat(option.billingPhone).isEqualTo("+15555555555")
        assertThat(option.billingAddress).isEqualTo(DEFAULT_ADDRESS)
    }

    @Test
    fun `confirm in passthrough mode keeps Link billing phone over default`() = runTest(dispatcher) {
        val configuration = configurationAttachingDefaults().copy(passthroughModeEnabled = true)
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )
        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        handler.confirm(
            paymentDetails = CARD_WITH_COUNTRY_ONLY,
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = null,
            billingPhone = "+14155550000",
        )

        val option = confirmationHandler.startTurbine.awaitItem().confirmationOption
            as LinkPassthroughConfirmationOption
        assertThat(option.billingPhone).isEqualTo("+14155550000")
    }

    @Test
    fun `confirm in passthrough mode shares no billing details when attaching defaults is disabled`() =
        runTest(dispatcher) {
            val configuration = configurationAttachingDefaults(attachDefaults = false).copy(
                passthroughModeEnabled = true,
            )
            val confirmationHandler = FakeConfirmationHandler()
            val handler = createHandler(
                confirmationHandler = confirmationHandler,
                configuration = configuration
            )
            confirmationHandler.awaitResultTurbine.add(
                item = ConfirmationHandler.Result.Succeeded(
                    intent = configuration.stripeIntent,
                )
            )

            handler.confirm(
                paymentDetails = CARD_WITH_COUNTRY_ONLY,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = null,
                billingPhone = null,
            )

            val option = confirmationHandler.startTurbine.awaitItem().confirmationOption
                as LinkPassthroughConfirmationOption
            assertThat(option.billingName).isNull()
            assertThat(option.billingPhone).isNull()
            assertThat(option.billingAddress).isNull()
        }

    @Test
    fun `confirm in payment method mode attaches default billing details missing from Link`() = runTest(dispatcher) {
        val configuration = configurationAttachingDefaults()
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )
        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        handler.confirm(
            paymentDetails = CARD_WITH_COUNTRY_ONLY.copy(billingEmailAddress = "link@example.com"),
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = null,
            billingPhone = null,
        )

        val option = confirmationHandler.startTurbine.awaitItem().confirmationOption
            as PaymentMethodConfirmationOption.New
        assertThat(option.createParams.billingDetails).isEqualTo(
            PaymentMethod.BillingDetails(
                address = DEFAULT_ADDRESS,
                email = "link@example.com",
                name = "Jane Doe",
                phone = "+15555555555",
            )
        )
    }

    @Test
    fun `confirm in payment method mode keeps Link's conflicting ZIP`() = runTest(dispatcher) {
        val configuration = configurationAttachingDefaults()
        val confirmationHandler = FakeConfirmationHandler()
        val handler = createHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration
        )
        confirmationHandler.awaitResultTurbine.add(
            item = ConfirmationHandler.Result.Succeeded(
                intent = configuration.stripeIntent,
            )
        )

        handler.confirm(
            paymentDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(
                billingAddress = ConsumerPaymentDetails.BillingAddress(
                    name = null,
                    line1 = null,
                    line2 = null,
                    locality = null,
                    administrativeArea = null,
                    postalCode = LINK_POSTAL_CODE,
                    countryCode = CountryCode.US,
                ),
            ),
            linkAccount = TestFactory.LINK_ACCOUNT,
            cvc = null,
            billingPhone = null,
        )

        val option = confirmationHandler.startTurbine.awaitItem().confirmationOption
            as PaymentMethodConfirmationOption.New
        assertThat(option.createParams.billingDetails?.address).isEqualTo(
            Address(postalCode = LINK_POSTAL_CODE, country = "US")
        )
    }

    private fun configurationAttachingDefaults(attachDefaults: Boolean = true): LinkConfiguration {
        return TestFactory.LINK_CONFIGURATION.copy(
            billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Never,
                attachDefaultsToPaymentMethod = attachDefaults,
            ),
            defaultBillingDetails = PaymentSheet.BillingDetails(
                address = PaymentSheet.Address(
                    city = "South San Francisco",
                    country = "US",
                    line1 = "354 Oyster Point Blvd",
                    postalCode = DEFAULT_POSTAL_CODE,
                    state = "CA",
                ),
                name = "Jane Doe",
                phone = "+15555555555",
            ),
        )
    }

    private fun ConfirmationHandler.Args.assertConfirmationArgs(
        configuration: LinkConfiguration,
        paymentDetails: ConsumerPaymentDetails.PaymentDetails,
        linkAccount: LinkAccount,
        cvc: String?,
        billingDetails: PaymentMethod.BillingDetails?,
        allowRedisplay: PaymentMethod.AllowRedisplay?,
        passiveCaptchaParams: PassiveCaptchaParams? = PASSIVE_CAPTCHA_PARAMS
    ) {
        assertThat(intent).isEqualTo(configuration.stripeIntent)
        val option = confirmationOption as PaymentMethodConfirmationOption.New
        assertThat(option.createParams).isEqualTo(
            PaymentMethodCreateParams.createLink(
                paymentDetailsId = paymentDetails.id,
                consumerSessionClientSecret = linkAccount.clientSecret,
                extraParams = cvc?.let { mapOf("card" to mapOf("cvc" to cvc)) },
                billingDetails = billingDetails,
                allowRedisplay = allowRedisplay,
                clientAttributionMetadata = configuration.clientAttributionMetadata,
                originalPaymentMethodCode = paymentDetails.type,
            )
        )
        assertThat(paymentMethodMetadata.passiveCaptchaParams).isEqualTo(passiveCaptchaParams)
        assertThat(paymentMethodMetadata.shippingDetails).isEqualTo(configuration.shippingDetails)
    }

    private fun ConfirmationHandler.Args.assertSavedConfirmationArgs(
        configuration: LinkConfiguration,
        paymentDetails: LinkPaymentDetails.Passthrough,
        cvc: String?,
        passiveCaptchaParams: PassiveCaptchaParams? = PASSIVE_CAPTCHA_PARAMS,
        newPMTransformedForConfirmation: Boolean = false
    ) {
        assertThat(intent).isEqualTo(configuration.stripeIntent)
        val option = confirmationOption as PaymentMethodConfirmationOption.Saved
        assertThat(option.paymentMethod.id).isEqualTo(paymentDetails.paymentDetails.paymentMethodId)
        assertThat(option.newPMTransformedForConfirmation).isEqualTo(newPMTransformedForConfirmation)
        assertThat(paymentMethodMetadata.passiveCaptchaParams).isEqualTo(passiveCaptchaParams)

        val optionsCard = option.optionsParams as? PaymentMethodOptionsParams.Card
        assertThat(optionsCard?.cvc).isEqualTo(cvc)
        assertThat(paymentMethodMetadata.shippingDetails).isEqualTo(configuration.shippingDetails)
    }

    private suspend fun createHandler(
        configuration: LinkConfiguration = TestFactory.LINK_CONFIGURATION,
        logger: Logger = FakeLogger(),
        confirmationHandler: FakeConfirmationHandler = FakeConfirmationHandler(),
        passiveCaptchaParams: PassiveCaptchaParams? = PASSIVE_CAPTCHA_PARAMS,
        statusBarColor: Int? = null,
        paymentMethodMetadata: PaymentMethodMetadata = PaymentMethodMetadataFactory.create(
            passiveCaptchaParams = passiveCaptchaParams,
            stripeIntent = configuration.stripeIntent,
        ),
        linkTotalUpdater: LinkTotalUpdater = LinkTotalUpdaterFactory.disabled(),
        bootstrappable: FakeBootstrappable = FakeBootstrappable(),
        linkAccountManager: FakeLinkAccountManager = this.linkAccountManager,
    ): DefaultLinkConfirmationHandler {
        val handler = DefaultLinkConfirmationHandler(
            confirmationHandler = confirmationHandler,
            configuration = configuration,
            logger = logger,
            paymentMethodMetadata = paymentMethodMetadata,
            statusBarColor = statusBarColor,
            linkTotalUpdater = linkTotalUpdater,
            bootstrappable = bootstrappable,
            linkAccountManager = linkAccountManager,
            logoutScope = logoutScope,
        )
        assertThat(bootstrappable.bootstrapCalls.awaitItem()).isEqualTo(paymentMethodMetadata)
        bootstrappable.ensureAllEventsConsumed()
        confirmationHandler.validate()
        return handler
    }

    companion object {
        private const val CVC = "333"

        private fun automaticTaxSession(amount: Long): CheckoutSessionResponse {
            return CheckoutSessionResponseFactory.create(
                amount = amount,
                automaticTaxEnabled = true,
                taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
            )
        }

        private val PASSIVE_CAPTCHA_PARAMS = PassiveCaptchaParamsFactory.passiveCaptchaParams()

        private const val DEFAULT_POSTAL_CODE = "94080"
        private const val LINK_POSTAL_CODE = "10001"

        private val DEFAULT_ADDRESS = Address(
            city = "South San Francisco",
            country = "US",
            line1 = "354 Oyster Point Blvd",
            postalCode = DEFAULT_POSTAL_CODE,
            state = "CA",
        )

        private val CARD_WITH_COUNTRY_ONLY = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(
            billingAddress = ConsumerPaymentDetails.BillingAddress(
                name = null,
                line1 = null,
                line2 = null,
                locality = null,
                administrativeArea = null,
                postalCode = null,
                countryCode = CountryCode.US,
            ),
        )
    }
}
