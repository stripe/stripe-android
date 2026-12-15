package com.stripe.android.paymentelement.bootstrap

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.utils.FeatureFlags.serverPaymentMethodAvailabilityEnabled
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.testing.FakeStripeImageLoader
import com.stripe.android.testing.FeatureFlagTestRule
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
internal class ServerPaymentMethodIconPrefetcherTest {
    @get:Rule
    val enableServerAvailability = FeatureFlagTestRule(serverPaymentMethodAvailabilityEnabled, isEnabled = true)

    @Test
    fun `bootstrap loads nothing when there is no mobile session`() = runScenario {
        prefetcher.bootstrap(PaymentMethodMetadataFactory.create())
    }

    @Test
    fun `bootstrap loads nothing for a method without a description`() = runScenario {
        prefetcher.bootstrap(metadataWith(MobileSession.PaymentMethodEntry("card", display = null)))
    }

    @Test
    fun `bootstrap loads nothing when the flag is off`() = runScenario {
        serverPaymentMethodAvailabilityEnabled.setEnabled(false)

        prefetcher.bootstrap(metadataWith(describedEntry("demo_pay", light = files("light"), dark = files("dark"))))
    }

    @Test
    fun `bootstrap loads the light and dark icons of each described method`() = runScenario {
        val metadata = metadataWith(
            describedEntry("demo_pay", light = files("demo_light"), dark = files("demo_dark")),
            describedEntry("other_pay", light = files("other_light"), dark = null),
        )

        prefetcher.bootstrap(metadata)

        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/demo_light@1x.png")
        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/demo_dark@1x.png")
        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/other_light@1x.png")
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `bootstrap loads the file for the screen's scale`() = runScenario {
        prefetcher.bootstrap(metadataWith(describedEntry("demo_pay", light = files("light"), dark = null)))

        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/light@3x.png")
    }

    @Test
    fun `bootstrap loads an icon shared by light and dark once`() = runScenario {
        prefetcher.bootstrap(metadataWith(describedEntry("demo_pay", light = files("icon"), dark = files("icon"))))

        assertThat(fakeImageLoader.awaitLoadCall().url).isEqualTo("https://example.com/icon@1x.png")
    }

    private fun metadataWith(vararg entries: MobileSession.PaymentMethodEntry): PaymentMethodMetadata {
        return PaymentMethodMetadataFactory.create().copy(
            mobileSession = MobileSession.Session(
                paymentMethodAvailability = MobileSession.PaymentMethodAvailability(
                    paymentMethods = entries.toList(),
                    linkEnabled = false,
                ),
                logMessages = null,
            ),
        )
    }

    private fun describedEntry(
        type: String,
        light: List<MobileSession.IconFile>,
        dark: List<MobileSession.IconFile>?,
    ): MobileSession.PaymentMethodEntry {
        return MobileSession.PaymentMethodEntry(
            type = type,
            display = MobileSession.PaymentMethodDisplay(
                label = type,
                subtitle = null,
                icon = MobileSession.PaymentMethodIcon(
                    light = light,
                    dark = dark,
                    rendering = MobileSession.IconRendering.ORIGINAL,
                ),
            ),
        )
    }

    private fun files(name: String): List<MobileSession.IconFile> {
        return listOf(1, 2, 3).map { scale ->
            MobileSession.IconFile("https://example.com/$name@${scale}x.png", scale)
        }
    }

    private fun runScenario(
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val fakeImageLoader = FakeStripeImageLoader()
        val prefetcher = ServerPaymentMethodIconPrefetcher(
            imageLoader = fakeImageLoader,
            coroutineScope = this,
            context = ApplicationProvider.getApplicationContext<Context>(),
            workContext = UnconfinedTestDispatcher(testScheduler),
        )

        Scenario(
            prefetcher = prefetcher,
            fakeImageLoader = fakeImageLoader,
        ).apply { block() }

        fakeImageLoader.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val prefetcher: ServerPaymentMethodIconPrefetcher,
        val fakeImageLoader: FakeStripeImageLoader,
    )
}
