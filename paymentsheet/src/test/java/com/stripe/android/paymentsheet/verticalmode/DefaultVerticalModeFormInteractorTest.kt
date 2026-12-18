package com.stripe.android.paymentsheet.verticalmode

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.Turbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.analytics.experiment.FakePrimaryButtonExperiment
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.common.taptoadd.FakeTapToAddHelper
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.isInstanceOf
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodSaveConsentBehavior
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.confirmation.FakeConfirmationHandler
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedFormHelperFactory
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAttemptHolder
import com.stripe.android.paymentelement.embedded.content.EmbeddedConfirmationStateFixtures
import com.stripe.android.paymentelement.embedded.form.EmbeddedFormInteractorFactory
import com.stripe.android.paymentelement.embedded.form.OnClickDelegateOverrideImpl
import com.stripe.android.paymentelement.embedded.sheet.DefaultSheetActivityStateHolder
import com.stripe.android.paymentelement.embedded.sheet.EmbeddedSheetAnalytics
import com.stripe.android.paymentelement.embedded.sheet.SheetBehaviorTestFactory
import com.stripe.android.paymentsheet.FakeCustomerStateHolder
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.addresselement.TestAutocompleteAddressInteractor
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.paymentdatacollection.FormArguments
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountFormArguments
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.utils.errorTest
import com.stripe.android.paymentsheet.verticalmode.VerticalModeFormInteractor.ViewAction
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.ui.core.elements.CardDetailsSectionController
import com.stripe.android.ui.core.elements.SaveForFutureUseElement
import com.stripe.android.ui.core.elements.SetAsDefaultPaymentMethodElement
import com.stripe.android.uicore.elements.EmailElement
import com.stripe.android.uicore.elements.FieldValidationMessage
import com.stripe.android.uicore.elements.FormElement
import com.stripe.android.uicore.elements.FormFieldId
import com.stripe.android.uicore.elements.SectionElement
import com.stripe.android.uicore.elements.SimpleTextElement
import com.stripe.android.uicore.elements.SimpleTextFieldConfig
import com.stripe.android.uicore.elements.SimpleTextFieldController
import com.stripe.android.uicore.utils.stateFlowOf
import com.stripe.android.utils.FakeIsNfcScanningAvailable
import com.stripe.android.utils.FakeLinkConfigurationCoordinator
import com.stripe.android.utils.NullCardAccountRangeRepositoryFactory
import com.stripe.android.utils.shouldAutomaticallyLaunchCardScan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoMoreInteractions
import javax.inject.Provider
import com.stripe.android.uicore.R as UiCoreR

internal class DefaultVerticalModeFormInteractorTest {

    private val closeInteractorRule = CleanupTestRule(DefaultVerticalModeFormInteractor::close)

    private val coroutineScopeCleanupRule = CleanupTestRule<CoroutineScope> { cancel() }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(CoroutineTestRule())
        .around(closeInteractorRule)
        .around(coroutineScopeCleanupRule)

    @Test
    fun `state is updated when processing emits`() = runScenario(selectedPaymentMethodCode = "card") {
        interactor.state.test {
            assertThat(awaitItem().isProcessing).isFalse()

            processingSource.value = true
            assertThat(awaitItem().isProcessing).isTrue()
        }
    }

    @Test
    fun `handleViewAction FieldInteraction calls reportFieldInteraction`() {
        runScenario(
            selectedPaymentMethodCode = "randomTestValue",
        ) {
            interactor.handleViewAction(ViewAction.FieldInteraction)
            assertThat(reportFieldInteractionTurbine.awaitItem()).isEqualTo("randomTestValue")
        }
    }

    @Test
    fun `handleViewAction FormFieldValuesChanged calls onFormFieldValuesChanged`() {
        val expectedFormValues = FormFieldValues(
            fieldValuePairs = emptyMap(),
            userRequestedReuse = PaymentSelection.CustomerRequestedSave.NoRequest,
        )
        runScenario(
            selectedPaymentMethodCode = "randomTestValue",
        ) {
            interactor.handleViewAction(ViewAction.FormFieldValuesChanged(expectedFormValues))
            onFormFieldValuesChangedTurbine.awaitItem().run {
                assertThat(first).isEqualTo(expectedFormValues)
                assertThat(second).isEqualTo("randomTestValue")
            }
        }
    }

    @Test
    fun `SetAsDefault shown when SaveForFutureUseChecked when hasSavedPaymentMethods`() {
        testSetAsDefaultElements(
            hasSavedPaymentMethods = true,
        ) { saveForFutureUseElement, setAsDefaultPaymentMethodElement ->
            assertThat(saveForFutureUseElement).isNotNull()
            assertThat(setAsDefaultPaymentMethodElement).isNotNull()

            val saveForFutureUseController = saveForFutureUseElement!!.controller

            saveForFutureUseController.onValueChange(true)
            assertThat(setAsDefaultPaymentMethodElement!!.shouldShowElementFlow.value).isTrue()
        }
    }

    @Test
    fun `SetAsDefault field default false when SaveForFutureUseChecked when hasSavedPaymentMethods`() {
        testSetAsDefaultElements(
            hasSavedPaymentMethods = true
        ) { saveForFutureUseElement, setAsDefaultPaymentMethodElement ->
            assertThat(saveForFutureUseElement).isNotNull()
            assertThat(setAsDefaultPaymentMethodElement).isNotNull()

            val saveForFutureUseController = saveForFutureUseElement!!.controller
            val setAsDefaultController = setAsDefaultPaymentMethodElement!!.controller

            saveForFutureUseController.onValueChange(true)
            assertThat(setAsDefaultController.fieldValue.value.toBoolean()).isFalse()
        }
    }

    @Test
    fun `SetAsDefault hidden when SaveForFutureUseChecked when not hasSavedPaymentMethods`() {
        testSetAsDefaultElements(
            hasSavedPaymentMethods = false
        ) { saveForFutureUseElement, setAsDefaultPaymentMethodElement ->
            assertThat(saveForFutureUseElement).isNotNull()
            assertThat(setAsDefaultPaymentMethodElement).isNotNull()

            val saveForFutureUseController = saveForFutureUseElement!!.controller

            saveForFutureUseController.onValueChange(true)
            assertThat(setAsDefaultPaymentMethodElement!!.shouldShowElementFlow.value).isFalse()
        }
    }

    @Test
    fun `SetAsDefault field true when SaveForFutureUseChecked when not hasSavedPaymentMethods`() {
        testSetAsDefaultElements(
            hasSavedPaymentMethods = false
        ) { saveForFutureUseElement, setAsDefaultPaymentMethodElement ->
            assertThat(saveForFutureUseElement).isNotNull()
            assertThat(setAsDefaultPaymentMethodElement).isNotNull()

            val saveForFutureUseController = saveForFutureUseElement!!.controller

            saveForFutureUseController.onValueChange(true)
            assertThat(setAsDefaultPaymentMethodElement!!.controller.fieldValue.value.toBoolean()).isTrue()
        }
    }

    @Test
    fun `on validation requested true, form elements should be in validation state`() {
        runScenario(
            selectedPaymentMethodCode = "card",
            formElements = listOf(
                SectionElement.wrap(
                    listOf(
                        SimpleTextElement(
                            FormFieldId.Name,
                            SimpleTextFieldController(
                                textFieldConfig = SimpleTextFieldConfig(
                                    label = resolvableString("")
                                )
                            ),
                        ),
                        EmailElement()
                    )
                )
            ),
        ) {
            interactor.state.test {
                val state = awaitItem()

                val sectionElement = state.formUiElements[0] as SectionElement

                sectionElement.fields.errorTest(formFieldId = FormFieldId.Name, error = null)
                sectionElement.fields.errorTest(formFieldId = FormFieldId.Email, error = null)

                validationRequestedSource.emit(Unit)

                val nextState = awaitItem()

                val nextSectionElement = nextState.formUiElements[0] as SectionElement

                nextSectionElement.fields.errorTest(
                    formFieldId = FormFieldId.Name,
                    error = FieldValidationMessage.Error(UiCoreR.string.stripe_blank_and_required),
                )
                nextSectionElement.fields.errorTest(
                    formFieldId = FormFieldId.Email,
                    error = FieldValidationMessage.Error(UiCoreR.string.stripe_blank_and_required),
                )
            }
        }
    }

    @Test
    fun `automaticallyLaunchCardScan when card form and no create params`() {
        testAutomaticallyLaunchCardScan(
            selectedPaymentMethodCode = "card",
            paymentSelection = null,
        ) { elements ->
            assertThat(elements[0].controller).isInstanceOf<CardDetailsSectionController>()

            val controller = elements[0].controller as CardDetailsSectionController

            assertThat(
                controller.cardDetailsAction?.shouldAutomaticallyLaunchCardScan
            ).isTrue()
        }
    }

    @Test
    fun `do not automaticallyLaunchCardScan when card form and with paymentSelection`() {
        testAutomaticallyLaunchCardScan(
            selectedPaymentMethodCode = "card",
            paymentSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
        ) { elements ->
            assertThat(elements[0].controller).isInstanceOf<CardDetailsSectionController>()

            val controller = elements[0].controller as CardDetailsSectionController

            assertThat(
                controller.cardDetailsAction?.shouldAutomaticallyLaunchCardScan
            ).isFalse()
        }
    }

    @Test
    fun `closing embedded form interactor does not cancel parent scope`() {
        val parentScope = TestScope(UnconfinedTestDispatcher()).also { coroutineScopeCleanupRule.track(it) }
        val interactor = createEmbeddedFormInteractor(viewModelScope = parentScope)

        interactor.close()

        assertThat(parentScope.isActive).isTrue()
    }

    @Test
    fun `linked bank account removes embedded form incentive`() = runTest {
        val incentive = PaymentMethodIncentive(
            identifier = "link_instant_debits",
            displayText = "$5",
        )
        val interactor = createEmbeddedFormInteractor(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf(PaymentMethod.Type.Link.code),
                ),
                linkState = LinkState(
                    configuration = TestFactory.LINK_CONFIGURATION_WITH_INSTANT_DEBITS_ONBOARDING,
                    loginState = LinkState.LoginState.LoggedOut,
                    signupMode = null,
                ),
                isInstantDebitsOnboardingEnabled = true,
                paymentMethodIncentive = incentive,
            ),
            paymentMethodCode = PaymentMethod.Type.Link.code,
        )
        closeInteractorRule.track(interactor)

        interactor.state.test {
            val initialState = awaitItem()
            assertThat(initialState.headerInformation?.promoBadge).isEqualTo("$5")

            initialState.usBankAccountFormArguments.onLinkedBankAccountChanged(
                PaymentMethodFixtures.US_BANK_PAYMENT_SELECTION
            )

            assertThat(awaitItem().headerInformation?.promoBadge).isNull()
        }
    }

    private fun testSetAsDefaultElements(
        hasSavedPaymentMethods: Boolean,
        block: (SaveForFutureUseElement?, SetAsDefaultPaymentMethodElement?) -> Unit
    ) {
        val interactor = createEmbeddedFormInteractor(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                    address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full
                ),
                saveConsent = PaymentMethodSaveConsentBehavior.Enabled,
                hasCustomerConfiguration = true,
                isPaymentMethodSetAsDefaultEnabled = true,
            ),
            hasSavedPaymentMethods = hasSavedPaymentMethods,
        )

        val formElements = interactor.state.value.formUiElements

        val saveForFutureUseElement = formElements.firstOrNull {
            it.identifier == FormFieldId.SaveForFutureUse
        } as? SaveForFutureUseElement
        val setAsDefaultElement = formElements.firstOrNull {
            it.identifier == FormFieldId.SetAsDefaultPaymentMethod
        } as? SetAsDefaultPaymentMethodElement

        block(saveForFutureUseElement, setAsDefaultElement)
    }

    private fun testAutomaticallyLaunchCardScan(
        selectedPaymentMethodCode: String,
        paymentSelection: PaymentSelection?,
        block: (List<FormElement>) -> Unit
    ) {
        val interactor = createEmbeddedFormInteractor(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                openCardScanAutomatically = true,
            ),
            configuration = EmbeddedConfirmationStateFixtures
                .defaultStateWithOpenCardScanAutomatically().configuration,
            paymentSelection = paymentSelection,
            paymentMethodCode = selectedPaymentMethodCode,
        )
        block(interactor.state.value.formUiElements)
    }

    private fun createEmbeddedFormInteractor(
        paymentMethodMetadata: PaymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        configuration: EmbeddedPaymentElement.Configuration =
            EmbeddedConfirmationStateFixtures.defaultState().configuration,
        viewModelScope: CoroutineScope = coroutineScopeCleanupRule.track(TestScope(UnconfinedTestDispatcher())),
        paymentSelection: PaymentSelection? = null,
        paymentMethodCode: String = "card",
        hasSavedPaymentMethods: Boolean = false,
    ): DefaultVerticalModeFormInteractor {
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle())
        selectionHolder.setSelection(paymentSelection)
        val stateHolder = DefaultSheetActivityStateHolder(
            initialPaymentOptionsScreenFactoryProvider = Provider { error("Unexpected payment options reset") },
            sheetBehavior = SheetBehaviorTestFactory.embedded(),
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
            paymentMethodMetadata = paymentMethodMetadata,
            selectionHolder = selectionHolder,
            configuration = configuration.asCommonConfiguration(),
            sheetAction = when (configuration.formSheetAction) {
                EmbeddedPaymentElement.FormSheetAction.Confirm -> SheetAction.Confirm
                EmbeddedPaymentElement.FormSheetAction.Continue -> SheetAction.Continue
            },
            sheetAttemptHolder = SheetAttemptHolder(SavedStateHandle()),
            coroutineScope = coroutineScopeCleanupRule.track(TestScope(UnconfinedTestDispatcher())),
            onClickDelegate = OnClickDelegateOverrideImpl(),
            eventReporter = FakeEventReporter(),
            primaryButtonExperiment = FakePrimaryButtonExperiment(),
            confirmationHandler = FakeConfirmationHandler(),
            tapToAddHelper = FakeTapToAddHelper.noOp(),
            customerStateHolder = FakeCustomerStateHolder(),
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = EmbeddedLaunchMode.Form(
                selectedPaymentMethodCode = paymentMethodCode,
            ),
            embeddedNavigatorProvider = Provider { error("Not expected") },
            savedPaymentMethodConfirmScreenFactoryProvider = Provider { error("Not expected") },
        )
        val formHelperFactory = EmbeddedFormHelperFactory(
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
            embeddedSelectionHolder = selectionHolder,
            cardAccountRangeRepositoryFactory = NullCardAccountRangeRepositoryFactory,
            savedStateHandle = SavedStateHandle(),
            isNfcScanningAvailable = FakeIsNfcScanningAvailable(result = false),
            errorReporter = FakeErrorReporter(),
        )
        return EmbeddedFormInteractorFactory(
            customerStateHolder = FakeCustomerStateHolder(
                paymentMethods = if (hasSavedPaymentMethods) {
                    listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
                } else {
                    emptyList()
                },
            ),
            paymentMethodMetadata = paymentMethodMetadata,
            embeddedSelectionHolder = selectionHolder,
            embeddedFormHelperFactory = formHelperFactory,
            viewModelScope = viewModelScope,
            sheetActivityStateHolder = stateHolder,
            tapToAddHelper = FakeTapToAddHelper.noOp(),
            eventReporter = FakeEventReporter(),
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), FakeEventReporter()),
            autocompleteAddressInteractorFactory = TestAutocompleteAddressInteractor.noOpFactory(),
        ).create(
            paymentMethodCode = paymentMethodCode,
            hasSavedPaymentMethods = hasSavedPaymentMethods,
        )
    }

    private fun runScenario(
        selectedPaymentMethodCode: String,
        formElements: List<FormElement> = emptyList(),
        testBlock: suspend TestParams.() -> Unit,
    ) {
        val formArguments = mock<FormArguments>()
        val usBankAccountArguments = mock<USBankAccountFormArguments>()
        val processing: MutableStateFlow<Boolean> = MutableStateFlow(false)
        val validationRequested = MutableSharedFlow<Unit>()

        val onFormFieldValuesChangedTurbine = Turbine<Pair<FormFieldValues?, String>>()
        val reportFieldInteractionTurbine = Turbine<String>()

        val interactor = DefaultVerticalModeFormInteractor(
            selectedPaymentMethodCode = selectedPaymentMethodCode,
            formArguments = formArguments,
            formElements = formElements,
            onFormFieldValuesChanged = { formValues: FormFieldValues?, selectedPaymentMethodCode: String ->
                onFormFieldValuesChangedTurbine.add(Pair(formValues, selectedPaymentMethodCode))
            },
            usBankAccountArguments = usBankAccountArguments,
            reportFieldInteraction = {
                reportFieldInteractionTurbine.add(it)
            },
            headerInformation = null,
            processing = processing,
            validationRequested = validationRequested,
            coroutineScope = CoroutineScope(UnconfinedTestDispatcher()),
            paymentMethodIncentive = stateFlowOf(null),
            uiContext = UnconfinedTestDispatcher(),
        )
        closeInteractorRule.track(interactor)

        TestParams(
            interactor = interactor,
            processingSource = processing,
            validationRequestedSource = validationRequested,
            onFormFieldValuesChangedTurbine = onFormFieldValuesChangedTurbine,
            reportFieldInteractionTurbine = reportFieldInteractionTurbine,
        ).apply {
            runTest {
                testBlock()
            }
        }

        verifyNoMoreInteractions(formArguments, usBankAccountArguments)
        onFormFieldValuesChangedTurbine.ensureAllEventsConsumed()
        reportFieldInteractionTurbine.ensureAllEventsConsumed()
    }

    private class TestParams(
        val interactor: DefaultVerticalModeFormInteractor,
        val processingSource: MutableStateFlow<Boolean>,
        val validationRequestedSource: MutableSharedFlow<Unit>,
        val onFormFieldValuesChangedTurbine: ReceiveTurbine<Pair<FormFieldValues?, String>>,
        val reportFieldInteractionTurbine: ReceiveTurbine<String>,
    )
}
