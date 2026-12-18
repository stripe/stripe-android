package com.stripe.android.paymentelement.embedded.sheet

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.DefaultCardBrandFilter
import com.stripe.android.DefaultCardFundingFilter
import com.stripe.android.common.analytics.experiment.FakePrimaryButtonExperiment
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.common.taptoadd.FakeTapToAddHelper
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.ui.LinkButtonState
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.lpmfoundations.paymentmethod.WalletType
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.PaymentMethodFixtures.toDisplayableSavedPaymentMethod
import com.stripe.android.paymentelement.confirmation.FakeConfirmationHandler
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedFormHelperFactory
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAttemptHolder
import com.stripe.android.paymentelement.embedded.content.EmbeddedConfirmationStateFixtures
import com.stripe.android.paymentelement.embedded.form.EmbeddedFormInteractorFactory
import com.stripe.android.paymentelement.embedded.form.OnClickDelegateOverrideImpl
import com.stripe.android.paymentsheet.FakeCustomerStateHolder
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.addresselement.TestAutocompleteAddressInteractor
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.GooglePayButtonType
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.state.WalletsState
import com.stripe.android.paymentsheet.ui.FakeAddPaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.FakeUpdatePaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.utils.EventReporterProvider
import com.stripe.android.paymentsheet.utils.ViewModelStoreOwnerContext
import com.stripe.android.paymentsheet.verticalmode.FakeManageScreenInteractor
import com.stripe.android.paymentsheet.verticalmode.FakePaymentMethodVerticalLayoutInteractor
import com.stripe.android.paymentsheet.verticalmode.FakeSavedPaymentMethodConfirmInteractor
import com.stripe.android.paymentsheet.verticalmode.ManageScreenInteractor
import com.stripe.android.screenshottesting.PaparazziRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.utils.FakeIsNfcScanningAvailable
import com.stripe.android.utils.FakeLinkConfigurationCoordinator
import com.stripe.android.utils.NullCardAccountRangeRepositoryFactory
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import javax.inject.Provider

internal class EmbeddedNavigatorScreenScreenshotTest {
    @get:Rule
    val paparazziRule = PaparazziRule(
        boxModifier = Modifier.padding(16.dp),
    )

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @Test
    fun displaysManageAll() {
        val cards = listOf(
            createCard("4242"),
            createCard("4000"),
            createCard("0007"),
        ).map { it.toDisplayableSavedPaymentMethod() }
        val screen = EmbeddedNavigator.Screen.ManageAll(
            FakeManageScreenInteractor(
                initialState = ManageScreenInteractor.State(
                    paymentMethods = cards,
                    currentSelection = cards.first(),
                    isEditing = false,
                    canEdit = true,
                    linkBrand = LinkBrand.Link,
                    selectionState = SavedPaymentMethodSelectionState.Idle,
                ),
            ),
        )

        snapshot(screen)
    }

    @Test
    fun displaysManageUpdate() {
        val screen = EmbeddedNavigator.Screen.ManageUpdate(FakeUpdatePaymentMethodInteractor())

        snapshot(
            screen = screen,
            previousScreen = EmbeddedNavigator.Screen.ManageAll(FakeManageScreenInteractor()),
        )
    }

    @Test
    fun displaysForm() {
        val screen = createFormScreen()

        snapshot(
            screen = screen,
            previousScreen = createVerticalPaymentOptionsScreen(),
            walletsState = createWalletsState(),
        )
    }

    @Test
    fun displaysFormWithoutPadlock() {
        snapshot(
            screen = createFormScreen(
                metadata = PaymentMethodMetadataFactory.create(
                    stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(isLiveMode = true),
                ),
                primaryButtonIcon = PrimaryButtonIcon.None,
            ),
            previousScreen = createVerticalPaymentOptionsScreen(),
            walletsState = createWalletsState(),
        )
    }

    @Test
    fun displaysFormWithSecureIcon() {
        snapshot(
            screen = createFormScreen(
                metadata = PaymentMethodMetadataFactory.create(
                    stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(isLiveMode = true),
                ),
                primaryButtonIcon = PrimaryButtonIcon.Secure,
            ),
            previousScreen = createVerticalPaymentOptionsScreen(),
            walletsState = createWalletsState(),
        )
    }

    @Test
    fun displaysSavedPaymentMethodConfirm() {
        val screen = EmbeddedNavigator.Screen.SavedPaymentMethodConfirm(
            interactor = FakeSavedPaymentMethodConfirmInteractor(formEnabled = true),
            sheetActivityStateHolder = createSheetActivityStateHolder(),
            sheetSubmitter = FakeSheetSubmitter(),
            embeddedSelectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle()),
            customerStateHolder = FakeCustomerStateHolder(),
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = EmbeddedLaunchMode.Form(selectedPaymentMethodCode = "card"),
        )

        snapshot(
            screen = screen,
            previousScreen = createVerticalPaymentOptionsScreen(),
        )
    }

    @Test
    fun displaysVerticalPaymentOptions() {
        snapshot(createVerticalPaymentOptionsScreen())
    }

    @Test
    fun displaysVerticalPaymentOptionsWithWalletHeader() {
        val screen = createVerticalPaymentOptionsScreen()
        val walletsState = createWalletsState()

        snapshot(
            screen = screen,
            previousScreen = null,
            walletsState = walletsState,
        )
    }

    @Test
    fun displaysHorizontalPaymentOptions() {
        snapshot(createHorizontalPaymentOptionsScreen())
    }

    @Test
    fun displaysRootFormWithWalletHeader() {
        val screen = createFormScreen()
        val walletsState = createWalletsState()

        snapshot(
            screen = screen,
            previousScreen = null,
            walletsState = walletsState,
        )
    }

    private fun createHorizontalPaymentOptionsScreen(): EmbeddedNavigator.Screen.HorizontalPaymentOptions {
        val metadata = createPaymentOptionsMetadata(PaymentSheet.PaymentMethodLayout.Horizontal)
        return EmbeddedNavigator.Screen.HorizontalPaymentOptions(
            interactor = FakeAddPaymentMethodInteractor(
                initialState = FakeAddPaymentMethodInteractor.createState(metadata),
            ),
            sheetActivityState = createSheetActivityStateHolder().state,
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = {},
        )
    }

    @Test
    fun displaysHorizontalPaymentOptionsWithLinkHeader() {
        val metadata = createPaymentOptionsMetadata(PaymentSheet.PaymentMethodLayout.Horizontal)
        val linkAccount = TestFactory.LINK_ACCOUNT
        val walletsState = WalletsState.create(
            isLinkAvailable = true,
            linkEmail = linkAccount.email,
            isGooglePayReady = false,
            apiConfiguration = metadata.apiConfiguration,
            googlePayButtonType = GooglePayButtonType.Pay,
            buttonsEnabled = true,
            paymentMethodTypes = PaymentMethodsResolver.create(metadata).supportedTypes,
            googlePayLauncherConfig = null,
            onGooglePayPressed = {},
            onLinkPressed = {},
            isSetupIntent = false,
            walletsAllowedInHeader = listOf(WalletType.Link),
            paymentDetails = linkAccount.displayablePaymentDetails,
            enableDefaultValues = true,
            cardFundingFilter = metadata.cardFundingFilter,
            cardBrandFilter = metadata.cardBrandFilter,
            linkBrand = LinkBrand.Link,
        )
        val screen = EmbeddedNavigator.Screen.HorizontalPaymentOptions(
            interactor = FakeAddPaymentMethodInteractor(
                initialState = FakeAddPaymentMethodInteractor.createState(metadata),
            ),
            sheetActivityState = createSheetActivityStateHolder().state,
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = {},
        )

        snapshot(screen, walletsState = walletsState)
    }

    private fun createFormScreen(
        metadata: PaymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        primaryButtonIcon: PrimaryButtonIcon = PrimaryButtonIcon.Lock,
    ): EmbeddedNavigator.Screen.Form {
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle())
        val stateHolder = createSheetActivityStateHolder(metadata, selectionHolder, primaryButtonIcon)
        val eventReporter = FakeEventReporter()
        val interactor = EmbeddedFormInteractorFactory(
            customerStateHolder = FakeCustomerStateHolder(),
            paymentMethodMetadata = metadata,
            embeddedSelectionHolder = selectionHolder,
            embeddedFormHelperFactory = EmbeddedFormHelperFactory(
                linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
                embeddedSelectionHolder = selectionHolder,
                cardAccountRangeRepositoryFactory = NullCardAccountRangeRepositoryFactory,
                savedStateHandle = SavedStateHandle(),
                isNfcScanningAvailable = FakeIsNfcScanningAvailable(result = false),
                errorReporter = FakeErrorReporter(),
            ),
            viewModelScope = TestScope(UnconfinedTestDispatcher()),
            sheetActivityStateHolder = stateHolder,
            tapToAddHelper = FakeTapToAddHelper.noOp(),
            eventReporter = eventReporter,
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), eventReporter),
            autocompleteAddressInteractorFactory = TestAutocompleteAddressInteractor.noOpFactory(),
        ).create(
            paymentMethodCode = "card",
            hasSavedPaymentMethods = false,
        )

        return EmbeddedNavigator.Screen.Form(
            formInteractor = interactor,
            sheetActivityStateHolder = stateHolder,
            sheetSubmitter = FakeSheetSubmitter(),
            embeddedSelectionHolder = selectionHolder,
            customerStateHolder = FakeCustomerStateHolder(),
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = EmbeddedLaunchMode.Form(selectedPaymentMethodCode = "card"),
        )
    }

    private fun createVerticalPaymentOptionsScreen(): EmbeddedNavigator.Screen.VerticalPaymentOptions {
        return EmbeddedNavigator.Screen.VerticalPaymentOptions(
            interactor = FakePaymentMethodVerticalLayoutInteractor.create(
                paymentMethodMetadata = createPaymentOptionsMetadata(PaymentSheet.PaymentMethodLayout.Vertical),
            ),
            sheetActivityState = createSheetActivityStateHolder().state,
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = {},
        )
    }

    private fun createPaymentOptionsMetadata(
        layout: PaymentSheet.PaymentMethodLayout,
    ): PaymentMethodMetadata {
        return PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp", "klarna"),
            ),
            paymentMethodLayout = layout,
        )
    }

    private fun createCard(last4: String): PaymentMethod {
        val card = PaymentMethodFixtures.createCard()
        return card.copy(card = card.card?.copy(last4 = last4))
    }

    private fun createWalletsState(): WalletsState {
        return WalletsState(
            link = WalletsState.Link(
                state = LinkButtonState.Default,
                linkBrand = LinkBrand.Link,
            ),
            googlePay = null,
            walletsAllowedInHeader = listOf(WalletType.Link),
            buttonsEnabled = true,
            dividerTextResource = R.string.stripe_paymentsheet_or_pay_using,
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
            onGooglePayPressed = { error("Not expected") },
            onLinkPressed = { error("Not expected") },
        )
    }

    private fun createSheetActivityStateHolder(
        metadata: PaymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        selectionHolder: DefaultEmbeddedSelectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle()),
        primaryButtonIcon: PrimaryButtonIcon = PrimaryButtonIcon.Lock,
    ): DefaultSheetActivityStateHolder {
        return DefaultSheetActivityStateHolder(
            initialPaymentOptionsScreenFactoryProvider = Provider { error("Unexpected payment options reset") },
            sheetBehavior = SheetBehaviorTestFactory.embedded(),
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
            paymentMethodMetadata = metadata,
            selectionHolder = selectionHolder,
            configuration = EmbeddedConfirmationStateFixtures.defaultState().configuration.asCommonConfiguration(),
            sheetAction = SheetAction.Confirm,
            sheetAttemptHolder = SheetAttemptHolder(SavedStateHandle()),
            coroutineScope = TestScope(UnconfinedTestDispatcher()),
            onClickDelegate = OnClickDelegateOverrideImpl(),
            eventReporter = FakeEventReporter(),
            primaryButtonExperiment = FakePrimaryButtonExperiment(icon = primaryButtonIcon),
            confirmationHandler = FakeConfirmationHandler(),
            tapToAddHelper = FakeTapToAddHelper.noOp(),
            customerStateHolder = FakeCustomerStateHolder(),
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = EmbeddedLaunchMode.Form(selectedPaymentMethodCode = "card"),
            embeddedNavigatorProvider = Provider { error("Not expected") },
            savedPaymentMethodConfirmScreenFactoryProvider = Provider { error("Not expected") },
        )
    }

    private fun snapshot(
        screen: EmbeddedNavigator.Screen,
        previousScreen: EmbeddedNavigator.Screen? = null,
        walletsState: WalletsState? = null,
    ) {
        val eventReporter = FakeEventReporter()
        val navigator = EmbeddedNavigator(
            coroutineScope = TestScope(UnconfinedTestDispatcher()),
            initialBackStack = listOfNotNull(previousScreen, screen),
            eventReporter = eventReporter,
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), eventReporter),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )

        paparazziRule.snapshot {
            ViewModelStoreOwnerContext {
                EventReporterProvider(eventReporter) {
                    EmbeddedSheetScreenContent(
                        navigator = navigator,
                        screen = screen,
                        walletsHeaderState = walletsHeaderState(
                            launchMode = EmbeddedLaunchMode.PaymentOptions,
                            screen = screen,
                            canGoBack = navigator.canGoBack,
                            walletsState = walletsState,
                        ),
                    )
                }
            }
        }
    }
}
