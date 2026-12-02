package com.stripe.android.checkout

import com.stripe.android.checkout.analytics.CheckoutAnalyticsEvent.InvocationSource
import com.stripe.android.paymentsheet.model.CheckoutSessionClientSecret
import com.stripe.android.paymentsheet.repositories.CheckoutSessionRepository
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import javax.inject.Inject

/**
 * Reloads the controller's state after confirmation, either by fetching the current checkout
 * session or by committing a response returned by confirmation. Also clears a finished checkout.
 */
internal interface CheckoutSessionRefresher {
    suspend fun refresh(): CheckoutSessionResponse?

    suspend fun refresh(response: CheckoutSessionResponse)

    fun complete()
}

@OptIn(CheckoutSessionPreview::class)
internal class DefaultCheckoutSessionRefresher internal constructor(
    private val stateHolder: CheckoutElementsControllerStateHolder,
    private val fetchResponse: suspend (CheckoutSessionClientSecret) -> Result<CheckoutSessionResponse>,
    private val updateTaxRegion: TaxRegionUpdate,
    private val reloadState: suspend (CheckoutElementsControllerState) -> Unit,
    private val clearState: () -> Unit,
) : CheckoutSessionRefresher {

    @Inject
    internal constructor(
        stateHolder: CheckoutElementsControllerStateHolder,
        checkoutSessionRepository: CheckoutSessionRepository,
        taxRegionUpdater: CheckoutSessionTaxRegionUpdater,
        checkoutStateLoader: CheckoutStateLoader,
    ) : this(
        stateHolder = stateHolder,
        fetchResponse = checkoutSessionRepository::fetch,
        updateTaxRegion = { response, addressSource, address ->
            taxRegionUpdater.updateServerStateIfNeeded(
                checkoutSessionResponse = response,
                addressSource = addressSource,
                invocationSource = InvocationSource.Merchant,
                address = address,
            )
        },
        reloadState = checkoutStateLoader::reload,
        clearState = checkoutStateLoader::clear,
    )

    override fun complete() {
        clearState()
    }

    override suspend fun refresh(): CheckoutSessionResponse? {
        val state = stateHolder.state ?: return null
        val fetchedResponse = fetchResponse(state.checkoutSessionResponse.clientSecret).getOrThrow()
        val addressSource = fetchedResponse.taxAddressSource
        val response = if (
            fetchedResponse.status == CheckoutSessionResponse.Status.OPEN &&
            addressSource != null
        ) {
            updateTaxRegion(
                checkoutSessionResponse = fetchedResponse,
                addressSource = addressSource,
                address = state.copy(checkoutSessionResponse = fetchedResponse).taxRegionAddress(),
            ).getOrThrow()
        } else {
            fetchedResponse
        }

        refresh(response)
        return response
    }

    override suspend fun refresh(response: CheckoutSessionResponse) {
        val state = stateHolder.state ?: return
        reloadState(state.copy(checkoutSessionResponse = response))
    }

    fun interface TaxRegionUpdate {
        suspend operator fun invoke(
            checkoutSessionResponse: CheckoutSessionResponse,
            addressSource: CheckoutSessionResponse.TaxAddressSource,
            address: CheckoutElementsController.Address.State?,
        ): Result<CheckoutSessionResponse>
    }
}
