package com.stripe.android.financialconnections.example.settings

import com.stripe.android.financialconnections.example.Experience
import com.stripe.android.financialconnections.example.Flow
import com.stripe.android.financialconnections.example.data.model.LinkAccountSessionBody
import com.stripe.android.financialconnections.example.data.model.Merchant
import com.stripe.android.financialconnections.example.data.model.PaymentIntentBody

/**
 * Simulates the backend's instant microdeposit verification responses after manual entry, so the flow can be
 * tested manually. See [com.stripe.android.financialconnections.example.simulation.InstantMicrodepositsSimulator].
 */
data class SimulateInstantMicrodepositsSetting(
    override val selectedOption: SimulatedInstantMicrodeposits = SimulatedInstantMicrodeposits.Off,
    override val key: String = "simulate_instant_microdeposits",
) : Saveable<SimulatedInstantMicrodeposits>, SingleChoiceSetting<SimulatedInstantMicrodeposits>(
    displayName = "Simulate instant microdeposits",
    options = listOf(
        Option("Off", SimulatedInstantMicrodeposits.Off),
        Option("On", SimulatedInstantMicrodeposits.On),
        Option("Delivery fails", SimulatedInstantMicrodeposits.DeliveryFails),
    ),
    selectedOption = selectedOption
) {
    override fun lasRequest(
        body: LinkAccountSessionBody,
    ): LinkAccountSessionBody = body

    override fun paymentIntentRequest(
        body: PaymentIntentBody,
    ): PaymentIntentBody = body

    override fun shouldDisplay(merchant: Merchant, flow: Flow, experience: Experience): Boolean {
        // Instant microdeposits only apply to us_bank_account, not Instant Debits.
        return experience == Experience.FinancialConnections
    }

    override fun valueUpdated(
        currentSettings: List<Setting<*>>,
        value: SimulatedInstantMicrodeposits,
    ): List<Setting<*>> {
        return replace(currentSettings, this.copy(selectedOption = value))
    }

    override fun convertToValue(value: String): SimulatedInstantMicrodeposits =
        SimulatedInstantMicrodeposits.fromApiValue(value)

    override fun convertToString(value: SimulatedInstantMicrodeposits): String = value.apiValue
}

enum class SimulatedInstantMicrodeposits(val apiValue: String) {
    Off("false"),
    On("true"),

    /**
     * The microdeposits can't be delivered, regardless of the account number entered.
     */
    DeliveryFails("delivery_failure");

    companion object {
        fun fromApiValue(value: String): SimulatedInstantMicrodeposits =
            entries.firstOrNull { it.apiValue == value } ?: Off
    }
}
