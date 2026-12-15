package com.stripe.android.payments.bankaccount.domain

import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures.DEFAULT_API_CONFIG
import com.stripe.android.core.exception.APIException
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.model.CreateFinancialConnectionsSessionForDeferredPaymentParams
import com.stripe.android.model.CreateFinancialConnectionsSessionParams
import com.stripe.android.model.FinancialConnectionsSession
import com.stripe.android.model.VerificationMethodParam
import com.stripe.android.networking.StripeRepository
import com.stripe.android.payments.bankaccount.CollectBankAccountConfiguration
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.test.assertTrue

class CreateFinancialConnectionsSessionTest {

    private val stripeRepository = mock<StripeRepository>()
    private val createFinancialConnectionsSession = CreateFinancialConnectionsSession(stripeRepository)

    private val customerName = "name"
    private val linkedAccountSession = FinancialConnectionsSession(
        "session_secret",
        "session_id"
    )

    @Test
    fun `forPaymentIntent - given repository succeeds, linkedSession created for payment intent`() {
        runTest {
            // Given
            val clientSecret = "pi_1234_secret_5678"
            givenCreateSessionWithPaymentIntentReturns { Result.success(linkedAccountSession) }

            // When
            val paymentIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forPaymentIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    clientSecret = clientSecret,
                    configuration = CollectBankAccountConfiguration.USBankAccount(
                        name = customerName,
                        email = null
                    ),
                    hostedSurface = "payment_element",
                )

            // Then
            verify(stripeRepository).createPaymentIntentFinancialConnectionsSession(
                paymentIntentId = "pi_1234",
                params = CreateFinancialConnectionsSessionParams.USBankAccount(
                    clientSecret = clientSecret,
                    customerName = customerName,
                    hostedSurface = "payment_element",
                    customerEmailAddress = null,
                    linkMode = null,
                ),
                requestOptions = ApiRequest.Options(
                    apiKey = DEFAULT_API_CONFIG.publishableKey,
                    stripeAccount = DEFAULT_API_CONFIG.stripeAccountId,
                )
            )
            assertThat((paymentIntent)).isEqualTo(Result.success(linkedAccountSession))
        }
    }

    @Test
    fun `forPaymentIntent - given repository throws exception, results in internal error failure`() {
        runTest {
            // Given
            val clientSecret = "pi_1234_secret_5678"

            val expectedException = APIException()
            givenCreateSessionWithPaymentIntentReturns { Result.failure(expectedException) }

            // When
            val paymentIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forPaymentIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    clientSecret = clientSecret,
                    configuration = CollectBankAccountConfiguration.USBankAccount(
                        name = customerName,
                        email = null
                    ),
                    hostedSurface = "payment_element",
                )

            // Then
            verify(stripeRepository).createPaymentIntentFinancialConnectionsSession(
                paymentIntentId = "pi_1234",
                params = CreateFinancialConnectionsSessionParams.USBankAccount(
                    clientSecret = clientSecret,
                    customerName = customerName,
                    hostedSurface = "payment_element",
                    customerEmailAddress = null,
                    linkMode = null,
                ),
                requestOptions = ApiRequest.Options(
                    apiKey = DEFAULT_API_CONFIG.publishableKey,
                    stripeAccount = DEFAULT_API_CONFIG.stripeAccountId,
                )
            )
            assertThat(paymentIntent.exceptionOrNull()!!).isEqualTo(expectedException)
        }
    }

    @Test
    fun `forPaymentIntent - given wrong secret, results in internal error failure`() {
        runTest {
            // Given
            val clientSecret = "wrong_secret"
            givenCreateSessionWithPaymentIntentReturns { Result.success(linkedAccountSession) }

            // When
            val paymentIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forPaymentIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    clientSecret = clientSecret,
                    configuration = CollectBankAccountConfiguration.USBankAccount(
                        name = customerName,
                        email = null
                    ),
                    hostedSurface = "payment_element"
                )

            // Then
            assertTrue(paymentIntent.isFailure)
        }
    }

    @Test
    fun `forSetupIntent - given repository succeeds, linkedSession created for setup intent`() {
        runTest {
            // Given
            val clientSecret = "seti_1234_secret_5678"

            givenCreateSessionWithSetupIntentReturns { Result.success(linkedAccountSession) }

            // When
            val paymentIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forSetupIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    clientSecret = clientSecret,
                    configuration = CollectBankAccountConfiguration.USBankAccount(
                        name = customerName,
                        email = null
                    ),
                    hostedSurface = "payment_element"
                )

            // Then
            verify(stripeRepository).createSetupIntentFinancialConnectionsSession(
                setupIntentId = "seti_1234",
                params = CreateFinancialConnectionsSessionParams.USBankAccount(
                    clientSecret = clientSecret,
                    customerName = customerName,
                    customerEmailAddress = null,
                    hostedSurface = "payment_element",
                    linkMode = null,
                ),
                requestOptions = ApiRequest.Options(
                    apiKey = DEFAULT_API_CONFIG.publishableKey,
                    stripeAccount = DEFAULT_API_CONFIG.stripeAccountId
                )
            )
            assertThat((paymentIntent)).isEqualTo(Result.success(linkedAccountSession))
        }
    }

    @Test
    fun `forSetupIntent - given repository throws exception, results in internal error failure`() {
        runTest {
            // Given
            val clientSecret = "seti_1234_secret_5678"
            val expectedException = APIException()
            givenCreateSessionWithSetupIntentReturns { Result.failure(expectedException) }

            // When
            val paymentIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forSetupIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    clientSecret = clientSecret,
                    configuration = CollectBankAccountConfiguration.USBankAccount(
                        name = customerName,
                        email = null
                    ),
                    hostedSurface = "payment_element"
                )

            // Then
            verify(stripeRepository).createSetupIntentFinancialConnectionsSession(
                setupIntentId = "seti_1234",
                params = CreateFinancialConnectionsSessionParams.USBankAccount(
                    clientSecret = clientSecret,
                    customerName = customerName,
                    customerEmailAddress = null,
                    hostedSurface = "payment_element",
                    linkMode = null,
                ),
                requestOptions = ApiRequest.Options(
                    apiKey = DEFAULT_API_CONFIG.publishableKey,
                    stripeAccount = DEFAULT_API_CONFIG.stripeAccountId,
                )
            )
            assertThat(paymentIntent.exceptionOrNull()!!).isEqualTo(expectedException)
        }
    }

    @Test
    fun `forSetupIntent - given wrong secret, results in internal error failure`() {
        runTest {
            // Given
            val clientSecret = "wrong_secret"
            givenCreateSessionWithSetupIntentReturns { Result.success(linkedAccountSession) }

            // When
            val paymentIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forSetupIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    clientSecret = clientSecret,
                    configuration = CollectBankAccountConfiguration.USBankAccount(
                        name = customerName,
                        email = null
                    ),
                    hostedSurface = "payment_element"
                )

            // Then
            assertTrue(paymentIntent.isFailure)
        }
    }

    @Test
    fun `forDeferredIntent - given repository succeeds, linkedSession created for deferred intent`() {
        runTest {
            // Given
            val elementsSessionId = "unique_id"
            val customerId = "customer_id"
            val onBehalfOf = "on_behalf_of_id"
            val amount = 1000
            val currency = "usd"
            givenCreateSessionWithDeferredIntentReturns { Result.success(linkedAccountSession) }

            // When
            val deferredIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forDeferredIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    elementsSessionId = elementsSessionId,
                    customerId = customerId,
                    hostedSurface = "payment_element",
                    onBehalfOf = onBehalfOf,
                    linkMode = null,
                    verificationMethod = VerificationMethodParam.Automatic,
                    amount = amount,
                    currency = currency,
                    product = null,
                )

            // Then
            verify(stripeRepository).createFinancialConnectionsSessionForDeferredPayments(
                params = eq(
                    CreateFinancialConnectionsSessionForDeferredPaymentParams(
                        uniqueId = elementsSessionId,
                        initialInstitution = null,
                        manualEntryOnly = null,
                        searchSession = null,
                        verificationMethod = VerificationMethodParam.Automatic,
                        customer = customerId,
                        hostedSurface = "payment_element",
                        onBehalfOf = onBehalfOf,
                        linkMode = null,
                        amount = amount,
                        currency = currency,
                        product = null,
                    )
                ),
                requestOptions = eq(
                    ApiRequest.Options(
                        apiKey = DEFAULT_API_CONFIG.publishableKey,
                        stripeAccount = DEFAULT_API_CONFIG.stripeAccountId
                    )
                )
            )
            assertThat((deferredIntent)).isEqualTo(Result.success(linkedAccountSession))
        }
    }

    @Test
    fun `forDeferredIntent - given a verification method, sends it unchanged`() = runTest {
        val params = createDeferredSessionParams(verificationMethod = VerificationMethodParam.Instant)

        // The server receives instant, so it disables manual entry and microdeposits.
        assertThat(params.verificationMethod).isEqualTo(VerificationMethodParam.Instant)
    }

    @Test
    fun `forDeferredIntent - given no verification method, omits it instead of defaulting to automatic`() = runTest {
        val params = createDeferredSessionParams(verificationMethod = null)

        // A null param is dropped from the request, so the server applies its own default.
        assertThat(params.verificationMethod).isNull()
    }

    @Test
    fun `forDeferredIntent - given repository throws exception, results in internal error failure`() {
        runTest {
            // Given
            val elementsSessionId = "unique_id"
            val customerId = "customer_id"
            val onBehalfOf = "on_behalf_of_id"
            val amount = 1000
            val currency = "usd"

            val expectedException = APIException()
            givenCreateSessionWithDeferredIntentReturns { Result.failure(expectedException) }

            // When
            val paymentIntent: Result<FinancialConnectionsSession> =
                createFinancialConnectionsSession.forDeferredIntent(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    elementsSessionId = elementsSessionId,
                    customerId = customerId,
                    onBehalfOf = onBehalfOf,
                    linkMode = null,
                    verificationMethod = VerificationMethodParam.Automatic,
                    amount = amount,
                    currency = currency,
                    hostedSurface = "payment_element",
                    product = null,
                )

            // Then
            verify(stripeRepository).createFinancialConnectionsSessionForDeferredPayments(
                params = eq(
                    CreateFinancialConnectionsSessionForDeferredPaymentParams(
                        uniqueId = elementsSessionId,
                        initialInstitution = null,
                        manualEntryOnly = null,
                        searchSession = null,
                        verificationMethod = VerificationMethodParam.Automatic,
                        customer = customerId,
                        onBehalfOf = onBehalfOf,
                        linkMode = null,
                        amount = amount,
                        currency = currency,
                        hostedSurface = "payment_element",
                        product = null,
                    )
                ),
                requestOptions = eq(
                    ApiRequest.Options(
                        apiKey = DEFAULT_API_CONFIG.publishableKey,
                        stripeAccount = DEFAULT_API_CONFIG.stripeAccountId,
                    )
                )
            )
            assertThat(paymentIntent.exceptionOrNull()!!).isEqualTo(expectedException)
        }
    }

    private suspend fun givenCreateSessionWithPaymentIntentReturns(
        session: () -> Result<FinancialConnectionsSession>,
    ) {
        whenever(
            stripeRepository.createPaymentIntentFinancialConnectionsSession(
                any(),
                any(),
                any()
            )
        ).doReturn(session())
    }

    private suspend fun givenCreateSessionWithSetupIntentReturns(
        session: () -> Result<FinancialConnectionsSession>,
    ) {
        whenever(
            stripeRepository.createSetupIntentFinancialConnectionsSession(
                any(),
                any(),
                any()
            )
        ).doReturn(session())
    }

    /**
     * Creates a deferred session with the given verification method and returns the params that
     * were sent to the repository.
     */
    private suspend fun createDeferredSessionParams(
        verificationMethod: VerificationMethodParam?,
    ): CreateFinancialConnectionsSessionForDeferredPaymentParams {
        givenCreateSessionWithDeferredIntentReturns { Result.success(linkedAccountSession) }

        createFinancialConnectionsSession.forDeferredIntent(
            apiConfiguration = DEFAULT_API_CONFIG,
            elementsSessionId = "unique_id",
            customerId = null,
            hostedSurface = "payment_element",
            onBehalfOf = null,
            linkMode = null,
            verificationMethod = verificationMethod,
            amount = 1000,
            currency = "usd",
            product = null,
        )

        val paramsCaptor = argumentCaptor<CreateFinancialConnectionsSessionForDeferredPaymentParams>()
        verify(stripeRepository).createFinancialConnectionsSessionForDeferredPayments(
            params = paramsCaptor.capture(),
            requestOptions = any(),
        )
        return paramsCaptor.firstValue
    }

    private suspend fun givenCreateSessionWithDeferredIntentReturns(
        session: () -> Result<FinancialConnectionsSession>,
    ) {
        whenever(
            stripeRepository.createFinancialConnectionsSessionForDeferredPayments(
                any(),
                any(),
            )
        ).doReturn(session())
    }
}
