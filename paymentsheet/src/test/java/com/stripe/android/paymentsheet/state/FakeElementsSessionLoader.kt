package com.stripe.android.paymentsheet.state

import com.stripe.android.common.model.CommonConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.model.ElementsSession
import com.stripe.android.paymentsheet.model.SavedSelection

internal class FakeElementsSessionLoader(
    private val session: ElementsSession,
) : ElementsSessionLoader {
    override suspend fun invoke(
        initializationMode: PaymentElementLoader.InitializationMode,
        integrationMetadata: IntegrationMetadata,
        configuration: CommonConfiguration,
        savedPaymentMethodSelection: SavedSelection.PaymentMethod?,
        apiConfiguration: ApiConfiguration.State,
    ): ElementsSession = session
}
