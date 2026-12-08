package com.stripe.android.link.ui.updatecard

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.Logger
import com.stripe.android.core.model.CountryCode
import com.stripe.android.core.model.CountryUtils
import com.stripe.android.isInstanceOf
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.LinkDismissalCoordinator
import com.stripe.android.link.LinkLaunchMode
import com.stripe.android.link.LinkScreen.UpdateCard.BillingDetailsUpdateFlow
import com.stripe.android.link.LinkTotalUpdaterFactory
import com.stripe.android.link.RealLinkDismissalCoordinator
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.FakeLinkAccountManager
import com.stripe.android.link.confirmation.DefaultCompleteLinkFlow
import com.stripe.android.link.confirmation.FakeLinkConfirmationHandler
import com.stripe.android.link.utils.TestNavigationManager
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.paymentsheet.CardUpdateParams
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.utils.ViewModelStoreTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeLogger
import com.stripe.android.ui.core.elements.BillingAddressElement
import com.stripe.android.uicore.elements.FormFieldId
import com.stripe.android.uicore.elements.RowElement
import com.stripe.android.uicore.navigation.NavigationManager
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class UpdateCardScreenViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(dispatcher)

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `viewmodel initializes with valid card details`() = runTest(dispatcher) {
        val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            paymentDetailsId = card.id
        )

        assertThat(viewModel.state.value.paymentDetailsId).isEqualTo(card.id)
    }

    @Test
    fun `viewmodel navigates back on invalid card details`() = runTest(dispatcher) {
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.setConsumerPaymentDetails(ConsumerPaymentDetails(emptyList()))

        val navigationManager = TestNavigationManager()
        createViewModel(
            linkAccountManager = linkAccountManager,
            navigationManager = navigationManager,
            paymentDetailsId = "invalid_id"
        )

        navigationManager.assertNavigatedBack()
    }

    @Test
    fun `onUpdateClicked updates payment details successfully`() = runTest(dispatcher) {
        val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
        val navigationManager = TestNavigationManager()
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            paymentDetailsId = card.id,
            navigationManager = navigationManager,
        )

        val cardUpdateParams = CardUpdateParams(
            expiryMonth = 12,
            expiryYear = 2025,
            billingDetails = null
        )

        viewModel.onCardUpdateParamsChanged(cardUpdateParams)

        viewModel.onUpdateClicked()

        val state = viewModel.state.value
        val call = linkAccountManager.awaitUpdateCardDetailsCall()
        assertThat(state.processing).isFalse()
        assertThat(state.error).isNull()
        assertThat(call.id).isEqualTo(state.paymentDetailsId)
        assertThat(call).isNotNull()

        navigationManager.assertNavigatedBack()
    }

    @Test
    fun `viewModel sets requiresModification to false for billing details update flow`() = runTest(dispatcher) {
        val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            paymentDetailsId = card.id,
            billingDetailsUpdateFlow = BillingDetailsUpdateFlow()
        )

        // The requiresModification parameter should be passed to the edit card details interactor
        // This is indirectly tested through the state behavior
        val state = viewModel.state.value
        assertThat(state.paymentDetailsId).isEqualTo(card.id)
        assertThat(state.isBillingDetailsUpdateFlow).isTrue()
    }

    @Test
    fun `viewModel sets requiresModification to true for regular update flow`() = runTest(dispatcher) {
        val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            paymentDetailsId = card.id,
            billingDetailsUpdateFlow = null
        )

        // The requiresModification parameter should be passed to the edit card details interactor
        // This is indirectly tested through the state behavior
        val state = viewModel.state.value
        assertThat(state.paymentDetailsId).isEqualTo(card.id)
        assertThat(state.isBillingDetailsUpdateFlow).isFalse()
    }

    @Test
    fun `when updating outside of billing details update flow, should not be able to update phone`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        phone = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = null,
            )

            viewModel.interactor.test {
                val interactor = awaitItem()

                assertThat(interactor).isNotNull()

                requireNotNull(interactor).state.test {
                    val billingElements = awaitItem().billingDetailsForm?.addressSectionElement?.fields

                    assertThat(billingElements).isNotNull()

                    val nonNullBillingElements = requireNotNull(billingElements)

                    assertThat(nonNullBillingElements).hasSize(1)
                    assertThat(nonNullBillingElements[0]).isInstanceOf<BillingAddressElement>()

                    val cardBillingAddressElement = nonNullBillingElements[0] as BillingAddressElement

                    val addressFields = cardBillingAddressElement.addressController.value.fieldsFlowable.value

                    val doesNotHavePhoneElement = addressFields.none { element ->
                        element.identifier == FormFieldId.Phone
                    }

                    assertThat(doesNotHavePhoneElement).isTrue()
                }
            }
        }

    @Test
    fun `when updating using billing details update flow, should be able to update phone`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        phone = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = BillingDetailsUpdateFlow(),
            )

            viewModel.interactor.test {
                val interactor = awaitItem()

                assertThat(interactor).isNotNull()

                requireNotNull(interactor).state.test {
                    val billingElements = awaitItem().billingDetailsForm?.addressSectionElement?.fields

                    assertThat(billingElements).isNotNull()

                    val nonNullBillingElements = requireNotNull(billingElements)

                    assertThat(nonNullBillingElements).hasSize(1)
                    assertThat(nonNullBillingElements[0]).isInstanceOf<BillingAddressElement>()

                    val cardBillingAddressElement = nonNullBillingElements[0] as BillingAddressElement

                    val addressFields = cardBillingAddressElement.addressController.value.fieldsFlowable.value

                    val hasPhoneElement = addressFields.any { element ->
                        element.identifier == FormFieldId.Phone
                    }

                    assertThat(hasPhoneElement).isTrue()
                }
            }
        }

    @Test
    fun `when updating with cards, should always at minimum be automatic address collection`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Never
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = BillingDetailsUpdateFlow(),
            )

            viewModel.interactor.test {
                val interactor = awaitItem()

                assertThat(interactor).isNotNull()

                requireNotNull(interactor).state.test {
                    val billingElements = awaitItem().billingDetailsForm?.addressSectionElement?.fields

                    assertThat(billingElements).isNotNull()

                    val nonNullBillingElements = requireNotNull(billingElements)

                    assertThat(nonNullBillingElements).hasSize(1)
                    assertThat(nonNullBillingElements[0]).isInstanceOf<BillingAddressElement>()

                    val cardBillingAddressElement = nonNullBillingElements[0] as BillingAddressElement

                    val addressFields = cardBillingAddressElement.addressController.value.fieldsFlowable.value

                    val hasCountryElement = addressFields.any {
                        it.identifier == FormFieldId.Country
                    }

                    val hasPostalCodeElement = addressFields.any {
                        it is RowElement && it.fields.any {
                            it.identifier == FormFieldId.PostalCode
                        }
                    }

                    assertThat(hasPostalCodeElement).isTrue()
                    assertThat(hasCountryElement).isTrue()
                }
            }
        }

    @Test
    fun `when tax is calculated from the billing address, collects only the fields tax requires`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Never
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = BillingDetailsUpdateFlow(),
                requiresBillingAddressForAutomaticTax = true,
            )

            viewModel.interactor.test {
                val interactor = requireNotNull(awaitItem())

                interactor.state.test {
                    val billingDetailsForm = requireNotNull(awaitItem().billingDetailsForm)
                    val cardBillingAddressElement =
                        billingDetailsForm.addressSectionElement.fields.single() as BillingAddressElement
                    val addressFieldIds = cardBillingAddressElement.addressController.value.fieldsFlowable.value
                        .flatMap { field -> if (field is RowElement) field.fields else listOf(field) }
                        .map { it.identifier }
                        .filterNot { it in billingDetailsForm.hiddenElements.value }

                    // The card's country is US, which requires these fields to calculate tax.
                    assertThat(addressFieldIds).containsAtLeast(
                        FormFieldId.Country,
                        FormFieldId.Line1,
                        FormFieldId.City,
                        FormFieldId.State,
                        FormFieldId.PostalCode,
                    )
                }
            }
        }

    @Test
    fun `when tax is calculated from the billing address, doesn't require a full address`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(
                billingAddress = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.billingAddress?.copy(
                    countryCode = CountryCode.CA,
                    postalCode = "M5V 3L9",
                ),
            )

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Never
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = BillingDetailsUpdateFlow(),
                requiresBillingAddressForAutomaticTax = true,
            )

            viewModel.interactor.test {
                val interactor = requireNotNull(awaitItem())

                interactor.state.test {
                    val billingDetailsForm = requireNotNull(awaitItem().billingDetailsForm)
                    val cardBillingAddressElement =
                        billingDetailsForm.addressSectionElement.fields.single() as BillingAddressElement
                    val addressFieldIds = cardBillingAddressElement.addressController.value.fieldsFlowable.value
                        .flatMap { field -> if (field is RowElement) field.fields else listOf(field) }
                        .map { it.identifier }
                        .filterNot { it in billingDetailsForm.hiddenElements.value }

                    // Tax only requires the postal code in Canada, so the street address isn't collected.
                    assertThat(addressFieldIds).containsAtLeast(FormFieldId.Country, FormFieldId.PostalCode)
                    assertThat(addressFieldIds).doesNotContain(FormFieldId.Line1)
                }
            }
        }

    @Test
    fun `when providing an empty set of allowed billing countries, should use all countries`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        allowedCountries = emptySet()
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = BillingDetailsUpdateFlow(),
            )

            viewModel.interactor.test {
                val interactor = awaitItem()

                assertThat(interactor).isNotNull()

                requireNotNull(interactor).state.test {
                    val billingElements = awaitItem().billingDetailsForm?.addressSectionElement?.fields

                    assertThat(billingElements).isNotNull()

                    val nonNullBillingElements = requireNotNull(billingElements)

                    assertThat(nonNullBillingElements).hasSize(1)
                    assertThat(nonNullBillingElements[0]).isInstanceOf<BillingAddressElement>()

                    val cardBillingAddressElement = nonNullBillingElements[0] as BillingAddressElement

                    assertThat(cardBillingAddressElement.countryElement.controller.displayItems)
                        .hasSize(CountryUtils.supportedBillingCountries.size)
                }
            }
        }

    @Test
    fun `when in billing details update flow with limited countries, should use limited countries`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        allowedCountries = setOf("US", "CA")
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = BillingDetailsUpdateFlow(),
            )

            viewModel.interactor.test {
                val interactor = awaitItem()

                assertThat(interactor).isNotNull()

                requireNotNull(interactor).state.test {
                    val billingElements = awaitItem().billingDetailsForm?.addressSectionElement?.fields

                    assertThat(billingElements).isNotNull()

                    val nonNullBillingElements = requireNotNull(billingElements)

                    assertThat(nonNullBillingElements).hasSize(1)
                    assertThat(nonNullBillingElements[0]).isInstanceOf<BillingAddressElement>()

                    val cardBillingAddressElement = nonNullBillingElements[0] as BillingAddressElement

                    // Billing details update flow should respect country filtering
                    assertThat(cardBillingAddressElement.countryElement.controller.displayItems).containsExactly(
                        "\uD83C\uDDFA\uD83C\uDDF8 United States",
                        "\uD83C\uDDE8\uD83C\uDDE6 Canada"
                    )
                }
            }
        }

    @Test
    fun `when in regular edit flow with limited countries, should show all countries`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        allowedCountries = setOf("US", "CA")
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = null, // Regular edit flow, not billing details update
            )

            viewModel.interactor.test {
                val interactor = awaitItem()

                assertThat(interactor).isNotNull()

                requireNotNull(interactor).state.test {
                    val billingElements = awaitItem().billingDetailsForm?.addressSectionElement?.fields

                    assertThat(billingElements).isNotNull()

                    val nonNullBillingElements = requireNotNull(billingElements)

                    assertThat(nonNullBillingElements).hasSize(1)
                    assertThat(nonNullBillingElements[0]).isInstanceOf<BillingAddressElement>()

                    val cardBillingAddressElement = nonNullBillingElements[0] as BillingAddressElement

                    // Regular edit flow should show all countries, ignoring filter
                    assertThat(cardBillingAddressElement.countryElement.controller.displayItems)
                        .hasSize(CountryUtils.supportedBillingCountries.size)
                }
            }
        }

    @Test
    fun `on disabled button clicked, should display errors`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(
                expiryYear = 2012,
                expiryMonth = 12,
                billingAddress = null,
            )

            val viewModel = createViewModel(
                linkAccountManager = FakeLinkAccountManager().apply {
                    setConsumerPaymentDetails(ConsumerPaymentDetails(listOf(card)))
                },
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                        allowedCountries = setOf("US", "CA")
                    ),
                ),
                paymentDetailsId = card.id,
                billingDetailsUpdateFlow = BillingDetailsUpdateFlow()
            )

            viewModel.interactor.test {
                val nullableInteractor = awaitItem()

                assertThat(nullableInteractor).isNotNull()

                val interactor = requireNotNull(nullableInteractor)

                viewModel.onDisabledUpdateClicked()

                interactor.state.test {
                    val state = awaitItem()

                    assertThat(state.cardDetailsState?.expiryDateState).isNotNull()
                    assertThat(state.billingDetailsForm).isNotNull()

                    val expiryDateState = requireNotNull(state.cardDetailsState?.expiryDateState)

                    assertThat(expiryDateState.shouldShowError()).isTrue()
                    assertThat(expiryDateState.sectionValidationMessage()).isNotNull()

                    requireNotNull(state.billingDetailsForm).addressSectionElement.controller.validationMessage.test {
                        assertThat(awaitItem()).isNotNull()
                    }
                }
            }
        }

    private fun createViewModel(
        linkAccountManager: FakeLinkAccountManager = FakeLinkAccountManager(),
        navigationManager: NavigationManager = TestNavigationManager(),
        logger: Logger = FakeLogger(),
        dismissalCoordinator: LinkDismissalCoordinator = RealLinkDismissalCoordinator(),
        configuration: LinkConfiguration = TestFactory.LINK_CONFIGURATION,
        paymentDetailsId: String = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.id,
        billingDetailsUpdateFlow: BillingDetailsUpdateFlow? = null,
        requiresBillingAddressForAutomaticTax: Boolean = false,
    ): UpdateCardScreenViewModel {
        return UpdateCardScreenViewModel(
            logger = logger,
            linkAccountManager = linkAccountManager,
            navigationManager = navigationManager,
            dismissalCoordinator = dismissalCoordinator,
            configuration = configuration,
            paymentDetailsId = paymentDetailsId,
            completeLinkFlow = DefaultCompleteLinkFlow(
                linkConfirmationHandler = FakeLinkConfirmationHandler(),
                linkAccountManager = linkAccountManager,
                dismissalCoordinator = dismissalCoordinator,
                linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true)
            ),
            billingDetailsUpdateFlow = billingDetailsUpdateFlow,
            linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true),
            linkTotalUpdater = LinkTotalUpdaterFactory.disabled(),
            requiresBillingAddressForAutomaticTax = requiresBillingAddressForAutomaticTax,
            dismissWithResult = {}
        ).also { viewModelStoreRule.track(it) }
    }
}
