package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.paymentsheet.analytics.EventReporter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class EmbeddedSheetAnalytics @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val eventReporter: EventReporter,
) {
    val hasPresentedSheet: Boolean
        get() = savedStateHandle[PREVIOUSLY_PRESENTED_SHEET] ?: false

    fun reportFieldInteraction(code: PaymentMethodCode) {
        if (savedStateHandle.get<String>(PREVIOUSLY_INTERACTED_FORM) != code) {
            eventReporter.onPaymentMethodFormInteraction(code)
            savedStateHandle[PREVIOUSLY_INTERACTED_FORM] = code
        }
    }

    fun reportFormShown(code: PaymentMethodCode) {
        if (savedStateHandle.get<String>(PREVIOUSLY_SHOWN_FORM) != code) {
            eventReporter.onPaymentMethodFormShown(code)
            savedStateHandle[PREVIOUSLY_SHOWN_FORM] = code
        }
    }

    fun reportPaymentOptions(isSaved: Boolean) {
        if (!hasPresentedSheet) {
            if (isSaved) {
                eventReporter.onShowExistingPaymentOptions()
            } else {
                eventReporter.onShowNewPaymentOptions()
            }
            savedStateHandle[PREVIOUSLY_PRESENTED_SHEET] = true
        }
        if (isSaved) {
            savedStateHandle[PREVIOUSLY_SHOWN_FORM] = null
            savedStateHandle[PREVIOUSLY_INTERACTED_FORM] = null
        }
    }

    private companion object {
        const val PREVIOUSLY_SHOWN_FORM = "embedded_previously_shown_form"
        const val PREVIOUSLY_INTERACTED_FORM = "embedded_previously_interacted_form"
        const val PREVIOUSLY_PRESENTED_SHEET = "embedded_previously_presented_sheet"
    }
}
