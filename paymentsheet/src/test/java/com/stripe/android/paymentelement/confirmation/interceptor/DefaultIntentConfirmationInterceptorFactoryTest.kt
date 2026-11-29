package com.stripe.android.paymentelement.confirmation.interceptor

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.PaymentConfiguration
import com.stripe.android.SharedPaymentTokenSessionPreview
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.CreateIntentWithConfirmationTokenCallback
import com.stripe.android.paymentelement.PreparePaymentMethodHandler
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.paymentelement.confirmation.createIntentConfirmationInterceptor
import com.stripe.android.paymentelement.confirmation.fakeLifecycleOwner
import com.stripe.android.paymentelement.confirmation.intent.ConfirmationTokenConfirmationInterceptor
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationInterceptor
import com.stripe.android.paymentelement.confirmation.intent.IntentConfirmationInterceptor
import com.stripe.android.paymentelement.confirmation.intent.IntentFirstConfirmationInterceptor
import com.stripe.android.paymentelement.confirmation.intent.SharedPaymentTokenConfirmationInterceptor
import com.stripe.android.paymentsheet.CreateIntentCallback
import com.stripe.android.paymentsheet.CreateIntentResult
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.flowcontroller.FlowControllerViewModel
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.DummyActivityResultCaller
import com.stripe.android.testing.ViewModelStoreTestRule
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.inject.Provider

@OptIn(SharedPaymentTokenSessionPreview::class)
@RunWith(RobolectricTestRunner::class)
internal class DefaultIntentConfirmationInterceptorFactoryTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `create() with sharedPaymentToken returns SharedPaymentTokenConfirmationInterceptor`() =
        runScenario(
            integrationMetadata = IntegrationMetadata.DeferredIntent.WithSharedPaymentToken(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 1099L,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                )
                    .sharedPaymentTokenSession(
                        PaymentSheet.IntentConfiguration.SellerDetails(
                            businessName = "My business, Inc.",
                            networkId = "network_id",
                            externalId = "external_id"
                        )
                    )
                    .build(),
            ),
            preparePaymentMethodHandlerProvider = Provider { PreparePaymentMethodHandler { _, _ -> } },
        ) {
            assertThat(interceptor).isInstanceOf(SharedPaymentTokenConfirmationInterceptor::class.java)
        }

    @Test
    fun `create() with DeferredIntent returns DeferredIntentConfirmationInterceptor`() =
        runScenario(
            integrationMetadata = IntegrationMetadata.DeferredIntent.WithPaymentMethod(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 1099L,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                ).build(),
            ),
            intentCreationCallbackProvider = Provider {
                CreateIntentCallback { _, _ ->
                    CreateIntentResult.Success(clientSecret = "pi_123")
                }
            },
        ) {
            assertThat(interceptor).isInstanceOf(DeferredIntentConfirmationInterceptor::class.java)
        }

    @Test
    fun `create() with DeferredIntent returns ConfirmationTokenConfirmationInterceptor`() =
        runScenario(
            integrationMetadata = IntegrationMetadata.DeferredIntent.WithConfirmationToken(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 1099L,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                ).build(),
            ),
            intentCreationConfirmationTokenCallbackProvider = Provider {
                CreateIntentWithConfirmationTokenCallback { _ ->
                    CreateIntentResult.Success(clientSecret = "pi_123")
                }
            },
        ) {
            assertThat(interceptor).isInstanceOf(ConfirmationTokenConfirmationInterceptor::class.java)
        }

    @Test
    fun `create() with IntentFirst returns IntentFirstConfirmationInterceptor`() =
        runScenario(
            integrationMetadata = IntegrationMetadata.IntentFirst("pi_1234_secret_4321"),
        ) {
            assertThat(interceptor).isInstanceOf(IntentFirstConfirmationInterceptor::class.java)
        }

    @Test
    fun `IntentFirst confirmation succeeds in FlowControllerStateComponent when viewModel state is null`() = runTest {
        val application = ApplicationProvider.getApplicationContext<Application>()
        PaymentConfiguration.init(application, ApiKeyFixtures.FAKE_PUBLISHABLE_KEY)

        val viewModel = FlowControllerViewModel(
            application = application,
            handle = SavedStateHandle(),
            paymentElementCallbackIdentifier = "test_callback_id",
            statusBarColor = null,
        ).also { viewModelStoreRule.track(it) }
        assertThat(viewModel.state).isNull()

        val confirmationHandler = viewModel.flowControllerStateComponent.confirmationHandler
        val option = PaymentMethodConfirmationOption.Saved(
            shippingInformation = null,
            paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
            optionsParams = null,
        )
        val metadata = PaymentMethodMetadataFactory.create(
            integrationMetadata = IntegrationMetadata.IntentFirst("pi_1234_secret_4321"),
        )

        confirmationHandler.register(
            activityResultCaller = DummyActivityResultCaller.noOp(),
            lifecycleOwner = fakeLifecycleOwner(),
        )
        confirmationHandler.start(
            ConfirmationHandler.Args(
                confirmationOption = option,
                paymentMethodMetadata = metadata,
                statusBarColor = null,
            )
        )
        assertThat(confirmationHandler.state.value)
            .isEqualTo(ConfirmationHandler.State.Confirming(option))
    }

    private data class Scenario(
        val interceptor: IntentConfirmationInterceptor,
    )

    private fun runScenario(
        integrationMetadata: IntegrationMetadata,
        intentCreationCallbackProvider: Provider<CreateIntentCallback?> = Provider { null },
        intentCreationConfirmationTokenCallbackProvider: Provider<CreateIntentWithConfirmationTokenCallback?> =
            Provider { null },
        preparePaymentMethodHandlerProvider: Provider<PreparePaymentMethodHandler?> = Provider { null },
        block: suspend Scenario.() -> Unit,
    ) {
        runTest {
            Scenario(
                interceptor = createIntentConfirmationInterceptor(
                    integrationMetadata = integrationMetadata,
                    intentCreationCallbackProvider = intentCreationCallbackProvider,
                    intentCreationConfirmationTokenCallbackProvider = intentCreationConfirmationTokenCallbackProvider,
                    preparePaymentMethodHandlerProvider = preparePaymentMethodHandlerProvider,
                ),
            ).block()
        }
    }
}
