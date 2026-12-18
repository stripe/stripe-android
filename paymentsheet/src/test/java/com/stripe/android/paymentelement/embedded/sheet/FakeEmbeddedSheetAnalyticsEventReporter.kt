package com.stripe.android.paymentelement.embedded.sheet

import app.cash.turbine.Turbine
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.FakeEventReporter

internal class FakeEmbeddedSheetAnalyticsEventReporter : EventReporter by FakeEventReporter() {
    val events = Turbine<String>()

    override fun onPaymentMethodFormShown(code: String) {
        events.add("form_shown:$code")
    }

    override fun onPaymentMethodFormInteraction(code: String) {
        events.add("form_interacted:$code")
    }

    override fun onShowNewPaymentOptions() {
        events.add("presented_sheet:new")
    }

    override fun onShowExistingPaymentOptions() {
        events.add("presented_sheet:saved")
    }
}
