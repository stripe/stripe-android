package com.stripe.android.payments.bankaccount.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.core.Logger
import com.stripe.android.financialconnections.FinancialConnectionsPreCollectedConsent
import com.stripe.android.financialconnections.FinancialConnectionsSheetResult
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.model.FinancialConnectionsSession
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.SetupIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.VerificationMethodParam
import com.stripe.android.payments.bankaccount.CollectBankAccountConfiguration
import com.stripe.android.payments.bankaccount.domain.AttachFinancialConnectionsSession
import com.stripe.android.payments.bankaccount.domain.CreateFinancialConnectionsSession
import com.stripe.android.payments.bankaccount.domain.RetrieveStripeIntent
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountContract
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountContract.Args.ForPaymentIntent
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountContract.Args.ForSetupIntent
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResponseInternal
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResponseInternal.USBankAccountData
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResultInternal
import com.stripe.android.payments.bankaccount.ui.CollectBankAccountViewEffect.FinishWithResult
import com.stripe.android.payments.bankaccount.ui.CollectBankAccountViewEffect.OpenConnectionsFlow
import com.stripe.android.payments.financialconnections.FinancialConnectionsAvailability
import com.stripe.android.testing.PaymentIntentFactory
import com.stripe.android.testing.SetupIntentFactory
import com.stripe.android.testing.ViewModelStoreTestRule
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestParameterInjector
import com.stripe.android.financialconnections.model.FinancialConnectionsSession as PaymentsFinancialConnectionsSession

@RunWith(RobolectricTestParameterInjector::class)
class CollectBankAccountViewModelTest {

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    private val createFinancialConnectionsSession: CreateFinancialConnectionsSession = mock()
    private val attachFinancialConnectionsSession: AttachFinancialConnectionsSession = mock()
    private val retrieveStripeIntent: RetrieveStripeIntent = mock()

    private val apiConfiguration = ApiKeyFixtures.DEFAULT_API_CONFIG
    private val clientSecret = "client_secret"
    private val name = "name"
    private val email = "email"
    private val linkedAccountSessionId = "las_id"
    private val linkedAccountSessionClientSecret = "las_client_secret"
    private val financialConnectionsSession = FinancialConnectionsSession(
        clientSecret = linkedAccountSessionClientSecret,
        id = linkedAccountSessionId
    )

    private val paymentsFinancialConnectionsSession = mock<PaymentsFinancialConnectionsSession> {
        on { this.clientSecret } doReturn "client_secret"
        on { this.id } doReturn linkedAccountSessionId
    }

    @Test
    fun `init - when createFinancialConnectionsSession succeeds for PI, opens connection flow`(
        @TestParameter themeMode: ThemeMode,
    ) = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForPaymentIntentReturns(Result.success(financialConnectionsSession))

            // When
            buildViewModel(viewEffect, paymentIntentConfiguration().copy(themeMode = themeMode))

            // Then
            val effect = awaitItem() as OpenConnectionsFlow
            assertThat(effect.apiConfiguration).isSameInstanceAs(apiConfiguration)
            assertThat(effect).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = null,
                    themeMode = themeMode,
                )
            )
        }
    }

    @Test
    fun `init - when createFinancialConnectionsSession succeeds for SI, opens connection flow`(
        @TestParameter themeMode: ThemeMode,
    ) = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForSetupIntentReturns(Result.success(financialConnectionsSession))

            // When
            buildViewModel(viewEffect, setupIntentConfiguration().copy(themeMode = themeMode))

            // Then
            assertThat(awaitItem()).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = null,
                    themeMode = themeMode,
                )
            )
        }
    }

    @Test
    fun `init - when create session succeeds for deferred payment, opens connection flow`(
        @TestParameter themeMode: ThemeMode,
    ) = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForDeferredPaymentsReturns(
                Result.success(financialConnectionsSession)
            )

            // When
            buildViewModel(viewEffect, deferredPaymentIntentConfiguration().copy(themeMode = themeMode))

            // Then
            assertThat(awaitItem()).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = null,
                    themeMode = themeMode,
                )
            )
        }
    }

    @Test
    fun `init - when createFinancialConnectionsSession succeeds for deferred setup, opens connection flow`(
        @TestParameter themeMode: ThemeMode,
    ) = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForDeferredSetupReturns(
                Result.success(financialConnectionsSession)
            )

            // When
            buildViewModel(viewEffect, deferredSetupIntentConfiguration().copy(themeMode = themeMode))

            // Then
            assertThat(awaitItem()).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = null,
                    themeMode = themeMode,
                )
            )
        }
    }

    @Test
    fun `init - when deferred payment configures a verification method, creates the session with it`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given a session stub that only matches when instant is passed through
            givenCreateAccountSessionForDeferredPaymentsReturns(
                result = Result.success(financialConnectionsSession),
                verificationMethod = VerificationMethodParam.Instant,
            )

            // When
            buildViewModel(
                viewEffect,
                deferredPaymentIntentConfiguration().copy(
                    configuration = CollectBankAccountConfiguration.USBankAccountInternal(
                        name = name,
                        email = email,
                        elementsSessionContext = null,
                        verificationMethod = VerificationMethodParam.Instant,
                    ),
                ),
            )

            // Then
            assertThat(awaitItem()).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = null,
                    themeMode = ThemeMode.Automatic,
                )
            )
        }
    }

    @Test
    fun `init - when args has preCollectedConsent, passes it through to OpenConnectionsFlow`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        val preCollectedConsent = FinancialConnectionsPreCollectedConsent(
            consent = "fccons_123",
            collectedAt = 1_725_000_000L,
        )
        viewEffect.test {
            // Given
            givenCreateAccountSessionForPaymentIntentReturns(
                result = Result.success(financialConnectionsSession),
                hostedSurface = null,
            )

            // When
            buildViewModel(
                viewEffect,
                paymentIntentConfiguration(
                    preCollectedConsent = preCollectedConsent,
                    hostedSurface = null,
                )
            )

            // Then
            assertThat(awaitItem()).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = preCollectedConsent,
                    themeMode = ThemeMode.Automatic,
                )
            )
        }
    }

    @Test
    fun `init - when args is hosted, omits preCollectedConsent from OpenConnectionsFlow`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        val preCollectedConsent = FinancialConnectionsPreCollectedConsent(
            consent = "fccons_123",
            collectedAt = 1_725_000_000L,
        )
        viewEffect.test {
            givenCreateAccountSessionForPaymentIntentReturns(Result.success(financialConnectionsSession))

            buildViewModel(
                viewEffect,
                paymentIntentConfiguration(preCollectedConsent = preCollectedConsent)
            )

            assertThat(awaitItem()).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = null,
                    themeMode = ThemeMode.Automatic,
                )
            )
        }
    }

    @Test
    fun `init - when args is Instant Debits, omits preCollectedConsent from OpenConnectionsFlow`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        val preCollectedConsent = FinancialConnectionsPreCollectedConsent(
            consent = "fccons_123",
            collectedAt = 1_725_000_000L,
        )
        val configuration = CollectBankAccountConfiguration.InstantDebits(
            email = email,
            elementsSessionContext = null,
        )
        viewEffect.test {
            givenCreateAccountSessionForPaymentIntentReturns(
                result = Result.success(financialConnectionsSession),
                configuration = configuration,
                hostedSurface = null,
            )

            buildViewModel(
                viewEffect,
                paymentIntentConfiguration(
                    preCollectedConsent = preCollectedConsent,
                    hostedSurface = null,
                    configuration = configuration,
                )
            )

            assertThat(awaitItem()).isEqualTo(
                OpenConnectionsFlow(
                    apiConfiguration = apiConfiguration,
                    financialConnectionsSessionSecret = financialConnectionsSession.clientSecret!!,
                    elementsSessionContext = null,
                    preCollectedConsent = null,
                    themeMode = ThemeMode.Automatic,
                )
            )
        }
    }

    @Test
    fun `init - when attachToIntent is false, attach is not called for payment intent`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForPaymentIntentReturns(Result.success(financialConnectionsSession))
            givenRetrieveStripeIntentReturns(Result.success(PaymentIntentFactory.create()))

            // When
            val viewModel = buildViewModel(viewEffect, paymentIntentConfiguration(attachToIntent = false))
            viewModel.onConnectionsForACHResult(
                FinancialConnectionsSheetResult.Completed(paymentsFinancialConnectionsSession)
            )

            // Then
            cancelAndConsumeRemainingEvents()
            verify(attachFinancialConnectionsSession, never()).forPaymentIntent(
                any(),
                any(),
                any()
            )
            verify(retrieveStripeIntent).invoke(
                apiConfiguration,
                clientSecret,
            )
        }
    }

    @Test
    fun `init - when attachToIntent is false, attach is not called for setup intent`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForSetupIntentReturns(Result.success(financialConnectionsSession))
            givenRetrieveStripeIntentReturns(Result.success(SetupIntentFactory.create()))

            // When
            val viewModel = buildViewModel(viewEffect, setupIntentConfiguration(attachToIntent = false))
            viewModel.onConnectionsForACHResult(
                FinancialConnectionsSheetResult.Completed(paymentsFinancialConnectionsSession)
            )

            // Then
            cancelAndConsumeRemainingEvents()
            verify(attachFinancialConnectionsSession, never()).forSetupIntent(
                any(),
                any(),
                any()
            )
            verify(retrieveStripeIntent).invoke(
                apiConfiguration,
                clientSecret,
            )
        }
    }

    @Test
    fun `init - when createFinancialConnectionsSession fails, finish with error`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            val expectedException = Exception("Random error")
            givenCreateAccountSessionForPaymentIntentReturns(Result.failure(expectedException))

            // When
            buildViewModel(viewEffect, paymentIntentConfiguration())

            // Then
            assertThat(awaitItem()).isEqualTo(
                FinishWithResult(
                    CollectBankAccountResultInternal.Failed(expectedException)
                )
            )
        }
    }

    @Test
    fun `connectionsResult - when attach succeeds for PI, finish with success`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            val paymentIntent = mock<PaymentIntent>()
            givenCreateAccountSessionForPaymentIntentReturns(Result.success(financialConnectionsSession))
            givenAttachAccountSessionForPaymentIntentReturns(Result.success(paymentIntent))

            // When
            val viewModel = buildViewModel(viewEffect, paymentIntentConfiguration())

            viewModel.onConnectionsForACHResult(
                FinancialConnectionsSheetResult.Completed(paymentsFinancialConnectionsSession)
            )

            // Then
            assertThat(expectMostRecentItem()).isEqualTo(
                FinishWithResult(
                    CollectBankAccountResultInternal.Completed(
                        CollectBankAccountResponseInternal(
                            paymentIntent,
                            usBankAccountData = USBankAccountData(paymentsFinancialConnectionsSession),
                            instantDebitsData = null
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `connectionsResult - when attach succeeds for SI, finish with success`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            val setupIntent = mock<SetupIntent>()
            givenCreateAccountSessionForSetupIntentReturns(Result.success(financialConnectionsSession))
            givenAttachAccountSessionForSetupIntentReturns(Result.success(setupIntent))

            // When
            val viewModel = buildViewModel(viewEffect, setupIntentConfiguration())
            viewModel.onConnectionsForACHResult(
                FinancialConnectionsSheetResult.Completed(paymentsFinancialConnectionsSession)
            )

            // Then
            assertThat(expectMostRecentItem()).isEqualTo(
                FinishWithResult(
                    CollectBankAccountResultInternal.Completed(
                        CollectBankAccountResponseInternal(
                            setupIntent,
                            usBankAccountData = USBankAccountData(paymentsFinancialConnectionsSession),
                            instantDebitsData = null
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `connectionsResult - when create succeeds for deferred payments, finish with success`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForDeferredPaymentsReturns(
                Result.success(financialConnectionsSession)
            )

            // When
            val viewModel = buildViewModel(viewEffect, deferredPaymentIntentConfiguration())
            viewModel.onConnectionsForACHResult(
                FinancialConnectionsSheetResult.Completed(paymentsFinancialConnectionsSession)
            )

            // Then
            assertThat(expectMostRecentItem()).isEqualTo(
                FinishWithResult(
                    CollectBankAccountResultInternal.Completed(
                        CollectBankAccountResponseInternal(
                            null,
                            usBankAccountData = USBankAccountData(paymentsFinancialConnectionsSession),
                            instantDebitsData = null
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `connectionsResult - when create session succeeds for deferred setup, finish with success`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            givenCreateAccountSessionForDeferredSetupReturns(
                Result.success(financialConnectionsSession)
            )

            // When
            val viewModel = buildViewModel(viewEffect, deferredSetupIntentConfiguration())
            viewModel.onConnectionsForACHResult(
                FinancialConnectionsSheetResult.Completed(paymentsFinancialConnectionsSession)
            )

            // Then
            assertThat(expectMostRecentItem()).isEqualTo(
                FinishWithResult(
                    CollectBankAccountResultInternal.Completed(
                        CollectBankAccountResponseInternal(
                            null,
                            usBankAccountData = USBankAccountData(paymentsFinancialConnectionsSession),
                            instantDebitsData = null
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `connectionsResult - when attach fails, finish with error`() = runTest {
        val viewEffect = MutableSharedFlow<CollectBankAccountViewEffect>()
        viewEffect.test {
            // Given
            val expectedException = Exception("Random error")
            givenCreateAccountSessionForSetupIntentReturns(Result.success(financialConnectionsSession))
            givenAttachAccountSessionForSetupIntentReturns(Result.failure(expectedException))

            // When
            val viewModel = buildViewModel(viewEffect, setupIntentConfiguration())
            viewModel.onConnectionsForACHResult(
                FinancialConnectionsSheetResult.Completed(paymentsFinancialConnectionsSession)
            )

            // Then
            val result = expectMostRecentItem()
            assertThat(result).isEqualTo(
                FinishWithResult(
                    CollectBankAccountResultInternal.Failed(expectedException)
                )
            )
        }
    }

    private fun givenCreateAccountSessionForPaymentIntentReturns(
        result: Result<FinancialConnectionsSession>,
        configuration: CollectBankAccountConfiguration = CollectBankAccountConfiguration.USBankAccount(
            name = name,
            email = email,
        ),
        hostedSurface: String? = "payment_element",
    ) {
        createFinancialConnectionsSession.stub {
            on {
                forPaymentIntent(
                    apiConfiguration = apiConfiguration,
                    clientSecret = clientSecret,
                    configuration = configuration,
                    hostedSurface = hostedSurface,
                )
            }.doReturn(result)
        }
    }

    private fun givenAttachAccountSessionForPaymentIntentReturns(
        result: Result<PaymentIntent>
    ) {
        attachFinancialConnectionsSession.stub {
            on {
                forPaymentIntent(
                    apiConfiguration = apiConfiguration,
                    linkedAccountSessionId = linkedAccountSessionId,
                    clientSecret = clientSecret,
                )
            }.doReturn(result)
        }
    }

    private fun givenAttachAccountSessionForSetupIntentReturns(
        result: Result<SetupIntent>
    ) {
        attachFinancialConnectionsSession.stub {
            on {
                forSetupIntent(
                    apiConfiguration = apiConfiguration,
                    linkedAccountSessionId = linkedAccountSessionId,
                    clientSecret = clientSecret,
                )
            }.doReturn(result)
        }
    }

    private fun givenCreateAccountSessionForSetupIntentReturns(
        result: Result<FinancialConnectionsSession>
    ) {
        createFinancialConnectionsSession.stub {
            on {
                forSetupIntent(
                    apiConfiguration = apiConfiguration,
                    clientSecret = clientSecret,
                    configuration = CollectBankAccountConfiguration.USBankAccount(
                        name = name,
                        email = email
                    ),
                    hostedSurface = "payment_element"
                )
            }.doReturn(result)
        }
    }

    private fun givenCreateAccountSessionForDeferredPaymentsReturns(
        result: Result<FinancialConnectionsSession>,
        verificationMethod: VerificationMethodParam? = VerificationMethodParam.Automatic,
    ) {
        createFinancialConnectionsSession.stub {
            on {
                forDeferredIntent(
                    apiConfiguration = apiConfiguration,
                    elementsSessionId = "elements_session_id",
                    customerId = "customer_id",
                    onBehalfOf = "on_behalf_of_id",
                    linkMode = null,
                    verificationMethod = verificationMethod,
                    amount = 1000,
                    currency = "usd",
                    hostedSurface = "payment_element",
                    product = null,
                )
            }.doReturn(result)
        }
    }

    private fun givenCreateAccountSessionForDeferredSetupReturns(
        result: Result<FinancialConnectionsSession>
    ) {
        createFinancialConnectionsSession.stub {
            on {
                forDeferredIntent(
                    apiConfiguration = apiConfiguration,
                    elementsSessionId = "elements_session_id",
                    customerId = "customer_id",
                    onBehalfOf = "on_behalf_of_id",
                    linkMode = null,
                    verificationMethod = VerificationMethodParam.Automatic,
                    amount = null,
                    currency = null,
                    hostedSurface = "payment_element",
                    product = null,
                )
            }.doReturn(result)
        }
    }

    private fun givenRetrieveStripeIntentReturns(
        result: Result<StripeIntent>
    ) {
        retrieveStripeIntent.stub {
            on {
                this(
                    apiConfiguration = apiConfiguration,
                    clientSecret = clientSecret
                )
            }.doReturn(result)
        }
    }

    private fun buildViewModel(
        viewEffect: MutableSharedFlow<CollectBankAccountViewEffect>,
        configuration: CollectBankAccountContract.Args
    ) = CollectBankAccountViewModel(
        args = configuration,
        apiConfiguration = apiConfiguration,
        createFinancialConnectionsSession = createFinancialConnectionsSession,
        attachFinancialConnectionsSession = attachFinancialConnectionsSession,
        retrieveStripeIntent = retrieveStripeIntent,
        logger = Logger.noop(),
        savedStateHandle = SavedStateHandle(),
        _viewEffect = viewEffect
    ).also { viewModelStoreRule.track(it) }

    private fun paymentIntentConfiguration(
        attachToIntent: Boolean = true,
        preCollectedConsent: FinancialConnectionsPreCollectedConsent? = null,
        hostedSurface: String? = "payment_element",
        configuration: CollectBankAccountConfiguration = CollectBankAccountConfiguration.USBankAccount(
            name,
            email,
        ),
    ): ForPaymentIntent {
        return ForPaymentIntent(
            apiConfiguration = ApiKeyFixtures.DEFAULT_API_CONFIG,
            clientSecret = clientSecret,
            configuration = configuration,
            attachToIntent = attachToIntent,
            hostedSurface = hostedSurface,
            themeMode = ThemeMode.Automatic,
            financialConnectionsAvailability = FinancialConnectionsAvailability.Full,
            preCollectedConsent = preCollectedConsent
        )
    }

    private fun setupIntentConfiguration(
        attachToIntent: Boolean = true
    ): ForSetupIntent {
        return ForSetupIntent(
            apiConfiguration = ApiKeyFixtures.DEFAULT_API_CONFIG,
            clientSecret = clientSecret,
            configuration = CollectBankAccountConfiguration.USBankAccount(
                name,
                email
            ),
            attachToIntent = attachToIntent,
            hostedSurface = "payment_element",
            themeMode = ThemeMode.Automatic,
            financialConnectionsAvailability = FinancialConnectionsAvailability.Full,
            preCollectedConsent = null
        )
    }

    private fun deferredPaymentIntentConfiguration(): CollectBankAccountContract.Args.ForDeferredPaymentIntent {
        return CollectBankAccountContract.Args.ForDeferredPaymentIntent(
            apiConfiguration = ApiKeyFixtures.DEFAULT_API_CONFIG,
            configuration = CollectBankAccountConfiguration.USBankAccount(
                name,
                email
            ),
            elementsSessionId = "elements_session_id",
            customerId = "customer_id",
            onBehalfOf = "on_behalf_of_id",
            amount = 1000,
            currency = "usd",
            hostedSurface = "payment_element",
            themeMode = ThemeMode.Automatic,
            financialConnectionsAvailability = FinancialConnectionsAvailability.Full
        )
    }

    private fun deferredSetupIntentConfiguration(): CollectBankAccountContract.Args.ForDeferredSetupIntent {
        return CollectBankAccountContract.Args.ForDeferredSetupIntent(
            apiConfiguration = ApiKeyFixtures.DEFAULT_API_CONFIG,
            configuration = CollectBankAccountConfiguration.USBankAccount(
                name,
                email
            ),
            elementsSessionId = "elements_session_id",
            customerId = "customer_id",
            onBehalfOf = "on_behalf_of_id",
            hostedSurface = "payment_element",
            themeMode = ThemeMode.Automatic,
            financialConnectionsAvailability = FinancialConnectionsAvailability.Full
        )
    }
}
