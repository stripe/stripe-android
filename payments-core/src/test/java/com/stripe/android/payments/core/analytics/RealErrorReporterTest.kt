package com.stripe.android.payments.core.analytics

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.core.StripeError
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.ContextUtils.packageInfo
import com.stripe.android.exception.CardException
import com.stripe.android.testing.FakeAnalyticsRequestExecutor
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RealErrorReporterTest {
    val analyticsRequestExecutor = FakeAnalyticsRequestExecutor()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val analyticsRequestFactory = LegacyAnalyticsRequestFactory(
        packageManager = application.packageManager,
        packageName = application.packageName.orEmpty(),
        packageInfo = application.packageInfo,
        publishableKeyProvider = { ApiKeyFixtures.DEFAULT_PUBLISHABLE_KEY },
        networkTypeProvider = { "5G" },
    )
    val realErrorReporter: RealErrorReporter = RealErrorReporter(analyticsRequestExecutor, analyticsRequestFactory)

    @Test
    fun `RealErrorReporter logs correct info via analyticsRequestExecutor`() = runTest {
        val exception = StripeException.create(IllegalArgumentException("this arg isn't legal"))
        val expectedAnalyticsValue = exception.analyticsValue()

        realErrorReporter.report(ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE, exception)

        val analyticsRequestParams = analyticsRequestExecutor.awaitEvent(
            ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE.eventName
        )
        assertThat(analyticsRequestParams.get("analytics_value")).isEqualTo(expectedAnalyticsValue)
        assertThat(analyticsRequestParams.get("request_id")).isNull()
        analyticsRequestExecutor.validate()
    }

    @Test
    fun `RealErrorReporter logs requestId correctly`() = runTest {
        val expectedRequestId = "some_request_ID"
        val exception = CardException(StripeError(), requestId = expectedRequestId)
        val expectedAnalyticsValue = exception.analyticsValue()
        val expectedStatusCode = exception.statusCode.toString()

        realErrorReporter.report(ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE, exception)

        val analyticsRequestParams = analyticsRequestExecutor.awaitEvent(
            ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE.eventName
        )
        assertThat(analyticsRequestParams.get("analytics_value")).isEqualTo(expectedAnalyticsValue)
        assertThat(analyticsRequestParams.get("status_code")).isNotEqualTo(StripeException.DEFAULT_STATUS_CODE)
        assertThat(analyticsRequestParams.get("status_code")).isEqualTo(expectedStatusCode)
        assertThat(analyticsRequestParams.get("request_id")).isEqualTo(expectedRequestId)
        analyticsRequestExecutor.validate()
    }

    @Test
    fun `RealErrorReporter logs StripeError information correctly`() = runTest {
        val expectedRequestId = "some_request_ID"
        val expectedErrorType = "some_error_type"
        val expectedErrorCode = "some_error_code"
        val exception = CardException(
            StripeError(type = expectedErrorType, code = expectedErrorCode),
            requestId = expectedRequestId
        )

        realErrorReporter.report(ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE, exception)

        val analyticsRequestParams = analyticsRequestExecutor.awaitEvent(
            ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE.eventName
        )
        assertThat(analyticsRequestParams.get("error_code")).isEqualTo(expectedErrorCode)
        assertThat(analyticsRequestParams.get("error_type")).isEqualTo(expectedErrorType)
        assertThat(analyticsRequestParams.get("request_id")).isEqualTo(expectedRequestId)
        analyticsRequestExecutor.validate()
    }

    @Test
    fun `RealErrorReporter logs additionalNonPiiParams via analyticsRequestExecutor`() = runTest {
        val exception = StripeException.create(IllegalArgumentException("this arg isn't legal"))
        val expectedAnalyticsValue = exception.analyticsValue()

        realErrorReporter.report(
            errorEvent = ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE,
            stripeException = exception,
            additionalNonPiiParams = mapOf("foo" to "bar")
        )

        val analyticsRequestParams = analyticsRequestExecutor.awaitEvent(
            ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE.eventName
        )
        assertThat(analyticsRequestParams.get("analytics_value")).isEqualTo(expectedAnalyticsValue)
        assertThat(analyticsRequestParams.get("request_id")).isNull()
        assertThat(analyticsRequestParams.get("foo")).isEqualTo("bar")
        analyticsRequestExecutor.validate()
    }

    @Test
    fun `RealErrorReporter logs skips exception params when exception is null via analyticsRequestExecutor`() =
        runTest {
            realErrorReporter.report(
                errorEvent = ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE,
            )

            val analyticsRequestParams = analyticsRequestExecutor.awaitEvent(
                ErrorReporter.ExpectedErrorEvent.GET_SAVED_PAYMENT_METHODS_FAILURE.eventName
            )
            assertThat(analyticsRequestParams.get("analytics_value")).isNull()
            assertThat(analyticsRequestParams.get("status_code")).isNull()
            assertThat(analyticsRequestParams.get("request_id")).isNull()
            analyticsRequestExecutor.validate()
        }
}
