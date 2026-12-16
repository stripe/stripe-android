package com.stripe.android.paymentelement.embedded

import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.PaymentMethodMessageLearnMore
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentelement.embedded.content.EmbeddedConfigurationFactory
import com.stripe.android.paymentelement.embedded.sheet.SheetBehaviorTestFactory
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import kotlinx.parcelize.parcelableCreator
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class EmbeddedActivityArgsTest {
    private val previousSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION.copy(
        customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestReuse,
    )
    private val initialState = SheetInitialStateFactory.create(
        selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
        previousNewSelections = Bundle().apply {
            stashNewSelection(previousSelection)
        },
        linkAccountInfo = LinkAccountUpdate.Value(
            account = null,
            lastUpdateReason = LinkAccountUpdate.Value.UpdateReason.LoggedOut,
        ),
        promotions = listOf(
            PaymentMethodMessagePromotion(
                paymentMethodType = "KLARNA",
                message = "Message",
                learnMore = PaymentMethodMessageLearnMore(message = "Learn more", url = "https://stripe.com"),
            ),
        ),
    )

    @Test
    fun `self loading source preserves loader inputs through parceling`() {
        val source = SheetSource.SelfLoading(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_test_secret_test"),
            configuration = PaymentSheet.Configuration("Self loading merchant"),
            initializedViaCompose = true,
        )
        assertThat(parcelRoundTrip(source).source).isEqualTo(source)
    }

    @Test
    fun `loading state preserves appearance through parceling`() {
        val appearance = PaymentSheet.Appearance(
            colorsLight = PaymentSheet.Colors.Builder.light().surface(0xFF123456.toInt()).build(),
        )
        val args = parcelRoundTrip(SheetSource.HostLoading(appearance, initialState = initialState))

        val loadingState = args.source as SheetSource.HostLoading
        assertThat(loadingState.appearance).isEqualTo(appearance)
        assertInitialState(loadingState.initialState)
    }

    @Test
    fun `ready state preserves metadata and configuration through parceling`() {
        val metadata = PaymentMethodMetadataFactory.create()
        val configuration = EmbeddedConfigurationFactory.create(merchantDisplayName = "Ready merchant")
        val args = parcelRoundTrip(
            SheetSource.Loaded(
                metadata = metadata,
                configuration = configuration.asCommonConfiguration(),
                initialState = initialState,
            ),
        )

        val readyState = args.source as SheetSource.Loaded
        assertInitialState(readyState.initialState)
        assertThat(readyState.metadata).isEqualTo(metadata)
        assertThat(readyState.configuration).isEqualTo(configuration.asCommonConfiguration())
        assertThat(args.sheetAction).isEqualTo(SheetAction.Continue)
        assertThat(args.sheetBehavior).isEqualTo(
            SheetBehaviorTestFactory.embedded()
        )
    }

    @Test
    fun `failed source survives parceling`() {
        assertThat(parcelRoundTrip(SheetSource.Failed).source).isEqualTo(SheetSource.Failed)
    }

    @Test
    fun `initial state survives parceling independently`() {
        val parcel = Parcel.obtain()
        try {
            initialState.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            assertInitialState(parcelableCreator<SheetInitialState>().createFromParcel(parcel))
        } finally {
            parcel.recycle()
        }
    }

    private fun assertInitialState(restored: SheetInitialState) {
        assertThat(restored.selection).isEqualTo(initialState.selection)
        assertThat(restored.previousNewSelections.previousNewSelection("card"))
            .isEqualTo(previousSelection)
        assertThat(restored.customerState).isEqualTo(initialState.customerState)
        assertThat(restored.linkAccountInfo).isEqualTo(initialState.linkAccountInfo)
        assertThat(restored.promotions).isEqualTo(initialState.promotions)
    }

    private fun parcelRoundTrip(source: SheetSource): EmbeddedActivityArgs {
        val args = EmbeddedActivityArgs(
            sheetAction = SheetAction.Continue,
            sheetBehavior = SheetBehaviorTestFactory.embedded(),
            productUsage = setOf("EmbeddedPaymentElement"),
            paymentElementCallbackIdentifier = "EmbeddedActivityArgsTest",
            statusBarColor = null,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            source = source,
        )
        val parcel = Parcel.obtain()
        try {
            args.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val restoredArgs = parcelableCreator<EmbeddedActivityArgs>().createFromParcel(parcel)
            return requireNotNull(
                EmbeddedActivityArgs.fromIntent(Intent().putExtra(EmbeddedActivityArgs.EXTRA_ARGS, restoredArgs))
            )
        } finally {
            parcel.recycle()
        }
    }
}
