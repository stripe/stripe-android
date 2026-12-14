package com.stripe.android.model

import android.os.Parcelable
import com.stripe.android.core.model.StripeJsonUtils
import com.stripe.android.core.model.StripeModel
import kotlinx.parcelize.Parcelize
import org.json.JSONObject

@Parcelize
internal data class DeferredIntentParams(
    val mode: Mode,
    val paymentMethodTypes: List<String>,
    val allowedPaymentMethodTypes: List<String>,
    val excludedPaymentMethodTypes: List<String>,
    val paymentMethodConfigurationId: String?,
    val onBehalfOf: String?,
    val paymentMethodCreationManual: Boolean?,
) : StripeModel {

    sealed interface Mode : Parcelable {
        val code: String
        val currency: String?
        val setupFutureUsage: StripeIntent.Usage?

        @Parcelize
        data class Payment(
            val amount: Long,
            override val currency: String,
            override val setupFutureUsage: StripeIntent.Usage?,
            val captureMethod: PaymentIntent.CaptureMethod,
            val paymentMethodOptionsJsonString: String?
        ) : Mode {
            override val code: String get() = "payment"
        }

        @Parcelize
        data class Setup(
            override val currency: String?,
            override val setupFutureUsage: StripeIntent.Usage,
        ) : Mode {
            override val code: String get() = "setup"
        }
    }

    fun toQueryParams(): Map<String, Any?> = buildMap {
        val paymentMode = mode as? Mode.Payment
        put("deferred_intent[mode]", mode.code)
        paymentMethodCreationManual?.let { put("deferred_intent[payment_method_creation_manual]", it) }
        put("deferred_intent[amount]", paymentMode?.amount)
        put("deferred_intent[currency]", mode.currency)
        put("deferred_intent[setup_future_usage]", mode.setupFutureUsage?.code)
        put("deferred_intent[capture_method]", paymentMode?.captureMethod?.code)
        put("deferred_intent[payment_method_configuration][id]", paymentMethodConfigurationId)
        put("deferred_intent[on_behalf_of]", onBehalfOf)
        put(
            "deferred_intent[payment_method_options]",
            paymentMode?.paymentMethodOptionsJsonString?.let { StripeJsonUtils.jsonObjectToMap(JSONObject(it)) },
        )
        paymentMethodTypes.forEachIndexed { index, type ->
            put("deferred_intent[payment_method_types][$index]", type)
        }
        allowedPaymentMethodTypes.forEachIndexed { index, type ->
            put("deferred_intent[allowed_payment_method_types][$index]", type)
        }
        excludedPaymentMethodTypes.forEachIndexed { index, type ->
            put("deferred_intent[excluded_payment_method_types][$index]", type)
        }
    }

    companion object {
        fun parseModeFromJson(deferredIntentParamsJson: JSONObject): Mode? {
            return when (deferredIntentParamsJson.optString("mode")) {
                "payment" -> {
                    Mode.Payment(
                        amount = deferredIntentParamsJson.optLong("amount"),
                        currency = deferredIntentParamsJson.optString("currency"),
                        setupFutureUsage = deferredIntentParamsJson.optString("setup_future_usage")
                            .let { code -> StripeIntent.Usage.entries.firstOrNull { it.code == code } },
                        captureMethod = deferredIntentParamsJson.optString("capture_method")
                            .let { code -> PaymentIntent.CaptureMethod.entries.firstOrNull { it.code == code } }
                            ?: PaymentIntent.CaptureMethod.Automatic,
                        paymentMethodOptionsJsonString = deferredIntentParamsJson
                            .optJSONObject("payment_method_options")?.toString()
                    )
                }
                "setup" -> {
                    Mode.Setup(
                        currency = deferredIntentParamsJson.optString("currency"),
                        setupFutureUsage = deferredIntentParamsJson.optString("setup_future_usage")
                            .let { code -> StripeIntent.Usage.entries.firstOrNull { it.code == code } }
                            ?: return null
                    )
                }
                else -> return null
            }
        }
    }
}
