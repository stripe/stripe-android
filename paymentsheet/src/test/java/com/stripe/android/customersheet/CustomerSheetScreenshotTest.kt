package com.stripe.android.customersheet

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stripe.android.DefaultCardBrandFilter
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.customersheet.ui.CustomerSheetScreen
import com.stripe.android.lpmfoundations.SupportedPaymentMethodFixtures
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures.DEFAULT_API_CONFIG
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodSaveConsentBehavior
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.lpmfoundations.paymentmethod.UiDefinitionFactory
import com.stripe.android.model.CardBrand
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.AppearanceAPIAdditionsPreview
import com.stripe.android.payments.bankaccount.CollectBankAccountLauncher
import com.stripe.android.payments.financialconnections.FinancialConnectionsAvailability
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.paymentdatacollection.FormArguments
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountFormArguments
import com.stripe.android.paymentsheet.ui.DefaultUpdatePaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.PaymentElementTheme
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.ui.UpdatePaymentMethodInteractor
import com.stripe.android.paymentsheet.utils.FakeUserFacingLogger
import com.stripe.android.paymentsheet.utils.ViewModelStoreOwnerContext
import com.stripe.android.screenshottesting.FontSize
import com.stripe.android.screenshottesting.PaparazziRule
import com.stripe.android.screenshottesting.SystemAppearance
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.LocaleTestRule
import com.stripe.android.testing.SetupIntentFactory
import com.stripe.android.ui.core.cbc.CardBrandChoiceEligibility
import com.stripe.android.uicore.utils.stateFlowOf
import com.stripe.android.utils.NullCardAccountRangeRepositoryFactory
import com.stripe.android.utils.screenshots.PaymentSheetAppearance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.util.Locale

@OptIn(AppearanceAPIAdditionsPreview::class)
internal class CustomerSheetScreenshotTest {
    private val paparazzi = PaparazziRule(
        SystemAppearance.entries,
        listOf(FontSize.DefaultFont),
        listOf(PaymentSheetAppearance.DefaultAppearance),
        boxModifier = Modifier
            .padding(0.dp)
            .fillMaxWidth(),
    )

    private val paparazziWithEveryAppearance = PaparazziRule(
        SystemAppearance.entries,
        FontSize.entries,
        PaymentSheetAppearance.entries,
        boxModifier = Modifier
            .padding(0.dp)
            .fillMaxWidth(),
    )

    private val scopedThemePaparazzi = PaparazziRule(
        SystemAppearance.entries,
        boxModifier = Modifier
            .padding(0.dp)
            .fillMaxWidth(),
        includeStripeTheme = false,
    )

    private val coroutineRule = CoroutineTestRule()

    private val localeRule = LocaleTestRule(Locale.US)

    private val closeInteractorRule = CleanupTestRule(UpdatePaymentMethodInteractor::close)

    private val coroutineScopeCleanupRule = CleanupTestRule<CoroutineScope> { cancel() }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.emptyRuleChain()
        .around(paparazzi)
        .around(paparazziWithEveryAppearance)
        .around(scopedThemePaparazzi)
        .around(localeRule)
        .around(coroutineRule)
        // Must be inside `coroutineRule` so cleanup runs before `Dispatchers.Main` is reset.
        .around(closeInteractorRule)
        .around(coroutineScopeCleanupRule)

    private val usBankAccountFormArguments = USBankAccountFormArguments(
        requiresBillingAddressForAutomaticTax = false,
        showCheckbox = false,
        instantDebits = false,
        incentive = null,
        linkMode = null,
        onBehalfOf = null,
        isCompleteFlow = false,
        primaryButtonIcon = stateFlowOf(PrimaryButtonIcon.None),
        isPaymentFlow = false,
        stripeIntentId = null,
        clientSecret = null,
        verificationMethod = null,
        shippingDetails = null,
        draftPaymentSelection = null,
        hostedSurface = CollectBankAccountLauncher.HOSTED_SURFACE_CUSTOMER_SHEET,
        themeMode = PaymentSheet.ThemeMode.Automatic,
        onMandateTextChanged = { _, _ -> },
        onBankAccountReset = {},
        onLinkedBankAccountChanged = { },
        onUpdatePrimaryButtonState = { },
        onUpdatePrimaryButtonUIState = { },
        onError = { },
        onFormCompleted = { },
        setAsDefaultPaymentMethodEnabled = false,
        financialConnectionsAvailability = FinancialConnectionsAvailability.Full,
        onAnalyticsEvent = { },
        setAsDefaultMatchesSaveForFutureUse = false,
        autocompleteAddressInteractorFactory = null,
        termsDisplay = PaymentSheet.TermsDisplay.AUTOMATIC,
        sellerBusinessName = null,
        forceSetupFutureUseBehavior = false,
        clientAttributionMetadata = PaymentMethodMetadataFixtures.CLIENT_ATTRIBUTION_METADATA,
        apiConfiguration = DEFAULT_API_CONFIG,
    )

    private val selectPaymentMethodViewState = CustomerSheetViewState.SelectPaymentMethod(
        title = null,
        savedPaymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
        paymentSelection = null,
        isProcessing = false,
        isEditing = false,
        showGooglePay = false,
        primaryButtonVisible = false,
        canEdit = true,
        canRemovePaymentMethods = true,
    )

    private val addPaymentMethodViewState by lazy {
        val metadata = PaymentMethodMetadataFactory.create(stripeIntent = SetupIntentFactory.create())
        CustomerSheetViewState.AddPaymentMethod(
            paymentMethodCode = PaymentMethod.Type.Card.code,
            formFieldValues = FormFieldValues(
                userRequestedReuse = PaymentSelection.CustomerRequestedSave.RequestReuse,
            ),
            formElements = PaymentMethodUIResolver(metadata).formElementsForCode(
                code = PaymentMethod.Type.Card.code,
                uiDefinitionFactoryArgumentsFactory = UiDefinitionFactory.Arguments.Factory.Default(
                    coroutineScope = coroutineScopeCleanupRule.track(CoroutineScope(Dispatchers.Unconfined)),
                    cardAccountRangeRepositoryFactory = NullCardAccountRangeRepositoryFactory,
                    linkConfigurationCoordinator = null,
                    onLinkInlineSignupStateChanged = {},
                    autocompleteAddressInteractorFactory = null,
                    linkInlineHandler = null
                )
            ) ?: listOf(),
            formArguments = FormArguments(
                paymentMethodCode = PaymentMethod.Type.Card.code,
                cbcEligibility = CardBrandChoiceEligibility.Ineligible,
                merchantName = "",
                hasIntentToSetup = true,
                paymentMethodSaveConsentBehavior = PaymentMethodSaveConsentBehavior.Legacy,
            ),
            usBankAccountFormArguments = usBankAccountFormArguments,
            supportedPaymentMethods = listOf(
                SupportedPaymentMethodFixtures.card,
                SupportedPaymentMethodFixtures.usBankAccount,
            ),
            enabled = true,
            isProcessing = false,
            errorMessage = null,
            isFirstPaymentMethod = false,
            primaryButtonLabel = "Save".resolvableString,
            primaryButtonEnabled = false,
            customPrimaryButtonUiState = null,
            bankAccountSelection = null,
            draftPaymentSelection = null,
            errorReporter = FakeErrorReporter(),
        )
    }

    @Test
    fun testDefault() {
        paparazzi.snapshot {
            CustomerSheetScreen(
                viewState = selectPaymentMethodViewState,
                paymentMethodNameProvider = { it!!.resolvableString },
                userFacingLogger = FakeUserFacingLogger(),
            )
        }
    }

    @Test
    fun testAlwaysDarkTheme() {
        snapshotWithAppearance(
            PaymentSheet.Appearance(themeMode = PaymentSheet.ThemeMode.AlwaysDark),
        )
    }

    @Test
    fun testAlwaysLightTheme() {
        snapshotWithAppearance(
            PaymentSheet.Appearance(themeMode = PaymentSheet.ThemeMode.AlwaysLight),
        )
    }

    @Test
    fun testAutomaticTheme() {
        snapshotWithAppearance(PaymentSheet.Appearance())
    }

    @Test
    fun testCustomAppearanceTheme() {
        snapshotWithAppearance(PaymentSheetAppearance.CrazyAppearance.appearance)
    }

    @Test
    fun testWithPaymentMethods() {
        paparazzi.snapshot {
            val savedPaymentMethods = List(5) {
                PaymentMethod(
                    id = "pm_123$it",
                    created = null,
                    code = "card",
                    liveMode = false,
                    type = PaymentMethod.Type.Card,
                    card = PaymentMethod.Card(
                        brand = CardBrand.orderedBrands[it],
                        last4 = "424$it",
                    )
                )
            }
            var counter = 0
            CustomerSheetScreen(
                viewState = selectPaymentMethodViewState.copy(
                    title = "Screenshot testing",
                    savedPaymentMethods = savedPaymentMethods,
                    paymentSelection = PaymentSelection.Saved(
                        savedPaymentMethods.first()
                    ),
                    errorMessage = "This is an error message.",
                ),
                paymentMethodNameProvider = {
                    counter++
                    "424$counter".resolvableString
                },
                userFacingLogger = FakeUserFacingLogger(),
            )
        }
    }

    @Test
    fun testEditModeWithPaymentMethods() {
        paparazzi.snapshot {
            val savedPaymentMethods = List(5) {
                PaymentMethod(
                    id = "pm_123$it",
                    created = null,
                    code = "card",
                    liveMode = false,
                    type = PaymentMethod.Type.Card,
                    card = PaymentMethod.Card(
                        brand = CardBrand.orderedBrands[it],
                        last4 = "424$it",
                    )
                )
            }
            var counter = 0
            CustomerSheetScreen(
                selectPaymentMethodViewState.copy(
                    title = "Screenshot testing",
                    savedPaymentMethods = savedPaymentMethods,
                    paymentSelection = PaymentSelection.Saved(
                        savedPaymentMethods.first()
                    ),
                    isEditing = true,
                    showGooglePay = true,
                    errorMessage = "This is an error message.",
                ),
                paymentMethodNameProvider = {
                    counter++
                    "424$counter".resolvableString
                },
                userFacingLogger = FakeUserFacingLogger(),
            )
        }
    }

    @Test
    fun testGooglePay() {
        paparazzi.snapshot {
            CustomerSheetScreen(
                viewState = selectPaymentMethodViewState.copy(
                    title = "Screenshot testing",
                    paymentSelection = PaymentSelection.GooglePay,
                    showGooglePay = true,
                    errorMessage = "This is an error message.",
                ),
                paymentMethodNameProvider = { it!!.resolvableString },
                userFacingLogger = FakeUserFacingLogger(),
            )
        }
    }

    @Test
    fun testSelectUSBankAccount() {
        paparazzi.snapshot {
            CustomerSheetScreen(
                viewState = selectPaymentMethodViewState.copy(
                    title = "Screenshot testing",
                    savedPaymentMethods = listOf(
                        PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                        PaymentMethodFixtures.US_BANK_ACCOUNT,
                    ),
                    paymentSelection = PaymentSelection.Saved(
                        PaymentMethodFixtures.US_BANK_ACCOUNT
                    ),
                    showGooglePay = false,
                    primaryButtonVisible = true,
                    mandateText = "Some mandate text.".resolvableString
                ),
                paymentMethodNameProvider = { it!!.resolvableString },
                userFacingLogger = FakeUserFacingLogger(),
            )
        }
    }

    @Test
    fun testAddCardForm() {
        paparazzi.snapshot {
            ViewModelStoreOwnerContext {
                CustomerSheetScreen(
                    viewState = addPaymentMethodViewState,
                    paymentMethodNameProvider = { it!!.resolvableString },
                    userFacingLogger = FakeUserFacingLogger(),
                )
            }
        }
    }

    @Test
    fun testAddCardFormWithError() {
        paparazzi.snapshot {
            ViewModelStoreOwnerContext {
                CustomerSheetScreen(
                    viewState = addPaymentMethodViewState.copy(
                        errorMessage = resolvableString("Something went wrong!")
                    ),
                    paymentMethodNameProvider = { it!!.resolvableString },
                    userFacingLogger = FakeUserFacingLogger(),
                )
            }
        }
    }

    @Test
    fun testMandateAbovePrimaryButton() {
        paparazzi.snapshot {
            CustomerSheetScreen(
                viewState = addPaymentMethodViewState.copy(
                    paymentMethodCode = PaymentMethod.Type.Card.code,
                    isFirstPaymentMethod = true,
                    primaryButtonEnabled = false,
                    mandateText = "This is a mandate.".resolvableString,
                    showMandateAbovePrimaryButton = true,
                ),
                paymentMethodNameProvider = { it!!.resolvableString },
                userFacingLogger = FakeUserFacingLogger(),
                displayAddForm = false,
            )
        }
    }

    @Test
    fun testMandateBelowPrimaryButton() {
        paparazzi.snapshot {
            CustomerSheetScreen(
                viewState = addPaymentMethodViewState.copy(
                    paymentMethodCode = PaymentMethod.Type.Card.code,
                    isFirstPaymentMethod = true,
                    primaryButtonEnabled = false,
                    mandateText = "This is a mandate.".resolvableString,
                    showMandateAbovePrimaryButton = false,
                ),
                paymentMethodNameProvider = { it!!.resolvableString },
                userFacingLogger = FakeUserFacingLogger(),
                displayAddForm = false,
            )
        }
    }

    @Test
    fun testConfirmCloseDialog() {
        paparazziWithEveryAppearance.snapshot {
            CustomerSheetScreen(
                viewState = addPaymentMethodViewState.copy(
                    paymentMethodCode = PaymentMethod.Type.USBankAccount.code,
                    displayDismissConfirmationModal = true,
                ),
                paymentMethodNameProvider = { it!!.resolvableString },
                userFacingLogger = FakeUserFacingLogger(),
                displayAddForm = false,
            )
        }
    }

    @Test
    fun testUpdatePaymentMethodScreen() {
        paparazzi.snapshot {
            CustomerSheetScreen(
                viewState = createUpdatePaymentMethodViewState(canRemove = true),
                userFacingLogger = FakeUserFacingLogger(),
                paymentMethodNameProvider = { it!!.resolvableString },
            )
        }
    }

    @Test
    fun testUpdatePaymentMethodScreen_withoutRemove() {
        paparazzi.snapshot {
            CustomerSheetScreen(
                viewState = createUpdatePaymentMethodViewState(canRemove = false),
                userFacingLogger = FakeUserFacingLogger(),
                paymentMethodNameProvider = { it!!.resolvableString },
            )
        }
    }

    private fun createUpdatePaymentMethodViewState(
        canRemove: Boolean,
    ): CustomerSheetViewState {
        return CustomerSheetViewState.UpdatePaymentMethod(
            updatePaymentMethodInteractor = DefaultUpdatePaymentMethodInteractor(
                canUpdateCardExpiryAndBillingDetails = false,
                canChangeCbc = true,
                displayableSavedPaymentMethod = PaymentMethodFixtures.displayableCard(),
                removeExecutor = { null },
                updatePaymentMethodExecutor = { paymentMethod, _ -> Result.success(paymentMethod) },
                setDefaultPaymentMethodExecutor = { _ -> Result.success(Unit) },
                canRemove = canRemove,
                cardBrandFilter = DefaultCardBrandFilter,
                addressCollectionMode = AddressCollectionMode.Automatic,
                onBrandChoiceSelected = {},
                // This checkbox is never displayed in CustomerSheet.
                shouldShowSetAsDefaultCheckbox = false,
                isDefaultPaymentMethod = false,
                allowedBillingCountries = emptySet(),
                removeMessage = null,
                onUpdateSuccess = {},
                requiresBillingAddressForAutomaticTax = false,
                autocompleteAddressInteractorFactory = null,
            ).also { closeInteractorRule.track(it) },
        )
    }

    private fun snapshotWithAppearance(appearance: PaymentSheet.Appearance) {
        scopedThemePaparazzi.snapshot {
            PaymentElementTheme(appearance = appearance) {
                Surface(color = MaterialTheme.colors.surface) {
                    CustomerSheetScreen(
                        viewState = selectPaymentMethodViewState,
                        paymentMethodNameProvider = { it!!.resolvableString },
                        userFacingLogger = FakeUserFacingLogger(),
                    )
                }
            }
        }
    }
}
