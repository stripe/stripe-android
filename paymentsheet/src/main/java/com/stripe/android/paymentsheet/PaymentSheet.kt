package com.stripe.android.paymentsheet

import android.content.Context
import android.os.Parcelable
import androidx.activity.ComponentActivity
import androidx.annotation.ColorInt
import androidx.annotation.DimenRes
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.annotation.RestrictTo
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.Fragment
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stripe.android.CollectMissingLinkBillingDetailsPreview
import com.stripe.android.ExperimentalAllowsRemovalOfLastSavedPaymentMethodApi
import com.stripe.android.GooglePayJsonFactory
import com.stripe.android.LinkDisallowFundingSourceCreationPreview
import com.stripe.android.SharedPaymentTokenSessionPreview
import com.stripe.android.common.configuration.ConfigurationDefaults
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.ApiConfigurationPreview
import com.stripe.android.core.reactnative.ReactNativeSdkInternal
import com.stripe.android.core.reactnative.UnregisterSignal
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncher
import com.stripe.android.link.account.CustomerResetGeneration
import com.stripe.android.link.account.DefaultLinkStore
import com.stripe.android.model.CardBrand
import com.stripe.android.model.CardFunding
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.SetupIntent
import com.stripe.android.paymentelement.AddressAutocompletePreview
import com.stripe.android.paymentelement.AnalyticEventCallback
import com.stripe.android.paymentelement.AppearanceAPIAdditionsPreview
import com.stripe.android.paymentelement.ConfirmCustomPaymentMethodCallback
import com.stripe.android.paymentelement.CreateCardPresentSetupIntentCallback
import com.stripe.android.paymentelement.CreateIntentWithConfirmationTokenCallback
import com.stripe.android.paymentelement.ExperimentalAnalyticEventCallbackApi
import com.stripe.android.paymentelement.PaymentMethodOptionsSetupFutureUsagePreview
import com.stripe.android.paymentelement.PreparePaymentMethodHandler
import com.stripe.android.paymentelement.TapToAddPreview
import com.stripe.android.paymentelement.WalletButtonsPreview
import com.stripe.android.paymentelement.WalletButtonsViewClickHandler
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbacks
import com.stripe.android.paymentelement.confirmation.intent.IntentConfirmationInterceptor
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.flowcontroller.FlowControllerFactory
import com.stripe.android.paymentsheet.model.PaymentOption
import com.stripe.android.paymentsheet.state.PaymentElementLoader.InitializationMode
import com.stripe.android.uicore.PRIMARY_BUTTON_SUCCESS_BACKGROUND_COLOR
import com.stripe.android.uicore.StripeThemeDefaults
import com.stripe.android.uicore.getRawValueFromDimenResource
import dev.drewhamilton.poko.Poko
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import java.util.UUID

/**
 * A drop-in class that presents a bottom sheet to collect and process a customer's payment.
 */
class PaymentSheet internal constructor(
    private val paymentSheetLauncher: PaymentSheetLauncher,
    private val storeViewModel: StoreViewModel
) {
    private constructor(
        storeViewModel: StoreViewModel,
        launcherFactory: (String) -> PaymentSheetLauncher,
    ) : this(
        paymentSheetLauncher = launcherFactory(storeViewModel.paymentElementCallbackIdentifier),
        storeViewModel = storeViewModel,
    )

    /**
     * Constructor to be used when launching [PaymentSheet] from a [ComponentActivity].
     *
     * @param activity The Activity that is presenting [PaymentSheet].
     * @param callback Called with the result of the payment after [PaymentSheet] is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith("PaymentSheet.Builder(callback).build(activity)")
    )
    constructor(
        activity: ComponentActivity,
        callback: PaymentSheetResultCallback
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = activity,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                activity = activity,
                callback = callback,
                paymentElementCallbackIdentifier = id,
            )
        }
    )

    /**
     * Constructor to be used when launching [PaymentSheet] from a [ComponentActivity] and external payment methods are
     * specified in your [Configuration].
     *
     * @param activity The Activity that is presenting [PaymentSheet].
     * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment method.
     * @param callback Called with the result of the payment after [PaymentSheet] is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith(
            "PaymentSheet.Builder(callback)" +
                ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                ".build(activity)"
        )
    )
    constructor(
        activity: ComponentActivity,
        @Suppress("DEPRECATION")
        externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
        callback: PaymentSheetResultCallback,
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = activity,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                activity = activity,
                callback = callback,
                paymentElementCallbackIdentifier = id,
            )
        }
    ) {
        setPaymentSheetCallbacks(
            storeViewModel.paymentElementCallbackIdentifier,
            PaymentElementCallbacks.Builder()
                .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                .build()
        )
    }

    /**
     * Constructor to be used when launching [PaymentSheet] from a [ComponentActivity] and intending
     * to create and optionally confirm the [PaymentIntent] or [SetupIntent] on your server.
     *
     * @param activity The Activity that is presenting [PaymentSheet].
     * @param createIntentCallback Called when the customer confirms the payment or setup.
     * @param paymentResultCallback Called with the result of the payment or setup after
     * [PaymentSheet] is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith(
            "PaymentSheet.Builder(paymentResultCallback)" +
                ".createIntentCallback(createIntentCallback)" +
                ".build(activity)"
        )
    )
    constructor(
        activity: ComponentActivity,
        createIntentCallback: CreateIntentCallback,
        paymentResultCallback: PaymentSheetResultCallback,
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = activity,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                activity = activity,
                callback = paymentResultCallback,
                paymentElementCallbackIdentifier = id,
            )
        }
    ) {
        setPaymentSheetCallbacks(
            storeViewModel.paymentElementCallbackIdentifier,
            PaymentElementCallbacks.Builder()
                .createIntentCallback(createIntentCallback)
                .build()
        )
    }

    /**
     * Constructor to be used when launching [PaymentSheet] from a [ComponentActivity] and intending
     * to create and optionally confirm the [PaymentIntent] or [SetupIntent] on your server and external payment methods
     * are specified in your [Configuration].
     *
     * @param activity The Activity that is presenting [PaymentSheet].
     * @param createIntentCallback Called when the customer confirms the payment or setup.
     * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment method.
     * @param paymentResultCallback Called with the result of the payment or setup after
     * [PaymentSheet] is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith(
            "PaymentSheet.Builder(paymentResultCallback)" +
                ".createIntentCallback(createIntentCallback)" +
                ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                ".build(activity)"
        )
    )
    constructor(
        activity: ComponentActivity,
        createIntentCallback: CreateIntentCallback,
        @Suppress("DEPRECATION")
        externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
        paymentResultCallback: PaymentSheetResultCallback,
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = activity,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                activity = activity,
                callback = paymentResultCallback,
                paymentElementCallbackIdentifier = id,
            )
        }
    ) {
        setPaymentSheetCallbacks(
            storeViewModel.paymentElementCallbackIdentifier,
            PaymentElementCallbacks.Builder()
                .createIntentCallback(createIntentCallback)
                .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                .build()
        )
    }

    /**
     * Constructor to be used when launching the payment sheet from a [Fragment].
     *
     * @param fragment the Fragment that is presenting the payment sheet.
     * @param callback called with the result of the payment after the payment sheet is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith("PaymentSheet.Builder(callback).build(fragment)")
    )
    constructor(
        fragment: Fragment,
        callback: PaymentSheetResultCallback
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = fragment,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                fragment = fragment,
                callback = callback,
                paymentElementCallbackIdentifier = id,
            )
        }
    )

    /**
     * Constructor to be used when launching the payment sheet from a [Fragment] and external payment methods
     * are specified in your [Configuration].
     *
     * @param fragment the Fragment that is presenting the payment sheet.
     * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment method.
     * @param callback called with the result of the payment after the payment sheet is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith(
            "PaymentSheet.Builder(callback)" +
                ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                ".build(fragment)"
        )
    )
    constructor(
        fragment: Fragment,
        @Suppress("DEPRECATION")
        externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
        callback: PaymentSheetResultCallback,
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = fragment,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                fragment = fragment,
                callback = callback,
                paymentElementCallbackIdentifier = id,
            )
        }
    ) {
        setPaymentSheetCallbacks(
            storeViewModel.paymentElementCallbackIdentifier,
            PaymentElementCallbacks.Builder()
                .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                .build()
        )
    }

    /**
     * Constructor to be used when launching [PaymentSheet] from a [Fragment] and intending to
     * create and optionally confirm the [PaymentIntent] or [SetupIntent] on your server.
     *
     * @param fragment The Fragment that is presenting [PaymentSheet].
     * @param createIntentCallback Called when the customer confirms the payment or setup.
     * @param paymentResultCallback Called with the result of the payment or setup after
     * [PaymentSheet] is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith(
            "PaymentSheet.Builder(paymentResultCallback)" +
                ".createIntentCallback(createIntentCallback)" +
                ".build(fragment)"
        )
    )
    constructor(
        fragment: Fragment,
        createIntentCallback: CreateIntentCallback,
        paymentResultCallback: PaymentSheetResultCallback,
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = fragment,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                fragment = fragment,
                callback = paymentResultCallback,
                paymentElementCallbackIdentifier = id,
            )
        }
    ) {
        setPaymentSheetCallbacks(
            storeViewModel.paymentElementCallbackIdentifier,
            PaymentElementCallbacks.Builder()
                .createIntentCallback(createIntentCallback)
                .build()
        )
    }

    /**
     * Constructor to be used when launching [PaymentSheet] from a [Fragment] and intending to
     * create and optionally confirm the [PaymentIntent] or [SetupIntent] on your server and external payment methods
     * are specified in your [Configuration].
     *
     * @param fragment The Fragment that is presenting [PaymentSheet].
     * @param createIntentCallback Called when the customer confirms the payment or setup.
     * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment method.
     * @param paymentResultCallback Called with the result of the payment or setup after
     * [PaymentSheet] is dismissed.
     */
    @Deprecated(
        message = "This will be removed in a future release.",
        replaceWith = ReplaceWith(
            "PaymentSheet.Builder(paymentResultCallback)" +
                ".createIntentCallback(createIntentCallback)" +
                ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                ".build(fragment)"
        )
    )
    constructor(
        fragment: Fragment,
        createIntentCallback: CreateIntentCallback,
        @Suppress("DEPRECATION")
        externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
        paymentResultCallback: PaymentSheetResultCallback,
    ) : this(
        storeViewModel = ViewModelProvider.create(
            owner = fragment,
            factory = StoreViewModel.Factory
        )[StoreViewModel::class],
        launcherFactory = { id ->
            DefaultPaymentSheetLauncher(
                fragment = fragment,
                callback = paymentResultCallback,
                paymentElementCallbackIdentifier = id,
            )
        }
    ) {
        setPaymentSheetCallbacks(
            storeViewModel.paymentElementCallbackIdentifier,
            PaymentElementCallbacks.Builder()
                .createIntentCallback(createIntentCallback)
                .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                .build()
        )
    }

    /**
     * Builder to add optional callbacks to [PaymentSheet].
     *
     * @param resultCallback Called with the result of the payment after [PaymentSheet] is dismissed.
     */
    class Builder(internal val resultCallback: PaymentSheetResultCallback) {
        private val callbacksBuilder = PaymentElementCallbacks.Builder()

        /**
         * @param handler Called when a user confirms payment for an external payment method. Use with
         * [Configuration.Builder.externalPaymentMethods] to specify external payment methods.
         */
        @Deprecated(
            message = "External payment methods are deprecated. " +
                "Use [custom payment methods](https://docs.stripe.com/payments/mobile/custom-payment-methods) " +
                "instead.",
            level = DeprecationLevel.WARNING,
        )
        @Suppress("DEPRECATION")
        fun externalPaymentMethodConfirmHandler(handler: ExternalPaymentMethodConfirmHandler) = apply {
            callbacksBuilder.externalPaymentMethodConfirmHandler(handler)
        }

        /**
         * @param callback Called when a user confirms payment for a custom payment method. Use with
         * [Configuration.Builder.customPaymentMethods] to specify custom payment methods.
         */
        fun confirmCustomPaymentMethodCallback(callback: ConfirmCustomPaymentMethodCallback) = apply {
            callbacksBuilder.confirmCustomPaymentMethodCallback(callback)
        }

        /**
         * @param callback Called when the customer confirms the payment or setup.
         * Only used when [presentWithIntentConfiguration] is called for a deferred flow.
         */
        fun createIntentCallback(callback: CreateIntentCallback) = apply {
            callbacksBuilder.createIntentCallback(callback)
        }

        /**
         * @param callback Called with the ConfirmationToken when the customer confirms
         * the payment or setup. Use this for payment confirmation workflows
         * where the SDK generates ConfirmationTokens and then continues to confirm the intent.
         *
         * The callback should process the ConfirmationToken on the server and return a
         * CreateIntentResult with the client secret.
         *
         * @throws IllegalStateException if CreateIntentCallback is already set.
         * Callbacks are mutually exclusive - only one should be configured.
         */
        fun createIntentCallback(callback: CreateIntentWithConfirmationTokenCallback) = apply {
            callbacksBuilder.createIntentCallback(callback)
        }

        /**
         * @param callback Called when an analytic event occurs.
         */
        @ExperimentalAnalyticEventCallbackApi
        fun analyticEventCallback(callback: AnalyticEventCallback) = apply {
            callbacksBuilder.analyticEventCallback(callback)
        }

        /**
         * @param handler Called when a user calls confirm and their payment method is being handed off
         * to an external provider to handle payment/setup.
         */
        @SharedPaymentTokenSessionPreview
        fun preparePaymentMethodHandler(
            handler: PreparePaymentMethodHandler
        ) = apply {
            callbacksBuilder.preparePaymentMethodHandler(handler)
        }

        /**
         * @param callback called when the customer attempts to save their card by tapping it on their device.
         */
        @TapToAddPreview
        fun createCardPresentSetupIntentCallback(
            callback: CreateCardPresentSetupIntentCallback,
        ) = apply {
            callbacksBuilder.createCardPresentSetupIntentCallback(callback)
        }

        /**
         * Returns a [PaymentSheet].
         *
         * @param activity The Activity that is presenting [PaymentSheet].
         */
        fun build(activity: ComponentActivity): PaymentSheet {
            val storeViewModel = ViewModelProvider.create(
                owner = activity,
                factory = StoreViewModel.Factory
            )[StoreViewModel::class]
            initializeCallbacks(storeViewModel.paymentElementCallbackIdentifier)
            return PaymentSheet(
                paymentSheetLauncher = DefaultPaymentSheetLauncher(
                    activity = activity,
                    callback = resultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ),
                storeViewModel = storeViewModel,
            )
        }

        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        @ReactNativeSdkInternal
        fun build(activity: ComponentActivity, signal: UnregisterSignal): PaymentSheet {
            val storeViewModel = ViewModelProvider.create(
                owner = activity,
                factory = StoreViewModel.Factory
            )[StoreViewModel::class]
            initializeCallbacks(storeViewModel.paymentElementCallbackIdentifier)
            return PaymentSheet(
                paymentSheetLauncher = DefaultPaymentSheetLauncher(
                    activity = activity,
                    signal = signal,
                    callback = resultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ),
                storeViewModel = storeViewModel,
            )
        }

        /**
         * Returns a [PaymentSheet].
         *
         * @param fragment the Fragment that is presenting the payment sheet.
         */
        fun build(fragment: Fragment): PaymentSheet {
            val storeViewModel = ViewModelProvider.create(
                owner = fragment,
                factory = StoreViewModel.Factory
            )[StoreViewModel::class]
            initializeCallbacks(storeViewModel.paymentElementCallbackIdentifier)
            return PaymentSheet(
                paymentSheetLauncher = DefaultPaymentSheetLauncher(
                    fragment = fragment,
                    callback = resultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ),
                storeViewModel = storeViewModel,
            )
        }

        /**
         * Returns a [PaymentSheet] composable.
         */
        @Composable
        fun build(): PaymentSheet {
            /*
             * Callbacks are initialized & updated internally by the internal composable function
             */
            return internalRememberPaymentSheet(
                callbacks = callbacksBuilder.build(),
                paymentResultCallback = resultCallback,
            )
        }

        private fun initializeCallbacks(callbackIdentifier: String) {
            setPaymentSheetCallbacks(callbackIdentifier, callbacksBuilder.build())
        }
    }

    /**
     * Present [PaymentSheet] to process a [PaymentIntent].
     *
     * If the [PaymentIntent] is already confirmed, [PaymentSheetResultCallback] will be invoked
     * with [PaymentSheetResult.Completed].
     *
     * @param paymentIntentClientSecret The client secret of the [PaymentIntent].
     * @param configuration An optional [PaymentSheet] configuration.
     */
    @JvmOverloads
    fun presentWithPaymentIntent(
        paymentIntentClientSecret: String,
        configuration: Configuration? = null
    ) {
        paymentSheetLauncher.present(
            mode = InitializationMode.PaymentIntent(paymentIntentClientSecret),
            configuration = configuration,
        )
    }

    /**
     * Present [PaymentSheet] to process a [SetupIntent].
     *
     * If the [SetupIntent] is already confirmed, [PaymentSheetResultCallback] will be invoked
     * with [PaymentSheetResult.Completed].
     *
     * @param setupIntentClientSecret The client secret of the [SetupIntent].
     * @param configuration An optional [PaymentSheet] configuration.
     */
    @JvmOverloads
    fun presentWithSetupIntent(
        setupIntentClientSecret: String,
        configuration: Configuration? = null
    ) {
        paymentSheetLauncher.present(
            mode = InitializationMode.SetupIntent(setupIntentClientSecret),
            configuration = configuration,
        )
    }

    /**
     * Present [PaymentSheet] with an [IntentConfiguration].
     *
     * @param intentConfiguration The [IntentConfiguration] to use.
     * @param configuration An optional [PaymentSheet] configuration.
     */
    @JvmOverloads
    fun presentWithIntentConfiguration(
        intentConfiguration: IntentConfiguration,
        configuration: Configuration? = null,
    ) {
        paymentSheetLauncher.present(
            mode = InitializationMode.DeferredIntent(intentConfiguration.build()),
            configuration = configuration,
        )
    }

    /**
     * Contains information needed to render [PaymentSheet]. The values are used to calculate
     * the payment methods displayed and influence the UI.
     *
     * **Note**: The [PaymentIntent] or [SetupIntent] you create on your server must have the same
     * values or the payment/setup will fail.
     *
     * @param mode Whether [PaymentSheet] should present a payment or setup flow.
     */
    @OptIn(SharedPaymentTokenSessionPreview::class)
    class IntentConfiguration(
        private val mode: Mode,
    ) {
        private var paymentMethodTypes: List<String> = emptyList()
        private var allowedPaymentMethodTypes: List<String> = emptyList()
        private var excludedPaymentMethodTypes: List<String> = emptyList()
        private var paymentMethodConfigurationId: String? = null
        private var onBehalfOf: String? = null
        private var requireCvcRecollection: Boolean = false
        private var intentBehavior: IntentBehavior = IntentBehavior.Default

        @Deprecated(
            message = DEPRECATED_CONSTRUCTOR_MESSAGE,
            replaceWith = ReplaceWith(
                "IntentConfiguration(mode).paymentMethodTypes(paymentMethodTypes)" +
                    ".paymentMethodConfigurationId(paymentMethodConfigurationId)" +
                    ".onBehalfOf(onBehalfOf)" +
                    ".requireCvcRecollection(requireCvcRecollection)"
            ),
        )
        constructor(
            mode: Mode,
            paymentMethodTypes: List<String> = emptyList(),
            paymentMethodConfigurationId: String? = null,
            onBehalfOf: String? = null,
            requireCvcRecollection: Boolean = false,
        ) : this(mode) {
            this.paymentMethodTypes = paymentMethodTypes
            this.paymentMethodConfigurationId = paymentMethodConfigurationId
            this.onBehalfOf = onBehalfOf
            this.requireCvcRecollection = requireCvcRecollection
        }

        @Deprecated(
            message = DEPRECATED_CONSTRUCTOR_MESSAGE,
            replaceWith = ReplaceWith("IntentConfiguration(mode).paymentMethodTypes(paymentMethodTypes)"),
        )
        constructor(
            mode: Mode,
            paymentMethodTypes: List<String>,
        ) : this(mode) {
            this.paymentMethodTypes = paymentMethodTypes
        }

        @Deprecated(
            message = DEPRECATED_CONSTRUCTOR_MESSAGE,
            replaceWith = ReplaceWith(
                "IntentConfiguration(mode).paymentMethodTypes(paymentMethodTypes)" +
                    ".paymentMethodConfigurationId(paymentMethodConfigurationId)"
            ),
        )
        constructor(
            mode: Mode,
            paymentMethodTypes: List<String>,
            paymentMethodConfigurationId: String?,
        ) : this(mode) {
            this.paymentMethodTypes = paymentMethodTypes
            this.paymentMethodConfigurationId = paymentMethodConfigurationId
        }

        @Deprecated(
            message = DEPRECATED_CONSTRUCTOR_MESSAGE,
            replaceWith = ReplaceWith(
                "IntentConfiguration(mode).paymentMethodTypes(paymentMethodTypes)" +
                    ".paymentMethodConfigurationId(paymentMethodConfigurationId)" +
                    ".onBehalfOf(onBehalfOf)"
            ),
        )
        constructor(
            mode: Mode,
            paymentMethodTypes: List<String>,
            paymentMethodConfigurationId: String?,
            onBehalfOf: String?,
        ) : this(mode) {
            this.paymentMethodTypes = paymentMethodTypes
            this.paymentMethodConfigurationId = paymentMethodConfigurationId
            this.onBehalfOf = onBehalfOf
        }

        @SharedPaymentTokenSessionPreview
        @Deprecated(
            message = DEPRECATED_CONSTRUCTOR_MESSAGE,
            replaceWith = ReplaceWith(
                "IntentConfiguration(sharedPaymentTokenSessionWithMode)" +
                    ".sharedPaymentTokenSession(sellerDetails)" +
                    ".paymentMethodTypes(paymentMethodTypes)" +
                    ".paymentMethodConfigurationId(paymentMethodConfigurationId)" +
                    ".onBehalfOf(onBehalfOf)" +
                    ".requireCvcRecollection(requireCvcRecollection)"
            ),
        )
        @JvmOverloads
        constructor(
            sharedPaymentTokenSessionWithMode: Mode,
            sellerDetails: SellerDetails?,
            paymentMethodTypes: List<String> = emptyList(),
            paymentMethodConfigurationId: String? = null,
            onBehalfOf: String? = null,
            requireCvcRecollection: Boolean = false,
        ) : this(sharedPaymentTokenSessionWithMode) {
            sharedPaymentTokenSession(sellerDetails)
            this.paymentMethodTypes = paymentMethodTypes
            this.paymentMethodConfigurationId = paymentMethodConfigurationId
            this.onBehalfOf = onBehalfOf
            this.requireCvcRecollection = requireCvcRecollection
        }

        /**
         * A list of payment method types to display to the customer. If not set, we dynamically determine the payment
         * methods using your [Stripe Dashboard](https://dashboard.stripe.com/settings/payment_methods) settings.
         *
         * Set this to the same list you pass as `payment_method_types` when creating the PaymentIntent or SetupIntent
         * on your server. If you don't set that parameter on your server, leave this option unset.
         */
        fun paymentMethodTypes(paymentMethodTypes: List<String>): IntentConfiguration = apply {
            this.paymentMethodTypes = paymentMethodTypes
        }

        /**
         * A list of allowed payment method types to display. Incompatible types are filtered out.
         *
         * Set this to the same list you pass as `allowed_payment_method_types` when creating the PaymentIntent or
         * SetupIntent on your server. If you don't set that parameter on your server, leave this option unset.
         */
        fun allowedPaymentMethodTypes(allowedPaymentMethodTypes: List<String>): IntentConfiguration = apply {
            this.allowedPaymentMethodTypes = allowedPaymentMethodTypes
        }

        /**
         * A list of payment method types to exclude from dynamic payment methods.
         *
         * Set this to the same list you pass as `excluded_payment_method_types` when creating the PaymentIntent or
         * SetupIntent on your server. If you don't set that parameter on your server, leave this option unset.
         */
        fun excludedPaymentMethodTypes(excludedPaymentMethodTypes: List<String>): IntentConfiguration = apply {
            this.excludedPaymentMethodTypes = excludedPaymentMethodTypes
        }

        /**
         * The configuration ID (if any) for the selected payment method configuration.
         * See https://stripe.com/docs/payments/multiple-payment-method-configs for more information.
         */
        fun paymentMethodConfigurationId(paymentMethodConfigurationId: String?): IntentConfiguration = apply {
            this.paymentMethodConfigurationId = paymentMethodConfigurationId
        }

        /**
         * The account (if any) for which the funds of the intent are intended. See
         * [our docs](https://stripe.com/docs/api/payment_intents/object#payment_intent_object-on_behalf_of) for more info.
         */
        fun onBehalfOf(onBehalfOf: String?): IntentConfiguration = apply {
            this.onBehalfOf = onBehalfOf
        }

        /**
         * Whether the customer must re-enter the CVC of a saved card before paying. Defaults to `false`.
         */
        fun requireCvcRecollection(requireCvcRecollection: Boolean): IntentConfiguration = apply {
            this.requireCvcRecollection = requireCvcRecollection
        }

        /**
         * Configures [PaymentSheet] to create a shared payment token instead of confirming an intent.
         *
         * @param sellerDetails Details about the seller the shared payment token is created for.
         */
        @SharedPaymentTokenSessionPreview
        fun sharedPaymentTokenSession(sellerDetails: SellerDetails?): IntentConfiguration = apply {
            this.intentBehavior = IntentBehavior.SharedPaymentToken(sellerDetails?.build())
        }

        @Parcelize
        internal data class State(
            val mode: Mode.State,
            val paymentMethodTypes: List<String>,
            val allowedPaymentMethodTypes: List<String>,
            val excludedPaymentMethodTypes: List<String>,
            val paymentMethodConfigurationId: String?,
            val onBehalfOf: String?,
            val requireCvcRecollection: Boolean,
            val intentBehavior: IntentBehavior,
        ) : Parcelable

        internal fun build(): State = State(
            mode = mode.build(),
            paymentMethodTypes = paymentMethodTypes.toList(),
            allowedPaymentMethodTypes = allowedPaymentMethodTypes.toList(),
            excludedPaymentMethodTypes = excludedPaymentMethodTypes.toList(),
            paymentMethodConfigurationId = paymentMethodConfigurationId,
            onBehalfOf = onBehalfOf,
            requireCvcRecollection = requireCvcRecollection,
            intentBehavior = intentBehavior,
        )

        /**
         * Contains information about the desired payment or setup flow.
         */
        sealed class Mode {
            internal abstract fun build(): State

            internal sealed class State : Parcelable {
                abstract val setupFutureUse: SetupFutureUse?
                abstract val captureMethod: CaptureMethod?
            }

            /**
             * Use this if your integration creates a [PaymentIntent].
             *
             * @param amount Amount intended to be collected in the smallest currency unit
             * (e.g. 100 cents to charge $1.00). Shown in Google Pay, Buy now pay later UIs, the Pay
             * button, and influences available payment methods. See [our docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-amount) for more info.
             * @param currency Three-letter ISO currency code. Filters out payment methods based on
             * supported currency. See [our docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-currency) for more info.
             * @param captureMethod Controls when the funds will be captured from the customer's
             * account. See [our docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-capture_method) for more info.
             */
            @OptIn(PaymentMethodOptionsSetupFutureUsagePreview::class)
            class Payment(
                private val amount: Long,
                private val currency: String,
                private val captureMethod: CaptureMethod,
            ) : Mode() {
                private var setupFutureUse: SetupFutureUse? = null
                private var paymentMethodOptions: PaymentMethodOptions? = null

                @Deprecated(
                    message = DEPRECATED_CONSTRUCTOR_MESSAGE,
                    replaceWith = ReplaceWith(
                        "Payment(amount, currency, captureMethod).setupFutureUse(setupFutureUse)"
                    ),
                )
                constructor(
                    amount: Long,
                    currency: String,
                    setupFutureUse: SetupFutureUse? = null,
                    captureMethod: CaptureMethod,
                ) : this(amount, currency, captureMethod) {
                    this.setupFutureUse = setupFutureUse
                }

                @Deprecated(
                    message = DEPRECATED_CONSTRUCTOR_MESSAGE,
                    replaceWith = ReplaceWith(
                        "Payment(amount, currency, captureMethod).setupFutureUse(setupFutureUse)" +
                            ".paymentMethodOptions(paymentMethodOptions)"
                    ),
                )
                @JvmOverloads
                constructor(
                    amount: Long,
                    currency: String,
                    setupFutureUse: SetupFutureUse? = null,
                    captureMethod: CaptureMethod,
                    paymentMethodOptions: PaymentMethodOptions?,
                ) : this(amount, currency, captureMethod) {
                    this.setupFutureUse = setupFutureUse
                    this.paymentMethodOptions = paymentMethodOptions
                }

                /**
                 * Indicates that you intend to make future payments. See
                 * [our docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-setup_future_usage) for more info.
                 */
                fun setupFutureUse(setupFutureUse: SetupFutureUse?): Payment = apply {
                    this.setupFutureUse = setupFutureUse
                }

                /**
                 * Additional payment method options params. See
                 * [our docs](https://docs.stripe.com/api/payment_intents/create#create_payment_intent-payment_method_options)
                 * for more info.
                 */
                @PaymentMethodOptionsSetupFutureUsagePreview
                fun paymentMethodOptions(paymentMethodOptions: PaymentMethodOptions?): Payment = apply {
                    this.paymentMethodOptions = paymentMethodOptions
                }

                @Parcelize
                internal data class State(
                    val amount: Long,
                    val currency: String,
                    override val setupFutureUse: SetupFutureUse?,
                    override val captureMethod: CaptureMethod,
                    val paymentMethodOptions: PaymentMethodOptions.State?,
                ) : Mode.State()

                internal override fun build(): State = State(
                    amount = amount,
                    currency = currency,
                    setupFutureUse = setupFutureUse,
                    captureMethod = captureMethod,
                    paymentMethodOptions = paymentMethodOptions?.build(),
                )

                @PaymentMethodOptionsSetupFutureUsagePreview
                class PaymentMethodOptions() {
                    private var setupFutureUsageValues: Map<PaymentMethod.Type, SetupFutureUse> = emptyMap()

                    @Deprecated(
                        message = DEPRECATED_CONSTRUCTOR_MESSAGE,
                        replaceWith = ReplaceWith(
                            "PaymentMethodOptions().setupFutureUsageValues(setupFutureUsageValues)"
                        ),
                    )
                    constructor(
                        setupFutureUsageValues: Map<PaymentMethod.Type, SetupFutureUse>,
                    ) : this() {
                        this.setupFutureUsageValues = setupFutureUsageValues
                    }

                    /**
                     * Sets the [SetupFutureUse] value to use for each payment method type.
                     */
                    fun setupFutureUsageValues(
                        setupFutureUsageValues: Map<PaymentMethod.Type, SetupFutureUse>
                    ): PaymentMethodOptions = apply {
                        this.setupFutureUsageValues = setupFutureUsageValues
                    }

                    @Parcelize
                    internal data class State(
                        val setupFutureUsageValues: Map<PaymentMethod.Type, SetupFutureUse>,
                    ) : Parcelable

                    internal fun build(): State = State(
                        setupFutureUsageValues = setupFutureUsageValues.toMap(),
                    )
                }
            }

            /**
             * Use this if your integration creates a [SetupIntent].
             */
            class Setup() : Mode() {
                private var currency: String? = null
                private var setupFutureUse: SetupFutureUse = SetupFutureUse.OffSession

                @Deprecated(
                    message = DEPRECATED_CONSTRUCTOR_MESSAGE,
                    replaceWith = ReplaceWith("Setup().currency(currency).setupFutureUse(setupFutureUse)"),
                )
                constructor(
                    currency: String? = null,
                    setupFutureUse: SetupFutureUse = SetupFutureUse.OffSession,
                ) : this() {
                    this.currency = currency
                    this.setupFutureUse = setupFutureUse
                }

                @Deprecated(
                    message = DEPRECATED_CONSTRUCTOR_MESSAGE,
                    replaceWith = ReplaceWith("Setup().currency(currency)"),
                )
                constructor(
                    currency: String?,
                ) : this() {
                    this.currency = currency
                }

                /**
                 * Three-letter ISO currency code. Filters out payment methods based on supported
                 * currency. See [our docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-currency) for more info.
                 */
                fun currency(currency: String?): Setup = apply {
                    this.currency = currency
                }

                /**
                 * Indicates how you intend to use the payment method in the future. Defaults to
                 * [SetupFutureUse.OffSession]. See [our docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-setup_future_usage) for more info.
                 */
                fun setupFutureUse(setupFutureUse: SetupFutureUse): Setup = apply {
                    this.setupFutureUse = setupFutureUse
                }

                @Parcelize
                internal data class State(
                    val currency: String?,
                    override val setupFutureUse: SetupFutureUse,
                ) : Mode.State() {
                    override val captureMethod: CaptureMethod?
                        get() = null
                }

                internal override fun build(): State = State(
                    currency = currency,
                    setupFutureUse = setupFutureUse,
                )
            }
        }

        /**
         * Indicates that you intend to make future payments with this [PaymentIntent]'s payment
         * method. See [our docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-setup_future_usage) for more info.
         */
        enum class SetupFutureUse {

            /**
             * Use this if you intend to only reuse the payment method when your customer is present
             * in your checkout flow.
             */
            OnSession,

            /**
             * Use this if your customer may or may not be present in your checkout flow.
             */
            OffSession,

            /**
             * Use none if you do not intend to reuse this payment method and want to override the top-level
             * setup_future_usage value for this payment method.
             */
            None
        }

        /**
         * Controls when the funds will be captured.
         *
         * See [docs](https://stripe.com/docs/api/payment_intents/create#create_payment_intent-capture_method).
         */
        enum class CaptureMethod {

            /**
             * Stripe automatically captures funds when the customer authorizes the payment.
             */
            Automatic,

            /**
             * Stripe asynchronously captures funds when the customer authorizes the payment.
             * Recommended over [CaptureMethod.Automatic] due to improved latency, but may require
             * additional integration changes.
             */
            AutomaticAsync,

            /**
             * Place a hold on the funds when the customer authorizes the payment, but don't capture
             * the funds until later.
             *
             * **Note**: Not all payment methods support this.
             */
            Manual,
        }

        @SharedPaymentTokenSessionPreview
        class SellerDetails(
            private val businessName: String,
            private val networkId: String,
            private val externalId: String,
        ) {
            @Parcelize
            internal data class State(
                val businessName: String,
                val networkId: String,
                val externalId: String,
            ) : Parcelable

            internal fun build(): State = State(
                businessName = businessName,
                networkId = networkId,
                externalId = externalId,
            )
        }

        @OptIn(SharedPaymentTokenSessionPreview::class)
        internal sealed interface IntentBehavior : Parcelable {
            @Parcelize
            data object Default : IntentBehavior

            @Parcelize
            data class SharedPaymentToken(
                val sellerDetails: SellerDetails.State?,
            ) : IntentBehavior
        }

        companion object {

            /**
             * Pass this as the client secret into [CreateIntentResult.Success] to force
             * [PaymentSheet] to show success, dismiss the sheet without confirming the intent, and
             * return [PaymentSheetResult.Completed].
             *
             * **Note**: If provided, the SDK performs no action to complete the payment or setup.
             * It doesn't confirm a [PaymentIntent] or [SetupIntent] or handle next actions. You
             * should only use this if your integration can't create a [PaymentIntent] or
             * [SetupIntent]. It is your responsibility to ensure that you only pass this value if
             * the payment or setup is successful.
             */
            @DelicatePaymentSheetApi
            const val COMPLETE_WITHOUT_CONFIRMING_INTENT =
                IntentConfirmationInterceptor.COMPLETE_WITHOUT_CONFIRMING_INTENT

            private const val DEPRECATED_CONSTRUCTOR_MESSAGE =
                "Use the required-argument constructor and the builder methods instead."
        }
    }

    /**
     * [TermsDisplay] controls how mandates and legal agreements are displayed.
     * Use [TermsDisplay.NEVER] to never display legal agreements.
     * The default setting is [TermsDisplay.AUTOMATIC], which causes legal agreements to be shown only when necessary.
     */
    enum class TermsDisplay {
        /** Show legal agreements only when necessary */
        AUTOMATIC,

        /** Never show legal agreements */
        NEVER
    }

    /** Configuration for [PaymentSheet] **/
    @Parcelize
    @Poko
    class Configuration internal constructor(
        /**
         * Your customer-facing business name.
         *
         * The default value is the name of your app.
         */
        internal val merchantDisplayName: String,
        /**
         * If set, the customer can select a previously saved payment method within PaymentSheet.
         */
        internal val customer: CustomerConfiguration? = ConfigurationDefaults.customer,
        /**
         * Configuration related to the Stripe Customer making a payment.
         *
         * If set, PaymentSheet displays Google Pay as a payment option.
         */
        internal val googlePay: GooglePayConfiguration? = ConfigurationDefaults.googlePay,
        /**
         * The billing information for the customer.
         *
         * If set, PaymentSheet will pre-populate the form fields with the values provided.
         * If `billingDetailsCollectionConfiguration.attachDefaultsToPaymentMethod` is `true`,
         * these values will be attached to the payment method even if they are not collected by
         * the PaymentSheet UI.
         */
        internal val defaultBillingDetails: BillingDetails? = ConfigurationDefaults.billingDetails,
        /**
         * The shipping information for the customer.
         * If set, PaymentSheet will pre-populate the form fields with the values provided.
         * This is used to display a "Billing address is same as shipping" checkbox if `defaultBillingDetails` is not provided.
         * If `name` and `line1` are populated, it's also [attached to the PaymentIntent](https://stripe.com/docs/api/payment_intents/object#payment_intent_object-shipping) during payment.
         */
        internal val shippingDetails: AddressDetails? = ConfigurationDefaults.shippingDetails,
        /**
         * If true, allows payment methods that do not move money at the end of the checkout.
         * Defaults to false.
         *
         * Some payment methods can't guarantee you will receive funds from your customer at the end
         * of the checkout because they take time to settle (eg. most bank debits, like SEPA or ACH)
         * or require customer action to complete (e.g. OXXO, Konbini, Boleto). If this is set to
         * true, make sure your integration listens to webhooks for notifications on whether a
         * payment has succeeded or not.
         *
         * See [payment-notification](https://stripe.com/docs/payments/payment-methods#payment-notification).
         */
        internal val allowsDelayedPaymentMethods: Boolean = ConfigurationDefaults.allowsDelayedPaymentMethods,
        /**
         * If `true`, allows payment methods that require a shipping address, like Afterpay and
         * Affirm. Defaults to `false`.
         *
         * Set this to `true` if you collect shipping addresses via [shippingDetails] or
         * [FlowController.shippingDetails].
         *
         * **Note**: PaymentSheet considers this property `true` if `shipping` details are present
         * on the PaymentIntent when PaymentSheet loads.
         */
        internal val allowsPaymentMethodsRequiringShippingAddress: Boolean =
            ConfigurationDefaults.allowsPaymentMethodsRequiringShippingAddress,
        /**
         * Describes the appearance of Payment Sheet.
         */
        internal val appearance: Appearance = ConfigurationDefaults.appearance,
        /**
         * The label to use for the primary button.
         *
         * If not set, Payment Sheet will display suitable default labels for payment and setup
         * intents.
         */
        internal val primaryButtonLabel: String? = ConfigurationDefaults.primaryButtonLabel,
        /**
         * Describes how billing details should be collected.
         * All values default to `automatic`.
         * If `never` is used for a required field for the Payment Method used during checkout,
         * you **must** provide an appropriate value as part of [defaultBillingDetails].
         */
        internal val billingDetailsCollectionConfiguration: BillingDetailsCollectionConfiguration =
            ConfigurationDefaults.billingDetailsCollectionConfiguration,
        /**
         * A list of preferred networks that should be used to process payments
         * made with a co-branded card if your user hasn't selected a network
         * themselves.
         *
         * The first preferred network that matches any available network will
         * be used. If no preferred network is applicable, Stripe will select
         * the network.
         */
        internal val preferredNetworks: List<CardBrand> = ConfigurationDefaults.preferredNetworks,
        internal val allowsRemovalOfLastSavedPaymentMethod: Boolean =
            ConfigurationDefaults.allowsRemovalOfLastSavedPaymentMethod,
        internal val paymentMethodOrder: List<String> = ConfigurationDefaults.paymentMethodOrder,
        internal val externalPaymentMethods: List<String> = ConfigurationDefaults.externalPaymentMethods,
        internal val paymentMethodLayout: PaymentMethodLayout = ConfigurationDefaults.paymentMethodLayout,
        internal val cardBrandAcceptance: CardBrandAcceptance = ConfigurationDefaults.cardBrandAcceptance,
        internal val allowedCardFundingTypes: List<CardFundingType> = ConfigurationDefaults.allowedCardFundingTypes,
        internal val customPaymentMethods: List<CustomPaymentMethod> =
            ConfigurationDefaults.customPaymentMethods,
        internal val link: LinkConfiguration = ConfigurationDefaults.link,
        internal val walletButtons: WalletButtonsConfiguration = ConfigurationDefaults.walletButtons,
        internal val termsDisplay: Map<PaymentMethod.Type, TermsDisplay> = emptyMap(),
        internal val opensCardScannerAutomatically: Boolean = ConfigurationDefaults.opensCardScannerAutomatically,
        internal val userOverrideCountry: String? = ConfigurationDefaults.userOverrideCountry,
        internal val apiConfiguration: ApiConfiguration.State? = null,
    ) : Parcelable {

        @JvmOverloads
        constructor(
            /**
             * Your customer-facing business name.
             *
             * The default value is the name of your app.
             */
            merchantDisplayName: String,
            /**
             * If set, the customer can select a previously saved payment method within PaymentSheet.
             */
            customer: CustomerConfiguration? = ConfigurationDefaults.customer,
            /**
             * Configuration related to the Stripe Customer making a payment.
             *
             * If set, PaymentSheet displays Google Pay as a payment option.
             */
            googlePay: GooglePayConfiguration? = ConfigurationDefaults.googlePay,
            /**
             * The billing information for the customer.
             *
             * If set, PaymentSheet will pre-populate the form fields with the values provided.
             * If `billingDetailsCollectionConfiguration.attachDefaultsToPaymentMethod` is `true`,
             * these values will be attached to the payment method even if they are not collected by
             * the PaymentSheet UI.
             */
            defaultBillingDetails: BillingDetails? = ConfigurationDefaults.billingDetails,
            /**
             * The shipping information for the customer.
             * If set, PaymentSheet will pre-populate the form fields with the values provided.
             * This is used to display a "Billing address is same as shipping" checkbox if `defaultBillingDetails` is not provided.
             * If `name` and `line1` are populated, it's also [attached to the PaymentIntent](https://stripe.com/docs/api/payment_intents/object#payment_intent_object-shipping) during payment.
             */
            shippingDetails: AddressDetails? = ConfigurationDefaults.shippingDetails,
            /**
             * If true, allows payment methods that do not move money at the end of the checkout.
             * Defaults to false.
             *
             * Some payment methods can't guarantee you will receive funds from your customer at the end
             * of the checkout because they take time to settle (eg. most bank debits, like SEPA or ACH)
             * or require customer action to complete (e.g. OXXO, Konbini, Boleto). If this is set to
             * true, make sure your integration listens to webhooks for notifications on whether a
             * payment has succeeded or not.
             *
             * See [payment-notification](https://stripe.com/docs/payments/payment-methods#payment-notification).
             */
            allowsDelayedPaymentMethods: Boolean = ConfigurationDefaults.allowsDelayedPaymentMethods,
            /**
             * If `true`, allows payment methods that require a shipping address, like Afterpay and
             * Affirm. Defaults to `false`.
             *
             * Set this to `true` if you collect shipping addresses via [shippingDetails] or
             * [FlowController.shippingDetails].
             *
             * **Note**: PaymentSheet considers this property `true` if `shipping` details are present
             * on the PaymentIntent when PaymentSheet loads.
             */
            allowsPaymentMethodsRequiringShippingAddress: Boolean =
                ConfigurationDefaults.allowsPaymentMethodsRequiringShippingAddress,
            /**
             * Describes the appearance of Payment Sheet.
             */
            appearance: Appearance = ConfigurationDefaults.appearance,
            /**
             * The label to use for the primary button.
             *
             * If not set, Payment Sheet will display suitable default labels for payment and setup
             * intents.
             */
            primaryButtonLabel: String? = ConfigurationDefaults.primaryButtonLabel,
            /**
             * Describes how billing details should be collected.
             * All values default to `automatic`.
             * If `never` is used for a required field for the Payment Method used during checkout,
             * you **must** provide an appropriate value as part of [defaultBillingDetails].
             */
            billingDetailsCollectionConfiguration: BillingDetailsCollectionConfiguration =
                ConfigurationDefaults.billingDetailsCollectionConfiguration,
            /**
             * A list of preferred networks that should be used to process payments
             * made with a co-branded card if your user hasn't selected a network
             * themselves.
             *
             * The first preferred network that matches any available network will
             * be used. If no preferred network is applicable, Stripe will select
             * the network.
             */
            preferredNetworks: List<CardBrand> = ConfigurationDefaults.preferredNetworks,
        ) : this(
            merchantDisplayName = merchantDisplayName,
            customer = customer,
            googlePay = googlePay,
            defaultBillingDetails = defaultBillingDetails,
            shippingDetails = shippingDetails,
            allowsDelayedPaymentMethods = allowsDelayedPaymentMethods,
            allowsPaymentMethodsRequiringShippingAddress = allowsPaymentMethodsRequiringShippingAddress,
            appearance = appearance,
            primaryButtonLabel = primaryButtonLabel,
            billingDetailsCollectionConfiguration = billingDetailsCollectionConfiguration,
            preferredNetworks = preferredNetworks,
            allowsRemovalOfLastSavedPaymentMethod = ConfigurationDefaults.allowsRemovalOfLastSavedPaymentMethod,
            externalPaymentMethods = ConfigurationDefaults.externalPaymentMethods,
            customPaymentMethods = ConfigurationDefaults.customPaymentMethods,
            apiConfiguration = null,
        )

        /**
         * [Configuration] builder for cleaner object creation from Java.
         */
        @Suppress("TooManyFunctions")
        class Builder(
            private var merchantDisplayName: String
        ) {
            private var customer: CustomerConfiguration? = ConfigurationDefaults.customer
            private var googlePay: GooglePayConfiguration? = ConfigurationDefaults.googlePay
            private var defaultBillingDetails: BillingDetails? = ConfigurationDefaults.billingDetails
            private var shippingDetails: AddressDetails? = ConfigurationDefaults.shippingDetails
            private var allowsDelayedPaymentMethods: Boolean = ConfigurationDefaults.allowsDelayedPaymentMethods
            private var allowsPaymentMethodsRequiringShippingAddress: Boolean =
                ConfigurationDefaults.allowsPaymentMethodsRequiringShippingAddress
            private var appearance: Appearance = ConfigurationDefaults.appearance
            private var primaryButtonLabel: String? = ConfigurationDefaults.primaryButtonLabel
            private var billingDetailsCollectionConfiguration =
                ConfigurationDefaults.billingDetailsCollectionConfiguration
            private var preferredNetworks: List<CardBrand> = ConfigurationDefaults.preferredNetworks
            private var allowsRemovalOfLastSavedPaymentMethod: Boolean =
                ConfigurationDefaults.allowsRemovalOfLastSavedPaymentMethod
            private var paymentMethodOrder: List<String> = ConfigurationDefaults.paymentMethodOrder
            private var externalPaymentMethods: List<String> = ConfigurationDefaults.externalPaymentMethods
            private var paymentMethodLayout: PaymentMethodLayout = ConfigurationDefaults.paymentMethodLayout
            private var cardBrandAcceptance: CardBrandAcceptance = ConfigurationDefaults.cardBrandAcceptance
            private var allowedCardFundingTypes: List<CardFundingType> = ConfigurationDefaults.allowedCardFundingTypes
            private var link: PaymentSheet.LinkConfiguration = ConfigurationDefaults.link
            private var walletButtons: WalletButtonsConfiguration = ConfigurationDefaults.walletButtons
            private var termsDisplay: Map<PaymentMethod.Type, TermsDisplay> = emptyMap()
            private var opensCardScannerAutomatically: Boolean =
                ConfigurationDefaults.opensCardScannerAutomatically
            private var userOverrideCountry: String? = ConfigurationDefaults.userOverrideCountry
            private var apiConfiguration: ApiConfiguration.State? = null

            private var customPaymentMethods: List<CustomPaymentMethod> =
                ConfigurationDefaults.customPaymentMethods

            fun merchantDisplayName(merchantDisplayName: String) =
                apply { this.merchantDisplayName = merchantDisplayName }

            fun customer(customer: CustomerConfiguration?) =
                apply { this.customer = customer }

            fun googlePay(googlePay: GooglePayConfiguration?) =
                apply { this.googlePay = googlePay }

            fun defaultBillingDetails(defaultBillingDetails: BillingDetails?) =
                apply { this.defaultBillingDetails = defaultBillingDetails }

            fun shippingDetails(shippingDetails: AddressDetails?) =
                apply { this.shippingDetails = shippingDetails }

            fun allowsDelayedPaymentMethods(allowsDelayedPaymentMethods: Boolean) =
                apply { this.allowsDelayedPaymentMethods = allowsDelayedPaymentMethods }

            @Deprecated(
                message = "This no longer has an effect. Payment methods that require a shipping " +
                    "address are always allowed"
            )
            fun allowsPaymentMethodsRequiringShippingAddress(
                allowsPaymentMethodsRequiringShippingAddress: Boolean,
            ) = apply {
                this.allowsPaymentMethodsRequiringShippingAddress =
                    allowsPaymentMethodsRequiringShippingAddress
            }

            fun appearance(appearance: Appearance) =
                apply { this.appearance = appearance }

            fun primaryButtonLabel(primaryButtonLabel: String) =
                apply { this.primaryButtonLabel = primaryButtonLabel }

            fun billingDetailsCollectionConfiguration(
                billingDetailsCollectionConfiguration: BillingDetailsCollectionConfiguration
            ) = apply {
                this.billingDetailsCollectionConfiguration = billingDetailsCollectionConfiguration
            }

            fun preferredNetworks(
                preferredNetworks: List<CardBrand>
            ) = apply {
                this.preferredNetworks = preferredNetworks
            }

            @ExperimentalAllowsRemovalOfLastSavedPaymentMethodApi
            fun allowsRemovalOfLastSavedPaymentMethod(allowsRemovalOfLastSavedPaymentMethod: Boolean) = apply {
                this.allowsRemovalOfLastSavedPaymentMethod = allowsRemovalOfLastSavedPaymentMethod
            }

            /**
             * By default, PaymentSheet will use a dynamic ordering that optimizes payment method display for the
             * customer. You can override the default order in which payment methods are displayed in PaymentSheet with
             * a list of payment method types.
             *
             * See https://stripe.com/docs/api/payment_methods/object#payment_method_object-type for the list of valid
             *  types.
             * - Example: listOf("card", "klarna")
             * - Note: If you omit payment methods from this list, they’ll be automatically ordered by Stripe after the
             *  ones you provide. Invalid payment methods are ignored.
             */
            fun paymentMethodOrder(paymentMethodOrder: List<String>): Builder = apply {
                this.paymentMethodOrder = paymentMethodOrder
            }

            /**
             * External payment methods to display in PaymentSheet.
             *
             * If you specify any external payment methods here, you must also pass an
             * [ExternalPaymentMethodConfirmHandler] to the FlowController or PaymentSheet constructor.
             *
             * To learn more about external payment methods, see
             * https://docs.stripe.com/payments/external-payment-methods?platform=android. For the full list of
             * supported payment methods, see
             * https://docs.stripe.com/payments/external-payment-methods?platform=android#available-external-payment-methods.
             */
            @Deprecated(
                message = "External payment methods are deprecated. " +
                    "Use [custom payment methods](https://docs.stripe.com/payments/mobile/custom-payment-methods) " +
                    "instead.",
                level = DeprecationLevel.WARNING,
            )
            fun externalPaymentMethods(externalPaymentMethods: List<String>): Builder = apply {
                this.externalPaymentMethods = externalPaymentMethods
            }

            /**
             * The layout of payment methods in PaymentSheet. Defaults to [PaymentSheet.PaymentMethodLayout.Horizontal].
             * @see [PaymentSheet.PaymentMethodLayout] for the list of available layouts.
             */
            fun paymentMethodLayout(paymentMethodLayout: PaymentMethodLayout): Builder = apply {
                this.paymentMethodLayout = paymentMethodLayout
            }

            /**
             * By default, PaymentSheet will accept all supported cards by Stripe.
             * You can specify card brands PaymentSheet should block or allow
             * payment for by providing a list of those card brands.
             * **Note**: This is only a client-side solution.
             * **Note**: Card brand filtering is not currently supported in Link.
             */
            fun cardBrandAcceptance(
                cardBrandAcceptance: CardBrandAcceptance
            ) = apply {
                this.cardBrandAcceptance = cardBrandAcceptance
            }

            /**
             * By default, PaymentSheet will accept cards of all funding types (credit, debit,
             * prepaid, unknown).
             * You can specify which card funding types to allow.
             *
             * **Note**: This is only a client-side solution.
             * **Note**: Card funding filtering is not currently supported in Link.
             *
             * @param cardFundingTypes The list of allowed card funding types.
             */
            @CardFundingFilteringPrivatePreview
            fun allowedCardFundingTypes(
                cardFundingTypes: List<CardFundingType>
            ): Builder = apply {
                this.allowedCardFundingTypes = cardFundingTypes
            }

            /**
             * Configuration related to custom payment methods.
             *
             * If set, Payment Sheet will display the defined list of custom payment methods in the UI.
             */
            fun customPaymentMethods(
                customPaymentMethods: List<CustomPaymentMethod>,
            ) = apply {
                this.customPaymentMethods = customPaymentMethods
            }

            /**
             * Configuration related to Link.
             */
            fun link(link: PaymentSheet.LinkConfiguration): Builder = apply {
                this.link = link
            }

            /**
             * Configuration related to `WalletButtons`
             */
            @WalletButtonsPreview
            fun walletButtons(walletButtons: WalletButtonsConfiguration) = apply {
                this.walletButtons = walletButtons
            }

            /**
             * A map for specifying when legal agreements are displayed for each payment method type.
             * If the payment method is not specified in the list, the TermsDisplay value will default to automatic.
             */
            fun termsDisplay(termsDisplay: Map<PaymentMethod.Type, TermsDisplay>) = apply {
                this.termsDisplay = termsDisplay
            }

            /**
             * By default, the payment sheet offers a card scan button within the new card entry form.
             * When opensCardScannerAutomatically is set to true, the card entry form will
             * initialize with the card scanner already open.
             */
            fun opensCardScannerAutomatically(opensCardScannerAutomatically: Boolean) = apply {
                this.opensCardScannerAutomatically = opensCardScannerAutomatically
            }

            @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
            fun userOverrideCountry(userOverrideCountry: String?) = apply {
                this.userOverrideCountry = userOverrideCountry
            }

            /**
             * Sets the API credentials to use for PaymentSheet or FlowController.
             *
             * When not set, the payment element uses the credentials initialized through
             * [com.stripe.android.PaymentConfiguration].
             */
            @ApiConfigurationPreview
            fun apiConfiguration(apiConfiguration: ApiConfiguration) = apply {
                this.apiConfiguration = apiConfiguration.build()
            }

            fun build() = Configuration(
                merchantDisplayName = merchantDisplayName,
                customer = customer,
                googlePay = googlePay,
                defaultBillingDetails = defaultBillingDetails,
                shippingDetails = shippingDetails,
                allowsDelayedPaymentMethods = allowsDelayedPaymentMethods,
                allowsPaymentMethodsRequiringShippingAddress = allowsPaymentMethodsRequiringShippingAddress,
                appearance = appearance,
                primaryButtonLabel = primaryButtonLabel,
                billingDetailsCollectionConfiguration = billingDetailsCollectionConfiguration,
                preferredNetworks = preferredNetworks,
                allowsRemovalOfLastSavedPaymentMethod = allowsRemovalOfLastSavedPaymentMethod,
                paymentMethodOrder = paymentMethodOrder,
                externalPaymentMethods = externalPaymentMethods,
                paymentMethodLayout = paymentMethodLayout,
                cardBrandAcceptance = cardBrandAcceptance,
                allowedCardFundingTypes = allowedCardFundingTypes,
                customPaymentMethods = customPaymentMethods,
                link = link,
                walletButtons = walletButtons,
                termsDisplay = termsDisplay,
                opensCardScannerAutomatically = opensCardScannerAutomatically,
                userOverrideCountry = userOverrideCountry,
                apiConfiguration = apiConfiguration,
            )
        }

        internal companion object {
            fun default(context: Context): Configuration {
                val appName = context.applicationInfo.loadLabel(context.packageManager).toString()
                return Configuration(appName)
            }
        }

        @OptIn(
            ExperimentalAllowsRemovalOfLastSavedPaymentMethodApi::class,
            WalletButtonsPreview::class,
            CardFundingFilteringPrivatePreview::class,
            AddressAutocompletePreview::class,
        )
        @Suppress("DEPRECATION")
        internal fun newBuilder(): Builder = Builder(merchantDisplayName)
            .customer(customer)
            .googlePay(googlePay)
            .defaultBillingDetails(defaultBillingDetails)
            .shippingDetails(shippingDetails)
            .allowsDelayedPaymentMethods(allowsDelayedPaymentMethods)
            .appearance(appearance)
            .billingDetailsCollectionConfiguration(billingDetailsCollectionConfiguration)
            .preferredNetworks(preferredNetworks)
            .allowsRemovalOfLastSavedPaymentMethod(allowsRemovalOfLastSavedPaymentMethod)
            .paymentMethodOrder(paymentMethodOrder)
            .externalPaymentMethods(externalPaymentMethods)
            .paymentMethodLayout(paymentMethodLayout)
            .cardBrandAcceptance(cardBrandAcceptance)
            .allowedCardFundingTypes(allowedCardFundingTypes)
            .customPaymentMethods(customPaymentMethods)
            .link(link)
            .walletButtons(walletButtons)
            .termsDisplay(termsDisplay)
            .opensCardScannerAutomatically(opensCardScannerAutomatically)
            .apply {
                primaryButtonLabel?.let { primaryButtonLabel(it) }
                userOverrideCountry?.let { userOverrideCountry(it) }
                apiConfiguration?.let {
                    apiConfiguration(
                        ApiConfiguration(it.publishableKey)
                            .stripeAccountId(it.stripeAccountId)
                            .betas(it.betas)
                    )
                }
            }
    }

    /**
     * Defines the layout orientations available for displaying payment methods in PaymentSheet.
     */
    enum class PaymentMethodLayout {
        /**
         * Payment methods are arranged horizontally.
         * Users can swipe left or right to navigate through different payment methods.
         */
        Horizontal,

        /**
         * Payment methods are arranged vertically.
         * Users can scroll up or down to navigate through different payment methods.
         */
        Vertical,

        /**
         * This lets Stripe choose the best layout for payment methods in the sheet.
         */
        Automatic
    }

    /**
     * Determines which color set Payment Element should use.
     */
    enum class ThemeMode {
        /**
         * Use the system light or dark mode setting. This will use value from [AppCompatDelegate.getDefaultNightMode].
         */
        Automatic,

        /**
         * Always use the light color set. This will override value from [AppCompatDelegate.getDefaultNightMode]
         * for Payment Element only.
         */
        AlwaysLight,

        /**
         * Always use the dark color set. This will override value from [AppCompatDelegate.getDefaultNightMode] for
         * Payment Element only.
         */
        AlwaysDark;

        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        companion object {
            @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
            val default = Automatic
        }
    }

    @Parcelize
    @Poko
    class Appearance
    @OptIn(AppearanceAPIAdditionsPreview::class)
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    constructor(
        /**
         * Describes the colors used while the system is in light mode.
         */
        internal val colorsLight: Colors = Colors.defaultLight,
        /**
         * Describes the colors used while the system is in dark mode.
         */
        internal val colorsDark: Colors = Colors.defaultDark,
        /**
         * Determines which color set Payment Element should use.
         */
        internal val themeMode: ThemeMode = ThemeMode.default,
        /**
         * Describes the appearance of shapes.
         */
        internal val shapes: Shapes = Shapes.default,
        /**
         * Describes the typography used for text.
         */
        internal val typography: Typography = Typography.default,
        /**
         * Describes the appearance of the primary button (e.g., the "Pay" button).
         */
        internal val primaryButton: PrimaryButton = PrimaryButton(),
        /**
         * Describes the appearance of the Embedded Payment Element
         */
        internal val embeddedAppearance: Embedded = Embedded.default,
        /**
         * Describes the inset values used for all forms
         */
        internal val formInsetValues: Insets = Insets.defaultFormInsetValues,
        /**
         * Defines spacing between conceptual sections of a form. This does not control padding
         * between input fields. Negative values will also be ignored and default spacing will
         * be applied.
         */
        internal val sectionSpacing: Spacing = Spacing.defaultSectionSpacing,
        /**
         * Defines spacing inside the input fields of a form.
         */
        internal val textFieldInsets: Insets = Insets.defaultTextFieldInsets,
        /**
         * Defines the visual style of icons in Payment Element
         */
        internal val iconStyle: IconStyle = IconStyle.default,
        internal val verticalModeRowPadding: Float = StripeThemeDefaults.verticalModeRowPadding,
    ) : Parcelable {
        constructor() : this(
            colorsLight = Colors.defaultLight,
            colorsDark = Colors.defaultDark,
            shapes = Shapes.default,
            typography = Typography.default,
            primaryButton = PrimaryButton(),
        )

        constructor(
            colorsLight: Colors = Colors.defaultLight,
            colorsDark: Colors = Colors.defaultDark,
            shapes: Shapes = Shapes.default,
            typography: Typography = Typography.default,
            primaryButton: PrimaryButton = PrimaryButton(),
        ) : this(
            colorsLight = colorsLight,
            colorsDark = colorsDark,
            shapes = shapes,
            typography = typography,
            primaryButton = primaryButton,
            embeddedAppearance = Embedded.default
        )

        @OptIn(AppearanceAPIAdditionsPreview::class)
        constructor(
            colorsLight: Colors = Colors.defaultLight,
            colorsDark: Colors = Colors.defaultDark,
            shapes: Shapes = Shapes.default,
            typography: Typography = Typography.default,
            primaryButton: PrimaryButton = PrimaryButton(),
            embeddedAppearance: Embedded = Embedded.default,
            formInsetValues: Insets = Insets.defaultFormInsetValues,
        ) : this(
            colorsLight = colorsLight,
            colorsDark = colorsDark,
            shapes = shapes,
            typography = typography,
            primaryButton = primaryButton,
            embeddedAppearance = embeddedAppearance,
            formInsetValues = formInsetValues,
            sectionSpacing = Spacing.defaultSectionSpacing,
        )

        fun getColors(isDark: Boolean): Colors {
            return if (isDark) colorsDark else colorsLight
        }

        @Parcelize
        @Poko
        @OptIn(AppearanceAPIAdditionsPreview::class)
        class Embedded internal constructor(
            internal val style: RowStyle,
            internal val paymentMethodIconMargins: Insets?,
            internal val titleFont: Typography.Font?,
            internal val subtitleFont: Typography.Font?,
        ) : Parcelable {

            constructor(
                style: RowStyle
            ) : this(
                style = style,
                paymentMethodIconMargins = null,
                titleFont = null,
                subtitleFont = null
            )

            internal companion object {
                val default = Embedded(
                    style = RowStyle.FlatWithRadio.default
                )
            }

            @Parcelize
            sealed class RowStyle : Parcelable {

                internal abstract fun hasSeparators(): Boolean
                internal abstract fun startSeparatorHasDefaultInset(): Boolean

                @Parcelize
                @Poko
                class FlatWithRadio internal constructor(
                    internal val separatorThicknessDp: Float,
                    internal val startSeparatorInsetDp: Float,
                    internal val endSeparatorInsetDp: Float,
                    internal val topSeparatorEnabled: Boolean,
                    internal val bottomSeparatorEnabled: Boolean,
                    internal val additionalVerticalInsetsDp: Float,
                    internal val horizontalInsetsDp: Float,
                    internal val colorsLight: Colors,
                    internal val colorsDark: Colors
                ) : RowStyle() {
                    override fun hasSeparators() = true
                    override fun startSeparatorHasDefaultInset() = true
                    internal fun getColors(isDark: Boolean): Colors = if (isDark) colorsDark else colorsLight

                    @Parcelize
                    @Poko
                    class Colors(
                        @ColorInt
                        internal val separatorColor: Int,
                        @ColorInt
                        internal val selectedColor: Int,
                        @ColorInt
                        internal val unselectedColor: Int,
                    ) : Parcelable {

                        class Builder private constructor(
                            private var separatorColor: Int,
                            private var selectedColor: Int,
                            private var unselectedColor: Int,
                        ) {

                            /**
                             * The color of the separator line between rows.
                             */
                            fun separatorColor(@ColorInt color: Int) = apply {
                                this.separatorColor = color
                            }

                            /**
                             * The color of the radio button when selected.
                             */
                            fun selectedColor(@ColorInt color: Int) = apply {
                                this.selectedColor = color
                            }

                            /**
                             * The color of the radio button when unselected.
                             */
                            fun unselectedColor(@ColorInt color: Int) = apply {
                                this.unselectedColor = color
                            }

                            fun build(): Colors {
                                return Colors(
                                    separatorColor = separatorColor,
                                    selectedColor = selectedColor,
                                    unselectedColor = unselectedColor
                                )
                            }

                            companion object {

                                /**
                                 * Creates a [Builder] prepopulated with default light mode values.
                                 */
                                fun light(): Builder = Builder(
                                    separatorColor = StripeThemeDefaults.radioColorsLight.separatorColor.toArgb(),
                                    selectedColor = StripeThemeDefaults.radioColorsLight.selectedColor.toArgb(),
                                    unselectedColor = StripeThemeDefaults.radioColorsLight.unselectedColor.toArgb()
                                )

                                /**
                                 * Creates a [Builder] prepopulated with default dark mode values.
                                 */
                                fun dark(): Builder = Builder(
                                    separatorColor = StripeThemeDefaults.radioColorsDark.separatorColor.toArgb(),
                                    selectedColor = StripeThemeDefaults.radioColorsDark.selectedColor.toArgb(),
                                    unselectedColor = StripeThemeDefaults.radioColorsDark.unselectedColor.toArgb()
                                )
                            }
                        }
                    }

                    internal companion object {
                        val default: FlatWithRadio = Builder().build()
                    }

                    class Builder {
                        private var separatorThicknessDp = StripeThemeDefaults.flat.separatorThickness
                        private var startSeparatorInsetDp = StripeThemeDefaults.flat.separatorInsets
                        private var endSeparatorInsetDp = StripeThemeDefaults.flat.separatorInsets
                        private var topSeparatorEnabled = StripeThemeDefaults.flat.topSeparatorEnabled
                        private var bottomSeparatorEnabled = StripeThemeDefaults.flat.bottomSeparatorEnabled
                        private var additionalVerticalInsetsDp = StripeThemeDefaults.embeddedCommon
                            .additionalVerticalInsetsDp
                        private var horizontalInsetsDp = StripeThemeDefaults.embeddedCommon.horizontalInsetsDp
                        private var colorsLight = Colors.Builder.light().build()
                        private var colorsDark = Colors.Builder.dark().build()

                        /**
                         * The thickness of the separator line between rows.
                         */
                        fun separatorThicknessDp(thickness: Float) = apply {
                            this.separatorThicknessDp = thickness
                        }

                        /**
                         * The start inset of the separator line between rows.
                         */
                        fun startSeparatorInsetDp(inset: Float) = apply {
                            this.startSeparatorInsetDp = inset
                        }

                        /**
                         * The end inset of the separator line between rows.
                         */
                        fun endSeparatorInsetDp(inset: Float) = apply {
                            this.endSeparatorInsetDp = inset
                        }

                        /**
                         * Determines if the top separator is visible at the top of the Embedded Mobile Payment Element.
                         */
                        fun topSeparatorEnabled(enabled: Boolean) = apply {
                            this.topSeparatorEnabled = enabled
                        }

                        /**
                         * Determines if the bottom separator is visible at the bottom of the Embedded Mobile Payment
                         * Element.
                         */
                        fun bottomSeparatorEnabled(enabled: Boolean) = apply {
                            this.bottomSeparatorEnabled = enabled
                        }

                        /**
                         * Additional vertical insets applied to a payment method row.
                         * - Note: Increasing this value increases the height of each row.
                         */
                        fun additionalVerticalInsetsDp(insets: Float) = apply {
                            this.additionalVerticalInsetsDp = insets
                        }

                        /**
                         * Horizontal insets applied to a payment method row.
                         */
                        fun horizontalInsetsDp(insets: Float) = apply {
                            this.horizontalInsetsDp = insets
                        }

                        /**
                         * Describes the colors used while the system is in light mode.
                         */
                        fun colorsLight(colors: Colors) = apply {
                            this.colorsLight = colors
                        }

                        /**
                         * Describes the colors used while the system is in dark mode.
                         */
                        fun colorsDark(colors: Colors) = apply {
                            this.colorsDark = colors
                        }

                        fun build(): FlatWithRadio {
                            return FlatWithRadio(
                                separatorThicknessDp = separatorThicknessDp,
                                startSeparatorInsetDp = startSeparatorInsetDp,
                                endSeparatorInsetDp = endSeparatorInsetDp,
                                topSeparatorEnabled = topSeparatorEnabled,
                                bottomSeparatorEnabled = bottomSeparatorEnabled,
                                additionalVerticalInsetsDp = additionalVerticalInsetsDp,
                                horizontalInsetsDp = horizontalInsetsDp,
                                colorsLight = colorsLight,
                                colorsDark = colorsDark
                            )
                        }
                    }
                }

                @Parcelize
                @Poko
                class FlatWithCheckmark internal constructor(
                    internal val separatorThicknessDp: Float,
                    internal val startSeparatorInsetDp: Float,
                    internal val endSeparatorInsetDp: Float,
                    internal val topSeparatorEnabled: Boolean,
                    internal val bottomSeparatorEnabled: Boolean,
                    internal val checkmarkInsetDp: Float,
                    internal val additionalVerticalInsetsDp: Float,
                    internal val horizontalInsetsDp: Float,
                    internal val colorsLight: Colors,
                    internal val colorsDark: Colors
                ) : RowStyle() {
                    @Parcelize
                    @Poko
                    class Colors(
                        @ColorInt
                        internal val separatorColor: Int,
                        @ColorInt
                        internal val checkmarkColor: Int,
                    ) : Parcelable {

                        class Builder private constructor(
                            private var separatorColor: Int,
                            private var checkmarkColor: Int,
                        ) {

                            /**
                             * The color of the separator line between rows.
                             */
                            fun separatorColor(@ColorInt color: Int) = apply {
                                this.separatorColor = color
                            }

                            /**
                             * The color of the checkmark.
                             */
                            fun checkmarkColor(@ColorInt color: Int) = apply {
                                this.checkmarkColor = color
                            }

                            fun build(): Colors {
                                return Colors(
                                    separatorColor = separatorColor,
                                    checkmarkColor = checkmarkColor
                                )
                            }

                            companion object {

                                /**
                                 * Creates a [Builder] prepopulated with default light mode values.
                                 */
                                fun light(): Builder = Builder(
                                    separatorColor = StripeThemeDefaults.checkmarkColorsLight.separatorColor.toArgb(),
                                    checkmarkColor = StripeThemeDefaults.checkmarkColorsLight.checkmarkColor.toArgb()
                                )

                                /**
                                 * Creates a [Builder] prepopulated with default dark mode values.
                                 */
                                fun dark(): Builder = Builder(
                                    separatorColor = StripeThemeDefaults.checkmarkColorsDark.separatorColor.toArgb(),
                                    checkmarkColor = StripeThemeDefaults.checkmarkColorsDark.checkmarkColor.toArgb()
                                )
                            }
                        }
                    }

                    override fun hasSeparators() = true
                    override fun startSeparatorHasDefaultInset() = false
                    internal fun getColors(isDark: Boolean): Colors = if (isDark) colorsDark else colorsLight

                    internal companion object {
                        val default: FlatWithCheckmark = Builder().build()
                    }

                    class Builder {
                        private var separatorThicknessDp = StripeThemeDefaults.flat.separatorThickness
                        private var startSeparatorInsetDp = StripeThemeDefaults.flat.separatorInsets
                        private var endSeparatorInsetDp = StripeThemeDefaults.flat.separatorInsets
                        private var topSeparatorEnabled = StripeThemeDefaults.flat.topSeparatorEnabled
                        private var bottomSeparatorEnabled = StripeThemeDefaults.flat.bottomSeparatorEnabled
                        private var checkmarkInsetDp = StripeThemeDefaults.embeddedCommon.checkmarkInsetDp
                        private var additionalVerticalInsetsDp = StripeThemeDefaults.embeddedCommon
                            .additionalVerticalInsetsDp
                        private var horizontalInsetsDp = StripeThemeDefaults.embeddedCommon.horizontalInsetsDp
                        private var colorsLight = Colors.Builder.light().build()
                        private var colorsDark = Colors.Builder.dark().build()

                        /**
                         * The thickness of the separator line between rows.
                         */
                        fun separatorThicknessDp(thickness: Float) = apply {
                            this.separatorThicknessDp = thickness
                        }

                        /**
                         * The start inset of the separator line between rows.
                         */
                        fun startSeparatorInsetDp(inset: Float) = apply {
                            this.startSeparatorInsetDp = inset
                        }

                        /**
                         * The end inset of the separator line between rows.
                         */
                        fun endSeparatorInsetDp(inset: Float) = apply {
                            this.endSeparatorInsetDp = inset
                        }

                        /**
                         * Determines if the top separator is visible at the top of the Embedded Mobile Payment Element.
                         */
                        fun topSeparatorEnabled(enabled: Boolean) = apply {
                            this.topSeparatorEnabled = enabled
                        }

                        /**
                         * Determines if the bottom separator is visible at the bottom of the Embedded Mobile Payment
                         * Element.
                         */
                        fun bottomSeparatorEnabled(enabled: Boolean) = apply {
                            this.bottomSeparatorEnabled = enabled
                        }

                        /**
                         * Inset of the checkmark from the end of the row.
                         */
                        fun checkmarkInsetDp(insets: Float) = apply {
                            this.checkmarkInsetDp = insets
                        }

                        /**
                         * Additional vertical insets applied to a payment method row.
                         * - Note: Increasing this value increases the height of each row.
                         */
                        fun additionalVerticalInsetsDp(insets: Float) = apply {
                            this.additionalVerticalInsetsDp = insets
                        }

                        /**
                         * Horizontal insets applied to a payment method row.
                         */
                        fun horizontalInsetsDp(insets: Float) = apply {
                            this.horizontalInsetsDp = insets
                        }

                        /**
                         * Describes the colors used while the system is in light mode.
                         */
                        fun colorsLight(colors: Colors) = apply {
                            this.colorsLight = colors
                        }

                        /**
                         * Describes the colors used while the system is in dark mode.
                         */
                        fun colorsDark(colors: Colors) = apply {
                            this.colorsDark = colors
                        }

                        fun build(): FlatWithCheckmark {
                            return FlatWithCheckmark(
                                separatorThicknessDp = separatorThicknessDp,
                                startSeparatorInsetDp = startSeparatorInsetDp,
                                endSeparatorInsetDp = endSeparatorInsetDp,
                                topSeparatorEnabled = topSeparatorEnabled,
                                bottomSeparatorEnabled = bottomSeparatorEnabled,
                                checkmarkInsetDp = checkmarkInsetDp,
                                additionalVerticalInsetsDp = additionalVerticalInsetsDp,
                                horizontalInsetsDp = horizontalInsetsDp,
                                colorsLight = colorsLight,
                                colorsDark = colorsDark
                            )
                        }
                    }
                }

                @Parcelize
                @Poko
                class FloatingButton internal constructor(
                    internal val spacingDp: Float,
                    internal val additionalInsetsDp: Float,
                ) : RowStyle() {
                    override fun hasSeparators() = false
                    override fun startSeparatorHasDefaultInset() = false

                    internal companion object {
                        val default = FloatingButton(
                            spacingDp = StripeThemeDefaults.floating.spacing,
                            additionalInsetsDp = StripeThemeDefaults.embeddedCommon.additionalVerticalInsetsDp
                        )
                    }

                    class Builder {
                        private var spacingDp = StripeThemeDefaults.floating.spacing
                        private var additionalInsetsDp = StripeThemeDefaults.embeddedCommon.additionalVerticalInsetsDp

                        /**
                         * The spacing between payment method rows.
                         */
                        fun spacingDp(spacing: Float) = apply {
                            this.spacingDp = spacing
                        }

                        /**
                         * Additional vertical insets applied to a payment method row.
                         * - Note: Increasing this value increases the height of each row.
                         */
                        fun additionalInsetsDp(insets: Float) = apply {
                            this.additionalInsetsDp = insets
                        }

                        fun build(): FloatingButton {
                            return FloatingButton(
                                spacingDp = spacingDp,
                                additionalInsetsDp = additionalInsetsDp
                            )
                        }
                    }
                }

                @Parcelize
                @Poko
                class FlatWithDisclosure internal constructor(
                    internal val separatorThicknessDp: Float,
                    internal val startSeparatorInsetDp: Float,
                    internal val endSeparatorInsetDp: Float,
                    internal val topSeparatorEnabled: Boolean,
                    internal val additionalVerticalInsetsDp: Float,
                    internal val bottomSeparatorEnabled: Boolean,
                    internal val horizontalInsetsDp: Float,
                    internal val colorsLight: Colors,
                    internal val colorsDark: Colors,
                    @DrawableRes
                    internal val disclosureIconRes: Int
                ) : RowStyle() {
                    internal constructor(
                        context: Context,
                        @DimenRes separatorThicknessRes: Int,
                        @DimenRes startSeparatorInsetRes: Int,
                        @DimenRes endSeparatorInsetRes: Int,
                        topSeparatorEnabled: Boolean,
                        bottomSeparatorEnabled: Boolean,
                        @DimenRes additionalVerticalInsetsRes: Int,
                        @DimenRes horizontalInsetsRes: Int,
                        colorsLight: Colors,
                        colorsDark: Colors
                    ) : this(
                        separatorThicknessDp = context.getRawValueFromDimenResource(separatorThicknessRes),
                        startSeparatorInsetDp = context.getRawValueFromDimenResource(startSeparatorInsetRes),
                        endSeparatorInsetDp = context.getRawValueFromDimenResource(endSeparatorInsetRes),
                        topSeparatorEnabled = topSeparatorEnabled,
                        bottomSeparatorEnabled = bottomSeparatorEnabled,
                        additionalVerticalInsetsDp = context.getRawValueFromDimenResource(additionalVerticalInsetsRes),
                        horizontalInsetsDp = context.getRawValueFromDimenResource(horizontalInsetsRes),
                        colorsLight = colorsLight,
                        colorsDark = colorsDark,
                        disclosureIconRes = R.drawable.stripe_ic_chevron_right
                    )

                    @Parcelize
                    @Poko
                    class Colors(
                        @ColorInt
                        internal val separatorColor: Int,
                        @ColorInt
                        internal val disclosureColor: Int,
                    ) : Parcelable {

                        class Builder private constructor(
                            private var separatorColor: Int,
                            private var disclosureColor: Int,
                        ) {

                            /**
                             * The color of the separator line between rows.
                             */
                            fun separatorColor(@ColorInt color: Int) = apply {
                                this.separatorColor = color
                            }

                            /**
                             * The color of the disclosure icon.
                             */
                            fun disclosureColor(@ColorInt color: Int) = apply {
                                this.disclosureColor = color
                            }

                            fun build(): Colors {
                                return Colors(
                                    separatorColor = separatorColor,
                                    disclosureColor = disclosureColor
                                )
                            }

                            companion object {
                                /**
                                 * Creates a [Builder] prepopulated with default light mode values.
                                 */
                                fun light(): Builder = Builder(
                                    separatorColor = StripeThemeDefaults.disclosureColorsLight.separatorColor.toArgb(),
                                    disclosureColor = StripeThemeDefaults.disclosureColorsLight.disclosureColor.toArgb()
                                )

                                /**
                                 * Creates a [Builder] prepopulated with default dark mode values.
                                 */
                                fun dark(): Builder = Builder(
                                    separatorColor = StripeThemeDefaults.disclosureColorsDark.separatorColor.toArgb(),
                                    disclosureColor = StripeThemeDefaults.disclosureColorsDark.disclosureColor.toArgb()
                                )
                            }
                        }
                    }

                    override fun hasSeparators() = true
                    override fun startSeparatorHasDefaultInset() = false
                    internal fun getColors(isDark: Boolean): Colors = if (isDark) colorsDark else colorsLight

                    internal companion object {
                        val default: FlatWithDisclosure = Builder().build()
                    }

                    class Builder {
                        private var separatorThicknessDp = StripeThemeDefaults.flat.separatorThickness
                        private var startSeparatorInsetDp = StripeThemeDefaults.flat.separatorInsets
                        private var endSeparatorInsetDp = StripeThemeDefaults.flat.separatorInsets
                        private var topSeparatorEnabled = StripeThemeDefaults.flat.topSeparatorEnabled
                        private var bottomSeparatorEnabled = StripeThemeDefaults.flat.bottomSeparatorEnabled
                        private var additionalVerticalInsetsDp = StripeThemeDefaults.embeddedCommon
                            .additionalVerticalInsetsDp
                        private var horizontalInsetsDp = StripeThemeDefaults.embeddedCommon.horizontalInsetsDp
                        private var colorsLight = Colors.Builder.light().build()
                        private var colorsDark = Colors.Builder.dark().build()
                        private var disclosureIconRes: Int = R.drawable.stripe_ic_chevron_right

                        /**
                         * The thickness of the separator line between rows.
                         */
                        fun separatorThicknessDp(thickness: Float) = apply {
                            this.separatorThicknessDp = thickness
                        }

                        /**
                         * The start inset of the separator line between rows.
                         */
                        fun startSeparatorInsetDp(inset: Float) = apply {
                            this.startSeparatorInsetDp = inset
                        }

                        /**
                         * The end inset of the separator line between rows.
                         */
                        fun endSeparatorInsetDp(inset: Float) = apply {
                            this.endSeparatorInsetDp = inset
                        }

                        /**
                         * Determines if the top separator is visible at the top of the Embedded Mobile Payment Element.
                         */
                        fun topSeparatorEnabled(enabled: Boolean) = apply {
                            this.topSeparatorEnabled = enabled
                        }

                        /**
                         * Determines if the bottom separator is visible at the bottom of the Embedded Mobile Payment
                         * Element.
                         */
                        fun bottomSeparatorEnabled(enabled: Boolean) = apply {
                            this.bottomSeparatorEnabled = enabled
                        }

                        /**
                         * Additional vertical insets applied to a payment method row.
                         * - Note: Increasing this value increases the height of each row.
                         */
                        fun additionalVerticalInsetsDp(insets: Float) = apply {
                            this.additionalVerticalInsetsDp = insets
                        }

                        /**
                         * Horizontal insets applied to a payment method row.
                         */
                        fun horizontalInsetsDp(insets: Float) = apply {
                            this.horizontalInsetsDp = insets
                        }

                        /**
                         * Describes the colors used while the system is in light mode.
                         */
                        fun colorsLight(colors: Colors) = apply {
                            this.colorsLight = colors
                        }

                        /**
                         * Describes the colors used while the system is in dark mode.
                         */
                        fun colorsDark(colors: Colors) = apply {
                            this.colorsDark = colors
                        }

                        /**
                         * The drawable displayed on the end of the row - typically, a chevron. This should be
                         * a resource ID value.
                         * - Note: If not set, uses a default chevron.
                         */
                        @AppearanceAPIAdditionsPreview
                        fun disclosureIconRes(@DrawableRes iconRes: Int) = apply {
                            this.disclosureIconRes = iconRes
                        }

                        fun build(): FlatWithDisclosure {
                            return FlatWithDisclosure(
                                separatorThicknessDp = separatorThicknessDp,
                                startSeparatorInsetDp = startSeparatorInsetDp,
                                endSeparatorInsetDp = endSeparatorInsetDp,
                                topSeparatorEnabled = topSeparatorEnabled,
                                bottomSeparatorEnabled = bottomSeparatorEnabled,
                                additionalVerticalInsetsDp = additionalVerticalInsetsDp,
                                horizontalInsetsDp = horizontalInsetsDp,
                                colorsLight = colorsLight,
                                colorsDark = colorsDark,
                                disclosureIconRes = disclosureIconRes
                            )
                        }
                    }
                }
            }

            @OptIn(AppearanceAPIAdditionsPreview::class)
            class Builder {
                private var rowStyle: RowStyle = default.style
                private var paymentMethodIconMargins: Insets? = null
                private var titleFont: Typography.Font? = null
                private var subtitleFont: Typography.Font? = null

                fun rowStyle(rowStyle: RowStyle) = apply {
                    this.rowStyle = rowStyle
                }

                @AppearanceAPIAdditionsPreview
                fun paymentMethodIconMargins(margins: Insets?) = apply {
                    this.paymentMethodIconMargins = margins
                }

                @AppearanceAPIAdditionsPreview
                fun titleFont(font: Typography.Font?) = apply {
                    this.titleFont = font
                }

                @AppearanceAPIAdditionsPreview
                fun subtitleFont(font: Typography.Font?) = apply {
                    this.subtitleFont = font
                }

                fun build(): Embedded {
                    return Embedded(
                        style = rowStyle,
                        paymentMethodIconMargins = paymentMethodIconMargins,
                        titleFont = titleFont,
                        subtitleFont = subtitleFont
                    )
                }
            }
        }

        class Builder {
            private var colorsLight = Colors.defaultLight
            private var colorsDark = Colors.defaultDark
            private var themeMode = ThemeMode.default
            private var shapes = Shapes.default
            private var typography = Typography.default
            private var primaryButton: PrimaryButton = PrimaryButton()
            private var formInsetValues: Insets = Insets.defaultFormInsetValues

            @OptIn(AppearanceAPIAdditionsPreview::class)
            private var sectionSpacing: Spacing = Spacing.defaultSectionSpacing

            private var textFieldInsets: Insets = Insets.defaultTextFieldInsets

            @OptIn(AppearanceAPIAdditionsPreview::class)
            private var iconStyle: IconStyle = IconStyle.default

            private var verticalModeRowPadding: Float = StripeThemeDefaults.verticalModeRowPadding

            private var embeddedAppearance: Embedded =
                Embedded.default

            fun colorsLight(colors: Colors) = apply {
                this.colorsLight = colors
            }

            fun colorsDark(colors: Colors) = apply {
                this.colorsDark = colors
            }

            /**
             * Determines which color set Payment Element should use.
             * Defaults to [ThemeMode.Automatic], which follows the system light/dark mode setting.
             */
            fun themeMode(themeMode: ThemeMode) = apply {
                this.themeMode = themeMode
            }

            fun shapes(shapes: Shapes) = apply {
                this.shapes = shapes
            }

            fun typography(typography: Typography) = apply {
                this.typography = typography
            }

            fun primaryButton(primaryButton: PrimaryButton) = apply {
                this.primaryButton = primaryButton
            }

            fun embeddedAppearance(embeddedAppearance: Embedded) = apply {
                this.embeddedAppearance = embeddedAppearance
            }

            fun formInsetValues(insets: Insets) = apply {
                this.formInsetValues = insets
            }

            @AppearanceAPIAdditionsPreview
            fun sectionSpacing(sectionSpacing: Spacing) = apply {
                this.sectionSpacing = sectionSpacing
            }

            @AppearanceAPIAdditionsPreview
            fun textFieldInsets(textFieldInsets: Insets) = apply {
                this.textFieldInsets = textFieldInsets
            }

            @AppearanceAPIAdditionsPreview
            fun iconStyle(iconStyle: IconStyle) = apply {
                this.iconStyle = iconStyle
            }

            @AppearanceAPIAdditionsPreview
            fun verticalModeRowPadding(verticalModeRowPaddingDp: Float) = apply {
                this.verticalModeRowPadding = verticalModeRowPaddingDp
            }

            @OptIn(AppearanceAPIAdditionsPreview::class)
            fun build(): Appearance {
                return Appearance(
                    colorsLight = colorsLight,
                    colorsDark = colorsDark,
                    themeMode = themeMode,
                    shapes = shapes,
                    typography = typography,
                    primaryButton = primaryButton,
                    embeddedAppearance = embeddedAppearance,
                    formInsetValues = formInsetValues,
                    sectionSpacing = sectionSpacing,
                    textFieldInsets = textFieldInsets,
                    iconStyle = iconStyle,
                    verticalModeRowPadding = verticalModeRowPadding,
                )
            }
        }
    }

    @Parcelize
    @Poko
    class Colors(
        @ColorInt
        internal val primary: Int,
        @ColorInt
        internal val surface: Int,
        @ColorInt
        internal val component: Int,
        @ColorInt
        internal val componentBorder: Int,
        @ColorInt
        internal val componentDivider: Int,
        @ColorInt
        internal val onComponent: Int,
        @ColorInt
        internal val onSurface: Int,
        @ColorInt
        internal val subtitle: Int,
        @ColorInt
        internal val placeholderText: Int,
        @ColorInt
        internal val appBarIcon: Int,
        @ColorInt
        internal val error: Int
    ) : Parcelable {
        constructor(
            primary: Color,
            surface: Color,
            component: Color,
            componentBorder: Color,
            componentDivider: Color,
            onComponent: Color,
            subtitle: Color,
            placeholderText: Color,
            onSurface: Color,
            appBarIcon: Color,
            error: Color
        ) : this(
            primary = primary.toArgb(),
            surface = surface.toArgb(),
            component = component.toArgb(),
            componentBorder = componentBorder.toArgb(),
            componentDivider = componentDivider.toArgb(),
            onComponent = onComponent.toArgb(),
            subtitle = subtitle.toArgb(),
            placeholderText = placeholderText.toArgb(),
            onSurface = onSurface.toArgb(),
            appBarIcon = appBarIcon.toArgb(),
            error = error.toArgb()
        )

        @Suppress("TooManyFunctions")
        class Builder private constructor(
            @ColorInt private var primary: Int,
            @ColorInt private var surface: Int,
            @ColorInt private var component: Int,
            @ColorInt private var componentBorder: Int,
            @ColorInt private var componentDivider: Int,
            @ColorInt private var onComponent: Int,
            @ColorInt private var subtitle: Int,
            @ColorInt private var placeholderText: Int,
            @ColorInt private var onSurface: Int,
            @ColorInt private var appBarIcon: Int,
            @ColorInt private var error: Int,
        ) {

            /**
             * The primary color used throughout PaymentSheet.
             *
             * @param color The primary [Color].
             */
            fun primary(color: Color) = apply {
                this.primary = color.toArgb()
            }

            /**
             * The primary color used throughout PaymentSheet.
             *
             * @param color The primary color as an [ColorInt].
             */
            fun primary(@ColorInt color: Int) = apply {
                this.primary = color
            }

            /**
             * The color used for the surfaces (backgrounds) of PaymentSheet.
             *
             * @param color The surface [Color].
             */
            fun surface(color: Color) = apply {
                this.surface = color.toArgb()
            }

            /**
             * The color used for the surfaces (backgrounds) of PaymentSheet.
             *
             * @param color The surface color as an [ColorInt].
             */
            fun surface(@ColorInt color: Int) = apply {
                this.surface = color
            }

            /**
             * The color used for the background of inputs, tabs, and other components.
             *
             * @param color The component background [Color].
             */
            fun component(color: Color) = apply {
                this.component = color.toArgb()
            }

            /**
             * The color used for the background of inputs, tabs, and other components.
             *
             * @param color The component background color as an [ColorInt].
             */
            fun component(@ColorInt color: Int) = apply {
                this.component = color
            }

            /**
             * The color used for borders of inputs, tabs, and other components.
             *
             * @param color The component border [Color].
             */
            fun componentBorder(color: Color) = apply {
                this.componentBorder = color.toArgb()
            }

            /**
             * The color used for borders of inputs, tabs, and other components.
             *
             * @param color The component border color as an [ColorInt].
             */
            fun componentBorder(@ColorInt color: Int) = apply {
                this.componentBorder = color
            }

            /**
             * The color of the divider lines used inside inputs, tabs, and other components.
             *
             * @param color The component divider [Color].
             */
            fun componentDivider(color: Color) = apply {
                this.componentDivider = color.toArgb()
            }

            /**
             * The color of the divider lines used inside inputs, tabs, and other components.
             *
             * @param color The component divider color as an [ColorInt].
             */
            fun componentDivider(@ColorInt color: Int) = apply {
                this.componentDivider = color
            }

            /**
             * The default color used for text and on other elements that live on components.
             *
             * @param color The on-component [Color].
             */
            fun onComponent(color: Color) = apply {
                this.onComponent = color.toArgb()
            }

            /**
             * The default color used for text and on other elements that live on components.
             *
             * @param color The on-component color as an [ColorInt].
             */
            fun onComponent(@ColorInt color: Int) = apply {
                this.onComponent = color
            }

            /**
             * The color used for text of secondary importance.
             * For example, this color is used for the label above input fields.
             *
             * @param color The subtitle [Color].
             */
            fun subtitle(color: Color) = apply {
                this.subtitle = color.toArgb()
            }

            /**
             * The color used for text of secondary importance.
             * For example, this color is used for the label above input fields.
             *
             * @param color The subtitle color as an [ColorInt].
             */
            fun subtitle(@ColorInt color: Int) = apply {
                this.subtitle = color
            }

            /**
             * The color used for input placeholder text.
             *
             * @param color The placeholder text [Color].
             */
            fun placeholderText(color: Color) = apply {
                this.placeholderText = color.toArgb()
            }

            /**
             * The color used for input placeholder text.
             *
             * @param color The placeholder text color as an [ColorInt].
             */
            fun placeholderText(@ColorInt color: Int) = apply {
                this.placeholderText = color
            }

            /**
             * The color used for items appearing over the background in Payment Sheet.
             *
             * @param color The on-surface [Color].
             */
            fun onSurface(color: Color) = apply {
                this.onSurface = color.toArgb()
            }

            /**
             * The color used for items appearing over the background in Payment Sheet.
             *
             * @param color The on-surface color as an [ColorInt].
             */
            fun onSurface(@ColorInt color: Int) = apply {
                this.onSurface = color
            }

            /**
             * The color used for icons in PaymentSheet, such as the close or back icons.
             *
             * @param color The app bar icon [Color].
             */
            fun appBarIcon(color: Color) = apply {
                this.appBarIcon = color.toArgb()
            }

            /**
             * The color used for icons in PaymentSheet, such as the close or back icons.
             *
             * @param color The app bar icon color as an [ColorInt].
             */
            fun appBarIcon(@ColorInt color: Int) = apply {
                this.appBarIcon = color
            }

            /**
             * A color used to indicate errors or destructive actions in PaymentSheet.
             *
             * @param color The error [Color].
             */
            fun error(color: Color) = apply {
                this.error = color.toArgb()
            }

            /**
             * A color used to indicate errors or destructive actions in PaymentSheet.
             *
             * @param color The error color as an [ColorInt].
             */
            fun error(@ColorInt color: Int) = apply {
                this.error = color
            }

            fun build(): Colors {
                return Colors(
                    primary = primary,
                    surface = surface,
                    component = component,
                    componentBorder = componentBorder,
                    componentDivider = componentDivider,
                    onComponent = onComponent,
                    subtitle = subtitle,
                    placeholderText = placeholderText,
                    onSurface = onSurface,
                    appBarIcon = appBarIcon,
                    error = error
                )
            }

            companion object {
                /**
                 * Creates a [Builder] prepopulated with default light mode values.
                 */
                fun light(): Builder = Builder(
                    primary = StripeThemeDefaults.colorsLight.materialColors.primary.toArgb(),
                    surface = StripeThemeDefaults.colorsLight.materialColors.surface.toArgb(),
                    component = StripeThemeDefaults.colorsLight.component.toArgb(),
                    componentBorder = StripeThemeDefaults.colorsLight.componentBorder.toArgb(),
                    componentDivider = StripeThemeDefaults.colorsLight.componentDivider.toArgb(),
                    onComponent = StripeThemeDefaults.colorsLight.onComponent.toArgb(),
                    subtitle = StripeThemeDefaults.colorsLight.subtitle.toArgb(),
                    placeholderText = StripeThemeDefaults.colorsLight.placeholderText.toArgb(),
                    onSurface = StripeThemeDefaults.colorsLight.materialColors.onSurface.toArgb(),
                    appBarIcon = StripeThemeDefaults.colorsLight.appBarIcon.toArgb(),
                    error = StripeThemeDefaults.colorsLight.materialColors.error.toArgb()
                )

                /**
                 * Creates a [Builder] prepopulated with default dark mode values.
                 */
                fun dark(): Builder = Builder(
                    primary = StripeThemeDefaults.colorsDark.materialColors.primary.toArgb(),
                    surface = StripeThemeDefaults.colorsDark.materialColors.surface.toArgb(),
                    component = StripeThemeDefaults.colorsDark.component.toArgb(),
                    componentBorder = StripeThemeDefaults.colorsDark.componentBorder.toArgb(),
                    componentDivider = StripeThemeDefaults.colorsDark.componentDivider.toArgb(),
                    onComponent = StripeThemeDefaults.colorsDark.onComponent.toArgb(),
                    subtitle = StripeThemeDefaults.colorsDark.subtitle.toArgb(),
                    placeholderText = StripeThemeDefaults.colorsDark.placeholderText.toArgb(),
                    onSurface = StripeThemeDefaults.colorsDark.materialColors.onSurface.toArgb(),
                    appBarIcon = StripeThemeDefaults.colorsDark.appBarIcon.toArgb(),
                    error = StripeThemeDefaults.colorsDark.materialColors.error.toArgb()
                )
            }
        }

        companion object {
            internal fun configureDefaultLight(
                primary: Color = StripeThemeDefaults.colorsLight.materialColors.primary,
                surface: Color = StripeThemeDefaults.colorsLight.materialColors.surface,
            ) = Colors(
                primary = primary,
                surface = surface,
                component = StripeThemeDefaults.colorsLight.component,
                componentBorder = StripeThemeDefaults.colorsLight.componentBorder,
                componentDivider = StripeThemeDefaults.colorsLight.componentDivider,
                onComponent = StripeThemeDefaults.colorsLight.onComponent,
                subtitle = StripeThemeDefaults.colorsLight.subtitle,
                placeholderText = StripeThemeDefaults.colorsLight.placeholderText,
                onSurface = StripeThemeDefaults.colorsLight.materialColors.onSurface,
                appBarIcon = StripeThemeDefaults.colorsLight.appBarIcon,
                error = StripeThemeDefaults.colorsLight.materialColors.error
            )

            val defaultLight = configureDefaultLight()

            internal fun configureDefaultDark(
                primary: Color = StripeThemeDefaults.colorsDark.materialColors.primary,
                surface: Color = StripeThemeDefaults.colorsDark.materialColors.surface,
            ) = Colors(
                primary = primary,
                surface = surface,
                component = StripeThemeDefaults.colorsDark.component,
                componentBorder = StripeThemeDefaults.colorsDark.componentBorder,
                componentDivider = StripeThemeDefaults.colorsDark.componentDivider,
                onComponent = StripeThemeDefaults.colorsDark.onComponent,
                subtitle = StripeThemeDefaults.colorsDark.subtitle,
                placeholderText = StripeThemeDefaults.colorsDark.placeholderText,
                onSurface = StripeThemeDefaults.colorsDark.materialColors.onSurface,
                appBarIcon = StripeThemeDefaults.colorsDark.appBarIcon,
                error = StripeThemeDefaults.colorsDark.materialColors.error
            )

            val defaultDark = configureDefaultDark()
        }
    }

    @Parcelize
    @Poko
    class Shapes @AppearanceAPIAdditionsPreview constructor(
        internal val cornerRadiusDp: Float,
        internal val borderStrokeWidthDp: Float,
        internal val bottomSheetCornerRadiusDp: Float = cornerRadiusDp,
    ) : Parcelable {
        @OptIn(AppearanceAPIAdditionsPreview::class)
        constructor(
            /**
             * The corner radius used for tabs, inputs, buttons, and other components in PaymentSheet.
             */
            cornerRadiusDp: Float,
            /**
             * The border used for inputs, tabs, and other components in PaymentSheet.
             */
            borderStrokeWidthDp: Float,
        ) : this(
            cornerRadiusDp = cornerRadiusDp,
            borderStrokeWidthDp = borderStrokeWidthDp,
            bottomSheetCornerRadiusDp = cornerRadiusDp,
        )

        @OptIn(AppearanceAPIAdditionsPreview::class)
        constructor(
            context: Context,
            cornerRadiusDp: Int,
            borderStrokeWidthDp: Int,
        ) : this(
            cornerRadiusDp = context.getRawValueFromDimenResource(cornerRadiusDp),
            borderStrokeWidthDp = context.getRawValueFromDimenResource(borderStrokeWidthDp),
            bottomSheetCornerRadiusDp = context.getRawValueFromDimenResource(cornerRadiusDp),
        )

        class Builder {
            private var cornerRadiusDp: Float = StripeThemeDefaults.shapes.cornerRadius
            private var borderStrokeWidthDp: Float = StripeThemeDefaults.shapes.borderStrokeWidth
            private var bottomSheetCornerRadiusDp: Float? = null

            /**
             * The corner radius used for tabs, inputs, buttons, and other components in PaymentSheet.
             *
             * @param cornerRadiusDp The corner radius in dp.
             */
            fun cornerRadiusDp(cornerRadiusDp: Float) = apply {
                this.cornerRadiusDp = cornerRadiusDp
            }

            /**
             * The corner radius used for tabs, inputs, buttons, and other components in PaymentSheet.
             *
             * @param cornerRadiusRes The corner radius resource ID.
             */
            fun cornerRadiusDp(context: Context, @DimenRes cornerRadiusRes: Int) = apply {
                this.cornerRadiusDp = context.getRawValueFromDimenResource(cornerRadiusRes)
            }

            /**
             * The border used for inputs, tabs, and other components in PaymentSheet.
             *
             * @param borderStrokeWidthDp The border width in dp.
             */
            fun borderStrokeWidthDp(borderStrokeWidthDp: Float) = apply {
                this.borderStrokeWidthDp = borderStrokeWidthDp
            }

            /**
             * The border used for inputs, tabs, and other components in PaymentSheet.
             *
             * @param borderStrokeWidthRes The border width resource ID.
             */
            fun borderStrokeWidthDp(context: Context, @DimenRes borderStrokeWidthRes: Int) = apply {
                this.borderStrokeWidthDp = context.getRawValueFromDimenResource(borderStrokeWidthRes)
            }

            /**
             * The corner radius used for specifically for the sheets displayed by Payment Element. Be default, this is
             * set to the same value as [cornerRadiusDp].
             */
            fun bottomSheetCornerRadiusDp(bottomSheetCornerRadiusDp: Float) = apply {
                this.bottomSheetCornerRadiusDp = bottomSheetCornerRadiusDp
            }

            /**
             * The corner radius used for specifically for the sheets displayed by Payment Element. Be default, this is
             * set to the same value as [cornerRadiusDp].
             *
             * @param bottomSheetCornerRadiusRes The bottom sheet corner radius resource ID.
             */
            fun bottomSheetCornerRadiusDp(
                context: Context,
                @DimenRes bottomSheetCornerRadiusRes: Int
            ) = apply {
                this.bottomSheetCornerRadiusDp =
                    context.getRawValueFromDimenResource(bottomSheetCornerRadiusRes)
            }

            @OptIn(AppearanceAPIAdditionsPreview::class)
            fun build(): Shapes {
                return Shapes(
                    cornerRadiusDp = cornerRadiusDp,
                    borderStrokeWidthDp = borderStrokeWidthDp,
                    bottomSheetCornerRadiusDp = bottomSheetCornerRadiusDp ?: cornerRadiusDp,
                )
            }
        }

        companion object {
            val default: Shapes = Builder().build()
        }
    }

    @Parcelize
    @Poko
    class Typography @AppearanceAPIAdditionsPreview constructor(
        internal val sizeScaleFactor: Float,
        @FontRes
        internal val fontResId: Int?,
        internal val custom: Custom,
    ) : Parcelable {

        class Builder {
            private var sizeScaleFactor: Float = StripeThemeDefaults.typography.fontSizeMultiplier

            @FontRes
            private var fontResId: Int? = StripeThemeDefaults.typography.fontFamily

            @OptIn(AppearanceAPIAdditionsPreview::class)
            private var custom: Custom = Custom()

            /**
             * The scale factor for all fonts in PaymentSheet, the default value is 1.0.
             * When this value increases fonts will increase in size and decrease when this value is lowered.
             */
            fun sizeScaleFactor(sizeScaleFactor: Float) = apply {
                this.sizeScaleFactor = sizeScaleFactor
            }

            /**
             * The font used in text. This should be a resource ID value.
             */
            fun fontResId(@FontRes fontResId: Int?) = apply {
                this.fontResId = fontResId
            }

            /**
             * Custom font configuration for specific text styles
             * Note: When set, these fonts override the default font calculations for their respective text styles
             */
            @OptIn(AppearanceAPIAdditionsPreview::class)
            fun custom(custom: Custom) = apply {
                this.custom = custom
            }

            @OptIn(AppearanceAPIAdditionsPreview::class)
            fun build(): Typography {
                return Typography(
                    sizeScaleFactor = sizeScaleFactor,
                    fontResId = fontResId,
                    custom = custom,
                )
            }
        }

        @OptIn(AppearanceAPIAdditionsPreview::class)
        constructor(
            /**
             * The scale factor for all fonts in PaymentSheet, the default value is 1.0.
             * When this value increases fonts will increase in size and decrease when this value is lowered.
             */
            sizeScaleFactor: Float,
            /**
             * The font used in text. This should be a resource ID value.
             */
            @FontRes
            fontResId: Int?
        ) : this(
            sizeScaleFactor = sizeScaleFactor,
            fontResId = fontResId,
            custom = Custom(),
        )

        @AppearanceAPIAdditionsPreview
        @Parcelize
        @Poko
        class Custom(
            /**
             * The font used for headlines (e.g., "Add your payment information")
             *
             * Note: If `null`, uses the calculated font based on `base` and `sizeScaleFactor`
             */
            internal val h1: Font? = null,
        ) : Parcelable

        @AppearanceAPIAdditionsPreview
        @Parcelize
        @Poko
        class Font(
            /**
             * The font used in text. This should be a resource ID value.
             */
            @FontRes
            internal val fontFamily: Int? = null,
            /**
             * The font size used for the text. This should represent a sp value.
             */
            internal val fontSizeSp: Float? = null,
            /**
             * The font weight used for the text.
             */
            internal val fontWeight: Int? = null,
            /**
             * The letter spacing used for the text. This should represent a sp value.
             */
            internal val letterSpacingSp: Float? = null,
        ) : Parcelable

        companion object {
            val default: Typography = Builder().build()
        }
    }

    @AppearanceAPIAdditionsPreview
    @Poko
    @Parcelize
    class Spacing(internal val spacingDp: Float) : Parcelable {
        internal companion object {
            val defaultSectionSpacing = Spacing(spacingDp = -1f)
        }
    }

    /**
     * Defines the visual style of icons in Payment Element
     */
    @AppearanceAPIAdditionsPreview
    enum class IconStyle {
        /**
         * Display icons with a filled appearance
         */
        Filled,

        /**
         * Display icons with an outlined appearance
         */
        Outlined;

        internal companion object {
            val default = Filled
        }
    }

    @Parcelize
    @Poko
    class PrimaryButton(
        /**
         * Describes the colors used while the system is in light mode.
         */
        internal val colorsLight: PrimaryButtonColors = PrimaryButtonColors.defaultLight,
        /**
         * Describes the colors used while the system is in dark mode.
         */
        internal val colorsDark: PrimaryButtonColors = PrimaryButtonColors.defaultDark,
        /**
         * Describes the shape of the primary button.
         */
        internal val shape: PrimaryButtonShape = PrimaryButtonShape(),
        /**
         * Describes the typography of the primary button.
         */
        internal val typography: PrimaryButtonTypography = PrimaryButtonTypography()
    ) : Parcelable

    @Parcelize
    @Poko
    class PrimaryButtonColors(
        @ColorInt internal val background: Int?,
        @ColorInt internal val onBackground: Int,
        @ColorInt internal val border: Int,
        @ColorInt internal val successBackgroundColor: Int = PRIMARY_BUTTON_SUCCESS_BACKGROUND_COLOR.toArgb(),
        @ColorInt internal val onSuccessBackgroundColor: Int = onBackground,
    ) : Parcelable {
        constructor(
            background: Int?,
            onBackground: Int,
            border: Int
        ) : this(
            background = background,
            onBackground = onBackground,
            border = border,
            successBackgroundColor = PRIMARY_BUTTON_SUCCESS_BACKGROUND_COLOR.toArgb(),
            onSuccessBackgroundColor = onBackground,
        )

        constructor(
            background: Color?,
            onBackground: Color,
            border: Color
        ) : this(
            background = background?.toArgb(),
            onBackground = onBackground.toArgb(),
            border = border.toArgb(),
        )

        constructor(
            background: Color?,
            onBackground: Color,
            border: Color,
            successBackgroundColor: Color = PRIMARY_BUTTON_SUCCESS_BACKGROUND_COLOR,
            onSuccessBackgroundColor: Color = onBackground,
        ) : this(
            background = background?.toArgb(),
            onBackground = onBackground.toArgb(),
            border = border.toArgb(),
            successBackgroundColor = successBackgroundColor.toArgb(),
            onSuccessBackgroundColor = onSuccessBackgroundColor.toArgb(),
        )

        @Suppress("TooManyFunctions")
        class Builder private constructor(
            @ColorInt private var background: Int?,
            @ColorInt private var onBackground: Int,
            @ColorInt private var border: Int,
            @ColorInt private var successBackgroundColor: Int,
            @ColorInt private var onSuccessBackgroundColor: Int,
        ) {

            /**
             * The background color of the primary button.
             * Note: If 'null', {@link Colors#primary} is used.
             *
             * @param background The background color as an [ColorInt].
             */
            fun background(@ColorInt background: Int?) = apply {
                this.background = background
            }

            /**
             * The background color of the primary button.
             * Note: If 'null', {@link Colors#primary} is used.
             *
             * @param background The background [Color].
             */
            fun background(background: Color?) = apply {
                this.background = background?.toArgb()
            }

            /**
             * The color of the text and icon in the primary button.
             * Note: This also overrides the [onSuccessBackgroundColor] to match this value.
             *
             * @param onBackground The on-background color as an [ColorInt].
             */
            fun onBackground(@ColorInt onBackground: Int) = apply {
                this.onBackground = onBackground
                this.onSuccessBackgroundColor = onBackground
            }

            /**
             * The color of the text and icon in the primary button.
             * Note: This also overrides the [onSuccessBackgroundColor] to match this value.
             *
             * @param onBackground The on-background [Color].
             */
            fun onBackground(onBackground: Color) = apply {
                this.onBackground = onBackground.toArgb()
                this.onSuccessBackgroundColor = onBackground.toArgb()
            }

            /**
             * The border color of the primary button.
             *
             * @param border The border color as an [ColorInt].
             */
            fun border(@ColorInt border: Int) = apply {
                this.border = border
            }

            /**
             * The border color of the primary button.
             *
             * @param border The border [Color].
             */
            fun border(border: Color) = apply {
                this.border = border.toArgb()
            }

            /**
             * The background color for the primary button when in a success state. Defaults
             * to base green background color.
             *
             * @param successBackgroundColor The success background color as an [ColorInt].
             */
            fun successBackgroundColor(@ColorInt successBackgroundColor: Int) = apply {
                this.successBackgroundColor = successBackgroundColor
            }

            /**
             * The background color for the primary button when in a success state. Defaults
             * to base green background color.
             *
             * @param successBackgroundColor The success background [Color].
             */
            fun successBackgroundColor(successBackgroundColor: Color) = apply {
                this.successBackgroundColor = successBackgroundColor.toArgb()
            }

            /**
             * The success color for the primary button text when in a success state. Defaults
             * to `onBackground`.
             *
             * @param onSuccessBackgroundColor The on-success background color as an [ColorInt].
             */
            fun onSuccessBackgroundColor(@ColorInt onSuccessBackgroundColor: Int) = apply {
                this.onSuccessBackgroundColor = onSuccessBackgroundColor
            }

            /**
             * The success color for the primary button text when in a success state. Defaults
             * to `onBackground`.
             *
             * @param onSuccessBackgroundColor The on-success background [Color].
             */
            fun onSuccessBackgroundColor(onSuccessBackgroundColor: Color) = apply {
                this.onSuccessBackgroundColor = onSuccessBackgroundColor.toArgb()
            }

            fun build(): PrimaryButtonColors {
                return PrimaryButtonColors(
                    background = background,
                    onBackground = onBackground,
                    border = border,
                    successBackgroundColor = successBackgroundColor,
                    onSuccessBackgroundColor = onSuccessBackgroundColor,
                )
            }

            companion object {

                /**
                 * Creates a [Builder] prepopulated with default light mode values.
                 */
                fun light(): Builder {
                    val colors = StripeThemeDefaults.primaryButtonStyle.colorsLight
                    return Builder(
                        background = null,
                        onBackground = colors.onBackground.toArgb(),
                        border = colors.border.toArgb(),
                        successBackgroundColor = colors.successBackground.toArgb(),
                        onSuccessBackgroundColor = colors.onSuccessBackground.toArgb(),
                    )
                }

                /**
                 * Creates a [Builder] prepopulated with default dark mode values.
                 */
                fun dark(): Builder {
                    val colors = StripeThemeDefaults.primaryButtonStyle.colorsDark
                    return Builder(
                        background = null,
                        onBackground = colors.onBackground.toArgb(),
                        border = colors.border.toArgb(),
                        successBackgroundColor = colors.successBackground.toArgb(),
                        onSuccessBackgroundColor = colors.onSuccessBackground.toArgb(),
                    )
                }
            }
        }

        companion object {
            val defaultLight: PrimaryButtonColors = Builder.light().build()
            val defaultDark: PrimaryButtonColors = Builder.dark().build()
        }
    }

    @Parcelize
    @Poko
    class PrimaryButtonShape(
        /**
         * The corner radius of the primary button.
         * Note: If 'null', {@link Shapes#cornerRadiusDp} is used.
         */
        internal val cornerRadiusDp: Float? = null,
        /**
         * The border width of the primary button.
         * Note: If 'null', {@link Shapes#borderStrokeWidthDp} is used.
         */
        internal val borderStrokeWidthDp: Float? = null,
        /**
         * The height of the primary button.
         * Note: If 'null', the default height is 48dp.
         */
        internal val heightDp: Float? = null
    ) : Parcelable {
        constructor(
            context: Context,
            @DimenRes cornerRadiusRes: Int? = null,
            @DimenRes borderStrokeWidthRes: Int? = null,
            @DimenRes heightRes: Int? = null
        ) : this(
            cornerRadiusDp = cornerRadiusRes?.let {
                context.getRawValueFromDimenResource(it)
            },
            borderStrokeWidthDp = borderStrokeWidthRes?.let {
                context.getRawValueFromDimenResource(it)
            },
            heightDp = heightRes?.let {
                context.getRawValueFromDimenResource(it)
            }
        )
    }

    @Parcelize
    @Poko
    class PrimaryButtonTypography(
        /**
         * The font used in the primary button.
         * Note: If 'null', Appearance.Typography.fontResId is used.
         */
        @FontRes
        internal val fontResId: Int? = null,
        /**
         * The font size in the primary button.
         * Note: If 'null', {@link Typography#sizeScaleFactor} is used.
         */
        internal val fontSizeSp: Float? = null
    ) : Parcelable {
        constructor(
            context: Context,
            fontResId: Int? = null,
            fontSizeSp: Int
        ) : this(
            fontResId = fontResId,
            fontSizeSp = context.getRawValueFromDimenResource(fontSizeSp)
        )
    }

    @Parcelize
    @Poko
    class Insets(
        internal val startDp: Float,
        internal val topDp: Float,
        internal val endDp: Float,
        internal val bottomDp: Float
    ) : Parcelable {
        constructor(
            context: Context,
            @DimenRes startRes: Int,
            @DimenRes topRes: Int,
            @DimenRes endRes: Int,
            @DimenRes bottomRes: Int
        ) : this(
            startDp = context.getRawValueFromDimenResource(startRes),
            topDp = context.getRawValueFromDimenResource(topRes),
            endDp = context.getRawValueFromDimenResource(endRes),
            bottomDp = context.getRawValueFromDimenResource(bottomRes)
        )

        constructor(
            horizontalDp: Float,
            verticalDp: Float
        ) : this(
            startDp = horizontalDp,
            topDp = verticalDp,
            endDp = horizontalDp,
            bottomDp = verticalDp
        )

        constructor(
            context: Context,
            @DimenRes horizontalRes: Int,
            @DimenRes verticalRes: Int
        ) : this(
            startDp = context.getRawValueFromDimenResource(horizontalRes),
            topDp = context.getRawValueFromDimenResource(verticalRes),
            endDp = context.getRawValueFromDimenResource(horizontalRes),
            bottomDp = context.getRawValueFromDimenResource(verticalRes)
        )

        companion object {
            internal val defaultFormInsetValues = Insets(
                startDp = 20f,
                topDp = 0f,
                endDp = 20f,
                bottomDp = 40f,
            )

            internal val defaultTextFieldInsets = Insets(
                startDp = StripeThemeDefaults.textFieldInsets.start,
                topDp = StripeThemeDefaults.textFieldInsets.top,
                endDp = StripeThemeDefaults.textFieldInsets.end,
                bottomDp = StripeThemeDefaults.textFieldInsets.bottom,
            )
        }
    }

    @Parcelize
    @Poko
    class Address(
        /**
         * City, district, suburb, town, or village.
         * The value set is displayed in the payment sheet as-is. Depending on the payment method, the customer may be required to edit this value.
         */
        val city: String? = null,
        /**
         * Two-letter country code (ISO 3166-1 alpha-2).
         */
        val country: String? = null,
        /**
         * Address line 1 (e.g., street, PO Box, or company name).
         * The value set is displayed in the payment sheet as-is. Depending on the payment method, the customer may be required to edit this value.
         */
        val line1: String? = null,
        /**
         * Address line 2 (e.g., apartment, suite, unit, or building).
         * The value set is displayed in the payment sheet as-is. Depending on the payment method, the customer may be required to edit this value.
         */
        val line2: String? = null,
        /**
         * ZIP or postal code.
         * The value set is displayed in the payment sheet as-is. Depending on the payment method, the customer may be required to edit this value.
         */
        val postalCode: String? = null,
        /**
         * State, county, province, or region.
         * The value set is displayed in the payment sheet as-is. Depending on the payment method, the customer may be required to edit this value.
         */
        val state: String? = null
    ) : Parcelable {
        /**
         * [Address] builder for cleaner object creation from Java.
         */
        class Builder {
            private var city: String? = null
            private var country: String? = null
            private var line1: String? = null
            private var line2: String? = null
            private var postalCode: String? = null
            private var state: String? = null

            fun city(city: String?) = apply { this.city = city }
            fun country(country: String?) = apply { this.country = country }
            fun line1(line1: String?) = apply { this.line1 = line1 }
            fun line2(line2: String?) = apply { this.line2 = line2 }
            fun postalCode(postalCode: String?) = apply { this.postalCode = postalCode }
            fun state(state: String?) = apply { this.state = state }

            fun build() = Address(city, country, line1, line2, postalCode, state)
        }
    }

    @Parcelize
    @Poko
    class BillingDetails(
        /**
         * The customer's billing address.
         */
        val address: Address? = null,
        /**
         * The customer's email.
         * The value set is displayed in the payment sheet as-is. Depending on the payment method, the customer may be required to edit this value.
         */
        val email: String? = null,
        /**
         * The customer's full name.
         * The value set is displayed in the payment sheet as-is. Depending on the payment method, the customer may be required to edit this value.
         */
        val name: String? = null,
        /**
         * The customer's phone number without formatting e.g. 5551234567
         */
        val phone: String? = null
    ) : Parcelable {
        internal fun isFilledOut(): Boolean {
            return address != null ||
                email != null ||
                name != null ||
                phone != null
        }

        /**
         * [BillingDetails] builder for cleaner object creation from Java.
         */
        class Builder {
            private var address: Address? = null
            private var email: String? = null
            private var name: String? = null
            private var phone: String? = null

            fun address(address: Address?) = apply { this.address = address }
            fun address(addressBuilder: Address.Builder) =
                apply { this.address = addressBuilder.build() }

            fun email(email: String?) = apply { this.email = email }
            fun name(name: String?) = apply { this.name = name }
            fun phone(phone: String?) = apply { this.phone = phone }

            fun build() = BillingDetails(address, email, name, phone)
        }
    }

    /**
     * Configuration for how billing details are collected during checkout.
     */
    @Parcelize
    @Poko
    class BillingDetailsCollectionConfiguration(
        /**
         * How to collect the name field.
         */
        internal val name: CollectionMode = CollectionMode.Automatic,
        /**
         * How to collect the phone field.
         */
        internal val phone: CollectionMode = CollectionMode.Automatic,
        /**
         * How to collect the email field.
         */
        internal val email: CollectionMode = CollectionMode.Automatic,
        /**
         * How to collect the billing address.
         */
        internal val address: AddressCollectionMode = AddressCollectionMode.Automatic,
        /**
         * Whether the values included in [PaymentSheet.Configuration.defaultBillingDetails]
         * should be attached to the payment method, this includes fields that aren't displayed in the form.
         *
         * If `false` (the default), those values will only be used to prefill the corresponding fields in the form.
         */
        internal val attachDefaultsToPaymentMethod: Boolean = false,
        /**
         * A list of two-letter country codes representing countries the customers can select.
         *
         * If the set is empty (the default), we display all countries.
         */
        private val allowedCountries: Set<String> = emptySet(),
    ) : Parcelable {
        constructor(
            /**
             * How to collect the name field.
             */
            name: CollectionMode = CollectionMode.Automatic,
            /**
             * How to collect the phone field.
             */
            phone: CollectionMode = CollectionMode.Automatic,
            /**
             * How to collect the email field.
             */
            email: CollectionMode = CollectionMode.Automatic,
            /**
             * How to collect the billing address.
             */
            address: AddressCollectionMode = AddressCollectionMode.Automatic,
            /**
             * Whether the values included in [PaymentSheet.Configuration.defaultBillingDetails]
             * should be attached to the payment method, this includes fields that aren't displayed in the form.
             *
             * If `false` (the default), those values will only be used to prefill the corresponding fields in the
             * form.
             */
            attachDefaultsToPaymentMethod: Boolean = false,
        ) : this(
            name = name,
            phone = phone,
            email = email,
            address = address,
            attachDefaultsToPaymentMethod = attachDefaultsToPaymentMethod,
            allowedCountries = emptySet(),
        )

        internal val collectsName: Boolean
            get() = name == CollectionMode.Always

        internal val collectsEmail: Boolean
            get() = email == CollectionMode.Always

        internal val collectsPhone: Boolean
            get() = phone == CollectionMode.Always

        internal val collectsAnything: Boolean
            get() = name == CollectionMode.Always ||
                phone == CollectionMode.Always ||
                email == CollectionMode.Always ||
                address == AddressCollectionMode.Full

        private val collectsFullAddress: Boolean
            get() = address == AddressCollectionMode.Full

        @IgnoredOnParcel
        internal val allowedBillingCountries by lazy {
            allowedCountries.map { it.uppercase() }.toSet()
        }

        internal fun toBillingAddressParameters(): GooglePayJsonFactory.BillingAddressParameters {
            val format = when (address) {
                AddressCollectionMode.Never,
                AddressCollectionMode.Automatic -> {
                    GooglePayJsonFactory.BillingAddressParameters.Format.Min
                }
                AddressCollectionMode.Full -> {
                    GooglePayJsonFactory.BillingAddressParameters.Format.Full
                }
            }

            return GooglePayJsonFactory.BillingAddressParameters(
                isRequired = collectsFullAddress || collectsPhone,
                format = format,
                isPhoneNumberRequired = collectsPhone,
            )
        }

        internal fun toBillingAddressConfig(
            requiresBillingAddressForAutomaticTax: Boolean = false,
        ): GooglePayPaymentMethodLauncher.BillingAddressConfig {
            val requiresFullAddress =
                address == AddressCollectionMode.Full || (
                    address == AddressCollectionMode.Automatic && requiresBillingAddressForAutomaticTax
                    )
            val format = if (requiresFullAddress) {
                GooglePayPaymentMethodLauncher.BillingAddressConfig.Format.Full
            } else {
                GooglePayPaymentMethodLauncher.BillingAddressConfig.Format.Min
            }

            return GooglePayPaymentMethodLauncher.BillingAddressConfig(
                isRequired = requiresFullAddress || collectsPhone,
                format = format,
                isPhoneNumberRequired = collectsPhone,
            )
        }

        internal fun copy(
            name: CollectionMode = this.name,
            attachDefaultsToPaymentMethod: Boolean = this.attachDefaultsToPaymentMethod,
        ): BillingDetailsCollectionConfiguration {
            return BillingDetailsCollectionConfiguration(
                name = name,
                phone = phone,
                email = email,
                address = address,
                attachDefaultsToPaymentMethod = attachDefaultsToPaymentMethod,
                allowedCountries = allowedCountries,
            )
        }

        /**
         * Billing details fields collection options.
         */
        enum class CollectionMode {
            /**
             * The field will be collected depending on the Payment Method's requirements.
             */
            Automatic,

            /**
             * The field will never be collected.
             * If this field is required by the Payment Method, you must provide it as part of `defaultBillingDetails`.
             */
            Never,

            /**
             * The field will always be collected, even if it isn't required for the Payment Method.
             */
            Always,
        }

        /**
         * Billing address collection options.
         */
        enum class AddressCollectionMode {
            /**
             * Only the fields required by the Payment Method will be collected, this may be none.
             */
            Automatic,

            /**
             * Address will never be collected.
             * If the Payment Method requires a billing address, you must provide it as part of `defaultBillingDetails`.
             */
            Never,

            /**
             * Collect the full billing address, regardless of the Payment Method requirements.
             */
            Full,
        }
    }

    /**
     * Options to block certain card brands on the client
     */
    sealed class CardBrandAcceptance : Parcelable {

        /**
         * Card brand categories that can be allowed or disallowed
         */
        @Parcelize
        enum class BrandCategory : Parcelable {
            /**
             * Visa branded cards
             */
            Visa,

            /**
             * Mastercard branded cards
             */
            Mastercard,

            /**
             * Amex branded cards
             */
            Amex,

            /**
             * Discover branded cards
             * **Note**: Encompasses all of Discover Global Network (Discover, Diners, JCB, UnionPay, Elo).
             */
            Discover
        }

        companion object {
            /**
             * Accept all card brands supported by Stripe
             */
            @JvmStatic
            fun all(): CardBrandAcceptance = All

            /**
             * Accept only the card brands specified in `brands`.
             * **Note**: Any card brands that do not map to a `BrandCategory` will be blocked when using an allow list.
             */
            @JvmStatic
            fun allowed(brands: List<BrandCategory>): CardBrandAcceptance =
                Allowed(brands)

            /**
             * Accept all card brands supported by Stripe except for those specified in `brands`.
             * **Note**: Any card brands that do not map to a `BrandCategory` will be accepted
             * when using a disallow list.
             */
            @JvmStatic
            fun disallowed(brands: List<BrandCategory>): CardBrandAcceptance =
                Disallowed(brands)
        }

        @Parcelize
        internal data object All : CardBrandAcceptance()

        @Parcelize
        internal data class Allowed(
            val brands: List<BrandCategory>
        ) : CardBrandAcceptance()

        @Parcelize
        internal data class Disallowed(
            val brands: List<BrandCategory>
        ) : CardBrandAcceptance()
    }

    /**
     * Card funding categories that can be filtered.
     */
    @Parcelize
    enum class CardFundingType : Parcelable {
        /**
         * Debit cards
         */
        Debit,

        /**
         * Credit cards
         */
        Credit,

        /**
         * Prepaid cards
         */
        Prepaid,

        /**
         * Unknown funding type
         */
        Unknown;

        internal val cardFunding: CardFunding
            get() {
                return when (this) {
                    Debit -> CardFunding.Debit
                    Credit -> CardFunding.Credit
                    Prepaid -> CardFunding.Prepaid
                    Unknown -> CardFunding.Unknown
                }
            }
    }

    /**
     * Defines a custom payment method type that can be displayed in Payment Element.
     */
    @Poko
    @Parcelize
    class CustomPaymentMethod internal constructor(
        val id: String,
        internal val subtitle: ResolvableString?,
        internal val disableBillingDetailCollection: Boolean,
    ) : Parcelable {
        constructor(
            /**
             * The unique identifier for this custom payment method type in the format of "cmpt_...".
             *
             * Obtained from the Stripe Dashboard at https://dashboard.stripe.com/settings/custom_payment_methods
             */
            id: String,
            /**
             * Optional subtitle text to be displayed below the custom payment method's display name.
             */
            @StringRes subtitle: Int?,
            /**
             * When true, Payment Element will not collect billing details for this custom payment method type
             * irregardless of the [PaymentSheet.Configuration.billingDetailsCollectionConfiguration] settings.
             *
             * This has no effect if [PaymentSheet.Configuration.billingDetailsCollectionConfiguration] is not
             * configured.
             */
            disableBillingDetailCollection: Boolean = true,
        ) : this(
            id = id,
            subtitle = subtitle?.resolvableString,
            disableBillingDetailCollection = disableBillingDetailCollection,
        )

        constructor(
            /**
             * The unique identifier for this custom payment method type in the format of "cmpt_...".
             *
             * Obtained from the Stripe Dashboard at https://dashboard.stripe.com/settings/custom_payment_methods
             */
            id: String,
            /**
             * Optional subtitle text string resource to be resolved and displayed below the custom payment method's
             * display name.
             */
            subtitle: String?,
            /**
             * When true, Payment Element will not collect billing details for this custom payment method type
             * irregardless of the [PaymentSheet.Configuration.billingDetailsCollectionConfiguration] settings.
             *
             * This has no effect if [PaymentSheet.Configuration.billingDetailsCollectionConfiguration] is not
             * configured.
             */
            disableBillingDetailCollection: Boolean = true,
        ) : this(
            id = id,
            subtitle = subtitle?.resolvableString,
            disableBillingDetailCollection = disableBillingDetailCollection,
        )
    }

    internal sealed interface CustomerAccessType : Parcelable {
        val analyticsValue: String

        @Parcelize
        data class LegacyCustomerEphemeralKey(val ephemeralKeySecret: String) : CustomerAccessType {
            @IgnoredOnParcel
            override val analyticsValue: String = "legacy"
        }

        @Parcelize
        data class CustomerSession(val customerSessionClientSecret: String) : CustomerAccessType {
            @IgnoredOnParcel
            override val analyticsValue: String = "customer_session"
        }
    }

    @Parcelize
    @Poko
    class CustomerConfiguration internal constructor(
        /**
         * The identifier of the Stripe Customer object.
         * See [Stripe's documentation](https://stripe.com/docs/api/customers/object#customer_object-id).
         */
        internal val id: String,
        /**
         * A short-lived token that allows the SDK to access a Customer's payment methods.
         */
        internal val ephemeralKeySecret: String,
        internal val accessType: CustomerAccessType,
    ) : Parcelable {
        constructor(
            id: String,
            ephemeralKeySecret: String,
        ) : this(
            id = id,
            ephemeralKeySecret = ephemeralKeySecret,
            accessType = CustomerAccessType.LegacyCustomerEphemeralKey(ephemeralKeySecret)
        )

        companion object {
            fun createWithCustomerSession(
                id: String,
                clientSecret: String
            ): CustomerConfiguration {
                return CustomerConfiguration(
                    id = id,
                    ephemeralKeySecret = "",
                    accessType = CustomerAccessType.CustomerSession(clientSecret)
                )
            }
        }
    }

    /**
     * @param environment The Google Pay environment to use. See
     * [Google's documentation](https://developers.google.com/android/reference/com/google/android/gms/wallet/Wallet.WalletOptions#environment)
     * for more information.
     * @param countryCode The two-letter ISO 3166 code of the country of your business, e.g. "US".
     * See your account's country value [here](https://dashboard.stripe.com/settings/account).
     * @param currencyCode The three-letter ISO 4217 alphabetic currency code, e.g. "USD" or "EUR".
     * Required in order to support Google Pay when processing a Setup Intent.
     * @param amount An optional amount to display for setup intents. Google Pay may or may not
     * display this amount depending on its own internal logic. Defaults to 0 if none is provided.
     * @param label An optional label to display with the amount. Google Pay may or may not display
     * this label depending on its own internal logic. Defaults to a generic label if none is
     * provided.
     * @param buttonType The Google Pay button type to use. Set to "Pay" by default. See
     * [Google's documentation](https://developers.google.com/android/reference/com/google/android/gms/wallet/Wallet.WalletOptions#environment)
     * for more information on button types.
     * @param additionalEnabledNetworks An optional List<String> to signal GooglePay to
     * display additional enabled networks (e.g. 'INTERAC')
     */
    @Parcelize
    @Poko
    class GooglePayConfiguration @JvmOverloads constructor(
        internal val environment: Environment,
        internal val countryCode: String,
        internal val currencyCode: String? = null,
        internal val amount: Long? = null,
        internal val label: String? = null,
        internal val buttonType: ButtonType = ButtonType.Pay,
        internal val additionalEnabledNetworks: List<String> = emptyList()
    ) : Parcelable {

        enum class Environment {
            Production,
            Test,
        }

        @Suppress("MaxLineLength")
        /**
         * Google Pay button type options
         *
         * See [Google's documentation](https://developers.google.com/pay/api/android/reference/request-objects#ButtonOptions) for more information on button types.
         */
        enum class ButtonType {
            /**
             * Displays "Buy with" alongside the Google Pay logo.
             */
            Buy,

            /**
             * Displays "Book with" alongside the Google Pay logo.
             */
            Book,

            /**
             * Displays "Checkout with" alongside the Google Pay logo.
             */
            Checkout,

            /**
             * Displays "Donate with" alongside the Google Pay logo.
             */
            Donate,

            /**
             * Displays "Order with" alongside the Google Pay logo.
             */
            Order,

            /**
             * Displays "Pay with" alongside the Google Pay logo.
             */
            Pay,

            /**
             * Displays "Subscribe with" alongside the Google Pay logo.
             */
            Subscribe,

            /**
             * Displays only the Google Pay logo.
             */
            Plain
        }
    }

    /**
     * Configuration related to Link.
     */
    @Poko
    @Parcelize
    class LinkConfiguration internal constructor(
        internal val display: Display,
        internal val collectMissingBillingDetailsForExistingPaymentMethods: Boolean,
        internal val allowUserEmailEdits: Boolean,
        internal val allowLogOut: Boolean,
        internal val disallowFundingSourceCreation: Set<String>,
    ) : Parcelable {

        @JvmOverloads
        constructor(
            display: Display = Display.Automatic
        ) : this(
            display = display,
            collectMissingBillingDetailsForExistingPaymentMethods = true,
            allowUserEmailEdits = true,
            allowLogOut = true,
            disallowFundingSourceCreation = emptySet(),
        )

        internal val shouldDisplay: Boolean
            get() = when (display) {
                Display.Automatic -> true
                Display.Never -> false
                Display.WalletButtonHidden -> true
            }

        class Builder {
            private var display: Display = Display.Automatic
            private var collectMissingBillingDetailsForExistingPaymentMethods: Boolean = true
            private var disallowFundingSourceCreation: Set<String> = emptySet()

            fun display(display: Display) = apply {
                this.display = display
            }

            @CollectMissingLinkBillingDetailsPreview
            fun collectMissingBillingDetailsForExistingPaymentMethods(
                collectMissingBillingDetailsForExistingPaymentMethods: Boolean
            ) = apply {
                this.collectMissingBillingDetailsForExistingPaymentMethods =
                    collectMissingBillingDetailsForExistingPaymentMethods
            }

            @LinkDisallowFundingSourceCreationPreview
            fun disallowFundingSourceCreation(disallowFundingSourceCreation: Set<String>) = apply {
                this.disallowFundingSourceCreation = disallowFundingSourceCreation
            }

            fun build() = LinkConfiguration(
                display = display,
                collectMissingBillingDetailsForExistingPaymentMethods =
                collectMissingBillingDetailsForExistingPaymentMethods,
                allowUserEmailEdits = true,
                allowLogOut = true,
                disallowFundingSourceCreation = disallowFundingSourceCreation,
            )
        }

        /**
         * Display configuration for Link
         */
        enum class Display {
            /**
             * Link will be displayed when available.
             */
            Automatic,

            /**
             * Link will never be displayed.
             */
            Never,

            /**
             * Link remains enabled, including automatic verification and inline sign-up.
             * Its button or row is shown when an existing Link user is detected and hidden otherwise.
             */
            WalletButtonHidden;

            internal val analyticsValue: String
                get() = when (this) {
                    Automatic -> "automatic"
                    Never -> "never"
                    WalletButtonHidden -> "wallet_button_hidden"
                }
        }
    }

    /**
     * Theme configuration for wallet buttons
     */
    @Poko
    @Parcelize
    class ButtonThemes(
        /**
         * Theme configuration for Link button
         */
        val link: LinkButtonTheme = LinkButtonTheme.WHITE,
    ) : Parcelable {

        /**
         * Link button theme options
         */
        enum class LinkButtonTheme {
            /**
             * Default green theme
             */
            DEFAULT,

            /**
             * White theme
             */
            WHITE
        }
    }

    /**
     * Configuration for wallet buttons
     */
    @Poko
    @Parcelize
    class WalletButtonsConfiguration(
        /**
         * Indicates the `WalletButtons` API will be used. This helps
         * ensure the Payment Element is not initialized with a displayed
         * wallet option as the default payment option.
         */
        internal val willDisplayExternally: Boolean = false,
        /**
         * Controls visibility of wallets within Payment Element and `WalletButtons`.
         */
        val visibility: Visibility = Visibility(),
        /**
         * Theme configuration for wallet buttons
         */
        val buttonThemes: ButtonThemes = ButtonThemes(),
    ) : Parcelable {
        @Poko
        @Parcelize
        class Visibility(
            /**
             * Configures how wallets are shown in Payment Element. Wallets that don't have a provided visibility will
             * have theirs automatically determined.
             *
             * Defaults to an empty map.
             */
            val paymentElement: Map<Wallet, PaymentElementVisibility> = emptyMap(),
            /**
             * Configures how wallets are shown in the wallet buttons view. Wallets that don't have a provided
             * visibility will have theirs automatically determined.
             *
             * Defaults to an empty map.
             */
            val walletButtonsView: Map<Wallet, WalletButtonsViewVisibility> = emptyMap(),
        ) : Parcelable

        /**
         * Available visibility options within the wallet buttons view
         */
        enum class WalletButtonsViewVisibility {
            /**
             * Wallet is always shown when the wallet buttons view is rendered.
             */
            Always,

            /**
             * Wallet is never shown when the wallet buttons view is rendered.
             */
            Never,
        }

        /**
         * Available visibility options for a wallet within Payment Element
         */
        enum class PaymentElementVisibility {
            /**
             * Wallet visibility is automatically determined based on if the wallet buttons view is rendered.
             */
            Automatic,

            /**
             * Wallet is always shown regardless of if the wallet buttons view is rendered.
             */
            Always,

            /**
             * Wallet is never shown regardless of if the wallet buttons view is rendered.
             */
            Never,
        }

        /**
         * Definition for a wallet available for use with Payment Element.
         */
        enum class Wallet {
            Link,
            GooglePay,
        }
    }

    /**
     * A class that presents the individual steps of a payment sheet flow.
     */
    interface FlowController {

        var shippingDetails: AddressDetails?

        /**
         * Displays a list of wallet buttons that can be used to checkout instantly
         */
        @WalletButtonsPreview
        @Composable
        fun WalletButtons()

        /**
         * Displays a list of wallet buttons that can be used to checkout instantly
         *
         * @param clickHandler intercepts wallet buttons view click before primary confirmation occurs. Return true
         *   if the click has been handled internally or false if the wallet confirmation process should continue. By
         *   default always returns false.
         */
        @WalletButtonsPreview
        @Composable
        fun WalletButtons(clickHandler: WalletButtonsViewClickHandler)

        /**
         * Configure the FlowController to process a [PaymentIntent].
         *
         * @param paymentIntentClientSecret the client secret for the [PaymentIntent].
         * @param configuration optional [PaymentSheet] settings.
         * @param callback called with the result of configuring the FlowController.
         */
        fun configureWithPaymentIntent(
            paymentIntentClientSecret: String,
            configuration: Configuration? = null,
            callback: ConfigCallback
        )

        /**
         * Configure the FlowController to process a [SetupIntent].
         *
         * @param setupIntentClientSecret the client secret for the [SetupIntent].
         * @param configuration optional [PaymentSheet] settings.
         * @param callback called with the result of configuring the FlowController.
         */
        fun configureWithSetupIntent(
            setupIntentClientSecret: String,
            configuration: Configuration? = null,
            callback: ConfigCallback
        )

        /**
         * Configure the FlowController with an [IntentConfiguration].
         *
         * @param intentConfiguration The [IntentConfiguration] to use.
         * @param configuration An optional [PaymentSheet] configuration.
         * @param callback called with the result of configuring the FlowController.
         */
        fun configureWithIntentConfiguration(
            intentConfiguration: IntentConfiguration,
            configuration: Configuration? = null,
            callback: ConfigCallback
        )

        /**
         * Retrieve information about the customer's desired payment option.
         * You can use this to e.g. display the payment option in your UI.
         */
        fun getPaymentOption(): PaymentOption?

        /**
         * Present a sheet where the customer chooses how to pay, either by selecting an existing
         * payment method or adding a new one.
         * Call this when your "Select a payment method" button is tapped.
         */
        fun presentPaymentOptions()

        /**
         * Complete the payment or setup.
         */
        fun confirm()

        /**
         * Builder utility to set optional callbacks for [PaymentSheet.FlowController].
         *
         * @param resultCallback Called when a [PaymentSheetResult] is available.
         * @param paymentOptionResultCallback Called after the customer attempts to make a payment method change.
         */
        class Builder(
            internal val resultCallback: PaymentSheetResultCallback,
            internal val paymentOptionResultCallback: PaymentOptionResultCallback,
        ) {
            /**
             * Builder utility to set optional callbacks for [PaymentSheet.FlowController].
             *
             * @param resultCallback Called when a [PaymentSheetResult] is available.
             * @param paymentOptionCallback Called when the customer's desired payment method changes.
             */
            constructor(
                resultCallback: PaymentSheetResultCallback,
                paymentOptionCallback: PaymentOptionCallback
            ) : this(
                resultCallback = resultCallback,
                paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
            )

            private val callbacksBuilder = PaymentElementCallbacks.Builder()

            /**
             * @param handler Called when a user confirms payment for an external payment method.
             */
            @Deprecated(
                message = "External payment methods are deprecated. " +
                    "Use [custom payment methods](https://docs.stripe.com/payments/mobile/custom-payment-methods) " +
                    "instead.",
                level = DeprecationLevel.WARNING,
            )
            @Suppress("DEPRECATION")
            fun externalPaymentMethodConfirmHandler(handler: ExternalPaymentMethodConfirmHandler) = apply {
                callbacksBuilder.externalPaymentMethodConfirmHandler(handler)
            }

            /**
             * @param callback Called when a user confirms payment for a custom payment method.
             */
            fun confirmCustomPaymentMethodCallback(callback: ConfirmCustomPaymentMethodCallback) = apply {
                callbacksBuilder.confirmCustomPaymentMethodCallback(callback)
            }

            /**
             * @param callback If specified, called when the customer confirms the payment or setup.
             */
            fun createIntentCallback(callback: CreateIntentCallback) = apply {
                callbacksBuilder.createIntentCallback(callback)
            }

            /**
             * @param callback Called with the ConfirmationToken result when the customer confirms
             * the payment or setup. Use this for payment confirmation workflows
             * where the SDK generates ConfirmationTokens and then continues to confirm the intent.
             *
             * @throws IllegalStateException if CreateIntentCallback is already set.
             * Callbacks are mutually exclusive - only one should be configured.
             */
            fun createIntentCallback(callback: CreateIntentWithConfirmationTokenCallback) = apply {
                callbacksBuilder.createIntentCallback(callback)
            }

            /**
             * @param callback If specified, called when an analytic event occurs.
             */
            @ExperimentalAnalyticEventCallbackApi
            fun analyticEventCallback(callback: AnalyticEventCallback) = apply {
                callbacksBuilder.analyticEventCallback(callback)
            }

            /**
             * @param handler Called when a user calls confirm and their payment method is being handed off
             * to an external provider to handle payment/setup.
             */
            @SharedPaymentTokenSessionPreview
            fun preparePaymentMethodHandler(
                handler: PreparePaymentMethodHandler
            ) = apply {
                callbacksBuilder.preparePaymentMethodHandler(handler)
            }

            /**
             * @param callback called when the customer attempts to save their card by tapping it on their device.
             */
            @TapToAddPreview
            fun createCardPresentSetupIntentCallback(
                callback: CreateCardPresentSetupIntentCallback,
            ) = apply {
                callbacksBuilder.createCardPresentSetupIntentCallback(callback)
            }

            /**
             * Returns a [PaymentSheet.FlowController].
             *
             * @param activity The Activity that is presenting [PaymentSheet.FlowController].
             */
            fun build(activity: ComponentActivity): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = activity,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                initializeCallbacks(storeViewModel.paymentElementCallbackIdentifier)
                return FlowControllerFactory(
                    activity = activity,
                    paymentOptionResultCallback = paymentOptionResultCallback,
                    paymentResultCallback = resultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Returns a [PaymentSheet.FlowController].
             *
             * @param fragment The Fragment that is presenting [PaymentSheet.FlowController].
             */
            fun build(fragment: Fragment): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = fragment,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                initializeCallbacks(storeViewModel.paymentElementCallbackIdentifier)
                return FlowControllerFactory(
                    fragment = fragment,
                    paymentOptionResultCallback = paymentOptionResultCallback,
                    paymentResultCallback = resultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Returns a [PaymentSheet.FlowController] composable.
             */
            @Composable
            fun build(): FlowController {
                /*
                 * Callbacks are initialized & updated internally by the internal composable function
                 */
                return internalRememberPaymentSheetFlowController(
                    callbacks = callbacksBuilder.build(),
                    paymentOptionResultCallback = paymentOptionResultCallback,
                    paymentResultCallback = resultCallback,
                )
            }

            private fun initializeCallbacks(callbackIdentifier: String) {
                setFlowControllerCallbacks(callbackIdentifier, callbacksBuilder.build())
            }
        }

        sealed class Result {
            object Success : Result()

            class Failure(
                val error: Throwable
            ) : Result()
        }

        fun interface ConfigCallback {
            fun onConfigured(
                success: Boolean,
                error: Throwable?
            )
        }

        companion object {
            /**
             * Create a [FlowController] that you configure with a client secret by calling
             * [configureWithPaymentIntent] or [configureWithSetupIntent].
             *
             * @param activity The Activity that is presenting [PaymentSheet].
             * @param paymentOptionCallback Called when the customer's selected payment method
             * changes.
             * @param paymentResultCallback Called with the result of the payment after
             * [PaymentSheet] is dismissed.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback).build(activity)"
                )
            )
            fun create(
                activity: ComponentActivity,
                paymentOptionCallback: PaymentOptionCallback,
                paymentResultCallback: PaymentSheetResultCallback
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = activity,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                return FlowControllerFactory(
                    activity = activity,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Create a [FlowController] that you configure with a client secret by calling
             * [configureWithPaymentIntent] or [configureWithSetupIntent].
             *
             * Use this creator if external payment methods are specified in your [Configuration].
             *
             * @param activity The Activity that is presenting [PaymentSheet].
             * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment
             * method.
             * @param paymentOptionCallback Called when the customer's selected payment method
             * changes.
             * @param paymentResultCallback Called with the result of the payment after
             * [PaymentSheet] is dismissed.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback)" +
                        ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                        ".build(activity)"
                )
            )
            @Suppress("DEPRECATION")
            fun create(
                activity: ComponentActivity,
                externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
                paymentOptionCallback: PaymentOptionCallback,
                paymentResultCallback: PaymentSheetResultCallback
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = activity,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                setFlowControllerCallbacks(
                    storeViewModel.paymentElementCallbackIdentifier,
                    PaymentElementCallbacks.Builder()
                        .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                        .build()
                )
                return FlowControllerFactory(
                    activity = activity,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Create a [FlowController] that you configure with an [IntentConfiguration] by calling
             * [configureWithIntentConfiguration].
             *
             * @param activity The Activity that is presenting [PaymentSheet].
             * @param paymentOptionCallback Called when the customer's selected payment method
             * changes.
             * @param createIntentCallback Called when the customer confirms the payment or setup.
             * @param paymentResultCallback Called with the result of the payment after
             * [PaymentSheet] is dismissed.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback)" +
                        ".createIntentCallback(createIntentCallback)" +
                        ".build(activity)"
                )
            )
            fun create(
                activity: ComponentActivity,
                paymentOptionCallback: PaymentOptionCallback,
                createIntentCallback: CreateIntentCallback,
                paymentResultCallback: PaymentSheetResultCallback,
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = activity,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                setFlowControllerCallbacks(
                    storeViewModel.paymentElementCallbackIdentifier,
                    PaymentElementCallbacks.Builder()
                        .createIntentCallback(createIntentCallback)
                        .build()
                )
                return FlowControllerFactory(
                    activity = activity,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Create a [FlowController] that you configure with an [IntentConfiguration] by calling
             * [configureWithIntentConfiguration].
             *
             * Use this creator if external payment methods are specified in your [Configuration].
             *
             * @param activity The Activity that is presenting [PaymentSheet].
             * @param paymentOptionCallback Called when the customer's selected payment method
             * changes.
             * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment
             * method.
             * @param createIntentCallback Called when the customer confirms the payment or setup.
             * @param paymentResultCallback Called with the result of the payment after
             * [PaymentSheet] is dismissed.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback)" +
                        ".createIntentCallback(createIntentCallback)" +
                        ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                        ".build(activity)"
                )
            )
            @Suppress("DEPRECATION")
            fun create(
                activity: ComponentActivity,
                paymentOptionCallback: PaymentOptionCallback,
                externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
                createIntentCallback: CreateIntentCallback,
                paymentResultCallback: PaymentSheetResultCallback,
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = activity,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                setFlowControllerCallbacks(
                    storeViewModel.paymentElementCallbackIdentifier,
                    PaymentElementCallbacks.Builder()
                        .createIntentCallback(createIntentCallback)
                        .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                        .build()
                )
                return FlowControllerFactory(
                    activity = activity,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Create a [FlowController] that you configure with a client secret by calling
             * [configureWithPaymentIntent] or [configureWithSetupIntent].
             *
             * @param fragment The Fragment that is presenting [PaymentSheet].
             * @param paymentOptionCallback called when the customer's [PaymentOption] selection changes.
             * @param paymentResultCallback called when a [PaymentSheetResult] is available.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback).build(fragment)"
                )
            )
            fun create(
                fragment: Fragment,
                paymentOptionCallback: PaymentOptionCallback,
                paymentResultCallback: PaymentSheetResultCallback
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = fragment,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                return FlowControllerFactory(
                    fragment = fragment,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Create a [FlowController] that you configure with a client secret by calling
             * [configureWithPaymentIntent] or [configureWithSetupIntent].
             *
             * Use this creator if external payment methods are specified in your [Configuration].
             *
             * @param fragment The Fragment that is presenting [PaymentSheet].
             * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment
             * method.
             * @param paymentOptionCallback called when the customer's [PaymentOption] selection changes.
             * @param paymentResultCallback called when a [PaymentSheetResult] is available.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback)" +
                        ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                        ".build(fragment)"
                )
            )
            @Suppress("DEPRECATION")
            fun create(
                fragment: Fragment,
                externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
                paymentOptionCallback: PaymentOptionCallback,
                paymentResultCallback: PaymentSheetResultCallback
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = fragment,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                setFlowControllerCallbacks(
                    storeViewModel.paymentElementCallbackIdentifier,
                    PaymentElementCallbacks.Builder()
                        .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                        .build()
                )
                return FlowControllerFactory(
                    fragment = fragment,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Create a [FlowController] that you configure with an [IntentConfiguration] by calling
             * [configureWithIntentConfiguration].
             *
             * @param fragment The Fragment that is presenting [PaymentSheet].
             * @param paymentOptionCallback Called when the customer's selected payment method
             * changes.
             * @param createIntentCallback Called when the customer confirms the payment or setup.
             * @param paymentResultCallback Called with the result of the payment after
             * [PaymentSheet] is dismissed.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback)" +
                        ".createIntentCallback(createIntentCallback)" +
                        ".build(fragment)"
                )
            )
            fun create(
                fragment: Fragment,
                paymentOptionCallback: PaymentOptionCallback,
                createIntentCallback: CreateIntentCallback,
                paymentResultCallback: PaymentSheetResultCallback,
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = fragment,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                setFlowControllerCallbacks(
                    storeViewModel.paymentElementCallbackIdentifier,
                    PaymentElementCallbacks.Builder()
                        .createIntentCallback(createIntentCallback)
                        .build()
                )
                return FlowControllerFactory(
                    fragment = fragment,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }

            /**
             * Create a [FlowController] that you configure with an [IntentConfiguration] by calling
             * [configureWithIntentConfiguration].
             *
             * Use this creator if external payment methods are specified in your [Configuration].
             *
             * @param fragment The Fragment that is presenting [PaymentSheet].
             * @param paymentOptionCallback Called when the customer's selected payment method
             * changes.
             * @param externalPaymentMethodConfirmHandler Called when a user confirms payment with an external payment
             * method.
             * @param createIntentCallback Called when the customer confirms the payment or setup.
             * @param paymentResultCallback Called with the result of the payment after
             * [PaymentSheet] is dismissed.
             */
            @JvmStatic
            @Deprecated(
                message = "This will be removed in a future release.",
                replaceWith = ReplaceWith(
                    "FlowController.Builder(paymentResultCallback, paymentOptionCallback)" +
                        ".createIntentCallback(createIntentCallback)" +
                        ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)" +
                        ".build(fragment)"
                )
            )
            @Suppress("DEPRECATION")
            fun create(
                fragment: Fragment,
                paymentOptionCallback: PaymentOptionCallback,
                createIntentCallback: CreateIntentCallback,
                externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
                paymentResultCallback: PaymentSheetResultCallback,
            ): FlowController {
                val storeViewModel = ViewModelProvider.create(
                    owner = fragment,
                    factory = StoreViewModel.Factory,
                )[FLOW_CONTROLLER_STORE_KEY, StoreViewModel::class]
                setFlowControllerCallbacks(
                    storeViewModel.paymentElementCallbackIdentifier,
                    PaymentElementCallbacks.Builder()
                        .createIntentCallback(createIntentCallback)
                        .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
                        .build()
                )
                return FlowControllerFactory(
                    fragment = fragment,
                    paymentOptionResultCallback = paymentOptionCallback.toResultCallback(),
                    paymentResultCallback = paymentResultCallback,
                    paymentElementCallbackIdentifier = storeViewModel.paymentElementCallbackIdentifier,
                ).create()
            }
        }
    }

    internal class StoreViewModel(
        private val savedStateHandle: SavedStateHandle
    ) : ViewModel() {
        val paymentElementCallbackIdentifier: String
            get() {
                val storeId = savedStateHandle.get<String>(ID_KEY) ?: UUID.randomUUID().toString()
                savedStateHandle[ID_KEY] = storeId
                return storeId
            }

        companion object {
            private const val ID_KEY = "PAYMENTSHEET_ID"

            val Factory = viewModelFactory {
                initializer {
                    StoreViewModel(createSavedStateHandle())
                }
            }
        }
    }

    companion object {
        private fun setPaymentSheetCallbacks(callbackIdentifier: String, callbacks: PaymentElementCallbacks) {
            PaymentElementCallbackReferences[callbackIdentifier] = callbacks
        }

        private fun setFlowControllerCallbacks(callbackIdentifier: String, callbacks: PaymentElementCallbacks) {
            PaymentElementCallbackReferences[callbackIdentifier] = callbacks
        }

        /**
         * Deletes all persisted authentication state associated with a customer.
         *
         * You must call this method when the user logs out from your app.
         * This will ensure that any persisted authentication state in PaymentSheet, such as
         * authentication cookies, is also cleared during logout.
         *
         * @param context the Application [Context].
         */
        fun resetCustomer(context: Context) {
            DefaultLinkStore(context).clear()
            // Makes customer-scoped state cached by existing FlowController instances stale.
            CustomerResetGeneration(context).advance()
        }
    }
}
