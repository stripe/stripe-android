package com.stripe.android.paymentelement.embedded.sheet

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.form.EmbeddedFormInteractorFactory
import com.stripe.android.paymentelement.embedded.form.FormActivityError
import com.stripe.android.paymentelement.embedded.form.FormActivityPrimaryButton
import com.stripe.android.paymentelement.embedded.form.FormScreenContent
import com.stripe.android.paymentelement.embedded.form.SheetMandate
import com.stripe.android.paymentelement.embedded.form.USBankAccountMandate
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.model.MandateText
import com.stripe.android.paymentsheet.navigation.NavigationHandler
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen.SelectSavedPaymentMethods.CvcRecollectionState
import com.stripe.android.paymentsheet.ui.AddPaymentMethod
import com.stripe.android.paymentsheet.ui.AddPaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.PaymentSheetTopBarState
import com.stripe.android.paymentsheet.ui.PaymentSheetTopBarStateFactory
import com.stripe.android.paymentsheet.ui.SavedPaymentMethodTabLayoutUI
import com.stripe.android.paymentsheet.ui.SelectSavedPaymentMethodsInteractor
import com.stripe.android.paymentsheet.ui.SheetTitle
import com.stripe.android.paymentsheet.ui.UpdatePaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.UpdatePaymentMethodUI
import com.stripe.android.paymentsheet.utils.DismissKeyboardOnProcessing
import com.stripe.android.paymentsheet.utils.PaymentSheetContentPadding
import com.stripe.android.paymentsheet.utils.addPaymentMethodTitle
import com.stripe.android.paymentsheet.utils.isOnlyOneNonCardPaymentMethod
import com.stripe.android.paymentsheet.verticalmode.ManageScreenInteractor
import com.stripe.android.paymentsheet.verticalmode.ManageScreenUI
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutUI
import com.stripe.android.paymentsheet.verticalmode.SavedPaymentMethodConfirmInteractor
import com.stripe.android.paymentsheet.verticalmode.SavedPaymentMethodConfirmUI
import com.stripe.android.paymentsheet.verticalmode.VerticalModeFormInteractor
import com.stripe.android.uicore.getOuterFormInsets
import com.stripe.android.uicore.stripeFormInsets
import com.stripe.android.uicore.utils.collectAsState
import com.stripe.android.uicore.utils.mapAsStateFlow
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.Closeable
import javax.inject.Inject

internal class EmbeddedNavigator private constructor(
    private val eventReporter: EventReporter,
    private val navigationHandler: NavigationHandler<Screen>
) {
    constructor(
        coroutineScope: CoroutineScope,
        initialScreen: Screen,
        eventReporter: EventReporter,
    ) : this(
        coroutineScope = coroutineScope,
        initialBackStack = listOf(initialScreen),
        eventReporter = eventReporter,
    )

    constructor(
        coroutineScope: CoroutineScope,
        initialBackStack: List<Screen>,
        eventReporter: EventReporter,
    ) : this(
        eventReporter = eventReporter,
        navigationHandler = NavigationHandler(
            coroutineScope = coroutineScope,
            initialBackStack = initialBackStack,
            shouldRemoveInitialScreenOnTransition = false,
            poppedScreenHandler = {},
        )
    )

    val screen: StateFlow<Screen> = navigationHandler.currentScreen
    val isTransitioning: Boolean
        get() = navigationHandler.isTransitioning()

    val canGoBack: Boolean
        get() = navigationHandler.canGoBack

    // result value is shouldInvokeRowSelectionCallback
    private val _result = MutableSharedFlow<Boolean?>(replay = 1)
    val result: SharedFlow<Boolean?> = _result.asSharedFlow()

    init {
        onScreenShown(screen.value)
    }

    fun performAction(action: Action) {
        when (action) {
            is Action.Back -> {
                onScreenHidden(screen.value)
                if (navigationHandler.canGoBack) {
                    navigationHandler.pop()
                } else {
                    _result.tryEmit(null)
                }
            }
            is Action.Close -> {
                onScreenHidden(screen.value)
                _result.tryEmit(action.shouldInvokeRowSelectionCallback)
            }
            is Action.GoToScreen -> {
                navigationHandler.transitionToWithDelay(action.screen)
                onScreenShown(action.screen)
            }
            is Action.ReplaceCurrentScreen -> {
                val replacedScreen = screen.value
                if (navigationHandler.replaceCurrentScreen(action.screen)) {
                    onScreenHidden(replacedScreen)
                    onScreenShown(action.screen)
                }
            }
        }
    }

    fun resetTo(screens: List<Screen>) {
        require(screens.isNotEmpty())
        if (isTransitioning) {
            screens.forEach { (it as? Closeable)?.close() }
            return
        }
        val previousScreen = screen.value
        navigationHandler.resetTo(screens)
        onScreenHidden(previousScreen)
        onScreenShown(screen.value)
    }

    private fun onScreenShown(screen: Screen) {
        when (screen) {
            is Screen.ManageAll -> eventReporter.onShowManageSavedPaymentMethods()
            is Screen.ManageUpdate -> eventReporter.onShowEditablePaymentOption()
            is Screen.Form -> Unit
            is Screen.SavedPaymentMethodConfirm -> Unit
            is Screen.VerticalPaymentOptions -> eventReporter.onShowNewPaymentOptions()
            is Screen.HorizontalPaymentOptions -> eventReporter.onShowNewPaymentOptions()
            is Screen.HorizontalSavedPaymentOptions -> eventReporter.onShowExistingPaymentOptions()
        }
    }

    private fun onScreenHidden(screen: Screen) {
        when (screen) {
            is Screen.ManageAll -> Unit
            is Screen.ManageUpdate -> eventReporter.onHideEditablePaymentOption()
            is Screen.Form -> Unit
            is Screen.SavedPaymentMethodConfirm -> Unit
            is Screen.VerticalPaymentOptions -> Unit
            is Screen.HorizontalPaymentOptions -> Unit
            is Screen.HorizontalSavedPaymentOptions -> Unit
        }
    }

    sealed class Screen {
        val isFormScreen: Boolean
            get() = this is Form || this is HorizontalPaymentOptions

        @Composable
        abstract fun Content(showsWalletsHeader: Boolean)

        abstract fun topBarState(): StateFlow<PaymentSheetTopBarState?>

        abstract fun title(): StateFlow<SheetTitle?>

        abstract fun isPerformingNetworkOperation(): StateFlow<Boolean>

        class ManageAll(
            private val interactor: ManageScreenInteractor,
        ) : Screen(), Closeable {
            override fun topBarState(): StateFlow<PaymentSheetTopBarState?> {
                return interactor.state.mapAsStateFlow { state ->
                    state.topBarState(interactor)
                }
            }

            override fun title(): StateFlow<SheetTitle?> {
                return interactor.state.mapAsStateFlow { state ->
                    SheetTitle.Text(state.title)
                }
            }

            override fun isPerformingNetworkOperation(): StateFlow<Boolean> {
                return interactor.state.mapAsStateFlow { it.isSelectionPending }
            }

            @Composable
            override fun Content(showsWalletsHeader: Boolean) {
                ManageScreenUI(interactor = interactor)
                PaymentSheetContentPadding(subtractingExtraPadding = 12.dp)
            }

            override fun close() {
                interactor.close()
            }
        }

        class ManageUpdate(
            private val interactor: UpdatePaymentMethodInteractor,
        ) : Screen(), Closeable {
            override fun topBarState(): StateFlow<PaymentSheetTopBarState?> = stateFlowOf(interactor.topBarState)

            override fun title(): StateFlow<SheetTitle?> {
                return stateFlowOf(interactor.screenTitle?.let(SheetTitle::Text))
            }

            override fun isPerformingNetworkOperation(): StateFlow<Boolean> {
                return interactor.state.mapAsStateFlow { it.status.isPerformingNetworkOperation }
            }

            @Composable
            override fun Content(showsWalletsHeader: Boolean) {
                UpdatePaymentMethodUI(interactor = interactor, modifier = Modifier.Companion)
                PaymentSheetContentPadding(subtractingExtraPadding = 16.dp)
            }

            override fun close() {
                interactor.close()
            }
        }

        class Form(
            val formInteractor: VerticalModeFormInteractor,
            private val sheetActivityStateHolder: SheetActivityStateHolder,
            private val sheetSubmitter: SheetSubmitter,
            private val embeddedSelectionHolder: EmbeddedSelectionHolder,
            private val customerStateHolder: CustomerStateHolder,
            private val linkAccountHolder: LinkAccountHolder,
            private val launchMode: EmbeddedLaunchMode.Form,
        ) : Screen(), Closeable {
            override fun topBarState(): StateFlow<PaymentSheetTopBarState?> = stateFlowOf(
                PaymentSheetTopBarStateFactory.create(
                    editable = PaymentSheetTopBarState.Editable.Never,
                )
            )

            override fun title(): StateFlow<SheetTitle?> {
                return formInteractor.state.mapAsStateFlow { state ->
                    state.headerInformation?.let(SheetTitle::PaymentMethod)
                }
            }

            override fun isPerformingNetworkOperation(): StateFlow<Boolean> {
                return sheetActivityStateHolder.state.mapAsStateFlow { it.isProcessing }
            }

            @Composable
            override fun Content(showsWalletsHeader: Boolean) {
                val state by sheetActivityStateHolder.state.collectAsState()
                FormScreenContent(
                    interactor = formInteractor,
                    showsWalletsHeader = showsWalletsHeader,
                    onClick = {
                        sheetSubmitter.onPrimaryButtonClick()
                    },
                    onProcessingCompleted = {
                        sheetActivityStateHolder.setResult(
                            successfulConfirmationResult(
                                embeddedSelectionHolder = embeddedSelectionHolder,
                                customerStateHolder = customerStateHolder,
                                linkAccountHolder = linkAccountHolder,
                                launchMode = launchMode,
                            )
                        )
                    },
                    state = state,
                    onPrimaryButtonDisabledClick = sheetActivityStateHolder::onPrimaryButtonDisabledClick,
                )
            }

            override fun close() {
                formInteractor.close()
            }

            class Factory @Inject constructor(
                private val interactorFactory: EmbeddedFormInteractorFactory,
                private val sheetActivityStateHolder: SheetActivityStateHolder,
                private val sheetSubmitter: SheetSubmitter,
                private val embeddedSelectionHolder: EmbeddedSelectionHolder,
                private val customerStateHolder: CustomerStateHolder,
                private val linkAccountHolder: LinkAccountHolder,
            ) {
                fun create(launchMode: EmbeddedLaunchMode.Form): Form {
                    val hasSavedPaymentMethods = customerStateHolder.paymentMethods.value.any {
                        it.type?.code == launchMode.selectedPaymentMethodCode
                    }
                    return Form(
                        formInteractor = interactorFactory.create(
                            paymentMethodCode = launchMode.selectedPaymentMethodCode,
                            hasSavedPaymentMethods = hasSavedPaymentMethods,
                        ),
                        sheetActivityStateHolder = sheetActivityStateHolder,
                        sheetSubmitter = sheetSubmitter,
                        embeddedSelectionHolder = embeddedSelectionHolder,
                        customerStateHolder = customerStateHolder,
                        linkAccountHolder = linkAccountHolder,
                        launchMode = launchMode,
                    )
                }
            }
        }

        class SavedPaymentMethodConfirm(
            private val interactor: SavedPaymentMethodConfirmInteractor,
            private val sheetActivityStateHolder: SheetActivityStateHolder,
            private val sheetSubmitter: SheetSubmitter,
            private val embeddedSelectionHolder: EmbeddedSelectionHolder,
            private val customerStateHolder: CustomerStateHolder,
            private val linkAccountHolder: LinkAccountHolder,
            private val launchMode: EmbeddedLaunchMode,
        ) : Screen(), Closeable {
            override fun topBarState() = stateFlowOf(
                PaymentSheetTopBarStateFactory.create(PaymentSheetTopBarState.Editable.Never)
            )

            override fun title() = stateFlowOf<SheetTitle?>(
                SheetTitle.Text(R.string.stripe_paymentsheet_added_card.resolvableString)
            )

            override fun isPerformingNetworkOperation() = sheetActivityStateHolder.state.mapAsStateFlow {
                it.isProcessing
            }

            @Composable
            override fun Content(showsWalletsHeader: Boolean) {
                val state by sheetActivityStateHolder.state.collectAsState()
                DismissKeyboardOnProcessing(state.isProcessing)

                Column {
                    SavedPaymentMethodConfirmUI(interactor)
                    USBankAccountMandate(state)
                    FormActivityError(state)
                    Spacer(Modifier.height(40.dp))
                    FormActivityPrimaryButton(
                        isFormScreen = isFormScreen,
                        state = state,
                        onProcessingCompleted = {
                            sheetActivityStateHolder.setResult(
                                successfulConfirmationResult(
                                    embeddedSelectionHolder = embeddedSelectionHolder,
                                    customerStateHolder = customerStateHolder,
                                    linkAccountHolder = linkAccountHolder,
                                    launchMode = launchMode,
                                )
                            )
                        },
                        onClick = sheetSubmitter::onPrimaryButtonClick,
                        onDisabledClick = sheetActivityStateHolder::onPrimaryButtonDisabledClick,
                    )
                    PaymentSheetContentPadding()
                }
            }

            override fun close() = interactor.close()
        }

        class VerticalPaymentOptions(
            @get:VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
            val interactor: PaymentMethodVerticalLayoutInteractor,
            private val sheetActivityState: StateFlow<SheetActivityStateHolder.State>,
            private val onContinueClick: () -> Unit,
            private val onPrimaryButtonDisabledClick: () -> Unit,
            private val onProcessingCompleted: () -> Unit,
        ) : Screen(), Closeable {
            override fun topBarState(): StateFlow<PaymentSheetTopBarState?> = stateFlowOf(
                PaymentSheetTopBarStateFactory.create(
                    editable = PaymentSheetTopBarState.Editable.Never,
                )
            )

            override fun title(): StateFlow<SheetTitle?> = stateFlowOf(
                SheetTitle.Text(R.string.stripe_paymentsheet_select_your_payment_method.resolvableString)
            )

            override fun isPerformingNetworkOperation(): StateFlow<Boolean> {
                return sheetActivityState.mapAsStateFlow { it.isProcessing }
            }

            @Composable
            override fun Content(showsWalletsHeader: Boolean) {
                val state by sheetActivityState.collectAsState()
                val interactorState by interactor.state.collectAsState()
                PaymentMethodVerticalLayoutUI(
                    interactor = interactor,
                    modifier = Modifier.padding(MaterialTheme.stripeFormInsets.getOuterFormInsets()),
                )
                SheetMandate(interactorState.mandate)
                FormActivityError(state)
                Spacer(Modifier.height(40.dp))
                FormActivityPrimaryButton(
                    isFormScreen = isFormScreen,
                    state = state,
                    onClick = onContinueClick,
                    onDisabledClick = onPrimaryButtonDisabledClick,
                    onProcessingCompleted = onProcessingCompleted,
                )
                PaymentSheetContentPadding()
            }

            override fun close() {
                interactor.close()
            }
        }

        class HorizontalPaymentOptions(
            @get:VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
            val interactor: AddPaymentMethodInteractor,
            private val sheetActivityState: StateFlow<SheetActivityStateHolder.State>,
            private val onContinueClick: () -> Unit,
            private val onPrimaryButtonDisabledClick: () -> Unit,
            private val onProcessingCompleted: () -> Unit,
        ) : Screen(), Closeable {
            override fun topBarState(): StateFlow<PaymentSheetTopBarState?> = stateFlowOf(
                PaymentSheetTopBarStateFactory.create(
                    editable = PaymentSheetTopBarState.Editable.Never,
                )
            )

            override fun title(): StateFlow<SheetTitle?> = interactor.state.mapAsStateFlow { state ->
                if (state.supportedPaymentMethods.isOnlyOneNonCardPaymentMethod()) {
                    null
                } else {
                    SheetTitle.Text(state.supportedPaymentMethods.addPaymentMethodTitle())
                }
            }

            override fun isPerformingNetworkOperation(): StateFlow<Boolean> {
                return sheetActivityState.mapAsStateFlow { it.isProcessing }
            }

            @Composable
            override fun Content(showsWalletsHeader: Boolean) {
                AddPaymentMethod(interactor = interactor)
                val state by sheetActivityState.collectAsState()
                USBankAccountMandate(state)
                FormActivityError(state)
                Spacer(Modifier.height(40.dp))
                FormActivityPrimaryButton(
                    isFormScreen = isFormScreen,
                    state = state,
                    onClick = onContinueClick,
                    onDisabledClick = onPrimaryButtonDisabledClick,
                    onProcessingCompleted = onProcessingCompleted,
                )
                PaymentSheetContentPadding()
            }

            override fun close() {
                interactor.close()
            }
        }

        class HorizontalSavedPaymentOptions(
            @get:VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
            val interactor: SelectSavedPaymentMethodsInteractor,
            private val sheetActivityState: StateFlow<SheetActivityStateHolder.State>,
            private val mandateText: StateFlow<MandateText?>,
            private val isContinueButtonVisible: StateFlow<Boolean>,
            private val onContinueClick: () -> Unit,
            private val onPrimaryButtonDisabledClick: () -> Unit,
            private val onProcessingCompleted: () -> Unit,
        ) : Screen(), Closeable {
            override fun topBarState(): StateFlow<PaymentSheetTopBarState?> {
                return interactor.state.mapAsStateFlow { state ->
                    PaymentSheetTopBarStateFactory.create(
                        editable = PaymentSheetTopBarState.Editable.Maybe(
                            isEditing = state.isEditing,
                            canEdit = state.canEdit,
                            onEditIconPressed = {
                                interactor.handleViewAction(
                                    SelectSavedPaymentMethodsInteractor.ViewAction.ToggleEdit
                                )
                            },
                        ),
                    )
                }
            }

            override fun title(): StateFlow<SheetTitle?> = stateFlowOf(
                SheetTitle.Text(R.string.stripe_paymentsheet_select_your_payment_method.resolvableString)
            )

            override fun isPerformingNetworkOperation(): StateFlow<Boolean> {
                return sheetActivityState.mapAsStateFlow { it.isProcessing }
            }

            @Composable
            override fun Content(showsWalletsHeader: Boolean) {
                SavedPaymentMethodTabLayoutUI(
                    interactor = interactor,
                    cvcRecollectionState = CvcRecollectionState.NotRequired,
                    modifier = Modifier.padding(MaterialTheme.stripeFormInsets.getOuterFormInsets()),
                )
                val state by sheetActivityState.collectAsState()
                val mandate by mandateText.collectAsState()
                val showContinueButton by isContinueButtonVisible.collectAsState()
                if (mandate?.showAbovePrimaryButton == true) {
                    SheetMandate(mandate?.text)
                }
                FormActivityError(state)
                if (showContinueButton) {
                    Spacer(Modifier.height(40.dp))
                    FormActivityPrimaryButton(
                        isFormScreen = isFormScreen,
                        state = state,
                        onClick = onContinueClick,
                        onDisabledClick = onPrimaryButtonDisabledClick,
                        onProcessingCompleted = onProcessingCompleted,
                    )
                }
                if (mandate?.showAbovePrimaryButton == false) {
                    SheetMandate(mandate?.text)
                }
                PaymentSheetContentPadding()
            }

            override fun close() {
                interactor.close()
            }
        }
    }

    sealed class Action {
        object Back : Action()

        data class Close(val shouldInvokeRowSelectionCallback: Boolean = false) : Action()

        data class GoToScreen(val screen: Screen) : Action()

        data class ReplaceCurrentScreen(val screen: Screen) : Action()
    }
}

internal fun successfulConfirmationResult(
    embeddedSelectionHolder: EmbeddedSelectionHolder,
    customerStateHolder: CustomerStateHolder,
    linkAccountHolder: LinkAccountHolder,
    launchMode: EmbeddedLaunchMode,
) = EmbeddedActivityResult.Confirmed(
    synced = SheetSyncedState(
        customerState = customerStateHolder.customer.value,
        linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
        previousNewSelections = embeddedSelectionHolder.previousNewSelections,
    ),
    launchMode = launchMode,
)
