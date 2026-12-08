package com.stripe.android.paymentsheet.analytics

import androidx.annotation.Keep
import com.stripe.android.common.analytics.experiment.LoggableExperiment
import com.stripe.android.core.networking.AnalyticsEvent
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.CardBrand
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationType
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineAuthEvent
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountFormViewModel
import com.stripe.android.paymentsheet.state.WalletsState
import com.stripe.android.ui.core.cardscan.CardScanEventsReporter

internal interface LoadingEventReporter {
    /**
     * PaymentSheet or FlowController have started loading.
     */
    fun onLoadStarted(initializedViaCompose: Boolean, publishableKey: String)

    /**
     * PaymentSheet or FlowController have successfully loaded the information required to be
     * rendered.
     */
    fun onLoadSucceeded(
        paymentSelection: PaymentSelection?,
        paymentMethodMetadata: PaymentMethodMetadata,
    )

    /**
     * PaymentSheet or FlowController have failed to load.
     */
    fun onLoadFailed(error: Throwable, publishableKey: String)

    /**
     * PaymentSheet or FlowController have failed to load from the Elements session endpoint.
     */
    fun onElementsSessionLoadFailed(error: Throwable)
}

@Suppress("TooManyFunctions")
internal interface EventReporter : CardScanEventsReporter {

    /**
     * PaymentSheet has been dismissed by pressing the close button.
     */
    fun onDismiss()

    /**
     * PaymentSheet is now being displayed and its first screen shows the customer's saved payment
     * methods.
     */
    fun onShowExistingPaymentOptions()

    fun onShowManageSavedPaymentMethods()

    /**
     * PaymentSheet is now being displayed and its first screen shows new payment methods.
     */
    fun onShowNewPaymentOptions()

    /**
     * The customer has selected one of the available payment methods in the payment method form.
     */
    fun onSelectPaymentMethod(
        code: PaymentMethodCode,
    )

    /**
     * The customer has removed a saved payment method.
     */
    fun onRemoveSavedPaymentMethod(
        code: PaymentMethodCode,
    )

    /**
     * The form shown in PaymentSheet after a user or system initiated change.
     */
    fun onPaymentMethodFormShown(
        code: PaymentMethodCode,
    )

    /**
     * The customer has interacted with the form of an available payment method.
     */
    fun onPaymentMethodFormInteraction(
        code: PaymentMethodCode,
    )

    /**
     * The customer has filled in the card number field in the card payment method form.
     */
    fun onCardNumberCompleted()

    /**
     * The customer has selected one of their existing payment methods.
     */
    fun onSelectPaymentOption(
        paymentSelection: PaymentSelection,
    )

    fun onDisallowedCardBrandEntered(brand: CardBrand)

    fun onAnalyticsEvent(event: AnalyticsEvent)

    /**
     * The customer has tapped a wallet button (e.g. Google Pay, Link).
     */
    fun onWalletButtonTapped(walletType: String)

    /**
     * The customer has pressed the confirm button.
     */
    fun onPressConfirmButton(
        paymentSelection: PaymentSelection,
    )

    /**
     * Payment or setup have succeeded.
     */
    fun onPaymentSuccess(
        paymentSelection: PaymentSelection,
        deferredIntentConfirmationType: DeferredIntentConfirmationType?,
        intentId: String?,
    )

    /**
     * Payment or setup have failed.
     */
    fun onPaymentFailure(
        paymentSelection: PaymentSelection,
        error: PaymentSheetConfirmationError,
    )

    /**
     * The user has auto-filled a text field.
     */
    fun onAutofill(
        type: String,
    )

    /**
     * The customer has chosen to show the edit screen for an editable payment option.
     */
    fun onShowEditablePaymentOption()

    /**
     * The customer has chosen to hide the edit screen for an editable payment option.
     */
    fun onHideEditablePaymentOption()

    /**
     * User selected a card brand from the card brand choice dropdown.
     */
    fun onBrandChoiceSelected(
        source: CardBrandChoiceEventSource,
        selectedBrand: CardBrand,
    )

    /**
     * The customer has successfully updated the details of a payment method.
     */
    fun onUpdatePaymentMethodSucceeded(
        selectedBrand: CardBrand?,
    )

    /**
     * The customer has failed to update the details of a payment method.
     */
    fun onUpdatePaymentMethodFailed(
        selectedBrand: CardBrand?,
        error: Throwable,
    )

    /**
     * The customer has successfully set a payment method as the default.
     */
    fun onSetAsDefaultPaymentMethodSucceeded(
        paymentMethodType: String?,
    )

    /**
     * The customer has been exposed to an experiment.
     */
    // Load-time exposures can supply metadata before it is available from the integration's provider.
    fun onExperimentExposure(
        experiment: LoggableExperiment,
        paymentMethodMetadata: PaymentMethodMetadata? = null,
    )

    /**
     * Something happened in a returning Link customer's inline verification in the Embedded Payment Element.
     */
    fun onEmbeddedLinkInlineAuthEvent(event: EmbeddedLinkInlineAuthEvent)

    /**
     * The customer has failed to set a payment method as the default.
     */
    fun onSetAsDefaultPaymentMethodFailed(
        paymentMethodType: String?,
        error: Throwable,
    )

    /**
     * The customer has completed all required payment form fields
     */
    fun onPaymentMethodFormCompleted(
        code: PaymentMethodCode,
    )

    /**
     * The customer cannot properly return from Link payments or other LPM payments using
     * browser intents.
     *
     * @see <a href="https://docs.google.com/document/d/1nEfPEGpO7N7MmfifBW6jR-AJe9pWd_V9lKvKTIVht8c">
     *     Deep Linking issue for Mobile Android SDK</a>
     */
    fun onCannotProperlyReturnFromLinkAndOtherLPMs()

    fun onUsBankAccountFormEvent(
        event: USBankAccountFormViewModel.AnalyticsEvent
    )

    /**
     * Captures a snapshot of payment method visibility states when the UI has settled.
     */
    fun onInitiallyDisplayedPaymentMethodVisibilitySnapshot(
        visiblePaymentMethods: List<String>,
        hiddenPaymentMethods: List<String>,
        walletsState: WalletsState?,
        isVerticalLayout: Boolean,
    )

    fun onTapToAddButtonShown()

    fun onNfcScanButtonShown()

    fun onTapToAddStarted()

    fun onCardAddedWithTapToAdd(
        canCollectLinkInput: Boolean,
    )

    fun onTapToAddCanceled(source: TapToAddCancelSource)

    fun onTapToAddContinueAfterCardAdded(
        completedLinkInput: Boolean?,
    )

    fun onTapToAddConfirm(
        recollectedCvc: Boolean,
    )

    fun onFailedToAddCardWithTapToAdd(
        message: String
    )

    fun onTapToAddAttemptWithUnsupportedDevice()

    /**
     * The user confirms payment with a billing address filled.
     */
    fun onBillingAddressCompleted(
        addressCountryCode: String,
        autocompleteResultSelected: Boolean,
        editDistance: Int?,
    )

    /**
     * Promotions fetched from PMM API.
     */
    fun onPaymentMethodMessagePromotionsFetchBegin(publishableKey: String)

    /**
     * Attempted to display promotions.
     */
    fun onPaymentMethodMessagePromotionDisplayed(displayedSuccessfully: Boolean)

    /**
     * The featured bank institution icons on the instant debits row became visible for the first time in a load.
     */
    fun onFeaturedInstitutionsShown()

    /**
     * Too few featured bank institution icons were downloaded to show them.
     */
    fun onFeaturedInstitutionsInsufficient(count: Int)

    /**
     * The featured bank institutions request failed.
     */
    fun onFeaturedInstitutionsLoadFailed(error: Throwable)

    enum class Mode(val code: String) {
        Complete("complete"),
        Custom("custom"),
        Embedded("embedded");

        @Keep
        override fun toString(): String = code
    }

    enum class CardBrandChoiceEventSource {
        Edit, Add
    }

    enum class TapToAddCancelSource {
        CardCollection, CardAdded, Confirmation
    }
}
