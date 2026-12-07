package com.stripe.android.paymentsheet.analytics

import com.stripe.android.common.analytics.experiment.LoggableExperiment
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.networking.AnalyticsEvent
import com.stripe.android.core.utils.mapOfDurationInSeconds
import com.stripe.android.model.CardBrand
import com.stripe.android.model.LinkMode
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationType
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineAuthEvent
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.isLink
import com.stripe.android.paymentsheet.model.isSaved
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountFormViewModel.AnalyticsEvent.Finished
import com.stripe.android.paymentsheet.state.asPaymentSheetLoadingException
import com.stripe.android.paymentsheet.utils.getSetAsDefaultPaymentMethodFromPaymentSelection
import com.stripe.android.utils.filterNotNullValues
import kotlin.time.Duration
import kotlin.time.DurationUnit

internal sealed class PaymentSheetEvent : AnalyticsEvent {

    open val params: Map<String, Any?> = emptyMap()

    class LoadStarted(initializedViaCompose: Boolean) : PaymentSheetEvent() {
        override val eventName: String = "mc_load_started"
        override val params: Map<String, Any?> = mapOf("compose" to initializedViaCompose)
    }

    class LoadSucceeded(
        paymentSelection: PaymentSelection?,
        orderedLpms: List<String>,
        duration: Duration?,
        hasCardArt: Boolean,
        loadTimings: Map<String, Int>,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_load_succeeded"
        override val params: Map<String, Any?> = buildMap {
            put(FIELD_DURATION, duration?.asSeconds)
            put(FIELD_SELECTED_LPM, paymentSelection.defaultAnalyticsValue)
            put(FIELD_ORDERED_LPMS, orderedLpms.joinToString(","))
            put(FIELD_HAS_CARD_ART, hasCardArt)
            if (loadTimings.isNotEmpty()) {
                put(FIELD_LOAD_TIMINGS, loadTimings)
            }
        }

        private val PaymentSelection?.defaultAnalyticsValue: String
            get() = when (this) {
                is PaymentSelection.GooglePay -> "google_pay"
                is PaymentSelection.Link -> "link"
                is PaymentSelection.Saved -> paymentMethod.type?.code ?: "saved"
                else -> "none"
            }
    }

    class LoadFailed(
        duration: Duration?,
        error: Throwable,
        loadTimings: Map<String, Int>,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_load_failed"
        override val params: Map<String, Any?> = buildMap {
            put(FIELD_DURATION, duration?.asSeconds)
            put(FIELD_ERROR_MESSAGE, error.asPaymentSheetLoadingException.type)
            putAll(ErrorReporter.getAdditionalParamsFromError(error))
            if (loadTimings.isNotEmpty()) {
                put(FIELD_LOAD_TIMINGS, loadTimings)
            }
        }
    }

    class ElementsSessionLoadFailed(
        error: Throwable,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_elements_session_load_failed"
        override val params: Map<String, Any?> = mapOf(
            FIELD_ERROR_MESSAGE to error.asPaymentSheetLoadingException.type,
        ).plus(ErrorReporter.getAdditionalParamsFromError(error))
    }

    class Dismiss : PaymentSheetEvent() {
        override val eventName: String = "mc_dismiss"
    }

    class ShowNewPaymentOptions(
        mode: EventReporter.Mode,
    ) : PaymentSheetEvent() {
        override val eventName: String = formatEventName(mode, "sheet_newpm_show")
    }

    class ShowExistingPaymentOptions(
        mode: EventReporter.Mode,
    ) : PaymentSheetEvent() {
        override val eventName: String = formatEventName(mode, "sheet_savedpm_show")
    }

    class ShowManagePaymentMethods(
        mode: EventReporter.Mode,
    ) : PaymentSheetEvent() {
        override val eventName: String = formatEventName(mode, "manage_savedpm_show")
    }

    class SelectPaymentMethod(
        code: String,
        linkContext: String?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_carousel_payment_method_tapped"
        override val params: Map<String, Any?> = mapOf(
            FIELD_SELECTED_LPM to code,
            FIELD_LINK_CONTEXT to linkContext,
        )
    }

    class RemovePaymentOption(
        mode: EventReporter.Mode,
        code: String,
    ) : PaymentSheetEvent() {
        override val eventName: String =
            formatEventName(mode, "paymentoption_removed")
        override val params: Map<String, Any?> = mapOf(
            FIELD_SELECTED_LPM to code,
        )
    }

    class SelectPaymentOption(
        mode: EventReporter.Mode,
        paymentSelection: PaymentSelection?,
    ) : PaymentSheetEvent() {
        override val eventName: String =
            formatEventName(mode, "paymentoption_${analyticsValue(paymentSelection)}_select")
        override val params: Map<String, Any?> = mapOf(
            FIELD_HAS_CARD_ART to paymentSelection.hasCardArt(),
        )
    }

    class ShowPaymentOptionForm(
        code: String,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_form_shown"
        override val params: Map<String, Any?> = mapOf(
            FIELD_SELECTED_LPM to code
        )
    }

    class PaymentOptionFormInteraction(
        code: String,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_form_interacted"
        override val params: Map<String, Any?> = mapOf(
            FIELD_SELECTED_LPM to code
        )
    }

    class PaymentMethodFormCompleted(
        code: String,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_form_completed"
        override val params: Map<String, Any?> = mapOf(
            FIELD_SELECTED_LPM to code
        )
    }

    class CardNumberCompleted : PaymentSheetEvent() {
        override val eventName: String = "mc_card_number_completed"
    }

    class CardBrandDisallowed(
        cardBrand: CardBrand,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_disallowed_card_brand"

        override val params: Map<String, Any?> = mapOf(
            VALUE_CARD_BRAND to cardBrand.code
        )
    }

    class PressConfirmButton(
        duration: Duration?,
        selectedLpm: String?,
        linkContext: String?,
        hasCardArt: Boolean,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_confirm_button_tapped"
        override val params: Map<String, Any?> = mapOf(
            FIELD_DURATION to duration?.asSeconds,
            FIELD_SELECTED_LPM to selectedLpm,
            FIELD_LINK_CONTEXT to linkContext,
            FIELD_HAS_CARD_ART to hasCardArt,
        ).filterNotNullValues()
    }

    class Payment(
        mode: EventReporter.Mode,
        private val result: Result,
        duration: Duration?,
        paymentSelection: PaymentSelection,
        private val deferredIntentConfirmationType: DeferredIntentConfirmationType?,
        private val intentId: String?,
    ) : PaymentSheetEvent() {

        override val eventName: String =
            if (mode == EventReporter.Mode.Embedded) {
                formatEventName(mode, "payment_${result.analyticsValue}")
            } else {
                formatEventName(mode, "payment_${analyticsValue(paymentSelection)}_${result.analyticsValue}")
            }

        override val params: Map<String, Any?> = buildMap {
            put(FIELD_DURATION, duration?.asSeconds)
            deferredIntentConfirmationType?.let { type ->
                put(FIELD_DEFERRED_INTENT_CONFIRMATION_TYPE, type.value)
            }
            intentId?.let { id ->
                put(INTENT_ID, id)
            }
            if (result is Result.Failure) {
                val stripeException = StripeException.create(result.error.cause)

                put(
                    FIELD_ERROR_MESSAGE,
                    result.error.analyticsValue ?: stripeException.analyticsValue(),
                )

                val errorCode = result.error.errorCode ?: stripeException.stripeError?.code

                errorCode?.let { errorCode ->
                    put(FIELD_ERROR_CODE, errorCode)
                }
            }
            put(FIELD_SELECTED_LPM, paymentSelection.code())
            put(FIELD_IS_SAVED_PAYMENT_METHOD, paymentSelection.isSaved)
            put(FIELD_HAS_CARD_ART, paymentSelection.hasCardArt())
            paymentSelection.linkContext()?.let { linkContext ->
                put(FIELD_LINK_CONTEXT, linkContext)
            }
            paymentSelection.getSetAsDefaultPaymentMethodFromPaymentSelection()?.let { setAsDefault ->
                put(FIELD_SET_AS_DEFAULT, setAsDefault)
            }
        }

        sealed interface Result {
            data object Success : Result

            data class Failure(val error: PaymentSheetConfirmationError) : Result

            val analyticsValue: String
                get() = when (this) {
                    is Success -> "success"
                    is Failure -> "failure"
                }
        }
    }

    class AutofillEvent(
        type: String,
    ) : PaymentSheetEvent() {
        private fun String.toSnakeCase() = replace(
            "(?<=.)(?=\\p{Upper})".toRegex(),
            "_"
        ).lowercase()

        override val eventName: String = "autofill_${type.toSnakeCase()}"
    }

    class ShowEditablePaymentOption : PaymentSheetEvent() {
        override val eventName: String = "mc_open_edit_screen"
    }

    class HideEditablePaymentOption : PaymentSheetEvent() {
        override val eventName: String = "mc_cancel_edit_screen"
    }

    class CardBrandSelected(
        source: Source,
        selectedBrand: CardBrand,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_cbc_selected"

        override val params: Map<String, Any?> = mapOf(
            FIELD_CBC_EVENT_SOURCE to source.value,
            FIELD_SELECTED_CARD_BRAND to selectedBrand.code
        )

        enum class Source(val value: String) {
            Edit(VALUE_EDIT_CBC_EVENT_SOURCE), Add(VALUE_ADD_CBC_EVENT_SOURCE)
        }
    }

    class SetAsDefaultPaymentMethodSucceeded(
        val paymentMethodType: String?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_set_default_payment_method"

        override val params: Map<String, Any?> = mapOf(
            FIELD_PAYMENT_METHOD_TYPE to paymentMethodType,
        )
    }

    class SetAsDefaultPaymentMethodFailed(
        error: Throwable,
        paymentMethodType: String?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_set_default_payment_method_failed"

        override val params: Map<String, Any?> = mapOf(
            FIELD_ERROR_MESSAGE to error.message,
            FIELD_PAYMENT_METHOD_TYPE to paymentMethodType,
        ).plus(ErrorReporter.getAdditionalParamsFromError(error))
    }

    class UpdatePaymentOptionSucceeded(
        selectedBrand: CardBrand?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_update_card"

        override val params: Map<String, Any?> = buildMap {
            if (selectedBrand != null) {
                put(FIELD_SELECTED_CARD_BRAND, selectedBrand.code)
            }
        }
    }

    class UpdatePaymentOptionFailed(
        selectedBrand: CardBrand?,
        error: Throwable,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_update_card_failed"

        override val params: Map<String, Any?> = buildMap {
            if (selectedBrand != null) {
                put(FIELD_SELECTED_CARD_BRAND, selectedBrand.code)
            }
            put(FIELD_ERROR_MESSAGE, error.message)
        }.plus(ErrorReporter.getAdditionalParamsFromError(error))
    }

    class CannotProperlyReturnFromLinkAndLPMs(
        mode: EventReporter.Mode,
    ) : PaymentSheetEvent() {
        override val eventName: String = formatEventName(mode, "cannot_return_from_link_and_lpms")
    }

    class BankAccountCollectorStarted : PaymentSheetEvent() {
        override val eventName: String = "stripe_android.bankaccountcollector.started"
    }

    class BankAccountCollectorFinished(
        event: Finished,
    ) :
        PaymentSheetEvent() {
        override val eventName: String = "stripe_android.bankaccountcollector.finished"

        override val params: Map<String, Any?> = mapOf(
            INTENT_ID to event.intent?.id,
            LINK_ACCOUNT_SESSION_ID to event.linkAccountSessionId,
            FC_SDK_RESULT to event.result
        )
    }

    class EmbeddedLinkInlineAuth(
        event: EmbeddedLinkInlineAuthEvent,
    ) : PaymentSheetEvent() {
        override val eventName: String = event.eventName
        override val params: Map<String, Any?> = mapOf(
            FIELD_REASON to event.reason,
        ).filterNotNullValues()
    }

    class ExperimentExposure(
        experiment: LoggableExperiment
    ) : PaymentSheetEvent() {
        override val eventName: String = "elements.experiment_exposure"
        override val params: Map<String, Any?> = mapOf(
            "experiment_retrieved" to experiment.experiment.experimentValue,
            "arb_id" to experiment.arbId,
            "assignment_group" to experiment.group
        ) + experiment.dimensions.mapKeys { "dimensions-${it.key}" }
    }

    class AdaptivePricingCurrencySelectorInit : PaymentSheetEvent() {
        override val eventName: String = "elements.adaptive_pricing.currency_selector_init"
    }

    class AdaptivePricingCurrencyToggled(
        checkoutSessionId: String?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "elements.adaptive_pricing.currency_toggled"
        override val params: Map<String, Any?> = mapOf(
            "checkout_session_id" to checkoutSessionId,
        )
    }

    class AdaptivePricingCurrencyToggledFailed(
        error: String,
        checkoutSessionId: String?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "elements.adaptive_pricing.currency_toggled.failed"
        override val params: Map<String, Any?> = mapOf(
            FIELD_ERROR_MESSAGE to error,
            "checkout_session_id" to checkoutSessionId,
        )
    }

    class AdaptivePricingFlagImageLoadFailed(
        countryCode: String,
        url: String,
    ) : PaymentSheetEvent() {
        override val eventName: String = "elements.adaptive_pricing.flag_image_load.failed"
        override val params: Map<String, Any?> = mapOf(
            "country_code" to countryCode,
            "url" to url,
        )
    }

    class WalletButtonTapped(
        walletType: String,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_wallet_button_tapped"
        override val params: Map<String, Any?> = mapOf(
            FIELD_SELECTED_LPM to walletType
        )
    }

    class CardScanStarted(
        implementation: String,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_cardscan_scan_started"
        override val params: Map<String, Any?> = mapOf(
            "implementation" to implementation
        )
    }

    class CardScanSucceeded(
        implementation: String,
        duration: Duration?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_cardscan_success"
        override val params: Map<String, Any?> =
            duration.mapOfDurationInSeconds() +
                mapOf(
                    "implementation" to implementation
                )
    }

    class CardScanFailed(
        implementation: String,
        duration: Duration?,
        error: Throwable?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_cardscan_failed"
        override val params: Map<String, Any?> =
            duration.mapOfDurationInSeconds() +
                mapOf(
                    "implementation" to implementation,
                    FIELD_ERROR_MESSAGE to error?.javaClass?.simpleName
                )
    }

    sealed class TapToAdd : PaymentSheetEvent() {
        abstract val mode: EventReporter.Mode

        class ButtonShown(
            override val mode: EventReporter.Mode,
        ) : TapToAdd() {
            override val eventName: String = formatEventName(mode, "tap_to_add_button_shown")
        }

        class Started(
            override val mode: EventReporter.Mode,
        ) : TapToAdd() {
            override val eventName: String = formatEventName(mode, "tap_to_add_started")
        }

        class CardAdded(
            override val mode: EventReporter.Mode,
            val duration: Duration?,
            canCollectLinkInput: Boolean,
        ) : TapToAdd() {
            override val eventName: String = formatEventName(mode, "tap_to_add_card_added")

            override val params: Map<String, Any?> =
                mapOf(FIELD_CAN_COLLECT_LINK_SIGNUP_INPUT to canCollectLinkInput) + duration.mapOfDurationInSeconds()
        }

        class FailedToAddCard(
            override val mode: EventReporter.Mode,
            val message: String,
            val duration: Duration?,
        ) : TapToAdd() {
            override val eventName: String = formatEventName(mode, "tap_to_add_failed_to_add_card")

            override val params: Map<String, Any?> =
                mapOf(FIELD_ERROR_MESSAGE to message) + duration.mapOfDurationInSeconds()
        }

        class ContinueAfterCardAdded(
            override val mode: EventReporter.Mode,
            completedLinkInput: Boolean?,
        ) : TapToAdd() {
            override val eventName: String =
                formatEventName(mode, "tap_to_add_continue_after_card_added")

            override val params: Map<String, Any?> =
                mapOf(FIELD_COMPLETED_LINK_SIGNUP_INPUT to completedLinkInput)
        }

        class Confirm(
            override val mode: EventReporter.Mode,
            recollectedCvc: Boolean,
        ) : TapToAdd() {
            override val eventName: String =
                formatEventName(mode, "tap_to_add_confirm")

            override val params: Map<String, Any?> =
                mapOf(FIELD_RECOLLECTED_CVC to recollectedCvc)
        }

        class Canceled(
            override val mode: EventReporter.Mode,
            val source: EventReporter.TapToAddCancelSource,
            val duration: Duration?,
        ) : TapToAdd() {
            private val sourceAsAnalyticsValue = when (source) {
                EventReporter.TapToAddCancelSource.CardCollection -> "card_collection"
                EventReporter.TapToAddCancelSource.CardAdded -> "card_added"
                EventReporter.TapToAddCancelSource.Confirmation -> "confirmation"
            }

            override val eventName: String = formatEventName(mode, "tap_to_add_canceled")

            override val params: Map<String, Any?> =
                duration.mapOfDurationInSeconds() +
                    mapOf(
                        FIELD_TTA_CANCEL_SOURCE to sourceAsAnalyticsValue
                    )
        }

        class AttemptWithUnsupportedDevice(
            override val mode: EventReporter.Mode,
            val duration: Duration?,
        ) : TapToAdd() {
            override val eventName: String =
                formatEventName(mode, "tap_to_add_attempt_with_unsupported_device")

            override val params: Map<String, Any?> = duration.mapOfDurationInSeconds()
        }
    }

    class CardScanCancelled(
        implementation: String,
        duration: Duration?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_cardscan_cancel"
        override val params: Map<String, Any?> =
            duration.mapOfDurationInSeconds() +
                mapOf(
                    "implementation" to implementation
                )
    }

    class CardScanApiCheckSucceeded(
        implementation: String,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_cardscan_api_check_succeeded"
        override val params: Map<String, Any?> = mapOf(
            "implementation" to implementation
        )
    }

    class CardScanButtonShown : PaymentSheetEvent() {
        override val eventName: String = "mc_cardscan_button_shown"
    }

    class NfcScanButtonShown : PaymentSheetEvent() {
        override val eventName: String = "mc_nfc_scan_button_shown"
    }

    class CardScanApiCheckFailed(
        implementation: String,
        error: Throwable?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_cardscan_api_check_failed"
        override val params: Map<String, Any?> = mapOf(
            "implementation" to implementation,
            FIELD_ERROR_MESSAGE to error?.javaClass?.simpleName
        )
    }

    class InitialDisplayedPaymentMethods(
        visiblePaymentMethods: List<String>,
        hiddenPaymentMethods: List<String>,
        isVerticalLayout: Boolean,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_initial_displayed_payment_methods"
        override val params: Map<String, Any?> = buildMap {
            put(FIELD_VISIBLE_PAYMENT_METHODS, visiblePaymentMethods.joinToString(","))
            put(FIELD_HIDDEN_PAYMENT_METHODS, hiddenPaymentMethods.joinToString(","))
            put(FIELD_PAYMENT_METHOD_LAYOUT, if (isVerticalLayout) "vertical" else "horizontal")
        }
    }

    sealed class PaymentMethodMessaging : PaymentSheetEvent() {

        class Fetched : PaymentMethodMessaging() {
            override val eventName: String = "payment_method_messaging_fetch_begin"
        }

        class Displayed(val duration: Duration?, displayedSuccessfully: Boolean) : PaymentMethodMessaging() {
            override val eventName: String = "payment_method_messaging_displayed"
            override val params: Map<String, Any?> = duration.mapOfDurationInSeconds() + mapOf(
                "displayed_successfully" to displayedSuccessfully
            )
        }
    }

    sealed class FeaturedInstitutions : PaymentSheetEvent() {

        class Shown : FeaturedInstitutions() {
            override val eventName: String = "mc_instant_debits_featured_institutions_shown"
        }

        class Insufficient(count: Int) : FeaturedInstitutions() {
            override val eventName: String = "mc_instant_debits_featured_institutions_insufficient"
            override val params: Map<String, Any?> = mapOf("count" to count)
        }

        class LoadFailed(error: Throwable) : FeaturedInstitutions() {
            override val eventName: String = "mc_instant_debits_featured_institutions_load_failed"
            override val params: Map<String, Any?> = ErrorReporter.getAdditionalParamsFromError(error)
        }
    }

    class BillingAddressCompleted(
        private val addressCountryCode: String,
        private val autocompleteResultSelected: Boolean,
        private val editDistance: Int?,
    ) : PaymentSheetEvent() {
        override val eventName: String = "mc_billing_address_completed"
        override val params: Map<String, Any?> = mapOf(
            FIELD_ADDRESS_DATA_BLOB to buildMap<String, Any> {
                put(FIELD_ADDRESS_COUNTRY_CODE, addressCountryCode)
                put(FIELD_AUTO_COMPLETE_RESULT_SELECTED, autocompleteResultSelected)
                editDistance?.let { put(FIELD_EDIT_DISTANCE, it) }
            }
        )
    }

    internal companion object {
        private fun analyticsValue(
            paymentSelection: PaymentSelection?
        ) = when (paymentSelection) {
            is PaymentSelection.GooglePay -> "googlepay"
            is PaymentSelection.Saved -> {
                if (paymentSelection.isLink) {
                    "link"
                } else {
                    "savedpm"
                }
            }
            is PaymentSelection.Link,
            is PaymentSelection.ExternalPaymentMethod,
            is PaymentSelection.CustomPaymentMethod,
            is PaymentSelection.New -> {
                if (paymentSelection.isLink) {
                    "link"
                } else {
                    "newpm"
                }
            }
            null -> "unknown"
        }

        private fun formatEventName(mode: EventReporter.Mode, eventName: String): String {
            return "mc_${mode}_$eventName"
        }

        const val FIELD_DEFERRED_INTENT_CONFIRMATION_TYPE = "deferred_intent_confirmation_type"
        const val FIELD_DURATION = "duration"
        const val FIELD_SELECTED_LPM = "selected_lpm"
        const val FIELD_IS_SAVED_PAYMENT_METHOD = "is_saved_payment_method"
        const val FIELD_ERROR_MESSAGE = "error_message"
        const val FIELD_ERROR_CODE = "error_code"
        const val FIELD_CBC_EVENT_SOURCE = "cbc_event_source"
        const val FIELD_TTA_CANCEL_SOURCE = "tta_cancel_source"
        const val FIELD_PAYMENT_METHOD_TYPE = "payment_method_type"
        const val FIELD_SELECTED_CARD_BRAND = "selected_card_brand"
        const val FIELD_SET_AS_DEFAULT = "set_as_default"
        const val FIELD_LINK_CONTEXT = "link_context"
        const val FIELD_RECOLLECTED_CVC = "recollected_cvc"
        const val FIELD_CAN_COLLECT_LINK_SIGNUP_INPUT = "can_collect_link_signup_input"
        const val FIELD_COMPLETED_LINK_SIGNUP_INPUT = "completed_link_signup_input"
        const val FIELD_PAYMENT_METHOD_LAYOUT = "payment_method_layout"
        const val FIELD_ORDERED_LPMS = "ordered_lpms"
        const val FIELD_HAS_CARD_ART = "has_card_art"
        const val INTENT_ID = "intent_id"
        const val LINK_ACCOUNT_SESSION_ID = "link_account_session_id"
        const val FC_SDK_RESULT = "fc_sdk_result"
        const val FIELD_VISIBLE_PAYMENT_METHODS = "visible_payment_methods"
        const val FIELD_HIDDEN_PAYMENT_METHODS = "hidden_payment_methods"
        const val FIELD_LOAD_TIMINGS = "load_timings"
        const val FIELD_ADDRESS_DATA_BLOB = "address_data_blob"
        const val FIELD_ADDRESS_COUNTRY_CODE = "address_country_code"
        const val FIELD_AUTO_COMPLETE_RESULT_SELECTED = "auto_complete_result_selected"
        const val FIELD_EDIT_DISTANCE = "edit_distance"
        const val FIELD_REASON = "reason"

        const val VALUE_EDIT_CBC_EVENT_SOURCE = "edit"
        const val VALUE_ADD_CBC_EVENT_SOURCE = "add"
        const val VALUE_CARD_BRAND = "brand"

        const val MAX_EXTERNAL_PAYMENT_METHODS = 10
    }
}

private val Duration.asSeconds: Float
    get() = toDouble(DurationUnit.SECONDS).toFloat()

internal fun PaymentSelection.code(): String {
    return when (this) {
        is PaymentSelection.GooglePay -> "google_pay"
        is PaymentSelection.Link -> "link"
        is PaymentSelection.New -> paymentMethodCreateParams.typeCode
        is PaymentSelection.Saved -> paymentMethod.type?.code ?: "saved"
        is PaymentSelection.ExternalPaymentMethod -> type
        is PaymentSelection.CustomPaymentMethod -> id
    }
}

internal fun PaymentSelection?.hasCardArt(): Boolean {
    return when (this) {
        is PaymentSelection.Saved -> paymentMethod.card?.cardArt?.artImage?.url != null
        else -> false
    }
}

internal fun PaymentSelection.linkContext(): String? {
    return when (this) {
        is PaymentSelection.Link -> "wallet"
        is PaymentSelection.New.USBankAccount -> {
            instantDebits?.let {
                if (it.linkMode == LinkMode.LinkCardBrand) {
                    "link_card_brand"
                } else {
                    "instant_debits"
                }
            }
        }
        is PaymentSelection.GooglePay,
        is PaymentSelection.New,
        is PaymentSelection.Saved,
        is PaymentSelection.CustomPaymentMethod,
        is PaymentSelection.ExternalPaymentMethod -> null
    }
}
