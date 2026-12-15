package com.stripe.android.paymentelement.embedded.content

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.CommonConfiguration
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.isInstanceOf
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.embedded.content.DefaultEmbeddedConfigurationHandler.ConfigurationCache
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.ui.core.cbc.CardBrandChoiceEligibility
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test

internal class DefaultEmbeddedConfigurationHandlerTest {
    @get:Rule
    val coroutineScopeCleanupRule = CleanupTestRule<CoroutineScope> { cancel() }

    @Test
    fun `configuration fails when sheetIsOpen`() = runScenario {
        sheetStateHolder.sheetIsOpen = true
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        val result = handler.configure(
            configuration = configuration,
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
                ).build()
            ),
        )
        assertThat(result.exceptionOrNull()?.message).isEqualTo("Configuring while a sheet is open is not supported.")
    }

    @Test
    fun `result is used from saved state handle when configurations are the same and sheetIsOpen`() = runScenario {
        sheetStateHolder.sheetIsOpen = true
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        savedStateHandle[ConfigurationCache.KEY] = ConfigurationCache(
            arguments = DefaultEmbeddedConfigurationHandler.Arguments(
                initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                    PaymentSheet.IntentConfiguration(
                        mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
                    ).build()
                ),
                configuration = configuration.asCommonConfiguration(),
            ),
            resultState = loader.createSuccess(configuration.asCommonConfiguration()).getOrThrow(),
        )
        val result = handler.configure(
            configuration = configuration,
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
                ).build()
            ),
        )
        assertThat(result.getOrThrow())
            .isInstanceOf<PaymentElementLoader.State>()
    }

    @Test
    fun paymentElementLoaderIsCalledWithCorrectArguments() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        loader.emit(loader.createSuccess(configuration.asCommonConfiguration()))
        val result = handler.configure(
            configuration = configuration,
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
                ).build()
            ),
        )
        assertThat(result.getOrThrow())
            .isInstanceOf<PaymentElementLoader.State>()
    }

    @Test
    fun `configure reuses result, only calls the loader once, if configuration is the same`() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        loader.emit(loader.createSuccess(configuration.asCommonConfiguration()))

        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
            ).build()
        )

        val state1 = handler.configure(
            configuration = configuration,
            initializationMode = initializationMode,
        ).getOrThrow()
        val state2 = handler.configure(
            configuration = configuration,
            initializationMode = initializationMode,
        ).getOrThrow()
        assertThat(state1).isEqualTo(state2)
    }

    @Test
    fun `label-only reconfigure reuses the cached result`() = runScenario {
        assertLabelOnlyReconfigureUsesCache(sheetIsOpen = false)
    }

    @Test
    fun `label-only reconfigure reuses the cached result while the sheet is open`() = runScenario {
        assertLabelOnlyReconfigureUsesCache(sheetIsOpen = true)
    }

    @Test
    fun `label-only reconfigure reuses the in-flight request`() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
            .primaryButtonLabel("Pay")
            .build()
        val updatedConfiguration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
            .primaryButtonLabel("Confirm")
            .build()
        val initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_secret")
        val dispatcher = UnconfinedTestDispatcher(testScope.testScheduler)

        val first = testScope.async(dispatcher) {
            handler.configure(configuration, initializationMode).getOrThrow()
        }
        assertThat(loader.loadCalledTurbine.awaitItem()).isEqualTo(initializationMode)

        val second = testScope.async(dispatcher) {
            handler.configure(updatedConfiguration, initializationMode).getOrThrow()
        }
        loader.loadCalledTurbine.expectNoEvents()
        loader.loadCancelledTurbine.expectNoEvents()

        val expectedState = loader.createSuccess(configuration.asCommonConfiguration()).getOrThrow()
        loader.emit(Result.success(expectedState))

        assertThat(first.await()).isSameInstanceAs(expectedState)
        assertThat(second.await()).isSameInstanceAs(expectedState)
    }

    @Test
    fun `configure calls loader twice when using different configurations`() = runScenario {
        val configuration1 = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        loader.emit(loader.createSuccess(configuration1.asCommonConfiguration()))
        val configuration2 = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
            .allowsDelayedPaymentMethods(true)
            .build()
        loader.emit(loader.createSuccess(configuration2.asCommonConfiguration()))

        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
            ).build()
        )

        val state1 = handler.configure(
            configuration = configuration1,
            initializationMode = initializationMode,
        ).getOrThrow()
        val state2 = handler.configure(
            configuration = configuration2,
            initializationMode = initializationMode,
        ).getOrThrow()
        assertThat(state1).isNotEqualTo(state2)
    }

    @Test
    fun `configure calls loader twice when using different intent configurations`() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        loader.emit(
            loader.createSuccess(
                configuration = configuration.asCommonConfiguration(),
                stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED,
            )
        )
        loader.emit(
            loader.createSuccess(
                configuration = configuration.asCommonConfiguration(),
                stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(currency = "eur")
            )
        )

        val state1 = handler.configure(
            configuration = configuration,
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
                ).build()
            ),
        ).getOrThrow()
        val state2 = handler.configure(
            configuration = configuration,
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("EUR"),
                ).build()
            ),
        ).getOrThrow()
        assertThat(state1).isNotEqualTo(state2)
    }

    @Test
    fun `result is used from saved state handle when configurations are the same`() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        savedStateHandle[ConfigurationCache.KEY] = ConfigurationCache(
            arguments = DefaultEmbeddedConfigurationHandler.Arguments(
                initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                    PaymentSheet.IntentConfiguration(
                        mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
                    ).build()
                ),
                configuration = configuration.asCommonConfiguration(),
            ),
            resultState = loader.createSuccess(configuration.asCommonConfiguration()).getOrThrow(),
        )
        val result = handler.configure(
            configuration = configuration,
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
                ).build()
            ),
        )
        assertThat(result.getOrThrow())
            .isInstanceOf<PaymentElementLoader.State>()
    }

    @Test
    fun `results are saved in saved state handle`() = runScenario {
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
            ).build()
        )
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        val loaderResult = loader.createSuccess(configuration.asCommonConfiguration())
        loader.emit(loaderResult)

        val result = handler.configure(
            configuration = configuration,
            initializationMode = initializationMode,
        )
        val configurationCache = savedStateHandle.get<ConfigurationCache>(ConfigurationCache.KEY)
        assertThat(result.getOrThrow()).isEqualTo(configurationCache!!.resultState)
        assertThat(configurationCache).isEqualTo(
            ConfigurationCache(
                DefaultEmbeddedConfigurationHandler.Arguments(
                    initializationMode = initializationMode,
                    configuration = configuration.asCommonConfiguration(),
                ),
                resultState = loaderResult.getOrThrow(),
            )
        )
    }

    @Test
    fun `results are not saved in saved state handle on failure`() = runScenario {
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
            ).build()
        )
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        loader.emit(Result.failure(IllegalStateException("Bad data")))

        val result = handler.configure(
            configuration = configuration,
            initializationMode = initializationMode,
        )
        assertThat(result.isFailure).isTrue()
        val configurationCache = savedStateHandle.get<ConfigurationCache>(ConfigurationCache.KEY)
        assertThat(configurationCache).isNull()
    }

    @Test
    fun `parallel calls to configure with the same arguments results in a single call to the loader`() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
            ).build()
        )
        val countDownLatch = CountDownLatch(2)
        val testDispatcher = UnconfinedTestDispatcher()

        val first = testScope.async(testDispatcher) {
            countDownLatch.countDown()
            handler.configure(
                configuration = configuration,
                initializationMode = initializationMode,
            ).getOrThrow()
        }

        val second = testScope.async(testDispatcher) {
            countDownLatch.countDown()
            handler.configure(
                configuration = configuration,
                initializationMode = initializationMode,
            ).getOrThrow()
        }

        assertThat(countDownLatch.await(3, TimeUnit.SECONDS)).isTrue()

        loader.emit(loader.createSuccess(configuration.asCommonConfiguration()))

        listOf(first, second).awaitAll()

        assertThat(first.await()).isEqualTo(second.await())
    }

    @Test
    fun `parallel calls to configure with different arguments results in different results`() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        val firstInitializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                    amount = 5000,
                    currency = "USD",
                    captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                ),
            ).build()
        )
        val secondInitializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
            ).build()
        )

        val first = testScope.backgroundScope.async(Dispatchers.IO) {
            handler.configure(
                configuration = configuration,
                initializationMode = firstInitializationMode,
            ).getOrThrow()
        }

        assertThat(loader.loadCalledTurbine.awaitItem()).isEqualTo(firstInitializationMode)

        val second = testScope.backgroundScope.async(Dispatchers.IO) {
            handler.configure(
                configuration = configuration,
                initializationMode = secondInitializationMode,
            ).getOrThrow()
        }

        assertThat(loader.loadCancelledTurbine.awaitItem()).isEqualTo(firstInitializationMode)
        assertThat(loader.loadCalledTurbine.awaitItem()).isEqualTo(secondInitializationMode)
        val expectedResult = loader.createSuccess(
            configuration.asCommonConfiguration(),
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD
        )
        loader.emit(expectedResult)

        assertThat(first.isCompleted).isFalse()
        assertThat(second.await()).isEqualTo(expectedResult.getOrThrow())
        assertThat(viewModelScope.coroutineContext[Job]?.isActive).isTrue()
    }

    @Test
    fun `cancelling view model scope cancels in-flight request`() = runScenario {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.").build()
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup().currency("USD"),
            ).build()
        )
        val request = viewModelScope.async {
            handler.configure(
                configuration = configuration,
                initializationMode = initializationMode,
            ).getOrThrow()
        }

        assertThat(loader.loadCalledTurbine.awaitItem()).isEqualTo(initializationMode)

        viewModelScope.cancel()

        assertThat(loader.loadCancelledTurbine.awaitItem()).isEqualTo(initializationMode)
        assertThat(request.isCancelled).isTrue()
    }

    private suspend fun Scenario.assertLabelOnlyReconfigureUsesCache(sheetIsOpen: Boolean) {
        val configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
            .primaryButtonLabel("Pay")
            .build()
        val updatedConfiguration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
            .primaryButtonLabel("Confirm")
            .build()
        val initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_secret")
        loader.immediateResult = loader.createSuccess(configuration.asCommonConfiguration())

        val cachedState = handler.configure(configuration, initializationMode).getOrThrow()
        assertThat(loader.loadCalledTurbine.awaitItem()).isEqualTo(initializationMode)
        sheetStateHolder.sheetIsOpen = sheetIsOpen

        val reconfigured = handler.configure(updatedConfiguration, initializationMode)
        loader.loadCalledTurbine.expectNoEvents()
        assertThat(reconfigured.getOrThrow()).isSameInstanceAs(cachedState)
    }

    private fun runScenario(
        block: suspend Scenario.() -> Unit
    ) {
        runTest {
            val loader = FakePaymentElementLoader()
            val savedStateHandle = SavedStateHandle()
            val sheetStateHolder = SheetStateHolder(savedStateHandle)
            val viewModelScope = coroutineScopeCleanupRule.track(
                CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
            )
            val handler = DefaultEmbeddedConfigurationHandler(
                loader,
                savedStateHandle,
                sheetStateHolder,
                internalRowSelectionCallback = { null },
                viewModelScope = viewModelScope,
            )
            Scenario(
                loader = loader,
                savedStateHandle = savedStateHandle,
                handler = handler,
                testScope = this,
                sheetStateHolder = sheetStateHolder,
                viewModelScope = viewModelScope,
            ).apply {
                block()
            }
            loader.assertConsumed()
        }
    }

    private class Scenario(
        val loader: FakePaymentElementLoader,
        val savedStateHandle: SavedStateHandle,
        val handler: DefaultEmbeddedConfigurationHandler,
        val testScope: TestScope,
        val sheetStateHolder: SheetStateHolder,
        val viewModelScope: CoroutineScope,
    )

    private class FakePaymentElementLoader : PaymentElementLoader {
        var immediateResult: Result<PaymentElementLoader.State>? = null
        private val resultTurbine: Turbine<Result<PaymentElementLoader.State>> = Turbine()
        val loadCalledTurbine: Turbine<PaymentElementLoader.InitializationMode> = Turbine()
        val loadCancelledTurbine: Turbine<PaymentElementLoader.InitializationMode> = Turbine()

        fun emit(result: Result<PaymentElementLoader.State>) {
            resultTurbine.add(result)
        }

        fun assertConsumed() {
            resultTurbine.ensureAllEventsConsumed()
            loadCancelledTurbine.ensureAllEventsConsumed()
        }

        fun createSuccess(
            configuration: CommonConfiguration,
            stripeIntent: StripeIntent = PaymentIntentFixtures.PI_SUCCEEDED,
        ): Result<PaymentElementLoader.State> {
            return Result.success(
                PaymentElementLoader.State(
                    config = configuration,
                    customer = null,
                    paymentSelection = null,
                    validationError = null,
                    paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                        stripeIntent = stripeIntent,
                        billingDetailsCollectionConfiguration = configuration
                            .billingDetailsCollectionConfiguration,
                        allowsDelayedPaymentMethods = configuration.allowsDelayedPaymentMethods,
                        isGooglePayReady = true,
                        cbcEligibility = CardBrandChoiceEligibility.Ineligible,
                    ),
                )
            )
        }

        override suspend fun load(
            initializationMode: PaymentElementLoader.InitializationMode,
            integrationConfiguration: PaymentElementLoader.Configuration,
            metadata: PaymentElementLoader.Metadata,
        ): Result<PaymentElementLoader.State> {
            loadCalledTurbine.add(initializationMode)
            return try {
                immediateResult ?: resultTurbine.awaitItem()
            } catch (e: CancellationException) {
                loadCancelledTurbine.add(initializationMode)
                throw e
            }
        }
    }
}
