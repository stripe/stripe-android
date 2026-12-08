package com.stripe.android.checkout

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutElementsController.Address
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFailsWith

@OptIn(CheckoutSessionPreview::class)
@RunWith(RobolectricTestRunner::class)
internal class DefaultCheckoutSessionRefresherTest {

    @Test
    fun `refresh with response commits it without fetching`() = runScenario {
        val response = CheckoutSessionResponseFactory.create(
            id = "cs_confirmed",
            status = CheckoutSessionResponse.Status.COMPLETE,
            automaticTaxEnabled = true,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )

        refresher.refresh(response)

        assertThat(refreshActions.reloadCalls.awaitItem())
            .isEqualTo(initialState.copy(checkoutSessionResponse = response))
    }

    @Test
    fun `refresh without response fetches and commits latest session`() = runScenario {
        val response = CheckoutSessionResponseFactory.create(id = "cs_fetched")
        val stateAtCommit = initialState.copy(temporarySelection = "card")
        refreshActions.enqueueFetchResponse {
            stateHolder.state = stateAtCommit
            Result.success(response)
        }

        assertThat(refresher.refresh()).isSameInstanceAs(response)

        assertThat(refreshActions.fetchCalls.awaitItem()).isEqualTo(
            FakeCheckoutSessionRefreshActions.FetchCall(
                clientSecret = initialState.checkoutSessionResponse.clientSecret,
            )
        )
        assertThat(refreshActions.reloadCalls.awaitItem())
            .isEqualTo(stateAtCommit.copy(checkoutSessionResponse = response))
    }

    @Test
    fun `refresh restores selection billing address before committing updated totals`() = runScenario(
        paymentSelection = selectionWithBillingAddress(),
        defaultBillingAddress = Address(country = "CA"),
    ) {
        assertTaxRegionRestored(address = BILLING_ADDRESS)
    }

    @Test
    fun `refresh uses default billing address when Google Pay remains selected`() = runScenario(
        paymentSelection = PaymentSelection.GooglePay,
        defaultBillingAddress = Address(country = "CA"),
    ) {
        assertTaxRegionRestored(address = Address(country = "CA").build())
    }

    @Test
    fun `refresh clears billing tax region when Google Pay remains selected without a default`() = runScenario(
        paymentSelection = PaymentSelection.GooglePay,
    ) {
        assertTaxRegionRestored(address = null)
    }

    @Test
    fun `refresh uses default billing address when there is no selection`() = runScenario(
        defaultBillingAddress = Address(country = "CA"),
    ) {
        assertTaxRegionRestored(address = Address(country = "CA").build())
    }

    @Test
    fun `refresh clears billing tax region when there is no selection or default`() = runScenario {
        assertTaxRegionRestored(address = null)
    }

    @Test
    fun `refresh uses default billing address when selection has no billing address`() = runScenario(
        paymentSelection = PaymentSelection.Saved(
            PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(billingDetails = null)
        ),
        defaultBillingAddress = Address(country = "CA"),
    ) {
        assertTaxRegionRestored(address = Address(country = "CA").build())
    }

    @Test
    fun `refresh restores collected shipping address for shipping tax`() = runScenario(
        paymentSelection = selectionWithBillingAddress(),
        shippingAddress = Address(country = "GB").build(),
    ) {
        assertTaxRegionRestored(
            address = Address(country = "GB").build(),
            addressSource = CheckoutSessionResponse.TaxAddressSource.SHIPPING,
        )
    }

    @Test
    fun `refresh clears shipping tax region when no shipping address is collected`() = runScenario(
        paymentSelection = selectionWithBillingAddress(),
    ) {
        assertTaxRegionRestored(
            address = null,
            addressSource = CheckoutSessionResponse.TaxAddressSource.SHIPPING,
        )
    }

    @Test
    fun `refresh delegates automatic tax policy to the updater`() = runScenario {
        val response = CheckoutSessionResponseFactory.create(
            automaticTaxEnabled = false,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )
        refreshActions.enqueueFetchResponse { Result.success(response) }
        refreshActions.enqueueUpdateTaxRegionResponse { Result.success(response) }

        assertThat(refresher.refresh()).isSameInstanceAs(response)

        refreshActions.fetchCalls.awaitItem()
        assertThat(refreshActions.updateTaxRegionCalls.awaitItem()).isEqualTo(
            FakeCheckoutSessionRefreshActions.UpdateTaxRegionCall(
                response = response,
                addressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
                address = null,
            )
        )
        assertThat(refreshActions.reloadCalls.awaitItem())
            .isEqualTo(initialState.copy(checkoutSessionResponse = response))
    }

    @Test
    fun `refresh does not update tax region when tax address source is absent`() = runScenario {
        assertFetchedResponseCommitted(CheckoutSessionResponseFactory.create(automaticTaxEnabled = true))
    }

    @Test
    fun `refresh does not update tax region for a completed session`() = runScenario {
        assertFetchedResponseCommitted(
            CheckoutSessionResponseFactory.create(
                status = CheckoutSessionResponse.Status.COMPLETE,
                automaticTaxEnabled = true,
                taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
            )
        )
    }

    @Test
    fun `refresh propagates tax restoration failure without committing state`() = runScenario {
        val response = billingTaxResponse()
        val error = IllegalStateException("Tax region update failed")
        refreshActions.enqueueFetchResponse { Result.success(response) }
        refreshActions.enqueueUpdateTaxRegionResponse { Result.failure(error) }

        assertThat(assertFailsWith<IllegalStateException> { refresher.refresh() }).isSameInstanceAs(error)

        refreshActions.fetchCalls.awaitItem()
        assertThat(refreshActions.updateTaxRegionCalls.awaitItem().response).isSameInstanceAs(response)
        assertThat(stateHolder.state).isSameInstanceAs(initialState)
    }

    private fun runScenario(
        paymentSelection: PaymentSelection? = null,
        defaultBillingAddress: Address? = null,
        shippingAddress: Address.State? = null,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val stateHolder = CheckoutElementsControllerStateFactory.createStateHolder(SavedStateHandle())
        val initialState = CheckoutElementsControllerStateFactory.create(
            configuration = CheckoutElementsController.Configuration().defaults(
                CheckoutElementsController.Configuration.Defaults().billingDetails(
                    CheckoutElementsController.Configuration.Defaults.ContactDetails().apply {
                        defaultBillingAddress?.let { address(it) }
                    }
                )
            ).build(),
            paymentSelection = paymentSelection,
            collectedDetails = CheckoutCollectedDetails(email = null, shippingAddress = shippingAddress),
        )
        stateHolder.state = initialState
        val refreshActions = FakeCheckoutSessionRefreshActions()
        val refresher = DefaultCheckoutSessionRefresher(
            stateHolder = stateHolder,
            fetchResponse = refreshActions::fetch,
            updateTaxRegion = refreshActions::updateTaxRegion,
            reloadState = refreshActions::reload,
            clearState = { error("Refreshing must not clear the checkout session.") },
        )

        Scenario(
            refresher = refresher,
            stateHolder = stateHolder,
            initialState = initialState,
            refreshActions = refreshActions,
        ).block()

        refreshActions.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val refresher: DefaultCheckoutSessionRefresher,
        val stateHolder: CheckoutElementsControllerStateHolder,
        val initialState: CheckoutElementsControllerState,
        val refreshActions: FakeCheckoutSessionRefreshActions,
    ) {
        suspend fun assertTaxRegionRestored(
            address: Address.State?,
            addressSource: CheckoutSessionResponse.TaxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        ) {
            val fetched = billingTaxResponse().copy(taxAddressSource = addressSource)
            val updated = CheckoutSessionResponseFactory.create(
                amount = 2000L,
                automaticTaxEnabled = true,
                taxAddressSource = addressSource,
            )
            refreshActions.enqueueFetchResponse { Result.success(fetched) }
            refreshActions.enqueueUpdateTaxRegionResponse { Result.success(updated) }

            assertThat(refresher.refresh()).isSameInstanceAs(updated)

            assertThat(refreshActions.fetchCalls.awaitItem().clientSecret)
                .isEqualTo(initialState.checkoutSessionResponse.clientSecret)
            assertThat(refreshActions.updateTaxRegionCalls.awaitItem()).isEqualTo(
                FakeCheckoutSessionRefreshActions.UpdateTaxRegionCall(fetched, addressSource, address)
            )
            assertThat(refreshActions.reloadCalls.awaitItem())
                .isEqualTo(initialState.copy(checkoutSessionResponse = updated))
        }

        suspend fun assertFetchedResponseCommitted(response: CheckoutSessionResponse) {
            refreshActions.enqueueFetchResponse { Result.success(response) }

            assertThat(refresher.refresh()).isSameInstanceAs(response)

            refreshActions.fetchCalls.awaitItem()
            assertThat(refreshActions.reloadCalls.awaitItem())
                .isEqualTo(initialState.copy(checkoutSessionResponse = response))
        }
    }

    private companion object {
        val BILLING_ADDRESS = Address(country = "US").postalCode("94103").build()

        fun selectionWithBillingAddress() = PaymentSelection.Saved(
            PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(
                billingDetails = PaymentMethod.BillingDetails(
                    address = com.stripe.android.model.Address(country = "US", postalCode = "94103"),
                )
            )
        )

        fun billingTaxResponse() = CheckoutSessionResponseFactory.create(
            automaticTaxEnabled = true,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )
    }
}
