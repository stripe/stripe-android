package com.stripe.android.paymentsheet.state

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures.DEFAULT_API_CONFIG
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.model.SavedSelection
import com.stripe.android.utils.FakeElementsSessionRepository
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], qualifiers = "en-rUS")
internal class ElementsSessionLoaderTest {

    @Test
    fun `retrieves elements session from repository`() = runScenario {
        val result = loader(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            integrationMetadata = INTENT_FIRST,
            configuration = DEFAULT_CONFIG,
            savedPaymentMethodSelection = null,
            apiConfiguration = DEFAULT_API_CONFIG,
        )

        assertThat(result.stripeIntent)
            .isEqualTo(PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD)
    }

    @Test
    fun `passes API configuration to repository`() = runScenario {
        val apiConfiguration = DEFAULT_API_CONFIG

        loader(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            integrationMetadata = INTENT_FIRST,
            configuration = DEFAULT_CONFIG,
            savedPaymentMethodSelection = null,
            apiConfiguration = apiConfiguration,
        )

        assertThat(elementsSessionRepository.lastParams?.apiConfiguration).isEqualTo(apiConfiguration)
    }

    @Test
    fun `passes integration metadata to repository`() = runScenario {
        val intentConfiguration = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 1000,
                currency = "usd",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            ),
        ).build()
        val integrationMetadata = IntegrationMetadata.DeferredIntent.WithConfirmationToken(intentConfiguration)

        loader(
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(intentConfiguration),
            integrationMetadata = integrationMetadata,
            configuration = DEFAULT_CONFIG,
            savedPaymentMethodSelection = null,
            apiConfiguration = DEFAULT_API_CONFIG,
        )

        assertThat(elementsSessionRepository.lastParams?.integrationMetadata).isEqualTo(integrationMetadata)
    }

    @Test
    fun `passes savedPaymentMethodSelection to repository`() = runScenario {
        val savedSelection = SavedSelection.PaymentMethod(id = "pm_123")

        loader(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            integrationMetadata = INTENT_FIRST,
            configuration = DEFAULT_CONFIG,
            savedPaymentMethodSelection = savedSelection,
            apiConfiguration = DEFAULT_API_CONFIG,
        )

        assertThat(elementsSessionRepository.lastParams?.savedPaymentMethodSelectionId)
            .isEqualTo("pm_123")
    }

    @Test
    fun `remote mobile session uses the app locale`() = runScenario {
        val previousLocales = AppCompatDelegate.getApplicationLocales()
        try {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("fr-CA"))
            assertThat(loadRemoteDisplayLanguage()).isEqualTo("fr-CA")
        } finally {
            AppCompatDelegate.setApplicationLocales(previousLocales)
        }
    }

    @Test
    fun `remote mobile session uses the context locale when no app locale is set`() = runScenario {
        assertThat(AppCompatDelegate.getApplicationLocales().isEmpty).isTrue()
        assertThat(loadRemoteDisplayLanguage()).isEqualTo("en-US")
    }

    private suspend fun Scenario.loadRemoteDisplayLanguage(): String? {
        loader(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            integrationMetadata = INTENT_FIRST,
            configuration = DEFAULT_CONFIG.copy(useRemoteMobileSession = true),
            savedPaymentMethodSelection = null,
            apiConfiguration = DEFAULT_API_CONFIG,
        )
        return elementsSessionRepository.lastParams?.mobileSessionConfig?.environment?.displayLanguage
    }

    private data class Scenario(
        val loader: DefaultElementsSessionLoader,
        val elementsSessionRepository: FakeElementsSessionRepository,
    )

    private fun runScenario(
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val elementsSessionRepository = FakeElementsSessionRepository(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            error = null,
            linkSettings = null,
        )
        val loader = DefaultElementsSessionLoader(
            elementsSessionRepository = elementsSessionRepository,
            context = ApplicationProvider.getApplicationContext(),
        )
        Scenario(
            loader = loader,
            elementsSessionRepository = elementsSessionRepository,
        ).block()
    }

    private companion object {
        private val INTENT_FIRST = IntegrationMetadata.IntentFirst(
            clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
        )

        private val DEFAULT_CONFIG = PaymentSheet.Configuration(
            merchantDisplayName = "Merchant",
        ).asCommonConfiguration()
    }
}
