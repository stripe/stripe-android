package com.stripe.android.checkout

import app.cash.turbine.Turbine
import com.stripe.android.checkout.CheckoutElementsController.Address
import com.stripe.android.paymentsheet.model.CheckoutSessionClientSecret
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse

@OptIn(CheckoutSessionPreview::class)
internal class FakeCheckoutSessionRefreshActions {
    val fetchCalls = Turbine<FetchCall>()
    val updateTaxRegionCalls = Turbine<UpdateTaxRegionCall>()
    val reloadCalls = Turbine<CheckoutElementsControllerState>()
    private val fetchResponses = Turbine<() -> Result<CheckoutSessionResponse>>()
    private val updateTaxRegionResponses = Turbine<() -> Result<CheckoutSessionResponse>>()

    fun enqueueFetchResponse(response: () -> Result<CheckoutSessionResponse>) {
        fetchResponses.add(response)
    }

    fun enqueueUpdateTaxRegionResponse(response: () -> Result<CheckoutSessionResponse>) {
        updateTaxRegionResponses.add(response)
    }

    suspend fun fetch(
        clientSecret: CheckoutSessionClientSecret,
    ): Result<CheckoutSessionResponse> {
        fetchCalls.add(FetchCall(clientSecret))
        return fetchResponses.awaitItem().invoke()
    }

    suspend fun reload(state: CheckoutElementsControllerState) {
        reloadCalls.add(state)
    }

    suspend fun updateTaxRegion(
        response: CheckoutSessionResponse,
        addressSource: CheckoutSessionResponse.TaxAddressSource,
        address: Address.State?,
    ): Result<CheckoutSessionResponse> {
        updateTaxRegionCalls.add(UpdateTaxRegionCall(response, addressSource, address))
        return updateTaxRegionResponses.awaitItem().invoke()
    }

    fun ensureAllEventsConsumed() {
        fetchCalls.ensureAllEventsConsumed()
        updateTaxRegionCalls.ensureAllEventsConsumed()
        reloadCalls.ensureAllEventsConsumed()
        fetchResponses.ensureAllEventsConsumed()
        updateTaxRegionResponses.ensureAllEventsConsumed()
    }

    data class FetchCall(
        val clientSecret: CheckoutSessionClientSecret,
    )

    data class UpdateTaxRegionCall(
        val response: CheckoutSessionResponse,
        val addressSource: CheckoutSessionResponse.TaxAddressSource,
        val address: Address.State?,
    )
}
