package com.stripe.android.checkout

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.Turbine
import app.cash.turbine.test
import app.cash.turbine.turbineScope
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutElementsController.Address
import com.stripe.android.checkout.injection.CheckoutElementsControllerComponent
import com.stripe.android.checkout.injection.DaggerCheckoutElementsControllerComponent
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.checkouttesting.checkoutFetch
import com.stripe.android.checkouttesting.checkoutInit
import com.stripe.android.checkouttesting.checkoutUpdate
import com.stripe.android.checkouttesting.promotionCodeApply
import com.stripe.android.checkouttesting.promotionCodeRemove
import com.stripe.android.core.exception.APIException
import com.stripe.android.core.model.parsers.StripeErrorJsonParser
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.elements.CurrencySelectorElement
import com.stripe.android.elements.ExpressCheckoutElement
import com.stripe.android.elements.PaymentElement
import com.stripe.android.elements.ShippingAddressElement
import com.stripe.android.elements.ece.ExpressButtonType
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCreateParamsFixtures
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.hasBodyPart
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.not
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbacks
import com.stripe.android.paymentelement.confirmation.ConfirmationSaver
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.DefaultPrefsRepository
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.SavedSelection
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.PaymentConfigurationTestRule
import com.stripe.android.utils.simulateProcessDeath
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.mockwebserver.MockResponse
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.EmptyCoroutineContext

@OptIn(CheckoutSessionPreview::class)
@RunWith(RobolectricTestRunner::class)
@Suppress("LargeClass")
internal class CheckoutElementsControllerTest {

    private val applicationContext = ApplicationProvider.getApplicationContext<Application>()
    private val networkRule = NetworkRule()

    private val expectedMerchantDisplayName = "Mobile Example Account"

    // Destroys built controllers when the test finishes, releasing each one's viewModelScope.
    private val destroyControllerRule = CleanupTestRule(CheckoutElementsController::destroy)

    @get:Rule
    val ruleChain: RuleChain = RuleChain.emptyRuleChain()
        .around(destroyControllerRule)
        .around(networkRule)
        .around(PaymentConfigurationTestRule(applicationContext))
        .around(CoroutineTestRule(StandardTestDispatcher()))

    // The controller resolves callbacks from the process-global PaymentElementCallbackReferences,
    // keyed by integration name. Clear it between tests so registrations don't leak across cases.
    @After
    fun clearCallbackReferences() {
        PaymentElementCallbackReferences.clear()
    }

    @Test
    fun `configure returns success`() = runConfigureScenario {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `configure succeeds without a payment element`() = runConfigureScenario(
        configuration = CheckoutElementsController.Configuration(),
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        val state = requireNotNull(committedState)
        assertThat(state.configuration.paymentElementConfiguration).isNull()
        assertThat(state.paymentMethodMetadata).isNull()
        assertThat(state.expressCheckoutElementPaymentMethodMetadata).isNull()
        assertThat(state.embeddedConfiguration).isNull()
        assertThat(state.paymentSelection).isNull()
    }

    @Test
    fun `configure succeeds from a background thread`() = runTest {
        networkRule.defaultInit()
        val controller = createControllerSetup(SavedStateHandle(), DEFAULT_INTEGRATION_NAME).controller

        assertThat(fromBackgroundThread { controller.configure(DEFAULT_CLIENT_SECRET) })
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

        assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
    }

    @Test
    fun `canceling a background server update cancels its callback and releases the mutation lock`() =
        runMutationScenario(initModifier = { it.remove("customer_email") }) {
            val callbackStarted = Turbine<Unit>()
            val callbackCanceled = Turbine<Unit>()

            fromBackgroundThread {
                coroutineScope {
                    val update = async {
                        controller.runServerUpdate {
                            callbackStarted.add(Unit)
                            try {
                                awaitCancellation()
                            } finally {
                                callbackCanceled.add(Unit)
                            }
                        }
                    }
                    callbackStarted.awaitItem()
                    val emailUpdate = async { controller.updateEmail("after-cancel@example.com") }

                    update.cancelAndJoin()

                    callbackCanceled.awaitItem()
                    assertThat(update.isCancelled).isTrue()
                    assertThat(emailUpdate.await())
                        .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
                }
            }

            assertThat(controller.session.value?.email).isEqualTo("after-cancel@example.com")
            callbackStarted.ensureAllEventsConsumed()
            callbackCanceled.ensureAllEventsConsumed()
        }

    @Test
    fun `configure emits session with id from response`() = runConfigureScenario {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
    }

    @Test
    fun `session flow transitions from null to loaded session`() = runTest {
        networkRule.defaultInit()
        val controller = createController()

        controller.session.test {
            assertThat(awaitItem()).isNull()

            assertThat(controller.configure(DEFAULT_CLIENT_SECRET))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(awaitItem()?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        }
    }

    @Test
    fun `configure with a new secret clears the previous session while loading`() = runConfigureScenario {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        val previousSession = requireNotNull(controller.session.value)
        val releaseResponse = CountDownLatch(1)
        val newSessionId = "cs_test_new"
        networkRule.checkoutInit(sessionId = newSessionId) { response ->
            check(releaseResponse.await(10, TimeUnit.SECONDS)) {
                "Timed out waiting to release the configure response."
            }
            successResponseFactory { it.put("id", newSessionId) }.invoke(response)
        }

        coroutineScope {
            controller.session.test {
                assertThat(awaitItem()).isEqualTo(previousSession)

                val configure = async {
                    controller.configure("${newSessionId}_secret_example", configurationWithPaymentElement())
                }
                try {
                    assertThat(awaitItem()).isNull()
                    assertThat(committedState).isNull()
                    assertThat(configure.isCompleted).isFalse()

                    releaseResponse.countDown()
                    assertThat(configure.await())
                        .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
                    assertThat(awaitItem()?.id).isEqualTo(newSessionId)
                } finally {
                    releaseResponse.countDown()
                }
            }
        }
    }

    @Test
    fun `configure with a new secret leaves the previous session cleared on failure`() = runConfigureScenario {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value).isNotNull()
        assertThat(committedState).isNotNull()
        networkRule.checkoutInit { response ->
            response.setResponseCode(400)
            response.setBody("""{"error":{"message":"Invalid session"}}""")
        }

        val reconfigureResult = controller.configure("${DEFAULT_CHECKOUT_SESSION_ID}_secret_new")

        assertThat(reconfigureResult).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(controller.session.value).isNull()
        assertThat(committedState).isNull()
    }

    @Test
    fun `configure with a malformed secret preserves the previous session`() = runConfigureScenario {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        val previousSession = requireNotNull(controller.session.value)
        val previousState = requireNotNull(committedState)

        val reconfigureResult = controller.configure("cs_test_malformed")

        assertThat(reconfigureResult).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(controller.session.value).isEqualTo(previousSession)
        assertThat(committedState).isEqualTo(previousState)
    }

    @Test
    fun `configure sends adaptive_pricing allowed false by default`() = runConfigureScenario(
        networkSetup = {
            networkRule.checkoutInit(
                bodyPart("adaptive_pricing[allowed]", "false"),
                responseFactory = ::successResponse,
            )
        },
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `configure sends adaptive_pricing allowed true when configured`() = runConfigureScenario(
        configuration = configurationWithPaymentElement().currencySelectorElement(
            CurrencySelectorElement.Configuration(),
        ),
        networkSetup = {
            networkRule.checkoutInit(
                bodyPart("adaptive_pricing[allowed]", "true"),
                responseFactory = ::successResponse,
            )
        },
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `configure parses session id from client secret`() = runConfigureScenario(
        clientSecret = "cs_test_custom_secret_example",
        networkSetup = {
            networkRule.checkoutInit(
                sessionId = "cs_test_custom",
                responseFactory = successResponseFactory { json -> json.put("id", "cs_test_custom") },
            )
        },
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `configure populates state with payment method metadata`() = runConfigureScenario {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        val state = committedState
        assertThat(state).isNotNull()
        assertThat(state!!.paymentMethodMetadata).isNotNull()
    }

    @Test
    fun `configure prefills the default billing address`() = runConfigureScenario(
        configuration = configurationWithPaymentElement().defaults(
            CheckoutElementsController.Configuration.Defaults().billingDetails(
                CheckoutElementsController.Configuration.Defaults.ContactDetails().address(
                    CheckoutElementsController.Address(country = " US ")
                        .city(" San Francisco ")
                        .line1(" 510 Townsend St ")
                        .postalCode(" 94103 ")
                        .state(" CA ")
                )
            )
        ),
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

        val billingAddress = requireNotNull(committedState?.embeddedConfiguration?.defaultBillingDetails?.address)
        assertThat(billingAddress.city).isEqualTo("San Francisco")
        assertThat(billingAddress.country).isEqualTo("US")
        assertThat(billingAddress.line1).isEqualTo("510 Townsend St")
        assertThat(billingAddress.postalCode).isEqualTo("94103")
        assertThat(billingAddress.state).isEqualTo("CA")
    }

    @Test
    fun `configure syncs tax from the initial saved payment method rather than the default billing address`() =
        runConfigureScenario(
            configuration = configurationWithDefaultBillingAddress(),
            initModifier = combine(
                automaticTaxFor("billing"),
                savedCustomerWithBillingAddress(),
            ),
            networkSetup = {
                networkRule.savedPaymentMethodTaxUpdate(
                    responseFactory = successResponseFactory(
                        combine(
                            automaticTaxFor("billing"),
                            savedCustomerWithBillingAddress(),
                            withTotal(6099),
                        ),
                    ),
                )
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(committedSavedPaymentMethodId).isEqualTo("pm_saved_card")
            assertThat(requireNotNull(committedState).checkoutSessionResponse.amount).isEqualTo(6099L)
        }

    @Test
    fun `configure tax reload preserves first selection and keeps null selection empty`() {
        runTaxReloadSelectionScenario(firstSelection = true, removeFirst = false)
        runTaxReloadSelectionScenario(firstSelection = false, removeFirst = false)
    }

    @Test
    fun `configure tax reload falls back to second proposal when first selection is removed`() {
        runTaxReloadSelectionScenario(firstSelection = true, removeFirst = true)
    }

    private fun runTaxReloadSelectionScenario(firstSelection: Boolean, removeFirst: Boolean) = runTest {
        persistSavedSelection("pm_saved_card")
        networkRule.enqueueSuccessfulInit(
            combine(
                automaticTaxFor("billing"),
                { json -> if (firstSelection) savedCustomerWithTwoCards()(json) else json.remove("customer") },
            ),
        )
        networkRule.checkoutUpdate {
            // The next element load proposes the persisted second card instead of the first card.
            persistSavedSelection("pm_second_card")
            successResponseFactory(
                combine(
                    automaticTaxFor("billing"),
                    savedCustomerWithTwoCards(),
                    withTotal(6099),
                    { json ->
                        json.put("customer_email", "second@example.com")
                        if (removeFirst) json.getJSONObject("customer").getJSONArray("payment_methods").remove(0)
                    },
                ),
            )(it)
        }
        val setup = createControllerSetup(SavedStateHandle(), DEFAULT_INTEGRATION_NAME)
        val configuration = configurationWithDefaultBillingAddress(email = "collected@example.com")
        assertThat(setup.controller.configure(DEFAULT_CLIENT_SECRET, configuration))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        val state = requireNotNull(setup.stateHolder.state)
        val expectedId = when {
            !firstSelection -> null
            removeFirst -> "pm_second_card"
            else -> "pm_saved_card"
        }
        assertThat((state.paymentSelection as? PaymentSelection.Saved)?.paymentMethod?.id).isEqualTo(expectedId)
        assertThat(state.checkoutSessionResponse.amount).isEqualTo(6099L)
        assertThat((state.paymentMethodMetadata?.stripeIntent as? PaymentIntent)?.amount).isEqualTo(6099L)
        val expectedCustomerIds = if (removeFirst) {
            listOf("pm_second_card")
        } else {
            listOf("pm_saved_card", "pm_second_card")
        }
        assertThat(setup.customerStateHolder.customer.value?.paymentMethods?.map { it.id })
            .containsExactlyElementsIn(expectedCustomerIds)
        assertThat(state.temporarySelection).isNull()
        assertThat(state.previousNewSelections.isEmpty).isTrue()
        assertThat(state.savedPaymentMethodSelectionState).isEqualTo(SavedPaymentMethodSelectionState.Idle)
        assertThat(state.linkEagerPresentationSuppressed).isFalse()
        assertThat(state.collectedDetails.email).isEqualTo("collected@example.com")
        assertThat(state.checkoutSessionResponse.fixedEmail).isEqualTo("second@example.com")
    }

    @Test
    fun `configure does not emit session when the saved payment method tax update fails`() =
        runConfigureScenario(
            initModifier = combine(
                automaticTaxFor("billing"),
                savedCustomerWithBillingAddress(),
            ),
            networkSetup = {
                networkRule.savedPaymentMethodTaxUpdate { response ->
                    response.setResponseCode(400)
                    response.setBody("""{"error":{"message":"Invalid tax region"}}""")
                }
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            assertThat(controller.session.value).isNull()
            assertThat(committedState).isNull()
        }

    @Test
    fun `configure syncs tax with the persisted saved payment method rather than the first`() {
        persistSavedSelection("pm_second_card")
        runConfigureScenario(
            initModifier = combine(
                automaticTaxFor("billing"),
                savedCustomerWithTwoCards(),
            ),
            networkSetup = {
                networkRule.checkoutUpdate(
                    bodyPart("tax_region[country]", "US"),
                    bodyPart("tax_region[city]", "Seattle"),
                    bodyPart("tax_region[state]", "WA"),
                    bodyPart("tax_region[postal_code]", "98109"),
                    bodyPart("tax_region[line1]", "400 Broad St"),
                    responseFactory = successResponseFactory(
                        combine(
                            automaticTaxFor("billing"),
                            savedCustomerWithTwoCards(),
                        ),
                    ),
                )
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(committedSavedPaymentMethodId).isEqualTo("pm_second_card")
        }
    }

    @Test
    fun `configure preselects the newly saved card instead of the previous Link preference`() {
        val prefsFactory = DefaultPrefsRepository.Factory(applicationContext, EmptyCoroutineContext)
        val customerId = "cus_saved_customer"
        prefsFactory.create(customerId).setSavedSelection(SavedSelection.Link)
        prefsFactory.create(null).setSavedSelection(SavedSelection.Link)

        runConfigureScenario(
            initModifier = combine(::linkEnabledWithoutCustomerEmail, savedCustomerWithBillingAddress()),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedState?.paymentSelection).isInstanceOf(PaymentSelection.Link::class.java)
        }

        val savedCardJson = savedCardPaymentMethodJson().apply {
            put("id", "pm_visa_5556")
            put("customer", customerId)
            getJSONObject("card").put("last4", "5556")
        }
        val savedCard = requireNotNull(PaymentMethod.fromJson(savedCardJson))
        ConfirmationSaver(prefsFactory).save(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(paymentMethod = savedCard),
            confirmationOption = PaymentMethodConfirmationOption.New(
                createParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
                optionsParams = null,
                extraParams = null,
                shouldSave = true,
            ),
            alwaysSave = false,
        )

        runConfigureScenario(
            initModifier = combine(
                ::linkEnabledWithoutCustomerEmail,
                { json ->
                    json.getJSONObject("saved_payment_method_options").put("payment_method_save", "enabled")
                    json.put("customer", savedCustomerJson(paymentMethod = savedCardJson))
                },
            ),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            val selection = committedState?.paymentSelection as? PaymentSelection.Saved
            assertThat(selection?.paymentMethod?.id).isEqualTo(savedCard.id)
            assertThat(selection?.paymentMethod?.card?.last4).isEqualTo("5556")
            assertThat(
                prefsFactory.create(null).getSavedSelection(isGooglePayAvailable = false, isLinkAvailable = true)
            ).isEqualTo(SavedSelection.Link)
        }
    }

    @Test
    fun `configure does not use another customer's payment preference`() {
        val prefsFactory = DefaultPrefsRepository.Factory(applicationContext, EmptyCoroutineContext)
        prefsFactory.create("cus_other_customer").setSavedSelection(SavedSelection.Link)
        prefsFactory.create(null).setSavedSelection(SavedSelection.Link)

        runConfigureScenario(
            initModifier = combine(::linkEnabledWithoutCustomerEmail, savedCustomerWithBillingAddress()),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedSavedPaymentMethodId).isEqualTo("pm_saved_card")
        }
    }

    @Test
    fun `configure without a customer uses the guest payment preference`() {
        DefaultPrefsRepository(applicationContext, null, EmptyCoroutineContext)
            .setSavedSelection(SavedSelection.Link)

        runConfigureScenario(initModifier = ::linkEnabledWithoutCustomerEmail) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedState?.paymentSelection).isInstanceOf(PaymentSelection.Link::class.java)
        }
    }

    @Test
    fun `configure sends the default billing address when the initial selection is not a saved payment method`() =
        runConfigureScenario(
            configuration = configurationWithDefaultBillingAddress(),
            // Billing-tax filtering drops a saved payment method without a billing address, so the
            // initial selection is not a saved payment method.
            initModifier = combine(
                automaticTaxFor("billing"),
                savedCustomerWithoutBillingAddress(),
            ),
            networkSetup = {
                networkRule.defaultBillingAddressTaxUpdate(
                    responseFactory = successResponseFactory(
                        combine(
                            automaticTaxFor("billing"),
                            savedCustomerWithoutBillingAddress(),
                        ),
                    ),
                )
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(requireNotNull(committedState).paymentSelection)
                .isNotInstanceOf(PaymentSelection.Saved::class.java)
        }

    @Test
    fun `configure keeps a valid default shipping address in session when SAE is configured`() =
        runConfigureScenario(
            configuration = configurationWithPaymentElement()
                .shippingAddressElement(ShippingAddressElement.Configuration())
                .defaults(
                    CheckoutElementsController.Configuration.Defaults().shippingDetails(
                        CheckoutElementsController.Configuration.Defaults.ContactDetails()
                            .name("John Shipping")
                            .address(
                                CheckoutElementsController.Address(country = "US")
                                    .city("San Francisco")
                                    .line1("510 Townsend St")
                                    .postalCode("94103")
                                    .state("CA")
                            )
                    )
                ),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.shippingAddress?.name).isEqualTo("John Shipping")
            assertThat(controller.session.value?.shippingAddress?.address?.country).isEqualTo("US")
            assertThat(committedState?.collectedDetails?.shippingAddress?.country).isEqualTo("US")
        }

    @Test
    fun `configure drops a default shipping address outside allowed countries when SAE is configured`() =
        runConfigureScenario(
            configuration = configurationWithPaymentElement()
                .shippingAddressElement(ShippingAddressElement.Configuration())
                .defaults(
                    CheckoutElementsController.Configuration.Defaults().shippingDetails(
                        CheckoutElementsController.Configuration.Defaults.ContactDetails()
                            .name("John Shipping")
                            .address(CheckoutElementsController.Address(country = "DE"))
                    )
                ),
            initModifier = allowedShippingCountries(listOf("US", "CA")),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.shippingAddress).isNull()
            assertThat(committedState?.collectedDetails?.shippingName).isNull()
            assertThat(committedState?.collectedDetails?.shippingAddress).isNull()
        }

    @Test
    fun `configure keeps a disallowed default shipping address when SAE is not configured`() =
        runConfigureScenario(
            configuration = configurationWithPaymentElement().defaults(
                CheckoutElementsController.Configuration.Defaults().shippingDetails(
                    CheckoutElementsController.Configuration.Defaults.ContactDetails()
                        .name("John Shipping")
                        .address(CheckoutElementsController.Address(country = "DE"))
                )
            ),
            initModifier = allowedShippingCountries(listOf("US", "CA")),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.shippingAddress?.name).isEqualTo("John Shipping")
            assertThat(controller.session.value?.shippingAddress?.address?.country).isEqualTo("DE")
        }

    @Test
    fun `configure sends default billing address when automatic tax targets billing`() = runConfigureScenario(
        configuration = configurationWithDefaultBillingAddress(),
        initModifier = automaticTaxFor("billing"),
        networkSetup = {
            networkRule.defaultBillingAddressTaxUpdate(
                responseFactory = successResponseFactory(automaticTaxFor("billing")),
            )
        },
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `configure does not emit session when the default billing address tax update fails`() =
        runConfigureScenario(
            configuration = configurationWithDefaultBillingAddress(),
            initModifier = automaticTaxFor("billing"),
            networkSetup = {
                networkRule.defaultBillingAddressTaxUpdate { response ->
                    response.setResponseCode(400)
                    response.setBody("""{"error":{"message":"Invalid tax region"}}""")
                }
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            assertThat(controller.session.value).isNull()
            assertThat(committedState).isNull()
        }

    @Test
    fun `configure sends default shipping address for shipping tax despite saved and default billing addresses`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(),
            initModifier = combine(
                automaticTaxFor("shipping"),
                savedCustomerWithBillingAddress(),
            ),
            networkSetup = {
                networkRule.defaultShippingAddressTaxUpdate(
                    responseFactory = successResponseFactory(
                        combine(
                            automaticTaxFor("shipping"),
                            savedCustomerWithBillingAddress(),
                        ),
                    ),
                )
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        }

    @Test
    fun `configure sends partial default shipping address without requiring a complete address`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(
                address = Address(country = "CA").postalCode("M5V 3L9"),
            ),
            initModifier = automaticTaxFor("shipping"),
            networkSetup = {
                networkRule.checkoutUpdate(
                    bodyPart("tax_region[country]", "CA"),
                    bodyPart("tax_region[postal_code]", "M5V 3L9"),
                    not(hasBodyPart("tax_region[city]")),
                    not(hasBodyPart("tax_region[state]")),
                    not(hasBodyPart("tax_region[line1]")),
                    not(hasBodyPart("tax_region[line2]")),
                    responseFactory = successResponseFactory(automaticTaxFor("shipping")),
                )
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        }

    @Test
    fun `configure skips tax update and loads the init session when default shipping has no address`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(
                address = null,
            ),
            initModifier = automaticTaxFor("shipping"),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        }

    @Test
    fun `configure skips tax update and loads the init session when automatic tax is disabled`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(),
            initModifier = combine(
                automaticTaxFor("shipping"),
                { json ->
                    json.getJSONObject("automatic_tax").put("enabled", false)
                    json.getJSONObject("automatic_tax").put("status", "ready")
                },
            ),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        }

    @Test
    fun `configure does not sync shipping tax when SAE filters a disallowed default address`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(
                address = Address(country = "DE"),
            ).shippingAddressElement(ShippingAddressElement.Configuration()),
            initModifier = combine(
                automaticTaxFor("shipping"),
                allowedShippingCountries(listOf("US", "CA")),
            ),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        }

    @Test
    fun `configure skips tax update and loads the init session for an unknown tax address source`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(),
            initModifier = automaticTaxFor("unknown"),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        }

    @Test
    fun `configure uses default billing address for billing tax even with default shipping`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(),
            initModifier = automaticTaxFor("billing"),
            networkSetup = {
                networkRule.defaultBillingAddressTaxUpdate(
                    responseFactory = successResponseFactory(automaticTaxFor("billing")),
                )
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        }

    @Test
    fun `configure does not emit session or state when the default shipping tax update fails`() =
        runConfigureScenario(
            configuration = configurationWithDefaultShippingAddress(),
            initModifier = automaticTaxFor("shipping"),
            networkSetup = {
                networkRule.defaultShippingAddressTaxUpdate { response ->
                    response.setResponseCode(400)
                    response.setBody("""{"error":{"message":"Invalid tax region"}}""")
                }
            },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            assertThat(controller.session.value).isNull()
            assertThat(committedState).isNull()
        }

    @Test
    fun `reconfigure preserves the published session and state when default shipping tax update fails`() =
        runConfigureScenario {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            val beforeSession = requireNotNull(controller.session.value)
            val beforeState = requireNotNull(committedState)
            networkRule.enqueueSuccessfulInit(automaticTaxFor("shipping"))
            networkRule.defaultShippingAddressTaxUpdate { response ->
                response.setResponseCode(400)
                response.setBody("""{"error":{"message":"Invalid tax region"}}""")
            }

            controller.session.test {
                assertThat(awaitItem()).isEqualTo(beforeSession)

                val reconfigureResult = controller.configure(
                    DEFAULT_CLIENT_SECRET,
                    configurationWithDefaultShippingAddress(),
                )

                assertThat(reconfigureResult)
                    .isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
                assertThat(controller.session.value).isEqualTo(beforeSession)
                assertThat(committedState).isEqualTo(beforeState)
                expectNoEvents()
            }
        }

    @Test
    fun `configure seeds the default email locally`() = runConfigureScenario(
        initModifier = { it.remove("customer_email") },
        configuration = configurationWithPaymentElement().defaults(
            CheckoutElementsController.Configuration.Defaults().email("prefill@example.com")
        ),
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.email).isEqualTo("prefill@example.com")
        assertThat(committedState?.embeddedConfiguration?.defaultBillingDetails?.email)
            .isEqualTo("prefill@example.com")
    }

    @Test
    fun `configure does not send an email update when the default email is blank`() = runConfigureScenario(
        configuration = configurationWithPaymentElement().defaults(
            CheckoutElementsController.Configuration.Defaults().email("   ")
        ),
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `configure defaults merchant display name to the checkout session business name`() =
        runConfigureScenario {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedState?.embeddedConfiguration?.merchantDisplayName)
                .isEqualTo(expectedMerchantDisplayName)
        }

    @Test
    fun `configure uses the configured merchant display name over the checkout session business name`() =
        runConfigureScenario(
            configuration = configurationWithPaymentElement().merchantDisplayName("Acme Corp"),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedState?.embeddedConfiguration?.merchantDisplayName)
                .isEqualTo("Acme Corp")
        }

    @Test
    fun `configure propagates embeddedViewDisplaysMandateText from payment element configuration`() =
        runConfigureScenario(
            configuration = CheckoutElementsController.Configuration().paymentElement(
                PaymentElement.Configuration().embeddedViewDisplaysMandateText(false)
            ),
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedState?.embeddedConfiguration?.embeddedViewDisplaysMandateText)
                .isFalse()
        }

    @Test
    fun `configure upgrades Automatic to Full when session requires billing address`() =
        runConfigureScenario(
            configuration = CheckoutElementsController.Configuration().paymentElement(
                PaymentElement.Configuration()
            ),
            initModifier = { json -> json.put("billing_address_collection", "required") },
        ) {
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedState?.embeddedConfiguration?.billingDetailsCollectionConfiguration?.address)
                .isEqualTo(PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full)
        }

    @Test
    fun `configure with a malformed client secret fails without a request`() = runConfigureScenario(
        clientSecret = "cs_test_malformed",
        // No response is enqueued, so NetworkRule fails the test if a request is sent.
        networkSetup = {},
    ) {
        val failure = result as CheckoutElementsController.OperationResult.Failed

        assertThat(failure.error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(failure.displayMessage)
            .isEqualTo(applicationContext.getString(R.string.stripe_something_went_wrong))
        assertThat(controller.session.value).isNull()
    }

    @Test
    fun `configure returns failure when network request fails`() = runConfigureScenario(
        networkSetup = {
            networkRule.checkoutInit { response ->
                response.setResponseCode(500)
                response.setBody("""{"error": {"type": "api_error", "message": "Internal server error"}}""")
            }
        },
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(APIException::class.java)
        assertThat((failure.error as APIException).stripeError?.type).isEqualTo("api_error")
        assertThat(failure.displayMessage).isEqualTo("Internal server error")
    }

    @Test
    @Config(qualifiers = "fr")
    fun `configure returns localized generic display message when server error has no message`() = runConfigureScenario(
        networkSetup = {
            networkRule.checkoutInit { response ->
                response.setResponseCode(500)
                response.setBody("""{"error": {"type": "api_error"}}""")
            }
        },
    ) {
        val failure = result as CheckoutElementsController.OperationResult.Failed

        assertThat(failure.displayMessage).isEqualTo("Un problème est survenu")
    }

    @Test
    fun `configure returns generic display message when server error is malformed`() = runConfigureScenario(
        networkSetup = {
            networkRule.checkoutInit { response ->
                response.setResponseCode(500)
                response.setBody("{}")
            }
        },
    ) {
        val failure = result as CheckoutElementsController.OperationResult.Failed

        assertThat((failure.error as APIException).stripeError?.message)
            .isEqualTo(StripeErrorJsonParser.MALFORMED_RESPONSE_MESSAGE)
        assertThat(failure.displayMessage)
            .isEqualTo(applicationContext.getString(R.string.stripe_something_went_wrong))
    }

    @Test
    fun `configure does not emit session when network request fails`() = runConfigureScenario(
        networkSetup = {
            networkRule.checkoutInit { response ->
                response.setResponseCode(500)
                response.setBody("""{"error": {"message": "Internal server error"}}""")
            }
        },
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(controller.session.value).isNull()
        assertThat(committedState).isNull()
    }

    @Test
    fun `configure returns failure when response has no merchant info`() = runConfigureScenario(
        networkSetup = {
            networkRule.checkoutInit { response ->
                // Required merchant information must be present even when all other fields are valid.
                response.testBodyFromFile("checkout-session-init.json") { json ->
                    json.put("customer_email", "checkout@example.com")
                    json.remove("merchant_info")
                }
            }
        },
    ) {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(committedState).isNull()
    }

    @Test
    fun `session is null before configure`() = runTest {
        val setup = createControllerSetup(SavedStateHandle(), DEFAULT_INTEGRATION_NAME)
        assertThat(setup.controller.session.value).isNull()
        assertThat(setup.stateHolder.state).isNull()
    }

    @Test
    fun `session exposes available express checkout payment methods`() {
        val session = createSession(
            availableExpressButtonTypes = listOf(
                ExpressButtonType.GooglePay(
                    ExpressCheckoutElement.Configuration.GooglePayConfiguration().build()
                ),
                ExpressButtonType.Link,
            ),
        )

        assertThat(session.availableExpressCheckoutPaymentMethods)
            .isEqualTo(
                setOf(
                    ExpressCheckoutElement.PaymentMethod.GooglePay(),
                    ExpressCheckoutElement.PaymentMethod.Link(),
                )
            )
    }

    @Test
    fun `session is restored from savedStateHandle after recreation`() = runTest {
        networkRule.defaultInit()
        val savedStateHandle = SavedStateHandle()
        val controller = createController(savedStateHandle)
        assertThat(controller.configure(DEFAULT_CLIENT_SECRET))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

        // Simulate process death: persist the handle and build a new controller from the restored copy.
        val recreated = createController(savedStateHandle.simulateProcessDeath())

        assertThat(recreated.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
    }

    @Test
    fun `state is restored from savedStateHandle after recreation`() = runTest {
        networkRule.defaultInit()
        val savedStateHandle = SavedStateHandle()
        val controller = createController(savedStateHandle)
        assertThat(controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

        // Persisting and restoring the handle simulates the controller being rebuilt after process
        // death: the committed state is read back from the restored namespaced child.
        val recreated = createControllerSetup(
            savedStateHandle.simulateProcessDeath(),
            DEFAULT_INTEGRATION_NAME,
        )
        val state = recreated.stateHolder.state
        assertThat(state).isNotNull()
        assertThat(state!!.embeddedConfiguration?.merchantDisplayName)
            .isEqualTo(expectedMerchantDisplayName)
    }

    @Test
    fun `suspended mutation restores the previously committed session`() = runTest {
        networkRule.defaultInit()
        val parent = SavedStateHandle()
        val setup = createControllerSetup(parent, DEFAULT_INTEGRATION_NAME)
        assertThat(setup.controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        val started = Turbine<Unit>()
        val resumed = Turbine<Unit>()
        val release = CompletableDeferred<Unit>()
        val work = async {
            setup.controller.runServerUpdate {
                started.add(Unit)
                release.await()
                resumed.add(Unit)
                Result.success(Unit)
            }
        }
        started.awaitItem()
        testScheduler.runCurrent()
        assertThat(setup.controller.isUpdating.value).isTrue()
        setup.stateHolder.state = requireNotNull(setup.stateHolder.state).copy(
            savedPaymentMethodSelectionState = SavedPaymentMethodSelectionState.Pending("pm_pending"),
        )

        val saved = parent.simulateProcessDeath()
        work.cancelAndJoin()
        setup.controller.destroy()
        val restored = createControllerSetup(saved, DEFAULT_INTEGRATION_NAME)
        assertThat(restored.controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        assertThat(restored.stateHolder.state?.savedPaymentMethodSelectionState)
            .isEqualTo(SavedPaymentMethodSelectionState.Idle)
        restored.controller.isUpdating.test {
            assertThat(awaitItem()).isFalse()
            release.complete(Unit)
            testScheduler.advanceUntilIdle()
            expectNoEvents()
        }
        resumed.expectNoEvents()
        resumed.ensureAllEventsConsumed()
        started.ensureAllEventsConsumed()
    }

    @Test
    fun `suspended same secret configure restores the previously committed session`() =
        runSuspendedConfigureRestoreScenario(configureFirst = true, differentSecret = false)

    @Test
    fun `suspended different secret configure restores no session`() =
        runSuspendedConfigureRestoreScenario(configureFirst = true, differentSecret = true)

    @Test
    fun `suspended first configure restores no session`() =
        runSuspendedConfigureRestoreScenario(configureFirst = false, differentSecret = false)

    private fun runSuspendedConfigureRestoreScenario(
        configureFirst: Boolean,
        differentSecret: Boolean,
    ) = runTest {
        val parent = SavedStateHandle()
        val setup = createControllerSetup(parent, DEFAULT_INTEGRATION_NAME)
        if (configureFirst) {
            networkRule.defaultInit()
            assertThat(setup.controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            setup.stateHolder.state = requireNotNull(setup.stateHolder.state).copy(
                savedPaymentMethodSelectionState = SavedPaymentMethodSelectionState.Pending("pm_pending"),
            )
        }
        val started = Turbine<Unit>()
        val finished = Turbine<Unit>()
        val release = CountDownLatch(1)
        networkRule.checkoutInit(
            sessionId = if (differentSecret) "cs_test_other" else DEFAULT_CHECKOUT_SESSION_ID,
        ) { response ->
            started.add(Unit)
            check(release.await(10, TimeUnit.SECONDS)) { "Timed out releasing configure response" }
            successResponse(response)
        }
        val work = async {
            setup.controller.configure(
                if (differentSecret) "cs_test_other_secret_example" else DEFAULT_CLIENT_SECRET,
                configurationWithPaymentElement(),
            )
            finished.add(Unit)
        }
        try {
            started.awaitItem()
            testScheduler.runCurrent()
            assertThat(setup.controller.isUpdating.value).isTrue()
            val saved = parent.simulateProcessDeath()
            work.cancel()
            setup.controller.destroy()
            val restored = createControllerSetup(saved, DEFAULT_INTEGRATION_NAME)
            if (configureFirst && !differentSecret) {
                assertThat(restored.controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
                assertThat(restored.stateHolder.state?.savedPaymentMethodSelectionState)
                    .isEqualTo(SavedPaymentMethodSelectionState.Idle)
            } else {
                assertThat(restored.controller.session.value).isNull()
                assertThat(restored.stateHolder.state).isNull()
            }
            restored.controller.isUpdating.test {
                assertThat(awaitItem()).isFalse()
                release.countDown()
                work.cancelAndJoin()
                testScheduler.advanceUntilIdle()
                expectNoEvents()
            }
            finished.expectNoEvents()
        } finally {
            release.countDown()
            work.cancelAndJoin()
        }
        started.ensureAllEventsConsumed()
        finished.ensureAllEventsConsumed()
    }

    @Test
    fun `restored open sheet blocks mutations without reporting updating`() = runTest {
        networkRule.defaultInit()
        val parent = SavedStateHandle()
        val setup = createControllerSetup(parent, DEFAULT_INTEGRATION_NAME)
        assertThat(setup.controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        setup.sheetStateHolder.sheetIsOpen = true

        val restored = createControllerSetup(parent.simulateProcessDeath(), DEFAULT_INTEGRATION_NAME)
        assertThat(restored.sheetStateHolder.sheetIsOpen).isTrue()
        restored.controller.isUpdating.test {
            assertThat(awaitItem()).isFalse()
            val result = restored.controller.runServerUpdate { error("Open sheet must block admission") }
            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            assertThat((result as CheckoutElementsController.OperationResult.Failed).error.message)
                .isEqualTo("Cannot mutate checkout session while a payment flow is presented.")
            testScheduler.advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun `session emits for each interaction state write with a selected payment option`() = runTest {
        networkRule.defaultInit()
        val setup = createControllerSetup(SavedStateHandle(), DEFAULT_INTEGRATION_NAME)
        assertThat(setup.controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        setup.stateHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        setup.controller.session.test {
            var previous = requireNotNull(awaitItem())
            suspend fun assertNewSession() {
                val next = requireNotNull(awaitItem())
                assertThat(next).isNotSameInstanceAs(previous)
                assertThat(next.id).isEqualTo(previous.id)
                assertThat(next.paymentOption).isNotNull()
                assertThat(next.paymentOption?.label).isEqualTo(previous.paymentOption?.label)
                assertThat(next.totals).isEqualTo(previous.totals)
                previous = next
            }
            setup.stateHolder.setTemporarySelection("card")
            assertNewSession()
            setup.stateHolder.setPreviousNewSelections(
                Bundle().apply {
                    putParcelable("cashapp", PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION)
                }
            )
            assertNewSession()
            setup.stateHolder.state = requireNotNull(setup.stateHolder.state).copy(
                savedPaymentMethodSelectionState = SavedPaymentMethodSelectionState.Pending("pm_pending"),
            )
            assertNewSession()
            setup.stateHolder.state = requireNotNull(setup.stateHolder.state).copy(
                savedPaymentMethodSelectionState = SavedPaymentMethodSelectionState.Failed("Failed".resolvableString),
            )
            assertNewSession()
            setup.stateHolder.state = requireNotNull(setup.stateHolder.state).copy(
                linkEagerPresentationSuppressed = true,
            )
            assertNewSession()
            expectNoEvents()
        }
    }

    @Test
    fun `configure after destroy fails without a request`() = runTest {
        val controller = createController()
        controller.destroy()

        // No response is enqueued, so NetworkRule fails the test if a request is sent.
        val result = controller.configure(DEFAULT_CLIENT_SECRET)

        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error.message)
            .isEqualTo("Cannot configure checkout session after the controller has been destroyed.")
        assertThat(failure.displayMessage)
            .isEqualTo(applicationContext.getString(R.string.stripe_something_went_wrong))
        assertThat(controller.session.value).isNull()
        assertThat(controller.isUpdating.value).isFalse()
    }

    @Test
    fun `configure after destroy rejects malformed client secret before validation`() = runTest {
        val controller = createController()
        controller.destroy()

        val result = controller.configure("cs_test_malformed")

        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error.message)
            .isEqualTo("Cannot configure checkout session after the controller has been destroyed.")
    }

    @Test
    fun `destroy clears persisted state and rejects background reconfiguration`() = runConfigureScenario {
        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        // Pre-condition: configure committed a non-null state so the clear is observable.
        assertThat(committedState).isNotNull()

        controller.destroy()

        assertThat(committedState).isNull()
        assertThat(controller.session.value).isNull()
        assertThat(savedStateHandle.keys()).doesNotContain(DEFAULT_INTEGRATION_NAME)
        assertThat(createController(savedStateHandle.simulateProcessDeath()).session.value).isNull()

        // The initial configure consumed the only response, so no further requests are allowed.
        val reconfigureResult = fromBackgroundThread { controller.configure(DEFAULT_CLIENT_SECRET) }

        val failure = reconfigureResult as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error.message)
            .isEqualTo("Cannot configure checkout session after the controller has been destroyed.")
        assertThat(committedState).isNull()
        assertThat(controller.session.value).isNull()
        assertThat(savedStateHandle.keys()).doesNotContain(DEFAULT_INTEGRATION_NAME)
    }

    @Test
    fun `clearPaymentOption clears payment option state`() = runMutationScenario(
        paymentSelection = PaymentSelection.GooglePay,
        temporarySelection = "card",
        previousNewSelections = Bundle().apply {
            putParcelable("cashapp", PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION)
        },
    ) {
        controller.session.test {
            assertThat(awaitItem()?.paymentOption).isNotNull()

            assertThat(fromBackgroundThread { controller.clearPaymentOption() })
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(requireNotNull(awaitItem()).paymentOption).isNull()
        }
        val clearedState = committedState()
        assertThat(clearedState.paymentSelection).isNull()
        assertThat(clearedState.temporarySelection).isNull()
        assertThat(clearedState.previousNewSelections.isEmpty).isTrue()
    }

    @Test
    fun `clearPaymentOption resets billing tax region and commits updated totals`() = runMutationScenario(
        initModifier = automaticTaxFor("billing"),
        paymentSelection = PaymentSelection.GooglePay,
    ) {
        assertThat(controller.session.value?.paymentOption).isNotNull()
        networkRule.checkoutUpdate(
            bodyPart("tax_region", ""),
            not(hasBodyPart("tax_region[country]")),
            responseFactory = successResponseFactory(combine(automaticTaxFor("billing"), withTotal(8000))),
        )

        val result = controller.clearPaymentOption()

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.paymentOption).isNull()
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isEqualTo(8000L)
    }

    @Test
    fun `clearPaymentOption preserves selection when billing tax reset fails`() = runMutationScenario(
        initModifier = automaticTaxFor("billing"),
        paymentSelection = PaymentSelection.GooglePay,
    ) {
        val before = controller.session.value
        val stateBefore = committedState()
        assertThat(before?.paymentOption).isNotNull()
        networkRule.checkoutUpdate(bodyPart("tax_region", "")) { response ->
            response.setResponseCode(400)
            response.setBody("""{"error":{"message":"Tax update failed"}}""")
        }

        val result = controller.clearPaymentOption()

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(controller.session.value?.paymentOption?.paymentMethodType)
            .isEqualTo(before?.paymentOption?.paymentMethodType)
        assertThat(controller.session.value?.totals).isEqualTo(before?.totals)
        assertThat(committedState()).isEqualTo(stateBefore)
    }

    @Test
    fun `clear preserves single saved card inventory through updates`() =
        runSavedSelectionClearScenario(savedCustomerWithBillingAddress())

    @Test
    fun `clear preserves multiple saved cards through updates`() =
        runSavedSelectionClearScenario(savedCustomerWithTwoCards())

    @Test
    fun `clear preserves saved SEPA inventory through updates`() =
        runSavedSelectionClearScenario(
            combine(savedCustomerWithSepaDebit(), { json ->
                val methods = JSONArray().put("card").put("sepa_debit")
                json.put("ordered_payment_method_types_and_wallets", methods)
            }),
        )

    private fun runSavedSelectionClearScenario(inventory: (JSONObject) -> Unit) = runTest {
        networkRule.enqueueSuccessfulInit(inventory)
        val savedStateHandle = SavedStateHandle()
        val setup = createControllerSetup(savedStateHandle, DEFAULT_INTEGRATION_NAME)
        val controller = setup.controller
        assertThat(controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        val customer = requireNotNull(setup.savedStateHandle.get<CustomerState>(CustomerStateHolder.SAVED_CUSTOMER))
        assertThat(customer.paymentMethods).isNotEmpty()
        controller.session.test {
            assertThat(requireNotNull(awaitItem()).paymentOption).isNotNull()
            assertThat(controller.clearPaymentOption())
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(requireNotNull(awaitItem()).paymentOption).isNull()
            assertThat(controller.clearPaymentOption())
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            expectNoEvents()
            networkRule.promotionCodeApply("10OFF", responseFactory = successResponseFactory(inventory))
            assertThat(controller.applyPromotionCode("10OFF"))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(controller.session.value?.paymentOption).isNull()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(setup.stateHolder.state?.paymentSelection).isNull()
        assertThat(setup.savedStateHandle.get<CustomerState>(CustomerStateHolder.SAVED_CUSTOMER)?.paymentMethods)
            .isEqualTo(customer.paymentMethods)
        networkRule.enqueueSuccessfulInit(inventory)
        assertThat(controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.paymentOption).isNotNull()
    }

    @Test
    fun `clearPaymentOption returns failure before the session is configured`() = runTest {
        val controller = createController()

        val result = controller.clearPaymentOption()

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error).hasMessageThat()
            .isEqualTo("Cannot mutate checkout session before it is configured.")
    }

    @Test
    fun `clearPaymentOption returns failure and preserves selection when a payment flow is presented`() =
        runMutationScenario(paymentSelection = PaymentSelection.GooglePay, sheetIsOpen = true) {
            val result = controller.clearPaymentOption()

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            val failure = result as CheckoutElementsController.OperationResult.Failed
            assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
            assertThat(failure.error).hasMessageThat()
                .isEqualTo("Cannot mutate checkout session while a payment flow is presented.")
            // The rejected clear leaves the selection intact.
            assertThat(controller.session.value?.paymentOption).isNotNull()
        }

    @Test
    fun `clearPaymentOption waits for an in-flight mutation before clearing the selection`() =
        runMutationScenario(paymentSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION) {
            val holdResponse = CountDownLatch(1)
            networkRule.promotionCodeApply("10OFF") { response ->
                holdResponse.await(10, TimeUnit.SECONDS)
                successResponseFactory().invoke(response)
            }
            val mutation = async { controller.applyPromotionCode("10OFF") }
            testScheduler.advanceUntilIdle()
            val clearPaymentOption = async { controller.clearPaymentOption() }
            testScheduler.advanceUntilIdle()

            assertThat(controller.session.value?.paymentOption).isNotNull()

            holdResponse.countDown()
            assertThat(mutation.await()).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(clearPaymentOption.await())
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(controller.session.value?.paymentOption).isNull()
        }

    @Test
    fun `default integration name is used as the payment element callback identifier`() = runTest {
        val controller = createController()

        assertThat(controller.paymentElementCallbackIdentifier).isEqualTo(DEFAULT_INTEGRATION_NAME)
    }

    @Test
    fun `custom integration name is used as the payment element callback identifier`() = runTest {
        val controller = createController(integrationName = "merchant_checkout")

        assertThat(controller.paymentElementCallbackIdentifier).isEqualTo("merchant_checkout")
    }

    @Test
    fun `integration name keys the controller into its own global callback references entry`() = runTest {
        val callbacks = PaymentElementCallbacks.Builder().build()
        PaymentElementCallbackReferences["merchant_checkout"] = callbacks

        val controller = createController(integrationName = "merchant_checkout")

        assertThat(PaymentElementCallbackReferences[controller.paymentElementCallbackIdentifier])
            .isSameInstanceAs(callbacks)
    }

    @Test
    fun `controllers with different integration names keep separate state on one saved state handle`() =
        runTest {
            networkRule.defaultInit()
            val savedStateHandle = SavedStateHandle()
            val first = createController(savedStateHandle, integrationName = "first")
            val second = createController(savedStateHandle, integrationName = "second")

            assertThat(first.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            // Both controllers share the parent handle, but each persists under its own namespace, so
            // configuring the first leaves the second's state untouched.
            assertThat(first.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
            assertThat(second.session.value).isNull()
        }

    @Test
    fun `state does not leak across process death to a different integration name`() = runTest {
        networkRule.defaultInit()
        val savedStateHandle = SavedStateHandle()
        val controller = createController(savedStateHandle, integrationName = "first")
        assertThat(controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

        // After process death, a controller under a different name starts from empty state.
        val recreated = createController(savedStateHandle.simulateProcessDeath(), integrationName = "second")

        assertThat(recreated.session.value).isNull()
    }

    @Test
    fun `applyPromotionCode sends promotion code and reloads on success`() = runMutationScenario {
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isNotEqualTo(4099L)
        assertThat((committedState().paymentMethodMetadata?.stripeIntent as? PaymentIntent)?.amount)
            .isNotEqualTo(4099L)
        networkRule.promotionCodeApply("10OFF", responseFactory = successResponseFactory(withTotal(4099)))

        val result = fromBackgroundThread { controller.applyPromotionCode("10OFF") }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isEqualTo(4099L)
        assertThat(committedState().checkoutSessionResponse.amount).isEqualTo(4099L)
        assertThat((committedState().paymentMethodMetadata?.stripeIntent as? PaymentIntent)?.amount)
            .isEqualTo(4099L)
    }

    @Test
    fun `applyPromotionCode trims whitespace from promotion code`() = runMutationScenario {
        networkRule.promotionCodeApply("10OFF", responseFactory = successResponseFactory())

        val result = controller.applyPromotionCode("  10OFF  ")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `applyPromotionCode applies without a token when the passive captcha does not mint`() = runMutationScenario(
        initModifier = { json ->
            json.put("flags", JSONObject().put("elements_enable_passive_captcha", true))
            json.put("passive_captcha", JSONObject().put("site_key", "test_site_key"))
        },
    ) {
        assertThat(committedState().checkoutSessionResponse.elementsSession?.passiveCaptchaParams).isNotNull()
        // Robolectric's WebView never mints a token, so the challenge fails or runs out its time
        // limit in virtual time.
        networkRule.promotionCodeApply(
            "10OFF",
            not(hasBodyPart("promotion_code[passive_captcha_token]")),
            responseFactory = successResponseFactory(),
        )

        val result = controller.applyPromotionCode("10OFF")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
    }

    @Test
    fun `applyPromotionCode returns failure and preserves session on error`() = runMutationScenario {
        networkRule.checkoutUpdate { response ->
            response.setResponseCode(400)
            response.setBody("""{"error": {"message": "Invalid promotion code"}}""")
        }
        val before = controller.session.value

        val result = controller.applyPromotionCode("INVALID")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(APIException::class.java)
        assertThat((failure.error as APIException).stripeError?.type).isNull()
        assertThat(failure.displayMessage).isEqualTo("Invalid promotion code")
        assertThat(controller.session.value).isEqualTo(before)
    }

    @Test
    fun `removePromotionCode sends the remove operation on success`() = runMutationScenario {
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isNotEqualTo(8000L)
        networkRule.promotionCodeRemove(
            responseFactory = successResponseFactory(withTotal(8000)),
        )

        val result = fromBackgroundThread { controller.removePromotionCode() }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isEqualTo(8000L)
    }

    @Test
    fun `updateCurrency sends updated_currency and updates session on success`() = runMutationScenario {
        networkRule.checkoutUpdate(
            bodyPart("adaptive_pricing[currency]", "usd"),
            responseFactory = successResponseFactory(withTotal(5099)),
        )

        val result = controller.updateCurrency("usd")

        result.getOrThrow()
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isEqualTo(5099L)
    }

    @Test
    fun `updateCurrency returns failure and preserves session on error`() = runMutationScenario {
        networkRule.checkoutUpdate { response ->
            response.setResponseCode(400)
            response.setBody("""{"error": {"message": "Invalid currency"}}""")
        }
        val before = controller.session.value

        val result = controller.updateCurrency("invalid")

        assertThat(result.isFailure).isTrue()
        assertThat(controller.session.value).isEqualTo(before)
    }

    @Test
    fun `updateEmail stores email locally without a network call`() = runMutationScenario(
        initModifier = { it.remove("customer_email") },
    ) {
        // No checkoutUpdate is enqueued: email is client-only state and reloads from the existing
        // response, so NetworkRule will fail the test if a request is made.
        assertThat(controller.session.value?.email).isNotEqualTo("background@example.com")
        val result = fromBackgroundThread { controller.updateEmail("background@example.com") }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.email).isEqualTo("background@example.com")
        assertThat(committedState().embeddedConfiguration?.defaultBillingDetails?.email)
            .isEqualTo("background@example.com")
        assertThat(
            (
                committedState().paymentMethodMetadata?.integrationMetadata
                    as? IntegrationMetadata.CheckoutSession
                )?.collectedEmail
        ).isEqualTo("background@example.com")
    }

    @Test
    fun `updateEmail clears email when session has no customer email`() = runMutationScenario(
        initModifier = ::linkEnabledWithoutCustomerEmail,
    ) {
        enqueueLinkLookup(email = "local@example.com")
        assertThat(controller.updateEmail("local@example.com"))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(heldLinkAccountEmail()).isEqualTo("local@example.com")
        assertThat(controller.session.value?.email).isEqualTo("local@example.com")
        assertThat(committedState().embeddedConfiguration?.defaultBillingDetails?.email)
            .isEqualTo("local@example.com")

        assertThat(
            (
                committedState().paymentMethodMetadata?.integrationMetadata
                    as? IntegrationMetadata.CheckoutSession
                )?.collectedEmail
        ).isEqualTo("local@example.com")
        val result = controller.updateEmail(null)

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(heldLinkAccountEmail()).isNull()
        assertThat(controller.session.value?.email).isNull()
        assertThat(committedState().embeddedConfiguration?.defaultBillingDetails?.email).isNull()
        assertThat(
            (
                committedState().paymentMethodMetadata?.integrationMetadata
                    as? IntegrationMetadata.CheckoutSession
                )?.collectedEmail
        ).isNull()
    }

    @Test
    fun `updateEmail looks up the new email in Link after the previous email had a Link account`() =
        runMutationScenario(initModifier = ::linkEnabledWithoutCustomerEmail) {
            enqueueLinkLookup(email = "previous@example.com")
            assertThat(controller.updateEmail("previous@example.com"))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(heldLinkAccountEmail()).isEqualTo("previous@example.com")

            enqueueLinkLookup(email = "new@example.com")
            assertThat(controller.updateEmail("new@example.com"))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(heldLinkAccountEmail()).isEqualTo("new@example.com")
        }

    @Test
    fun `updateEmail clears the previous Link account when the new email has no account`() =
        runMutationScenario(initModifier = ::linkEnabledWithoutCustomerEmail) {
            enqueueLinkLookup(email = "previous@example.com")
            assertThat(controller.updateEmail("previous@example.com"))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(heldLinkAccountEmail()).isEqualTo("previous@example.com")

            networkRule.enqueue(
                method("POST"),
                path("/v1/consumers/sessions/lookup"),
                bodyPart("email_address", "new@example.com"),
            ) { response ->
                response.setBody("""{"exists": false}""")
            }
            assertThat(controller.updateEmail("new@example.com"))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(controller.session.value?.email).isEqualTo("new@example.com")
            assertThat(heldLinkAccountEmail()).isNull()
        }

    @Test
    fun `updateEmail preserves the Link account when the trimmed email is unchanged`() =
        runMutationScenario(initModifier = ::linkEnabledWithoutCustomerEmail) {
            enqueueLinkLookup(email = "previous@example.com")
            assertThat(controller.updateEmail("previous@example.com"))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(heldLinkAccountEmail()).isEqualTo("previous@example.com")

            // No lookup is enqueued: the existing account should be reused for the same email.
            assertThat(controller.updateEmail("  previous@example.com  "))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(heldLinkAccountEmail()).isEqualTo("previous@example.com")
        }

    private fun linkEnabledWithoutCustomerEmail(json: JSONObject) {
        json.remove("customer_email")
        json.put(
            "link_settings",
            JSONObject()
                .put("link_mode", "LINK_PAYMENT_METHOD")
                .put("link_brand", "link")
                .put("link_funding_sources", JSONArray().put("CARD"))
                .put("link_supported_payment_methods", JSONArray().put("CARD"))
                .put("link_supported_payment_methods_onboarding_enabled", JSONArray().put("CARD"))
                .put("link_mobile_disable_signup", false)
                .put("link_mobile_use_attestation_endpoints", false)
                .put("link_popup_webview_option", "shared")
        )
    }

    private fun enqueueLinkLookup(email: String) {
        networkRule.enqueue(
            method("POST"),
            path("/v1/consumers/sessions/lookup"),
            bodyPart("email_address", email),
        ) { response ->
            // An existing, unverified Link consumer for the looked-up email
            response.setBody(
                JSONObject()
                    .put("exists", true)
                    .put("publishable_key", "pk_test_link")
                    .put(
                        "consumer_session",
                        JSONObject()
                            .put("client_secret", "pscs_test")
                            .put("email_address", email)
                            .put("redacted_phone_number", "+1********56")
                            .put("redacted_formatted_phone_number", "(***) *** **56")
                            .put("verification_sessions", JSONArray())
                    )
                    .toString()
            )
        }
    }

    @Test
    fun `updateEmail trims whitespace before storing the email`() = runMutationScenario(
        initModifier = { it.remove("customer_email") },
    ) {
        val result = controller.updateEmail("  local@example.com  ")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.email).isEqualTo("local@example.com")
    }

    @Test
    fun `updateEmail returns failure and preserves email when email is invalid`() = runMutationScenario(
        initModifier = ::linkEnabledWithoutCustomerEmail,
    ) {
        enqueueLinkLookup(email = "local@example.com")
        assertThat(controller.updateEmail("local@example.com"))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(heldLinkAccountEmail()).isEqualTo("local@example.com")

        val result = controller.updateEmail("not-an-email")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(failure.error).hasMessageThat()
            .isEqualTo("Email 'not-an-email' is not a valid email address")
        assertThat(failure.displayMessage).isEqualTo("Your email is invalid.")
        assertThat(heldLinkAccountEmail()).isEqualTo("local@example.com")
        assertThat(controller.session.value?.email).isEqualTo("local@example.com")
        assertThat(committedState().embeddedConfiguration?.defaultBillingDetails?.email)
            .isEqualTo("local@example.com")
    }

    @Test
    fun `updateEmail returns failure when email is blank`() = runMutationScenario(
        initModifier = { it.remove("customer_email") },
    ) {
        val result = controller.updateEmail("   ")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(failure.displayMessage).isEqualTo("Your email is invalid.")
        assertThat(controller.session.value?.email).isNull()
    }

    @Test
    fun `updateEmail fails when session has customer_email`() = runMutationScenario(assertLoadingConsumed = true) {
        assertThat(isUpdatingTurbine.awaitItem()).isFalse()
        assertEmailUpdateRejected("local@example.com")
        testScheduler.runCurrent()
    }

    @Test
    fun `updateEmail fails when Customer has email`() = runMutationScenario(
        initModifier = { json ->
            json.remove("customer_email")
            json.put(
                "customer",
                JSONObject()
                    .put("id", "cus_email")
                    .put("email", "customer@example.com")
                    .put("payment_methods", JSONArray()),
            )
        },
    ) {
        assertEmailUpdateRejected("local@example.com")
    }

    @Test
    fun `updateEmail cannot clear server email`() = runMutationScenario {
        assertEmailUpdateRejected(null)
    }

    @Test
    fun `selectSavedPaymentMethod refreshes tax and commits response and selection together`() =
        runMutationScenario(
            initModifier = combine(
                automaticTaxFor("billing"),
                savedCustomerWithBillingAddress(),
            ),
            configureNetworkSetup = ::enqueueInitialSavedPaymentMethodTaxUpdate,
            paymentSelection = PaymentSelection.GooglePay,
            assertLoadingConsumed = true,
        ) {
            val selection = loadedSavedPaymentMethodSelection()
            val before = committedState()
            val requestReceived = CountDownLatch(1)
            val releaseResponse = CountDownLatch(1)
            networkRule.savedPaymentMethodTaxUpdate { response ->
                requestReceived.countDown()
                check(releaseResponse.await(10, TimeUnit.SECONDS)) {
                    "Timed out waiting to release the saved payment method tax response."
                }
                successfulSavedPaymentMethodResponse(response)
            }

            assertThat(isUpdatingTurbine.awaitItem()).isFalse()

            val result = async { controller.selectSavedPaymentMethod(selection) }
            try {
                testScheduler.advanceUntilIdle()

                assertThat(requestReceived.await(10, TimeUnit.SECONDS)).isTrue()
                assertThat(isUpdatingTurbine.awaitItem()).isTrue()
                assertThat(committedState()).isEqualTo(
                    before.copy(
                        savedPaymentMethodSelectionState = SavedPaymentMethodSelectionState.Pending(
                            selection.paymentMethod.id,
                        ),
                    )
                )

                releaseResponse.countDown()
                result.await().getOrThrow()

                assertThat(isUpdatingTurbine.awaitItem()).isFalse()
                val state = committedState()
                assertThat(state.checkoutSessionResponse.livemode).isTrue()
                assertThat(state.paymentSelection).isEqualTo(selection)
                assertThat(state.savedPaymentMethodSelectionState)
                    .isEqualTo(SavedPaymentMethodSelectionState.Idle)
            } finally {
                releaseResponse.countDown()
            }
        }

    @Test
    fun `selectSavedPaymentMethod preserves prior state and records failure when tax update fails`() =
        runMutationScenario(
            initModifier = combine(
                automaticTaxFor("billing"),
                savedCustomerWithBillingAddress(),
            ),
            configureNetworkSetup = ::enqueueInitialSavedPaymentMethodTaxUpdate,
            paymentSelection = PaymentSelection.GooglePay,
        ) {
            networkRule.checkoutUpdate { response ->
                response.setResponseCode(400)
                response.setBody("""{"error":{"message":"Invalid tax region"}}""")
            }
            val before = committedState()
            val selection = loadedSavedPaymentMethodSelection()

            val result = controller.selectSavedPaymentMethod(selection)

            assertThat(result.isFailure).isTrue()
            assertThat(
                committedState().copy(
                    savedPaymentMethodSelectionState = SavedPaymentMethodSelectionState.Idle,
                ),
            ).isEqualTo(before)
            assertThat(committedState().savedPaymentMethodSelectionState).isEqualTo(
                SavedPaymentMethodSelectionState.Failed(
                    R.string.stripe_something_went_wrong.resolvableString,
                ),
            )
        }

    @Test
    fun `selectSavedPaymentMethod skips tax update when automatic tax targets shipping`() =
        runMutationScenario(
            initModifier = combine(
                automaticTaxFor("shipping"),
                savedCustomerWithBillingAddress(),
            ),
            paymentSelection = PaymentSelection.GooglePay,
        ) {
            val selection = loadedSavedPaymentMethodSelection()
            val before = committedState().checkoutSessionResponse
            assertThat(selection.paymentMethod.billingDetails?.address).isNotNull()

            val result = controller.selectSavedPaymentMethod(selection)

            result.getOrThrow()
            val state = committedState()
            assertThat(state.checkoutSessionResponse).isSameInstanceAs(before)
            assertThat(state.paymentSelection).isEqualTo(selection)
        }

    @Test
    fun `updateShippingAddress sends tax_region and stores address when automatic tax targets shipping`() =
        runMutationScenario(initModifier = automaticTaxFor("shipping")) {
            networkRule.checkoutUpdate(
                bodyPart("tax_region[country]", "US"),
                bodyPart("tax_region[city]", "Denver"),
                bodyPart("tax_region[state]", "CO"),
                bodyPart("tax_region[postal_code]", "80202"),
                bodyPart("tax_region[line1]", "123 Main St"),
                bodyPart("tax_region[line2]", "Apt 4"),
                bodyPart("client_secret", DEFAULT_CLIENT_SECRET),
                responseFactory = successResponseFactory(automaticTaxFor("shipping")),
            )

            assertThat(committedState().collectedDetails.shippingAddress).isNull()
            val result = fromBackgroundThread {
                controller.updateShippingAddress(name = "John", address = fullAddress)
            }

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            val state = committedState()
            assertThat(state.collectedDetails.shippingName).isEqualTo("John")
            assertThat(state.collectedDetails.shippingAddress).isEqualTo(fullAddress.build())
        }

    @Test
    fun `updateShippingAddress omits empty fields from tax_region request`() =
        runMutationScenario(initModifier = automaticTaxFor("shipping")) {
            networkRule.checkoutUpdate(
                bodyPart("tax_region[country]", "US"),
                bodyPart("tax_region[postal_code]", "80202"),
                not(hasBodyPart("tax_region[city]")),
                not(hasBodyPart("tax_region[state]")),
                not(hasBodyPart("tax_region[line1]")),
                not(hasBodyPart("tax_region[line2]")),
                responseFactory = successResponseFactory(automaticTaxFor("shipping")),
            )

            val address = Address(country = "US").postalCode("80202")
            val result = controller.updateShippingAddress(name = null, address = address)

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        }

    @Test
    fun `updateShippingAddress stores address without a network call when automatic tax is disabled`() =
        runMutationScenario {
            // No checkoutUpdate is enqueued: with automatic tax off, the address is stored locally
            // and the payment element is reloaded from the existing response, firing no request.
            assertThat(committedState().collectedDetails.shippingAddress).isNull()
            val result = fromBackgroundThread {
                controller.updateShippingAddress(name = "John", address = fullAddress)
            }

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            val state = committedState()
            assertThat(state.collectedDetails.shippingName).isEqualTo("John")
            assertThat(state.collectedDetails.shippingAddress).isEqualTo(fullAddress.build())
        }

    @Test
    fun `updateShippingAddress clears shipping locally when tax is disabled`() =
        runMutationScenario {
            assertThat(controller.updateShippingAddress(name = "John", address = fullAddress))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            assertThat(committedState().collectedDetails.shippingAddress).isNotNull()
            val result = fromBackgroundThread {
                controller.updateShippingAddress(name = "Ignored", address = null)
            }

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            val state = committedState()
            assertThat(state.collectedDetails.shippingName).isNull()
            assertThat(state.collectedDetails.shippingAddress).isNull()
        }

    @Test
    fun `updateShippingAddress resets the tax region when clearing shipping tax`() =
        runMutationScenario(initModifier = automaticTaxFor("shipping")) {
            networkRule.checkoutUpdate(
                bodyPart("tax_region[country]", "US"),
                bodyPart("tax_region[city]", "Denver"),
                bodyPart("tax_region[state]", "CO"),
                bodyPart("tax_region[postal_code]", "80202"),
                bodyPart("tax_region[line1]", "123 Main St"),
                bodyPart("tax_region[line2]", "Apt 4"),
                responseFactory = successResponseFactory(automaticTaxFor("shipping")),
            )
            assertThat(controller.updateShippingAddress(name = "John", address = fullAddress))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(committedState().collectedDetails.shippingAddress).isEqualTo(fullAddress.build())

            networkRule.checkoutUpdate(
                bodyPart("tax_region", ""),
                not(hasBodyPart("tax_region[country]")),
                not(hasBodyPart("tax_region[city]")),
                not(hasBodyPart("tax_region[state]")),
                not(hasBodyPart("tax_region[postal_code]")),
                not(hasBodyPart("tax_region[line1]")),
                not(hasBodyPart("tax_region[line2]")),
                bodyPart("client_secret", DEFAULT_CLIENT_SECRET),
                responseFactory = successResponseFactory(automaticTaxFor("shipping")),
            )
            val result = controller.updateShippingAddress(name = null, address = null)

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            val state = committedState()
            assertThat(state.collectedDetails.shippingName).isNull()
            assertThat(state.collectedDetails.shippingAddress).isNull()
        }

    @Test
    fun `updateShippingAddress keeps details when clearing tax fails`() =
        runMutationScenario(initModifier = automaticTaxFor("shipping")) {
            networkRule.checkoutUpdate(
                bodyPart("tax_region[country]", "US"),
                bodyPart("tax_region[city]", "Denver"),
                bodyPart("tax_region[state]", "CO"),
                bodyPart("tax_region[postal_code]", "80202"),
                bodyPart("tax_region[line1]", "123 Main St"),
                bodyPart("tax_region[line2]", "Apt 4"),
                responseFactory = successResponseFactory(automaticTaxFor("shipping")),
            )
            assertThat(controller.updateShippingAddress(name = "John", address = fullAddress))
                .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            networkRule.checkoutUpdate(
                bodyPart("tax_region", ""),
                not(hasBodyPart("tax_region[country]")),
                not(hasBodyPart("tax_region[city]")),
                not(hasBodyPart("tax_region[state]")),
                not(hasBodyPart("tax_region[postal_code]")),
                not(hasBodyPart("tax_region[line1]")),
                not(hasBodyPart("tax_region[line2]")),
            ) { response ->
                response.setResponseCode(400)
                response.setBody("""{"error": {"message": "Invalid address"}}""")
            }
            val result = controller.updateShippingAddress(name = null, address = null)

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            val state = committedState()
            assertThat(state.collectedDetails.shippingName).isEqualTo("John")
            assertThat(state.collectedDetails.shippingAddress).isEqualTo(fullAddress.build())
        }

    @Test
    fun `updateShippingAddress does not store address on failure`() =
        runMutationScenario(initModifier = automaticTaxFor("shipping")) {
            networkRule.checkoutUpdate { response ->
                response.setResponseCode(400)
                response.setBody("""{"error": {"message": "Invalid address"}}""")
            }

            val result = controller.updateShippingAddress(name = "John", address = fullAddress)

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            val state = committedState()
            assertThat(state.collectedDetails.shippingName).isNull()
            assertThat(state.collectedDetails.shippingAddress).isNull()
        }

    @Test
    fun `updateShippingAddress does not send tax_region when automatic tax targets billing`() =
        runMutationScenario(initModifier = automaticTaxFor("billing")) {
            // Automatic tax targets billing, so a shipping address update stays local: no request.
            val result = controller.updateShippingAddress(name = "John", address = fullAddress)

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            val state = committedState()
            assertThat(state.collectedDetails.shippingName).isEqualTo("John")
            assertThat(state.collectedDetails.shippingAddress).isEqualTo(fullAddress.build())
        }

    @Test
    fun `commitShippingAddress commits caller-provided response and shipping details without another tax request`() =
        runMutationScenario(initModifier = automaticTaxFor("shipping")) {
            val previousResponse = committedState().checkoutSessionResponse
            val response = previousResponse.copy(
                checkoutItems = listOf(CheckoutSessionResponseFactory.checkoutItem(total = 6000L)),
                totalSummary = previousResponse.totalSummary.copy(subtotal = 6000L, total = 6000L),
            )
            val address = fullAddress.build()

            val result = controller.commitShippingAddress(
                name = "John",
                address = address,
                updatedCheckoutSessionResponse = response,
            )

            result.getOrThrow()

            val state = committedState()
            assertThat(state.checkoutSessionResponse).isSameInstanceAs(response)
            assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isEqualTo(6000L)
            assertThat(state.collectedDetails.shippingName).isEqualTo("John")
            assertThat(state.collectedDetails.shippingAddress).isEqualTo(address)
            assertThat(state.paymentMethodMetadata?.shippingDetails?.name).isEqualTo("John")
            assertThat(state.paymentMethodMetadata?.shippingDetails?.address).isEqualTo(
                address.asPaymentSheet()
            )
        }

    @Test
    fun `runServerUpdate refreshes the session after serverUpdate completes`() = runMutationScenario {
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isNotEqualTo(8000L)
        networkRule.checkoutFetch(
            responseFactory = successResponseFactory(withTotal(8000)),
        )

        val merchantContext = CoroutineName("merchant-server-update")
        val result = fromBackgroundThread {
            withContext(merchantContext) {
                val callerDispatcher = currentCoroutineContext()[ContinuationInterceptor]
                controller.runServerUpdate {
                    assertThat(currentCoroutineContext()[ContinuationInterceptor]).isSameInstanceAs(callerDispatcher)
                    assertThat(currentCoroutineContext()[CoroutineName]).isSameInstanceAs(merchantContext)
                    Result.success(Unit)
                }
            }
        }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isEqualTo(8000L)
    }

    @Test
    fun `runServerUpdate returns failure when serverUpdate throws`() = runMutationScenario {
        val before = controller.session.value
        val expected = IllegalStateException("Server error")

        val result = controller.runServerUpdate { throw expected }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error).hasMessageThat().isEqualTo("Server error")
        assertThat(failure.displayMessage)
            .isEqualTo(applicationContext.getString(R.string.stripe_something_went_wrong))
        assertThat(controller.session.value).isEqualTo(before)
    }

    @Test
    fun `runServerUpdate returns failure when serverUpdate fails`() = runMutationScenario {
        val expected = IllegalStateException("Server error")
        val result = controller.runServerUpdate {
            Result.failure(expected)
        }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isSameInstanceAs(expected)
        assertThat(failure.displayMessage)
            .isEqualTo(applicationContext.getString(R.string.stripe_something_went_wrong))
    }

    @Test
    fun `runServerUpdate returns failure when the refresh fails`() = runMutationScenario {
        networkRule.checkoutFetch { response ->
            response.setResponseCode(500)
            response.setBody("""{"error": {"message": "Internal server error"}}""")
        }
        val before = controller.session.value

        val result = controller.runServerUpdate { Result.success(Unit) }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(controller.session.value).isEqualTo(before)
    }

    @Test
    fun `runServerUpdate returns failure when serverUpdate exceeds the timeout`() = runMutationScenario {
        val result = controller.runServerUpdate {
            delay(21_000)
            Result.success(Unit)
        }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(TimeoutCancellationException::class.java)
    }

    @Test
    fun `local updates are rejected after the session completes`() = runMutationScenario(
        initModifier = { it.remove("customer_email") },
        assertLoadingConsumed = true,
    ) {
        assertThat(isUpdatingTurbine.awaitItem()).isFalse()
        commitCompletedSession()
        val before = committedState()

        val shippingResult = controller.updateShippingAddress(name = "Late", address = fullAddress)
        val emailResult = controller.updateEmail("late@example.com")

        assertThat(shippingResult).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(emailResult).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(committedState()).isEqualTo(before)
        testScheduler.runCurrent()
    }

    @Test
    fun `queued local updates are rejected when the session completes before they execute`() = runMutationScenario(
        initModifier = { it.remove("customer_email") },
    ) {
        val releaseOperation = CompletableDeferred<Unit>()
        val operationStarted = Turbine<Unit>()
        val operation = async {
            controller.runServerUpdate {
                operationStarted.add(Unit)
                releaseOperation.await()
                Result.failure(IllegalStateException("Release the lock without reloading the session."))
            }
        }
        operationStarted.awaitItem()

        val shippingUpdate = async { controller.updateShippingAddress(name = "Late", address = fullAddress) }
        val emailUpdate = async { controller.updateEmail("late@example.com") }
        testScheduler.runCurrent()
        assertThat(shippingUpdate.isCompleted).isFalse()
        assertThat(emailUpdate.isCompleted).isFalse()
        assertThat(committedState().checkoutSessionResponse.status).isEqualTo(CheckoutSessionResponse.Status.OPEN)

        // Model confirmation committing the completed state before releasing the coordinator's lock.
        commitCompletedSession()
        val before = committedState()
        releaseOperation.complete(Unit)

        assertThat(operation.await()).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(shippingUpdate.await()).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(emailUpdate.await()).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        assertThat(committedState()).isEqualTo(before)
        operationStarted.ensureAllEventsConsumed()
    }

    @Test
    fun `mutation returns failure before the session is configured`() = runTest {
        val controller = createController()

        val result = controller.applyPromotionCode("10OFF")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error).hasMessageThat()
            .isEqualTo("Cannot mutate checkout session before it is configured.")
    }

    @Test
    fun `mutation returns failure when a payment flow is presented`() = runMutationScenario(
        sheetIsOpen = true
    ) {
        val result = controller.applyPromotionCode("10OFF")

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error).hasMessageThat()
            .isEqualTo("Cannot mutate checkout session while a payment flow is presented.")
    }

    @Test
    fun `runServerUpdate returns failure when a payment flow is presented`() = runMutationScenario(
        sheetIsOpen = true
    ) {
        val result = controller.runServerUpdate { Result.success(Unit) }

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).hasMessageThat()
            .isEqualTo("Cannot mutate checkout session while a payment flow is presented.")
    }

    @Test
    fun `configure returns failure when a payment flow is presented`() = runMutationScenario(
        sheetIsOpen = true
    ) {
        val result = controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement())

        assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        val failure = result as CheckoutElementsController.OperationResult.Failed
        assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.error).hasMessageThat()
            .isEqualTo("Cannot mutate checkout session while a payment flow is presented.")
    }

    @Test
    fun `configure does not open a loading window when a payment flow is presented`() =
        runMutationScenario(sheetIsOpen = true, assertLoadingConsumed = true) {
            // The guard fast-fails before entering the coordinator, so isUpdating never flips true.
            assertThat(isUpdatingTurbine.awaitItem()).isFalse()

            val result = controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement())

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
        }

    @Test
    fun `concurrent mutations are serialized`() =
        runMutationScenario {
            val firstRequest = Turbine<Unit>()
            val secondRequest = Turbine<Unit>()
            val releaseFirstResponse = CountDownLatch(1)
            networkRule.promotionCodeApply("10OFF") { response ->
                firstRequest.add(Unit)
                check(releaseFirstResponse.await(10, TimeUnit.SECONDS)) {
                    "Timed out waiting to release the first mutation response"
                }
                successResponseFactory().invoke(response)
            }
            networkRule.checkoutUpdate(
                bodyPart("adaptive_pricing[currency]", "eur"),
            ) { response ->
                secondRequest.add(Unit)
                successResponseFactory().invoke(response)
            }

            fromBackgroundThread {
                coroutineScope {
                    val first = async { controller.applyPromotionCode("10OFF") }
                    try {
                        firstRequest.awaitItem()
                        val second = async(start = CoroutineStart.UNDISPATCHED) {
                            controller.updateCurrency("eur")
                        }
                        // The undispatched call queues its Main work before this barrier. Once
                        // the barrier runs, the second mutation has reached the coordinator.
                        withContext(Dispatchers.Main) { }
                        assertThat(second.isCompleted).isFalse()
                        secondRequest.expectNoEvents()

                        releaseFirstResponse.countDown()

                        assertThat(first.await())
                            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
                        second.await().getOrThrow()
                        secondRequest.awaitItem()
                    } finally {
                        releaseFirstResponse.countDown()
                    }
                }
            }

            assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
            firstRequest.ensureAllEventsConsumed()
            secondRequest.ensureAllEventsConsumed()
        }

    @Test
    fun `queued mutation uses the preceding mutation's updated response`() =
        runMutationScenario(
            initModifier = { it.remove("customer_email") },
        ) {
            assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isNotEqualTo(4099L)
            val firstRequest = Turbine<Unit>()
            val releaseFirstResponse = CountDownLatch(1)
            networkRule.promotionCodeApply("10OFF") { response ->
                firstRequest.add(Unit)
                check(releaseFirstResponse.await(10, TimeUnit.SECONDS)) {
                    "Timed out waiting to release the first mutation response"
                }
                successResponseFactory(
                    combine(
                        withTotal(4099),
                        { json ->
                            json.remove("customer_email")
                        },
                    ),
                ).invoke(response)
            }

            fromBackgroundThread {
                coroutineScope {
                    val first = async { controller.applyPromotionCode("10OFF") }
                    try {
                        firstRequest.awaitItem()
                        val second = async(start = CoroutineStart.UNDISPATCHED) {
                            controller.updateEmail("local@example.com")
                        }
                        withContext(Dispatchers.Main) { }
                        assertThat(second.isCompleted).isFalse()

                        releaseFirstResponse.countDown()

                        assertThat(first.await())
                            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
                        assertThat(second.await())
                            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
                    } finally {
                        releaseFirstResponse.countDown()
                    }
                }
            }

            assertThat(controller.session.value?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
            assertThat(controller.session.value?.totals?.total?.minorUnitsAmount).isEqualTo(4099L)
            assertThat(controller.session.value?.email).isEqualTo("local@example.com")
            firstRequest.ensureAllEventsConsumed()
        }

    @Test
    fun `configure is serialized behind an in-flight mutation and shares its loading window`() =
        runMutationScenario(assertLoadingConsumed = true) {
            val holdMutation = CountDownLatch(1)
            networkRule.promotionCodeApply("10OFF") { response ->
                holdMutation.await(10, TimeUnit.SECONDS)
                successResponseFactory().invoke(response)
            }
            networkRule.checkoutInit(responseFactory = successResponseFactory())

            assertThat(isUpdatingTurbine.awaitItem()).isFalse()

            val mutation = async { controller.applyPromotionCode("10OFF") }
            val configure = async { controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()) }
            testScheduler.advanceUntilIdle()

            assertThat(isUpdatingTurbine.awaitItem()).isTrue()
            // configure cannot complete while the mutation holds the mutex, proving it is serialized.
            assertThat(configure.isCompleted).isFalse()

            holdMutation.countDown()
            assertThat(mutation.await()).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            assertThat(configure.await()).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)

            // A single loading window spanned both operations, with no flicker to false in between.
            assertThat(isUpdatingTurbine.awaitItem()).isFalse()
        }

    // region allowedShippingCountries validation

    @Test
    fun `updateShippingAddress succeeds when country is in allowedShippingCountries`() =
        runMutationScenario(
            initModifier = combine(allowedShippingCountries(listOf("US", "CA")), automaticTaxFor("shipping")),
        ) {
            networkRule.checkoutUpdate(
                bodyPart("tax_region[country]", "US"),
                bodyPart("client_secret", DEFAULT_CLIENT_SECRET),
                responseFactory = successResponseFactory(
                    combine(allowedShippingCountries(listOf("US", "CA")), automaticTaxFor("shipping")),
                ),
            )

            val result = controller.updateShippingAddress(
                name = null,
                address = Address(country = "US"),
            )

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        }

    @Test
    fun `updateShippingAddress fails with IllegalArgumentException for disallowed country`() =
        runMutationScenario(
            initModifier = allowedShippingCountries(listOf("US", "CA")),
            assertLoadingConsumed = true,
        ) {
            val before = controller.session.value

            // Fast-fail returns before entering the coordinator, so isUpdating never flips true.
            assertThat(isUpdatingTurbine.awaitItem()).isFalse()

            val result = controller.updateShippingAddress(
                name = null,
                address = Address(country = "DE"),
            )

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            val exception = (result as CheckoutElementsController.OperationResult.Failed).error
            assertThat(exception).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(exception).hasMessageThat().isEqualTo(
                "Country code 'DE' is not in allowedShippingCountries"
            )
            assertThat(controller.session.value).isEqualTo(before)
        }

    @Test
    fun `updateShippingAddress succeeds when allowedShippingCountries is null`() =
        runMutationScenario {
            // No allowlist set, so any country passes.
            val result = controller.updateShippingAddress(
                name = null,
                address = Address(country = "DE"),
            )

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        }

    @Test
    fun `updateShippingAddress fails for all countries when allowedShippingCountries is empty`() =
        runMutationScenario(initModifier = allowedShippingCountries(emptyList())) {
            val before = controller.session.value

            val result = controller.updateShippingAddress(
                name = null,
                address = Address(country = "US"),
            )

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            val exception = (result as CheckoutElementsController.OperationResult.Failed).error
            assertThat(exception).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(exception).hasMessageThat().isEqualTo(
                "Country code 'US' is not in allowedShippingCountries"
            )
            assertThat(controller.session.value).isEqualTo(before)
        }

    // endregion

    private suspend fun MutationScenario.assertEmailUpdateRejected(email: String?) {
        val before = committedState()
        val sessionBefore = controller.session.value

        controller.session.test {
            assertThat(awaitItem()).isEqualTo(sessionBefore)

            val result = controller.updateEmail(email)

            assertThat(result).isInstanceOf(CheckoutElementsController.OperationResult.Failed::class.java)
            val error = (result as CheckoutElementsController.OperationResult.Failed).error
            assertThat(error).isInstanceOf(IllegalStateException::class.java)
            assertThat(error).hasMessageThat().isEqualTo(
                "Email cannot be set locally when the Checkout Session was created with " +
                    "customer_email or a Customer with an email."
            )
            assertThat(committedState()).isSameInstanceAs(before)
            expectNoEvents()
        }
    }

    private suspend fun <T> fromBackgroundThread(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        // A test dispatcher alone does not move the caller off Robolectric's main thread.
        assertThat(Thread.currentThread()).isNotSameInstanceAs(Looper.getMainLooper().thread)
        block()
    }

    private fun NetworkRule.enqueueSuccessfulInit(
        jsonModifier: (JSONObject) -> Unit = {},
    ) {
        checkoutInit(responseFactory = successResponseFactory(jsonModifier))
    }

    private fun NetworkRule.defaultInit() {
        enqueueSuccessfulInit()
    }

    // Configure syncs tax for the initially selected saved payment method before mutation tests run.
    private fun enqueueInitialSavedPaymentMethodTaxUpdate() {
        networkRule.savedPaymentMethodTaxUpdate(
            responseFactory = successResponseFactory(
                combine(
                    automaticTaxFor("billing"),
                    savedCustomerWithBillingAddress(),
                ),
            ),
        )
    }

    private fun NetworkRule.taxRegionUpdate(responseFactory: (MockResponse) -> Unit) {
        checkoutUpdate(
            bodyPart("tax_region[country]", "US"),
            bodyPart("tax_region[city]", "San Francisco"),
            bodyPart("tax_region[state]", "CA"),
            bodyPart("tax_region[postal_code]", "94111"),
            bodyPart("tax_region[line1]", "1234 Main Street"),
            bodyPart("client_secret", DEFAULT_CLIENT_SECRET),
            responseFactory = responseFactory,
        )
    }

    private fun NetworkRule.savedPaymentMethodTaxUpdate(
        responseFactory: (MockResponse) -> Unit,
    ) {
        taxRegionUpdate(responseFactory)
    }

    private fun NetworkRule.defaultBillingAddressTaxUpdate(responseFactory: (MockResponse) -> Unit) {
        checkoutUpdate(
            bodyPart("tax_region[country]", "US"),
            bodyPart("tax_region[city]", "San Francisco"),
            bodyPart("tax_region[state]", "CA"),
            bodyPart("tax_region[postal_code]", "94103"),
            bodyPart("tax_region[line1]", "510 Townsend St"),
            bodyPart("tax_region[line2]", "Suite 100"),
            bodyPart("client_secret", DEFAULT_CLIENT_SECRET),
            responseFactory = responseFactory,
        )
    }

    private fun NetworkRule.defaultShippingAddressTaxUpdate(responseFactory: (MockResponse) -> Unit) {
        checkoutUpdate(
            bodyPart("tax_region[country]", "US"),
            bodyPart("tax_region[city]", "Denver"),
            bodyPart("tax_region[state]", "CO"),
            bodyPart("tax_region[postal_code]", "80202"),
            bodyPart("tax_region[line1]", "123 Main St"),
            bodyPart("tax_region[line2]", "Apt 4"),
            bodyPart("client_secret", DEFAULT_CLIENT_SECRET),
            responseFactory = responseFactory,
        )
    }

    // The base fixture omits customer_email. Inject one for standard success paths; a test can
    // remove it in the JSON modifier when exercising an absent session email.
    // Link is disabled so the loader doesn't fire a consumer session lookup that's unrelated to
    // what these tests verify.
    private fun successResponse(response: MockResponse) {
        successResponseFactory().invoke(response)
    }

    // Builds an init-style success response. Because every mutation reloads the payment element,
    // mutation responses must also carry a full elements_session, so the same builder is reused for
    // both `configure` and mutation endpoints. [jsonModifier] tweaks the body per test.
    private fun successResponseFactory(
        jsonModifier: (JSONObject) -> Unit = {},
    ): (MockResponse) -> Unit = { response ->
        response.testBodyFromFile("checkout-session-init.json") { json ->
            json.put("customer_email", "checkout@example.com")
            json.remove("link_settings")
            jsonModifier(json)
        }
    }

    private fun combine(vararg modifiers: (JSONObject) -> Unit): (JSONObject) -> Unit = { json ->
        modifiers.forEach { it(json) }
    }

    // Sets shipping_address_collection.allowed_countries in the session JSON.
    private fun allowedShippingCountries(countries: List<String>): (JSONObject) -> Unit = { json ->
        val countriesArray = JSONArray().apply { countries.forEach { put(it) } }
        json.put(
            "shipping_address_collection",
            JSONObject().put("allowed_countries", countriesArray),
        )
    }

    // Enables automatic tax with the given address source ("shipping" or "billing"), so an address
    // update sends tax_region to the server.
    private fun automaticTaxFor(source: String): (JSONObject) -> Unit = { json ->
        val addressSource = when (source) {
            "shipping", "billing" -> source
            else -> source
        }
        json.put(
            "automatic_tax",
            JSONObject()
                .put("enabled", true)
                .put("status", "ready")
                .put("address_source", addressSource),
        )
        json.getJSONObject("automatic_tax").put("status", "requires_address")
        if (source == "shipping" && !json.has("shipping_address_collection")) {
            allowedShippingCountries(listOf("US", "CA"))(json)
        }
    }

    private fun successfulSavedPaymentMethodResponse(response: MockResponse) {
        successResponseFactory(
            combine(
                automaticTaxFor("billing"),
                savedCustomerWithBillingAddress(),
                { json -> json.put("livemode", true) },
            )
        ).invoke(response)
    }

    private fun configurationWithPaymentElement() = CheckoutElementsController.Configuration()
        .paymentElement(PaymentElement.Configuration())

    private fun configurationWithDefaultBillingAddress(
        email: String? = null,
    ): CheckoutElementsController.Configuration {
        return configurationWithPaymentElement().defaults(
            CheckoutElementsController.Configuration.Defaults().email(email).billingDetails(
                CheckoutElementsController.Configuration.Defaults.ContactDetails().address(
                    CheckoutElementsController.Address(country = "US")
                        .city("San Francisco")
                        .line1("510 Townsend St")
                        .line2("Suite 100")
                        .postalCode("94103")
                        .state("CA")
                )
            )
        )
    }

    private fun configurationWithDefaultShippingAddress(
        address: Address? = fullAddress,
    ): CheckoutElementsController.Configuration {
        val shippingDetails = CheckoutElementsController.Configuration.Defaults.ContactDetails().name("John Shipping")
        address?.let(shippingDetails::address)
        val defaults = CheckoutElementsController.Configuration.Defaults()
            .shippingDetails(shippingDetails)
            .billingDetails(
                CheckoutElementsController.Configuration.Defaults.ContactDetails().address(
                    Address(country = "US")
                        .city("San Francisco")
                        .line1("510 Townsend St")
                        .line2("Suite 100")
                        .postalCode("94103")
                        .state("CA")
                )
            )
        return configurationWithPaymentElement().defaults(defaults)
    }

    private fun savedCustomerWithBillingAddress(): (JSONObject) -> Unit = { json ->
        json.getJSONObject("saved_payment_method_options").put("payment_method_remove", "enabled")
        json.put("customer", savedCustomerJson())
    }

    private fun persistSavedSelection(paymentMethodId: String) {
        DefaultPrefsRepository(
            context = applicationContext,
            customerId = "cus_saved_customer",
            workContext = EmptyCoroutineContext,
        ).setSavedSelection(SavedSelection.PaymentMethod(paymentMethodId))
    }

    private fun savedCustomerWithoutBillingAddress(): (JSONObject) -> Unit = { json ->
        json.getJSONObject("saved_payment_method_options").put("payment_method_remove", "enabled")
        json.put(
            "customer",
            savedCustomerJson(
                paymentMethod = savedCardPaymentMethodJson().apply { remove("billing_details") },
            ),
        )
    }

    private fun savedCustomerWithTwoCards(): (JSONObject) -> Unit = { json ->
        val secondCard = savedCardPaymentMethodJson()
            .put("id", "pm_second_card")
            .put(
                "billing_details",
                JSONObject().put(
                    "address",
                    JSONObject()
                        .put("line1", "400 Broad St")
                        .put("city", "Seattle")
                        .put("state", "WA")
                        .put("postal_code", "98109")
                        .put("country", "US")
                )
            )
        json.getJSONObject("saved_payment_method_options").put("payment_method_remove", "enabled")
        json.put(
            "customer",
            savedCustomerJson().put(
                "payment_methods",
                JSONArray().put(savedCardPaymentMethodJson()).put(secondCard),
            ),
        )
    }

    private fun savedCustomerWithSepaDebit(): (JSONObject) -> Unit = { json ->
        json.getJSONObject("saved_payment_method_options").put("payment_method_remove", "enabled")
        json.put(
            "customer",
            savedCustomerJson(
                paymentMethod = JSONObject(PaymentMethodFixtures.SEPA_DEBIT_JSON.toString()),
            ),
        )
    }

    private fun savedCustomerJson(
        paymentMethod: JSONObject = savedCardPaymentMethodJson(),
    ): JSONObject {
        return JSONObject()
            .put("id", "cus_saved_customer")
            .put("payment_methods", JSONArray().put(paymentMethod))
    }

    private fun savedCardPaymentMethodJson(): JSONObject {
        return JSONObject()
            .put("id", "pm_saved_card")
            .put("object", "payment_method")
            .put("created", 1)
            .put("livemode", false)
            .put("type", "card")
            .put(
                "card",
                JSONObject()
                    .put("brand", "visa")
                    .put("exp_month", 8)
                    .put("exp_year", 2029)
                    .put("last4", "4242")
            )
            .put(
                "billing_details",
                JSONObject().put(
                    "address",
                    JSONObject()
                        .put("line1", "1234 Main Street")
                        .put("city", "San Francisco")
                        .put("state", "CA")
                        .put("postal_code", "94111")
                        .put("country", "US")
                )
            )
    }

    @Suppress("RestrictedApi")
    private fun parentHandleWithState(state: CheckoutElementsControllerState): SavedStateHandle {
        val childHandle = SavedStateHandle(
            mapOf(CheckoutElementsControllerStateHolder.STATE_KEY to state)
        )
        return SavedStateHandle(
            mapOf(DEFAULT_INTEGRATION_NAME to childHandle.savedStateProvider().saveState())
        )
    }

    private fun createController(
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        integrationName: String = DEFAULT_INTEGRATION_NAME,
    ): CheckoutElementsController {
        return destroyControllerRule.track(
            CheckoutElementsController.Builder(
                application = applicationContext,
                savedStateHandle = savedStateHandle,
            ).integrationName(integrationName).build()
        )
    }

    private fun createSession(
        availableExpressButtonTypes: List<ExpressButtonType>,
    ): CheckoutElementsController.Session {
        return CheckoutElementsController.Session(
            id = DEFAULT_CHECKOUT_SESSION_ID,
            businessName = null,
            status = CheckoutElementsController.Session.Status.Open(),
            livemode = false,
            currency = "usd",
            presentmentDetails = null,
            discountAmounts = emptyList(),
            email = null,
            orderSummaryItems = emptyList(),
            minorUnitsAmountDivisor = 100,
            paymentOption = null,
            shippingAddress = null,
            tax = CheckoutElementsController.Session.Tax(CheckoutElementsController.Session.Tax.Status.Ready),
            taxAmounts = emptyList(),
            totals = CheckoutElementsController.Session.Totals(
                subtotal = CheckoutElementsController.Session.Amount("$0.00", 0L),
                taxExclusive = CheckoutElementsController.Session.Amount("$0.00", 0L),
                taxInclusive = CheckoutElementsController.Session.Amount("$0.00", 0L),
                discount = CheckoutElementsController.Session.Amount("$0.00", 0L),
                total = CheckoutElementsController.Session.Amount("$0.00", 0L),
            ),
            currencySelectorOptions = null,
            availableExpressButtonTypes = availableExpressButtonTypes,
        )
    }

    private fun checkoutItemJson(json: JSONObject): JSONObject = json.getJSONArray("items")
        .getJSONObject(0).getJSONObject("one_time_price").getJSONArray("items").getJSONObject(0)

    private fun withTotal(amount: Int): (JSONObject) -> Unit = { json ->
        checkoutItemJson(json).getJSONObject("amount_details").put("total", amount).put("subtotal", amount)
        json.getJSONObject("total_summary").put("total", amount).put("subtotal", amount)
    }

    private fun createControllerSetup(
        savedStateHandle: SavedStateHandle,
        integrationName: String,
    ): ControllerSetup {
        val controllerSavedState = CheckoutElementsControllerSavedState(
            parentHandle = savedStateHandle,
            integrationName = integrationName,
        )
        // SavedStateHandle requires main-thread access, but StateFlow alone does not enforce it.
        // Creating LiveData for the same keys makes Android reject off-main state publication.
        controllerSavedState.handle.getLiveData<CheckoutElementsControllerState>(
            CheckoutElementsControllerStateHolder.STATE_KEY
        )
        controllerSavedState.handle.getLiveData<CustomerState>(CustomerStateHolder.SAVED_CUSTOMER)
        val component = DaggerCheckoutElementsControllerComponent.factory().create(
            application = applicationContext,
            paymentElementCallbackIdentifier = integrationName,
            resultCallback = CheckoutElementsController.ResultCallback {},
            rowSelectionBehavior = PaymentElement.RowSelectionBehavior.default(),
            checkoutElementsControllerSavedState = controllerSavedState,
        )
        val controller = destroyControllerRule.track(component.checkoutElementsController)
        return ControllerSetup(
            controller = controller,
            component = component,
            savedStateHandle = controllerSavedState.handle,
        )
    }

    private class ControllerSetup(
        val controller: CheckoutElementsController,
        val component: CheckoutElementsControllerComponent,
        val savedStateHandle: SavedStateHandle,
    ) {
        val stateHolder get() = component.stateHolder
        val customerStateHolder get() = component.customerStateHolder
        val sheetStateHolder get() = component.sheetStateHolder
    }

    private fun runConfigureScenario(
        clientSecret: String = DEFAULT_CLIENT_SECRET,
        configuration: CheckoutElementsController.Configuration = configurationWithPaymentElement(),
        initModifier: ((JSONObject) -> Unit)? = null,
        networkSetup: (() -> Unit)? = null,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        if (initModifier != null) {
            networkRule.enqueueSuccessfulInit(initModifier)
        } else if (networkSetup == null) {
            networkRule.defaultInit()
        }
        networkSetup?.invoke()
        val savedStateHandle = SavedStateHandle()
        val setup = createControllerSetup(savedStateHandle, DEFAULT_INTEGRATION_NAME)
        val result = setup.controller.configure(clientSecret, configuration)
        block(Scenario(setup.controller, result, savedStateHandle, setup.stateHolder))
    }

    private class Scenario(
        val controller: CheckoutElementsController,
        val result: CheckoutElementsController.OperationResult,
        val savedStateHandle: SavedStateHandle,
        private val stateHolder: CheckoutElementsControllerStateHolder,
    ) {
        val committedState: CheckoutElementsControllerState?
            get() = stateHolder.state

        val committedSavedPaymentMethodId: String?
            get() = (stateHolder.state?.paymentSelection as? PaymentSelection.Saved)?.paymentMethod?.id
    }

    // Configures a controller from a fresh init, seeds the requested scenario state, then hands it
    // to [block] alongside an isUpdating Turbine.
    //
    // Set [assertLoadingConsumed] for tests that verify loading behavior: the block must consume
    // every isUpdating emission and this asserts none are left over. Tests that don't care about
    // loading leave it false, and any unconsumed emissions are ignored.
    private fun runMutationScenario(
        initModifier: (JSONObject) -> Unit = {},
        configureNetworkSetup: () -> Unit = {},
        paymentSelection: PaymentSelection? = null,
        temporarySelection: String? = null,
        previousNewSelections: Bundle = Bundle(),
        sheetIsOpen: Boolean = false,
        assertLoadingConsumed: Boolean = false,
        block: suspend MutationScenario.() -> Unit,
    ) = runTest {
        networkRule.enqueueSuccessfulInit(initModifier)
        configureNetworkSetup()
        val savedStateHandle = SavedStateHandle()
        val setup = createControllerSetup(savedStateHandle, DEFAULT_INTEGRATION_NAME)
        val controller = setup.controller
        assertThat(controller.configure(DEFAULT_CLIENT_SECRET, configurationWithPaymentElement()))
            .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
        paymentSelection?.let(setup.stateHolder::setSelection)
        temporarySelection?.let(setup.stateHolder::setTemporarySelection)
        if (!previousNewSelections.isEmpty) {
            setup.stateHolder.setPreviousNewSelections(previousNewSelections)
        }
        setup.sheetStateHolder.sheetIsOpen = sheetIsOpen

        turbineScope {
            val isUpdatingTurbine = controller.isUpdating.testIn(backgroundScope)
            block(
                MutationScenario(
                    controller = controller,
                    stateHolder = setup.stateHolder,
                    savedStateHandle = setup.savedStateHandle,
                    testScope = this@runTest,
                    isUpdatingTurbine = isUpdatingTurbine,
                )
            )
            if (assertLoadingConsumed) {
                isUpdatingTurbine.ensureAllEventsConsumed()
            } else {
                isUpdatingTurbine.cancelAndIgnoreRemainingEvents()
            }
        }
    }

    private class MutationScenario(
        val controller: CheckoutElementsController,
        private val stateHolder: CheckoutElementsControllerStateHolder,
        private val savedStateHandle: SavedStateHandle,
        private val testScope: TestScope,
        val isUpdatingTurbine: ReceiveTurbine<Boolean>,
    ) : CoroutineScope by testScope {
        val testScheduler: TestCoroutineScheduler get() = testScope.testScheduler

        // Reads the state the controller committed via its state holder, which shares this
        // SavedStateHandle in the production graph.
        fun committedState(): CheckoutElementsControllerState = requireNotNull(stateHolder.state)

        // Commits the session as complete, as CheckoutOperationCoordinator does after a successful confirmation.
        fun commitCompletedSession() {
            val state = committedState()
            stateHolder.state = state.copy(
                checkoutSessionResponse = state.checkoutSessionResponse.copy(
                    status = CheckoutSessionResponse.Status.COMPLETE,
                ),
            )
        }

        // Reads the Link account held across reloads, which shares this SavedStateHandle in the production graph.
        fun heldLinkAccountEmail(): String? = LinkAccountHolder(savedStateHandle).linkAccountInfo.value.account?.email

        fun loadedSavedPaymentMethodSelection(): PaymentSelection.Saved {
            val customerState: CustomerState = requireNotNull(
                savedStateHandle[CustomerStateHolder.SAVED_CUSTOMER]
            )
            val paymentMethod = customerState.paymentMethods.single()
            return PaymentSelection.Saved(paymentMethod)
        }
    }

    private companion object {
        const val DEFAULT_CLIENT_SECRET = "${DEFAULT_CHECKOUT_SESSION_ID}_secret_example"
        const val DEFAULT_INTEGRATION_NAME = "stripe_checkout"

        val fullAddress: Address = Address(country = "US")
            .city("Denver")
            .line1("123 Main St")
            .line2("Apt 4")
            .postalCode("80202")
            .state("CO")
    }
}
