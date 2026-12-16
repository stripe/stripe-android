package com.stripe.android.paymentelement.bootstrap

import com.google.common.truth.Truth.assertThat
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethod
import com.stripe.android.testing.FakeStripeImageLoader
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class PaymentOptionCardArtPrefetcherTest {

    @Test
    fun `bootstrap loads nothing when there are no card arts`() = runScenario {
        prefetcher.bootstrap(PaymentMethodMetadataFactory.create(cardArts = emptyList()))
    }

    @Test
    fun `bootstrap loads the payment option image of each card art`() = runScenario {
        val metadata = PaymentMethodMetadataFactory.create(
            cardArts = listOf(
                cardArt(url = "https://example.com/art1.png"),
                cardArt(url = "https://example.com/art2.png"),
            ),
        )

        prefetcher.bootstrap(metadata)

        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/art1.png?optimized")
        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/art2.png?optimized")
    }

    @Test
    fun `bootstrap skips a card art without a payment option image`() = runScenario {
        val metadata = PaymentMethodMetadataFactory.create(
            cardArts = listOf(
                PaymentMethod.Card.CardArt(artImage = null, programName = null),
                cardArt(url = "https://example.com/art.png"),
            ),
        )

        prefetcher.bootstrap(metadata)

        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/art.png?optimized")
    }

    private fun cardArt(url: String) = PaymentMethod.Card.CardArt(
        artImage = PaymentMethod.Card.CardArt.ArtImage(format = "image/png", url = url),
        programName = null,
    )

    private fun runScenario(
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val fakeImageLoader = FakeStripeImageLoader()
        val prefetcher = PaymentOptionCardArtPrefetcher(
            imageLoader = fakeImageLoader,
            coroutineScope = this,
            paymentOptionCardArtProvider = { cardArt ->
                cardArt.artImage?.url?.let { url -> "$url?optimized" }
            },
            workContext = UnconfinedTestDispatcher(testScheduler),
        )

        Scenario(
            prefetcher = prefetcher,
            fakeImageLoader = fakeImageLoader,
        ).apply { block() }

        fakeImageLoader.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val prefetcher: PaymentOptionCardArtPrefetcher,
        val fakeImageLoader: FakeStripeImageLoader,
    )
}
