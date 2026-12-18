package com.stripe.android.hcaptcha

import android.os.SystemClock
import androidx.fragment.app.FragmentActivity
import com.google.common.truth.Truth.assertThat
import com.stripe.android.hcaptcha.analytics.CaptchaEventsReporter
import com.stripe.android.isInstanceOf
import com.stripe.hcaptcha.HCaptchaError
import com.stripe.hcaptcha.HCaptchaException
import com.stripe.hcaptcha.config.HCaptchaConfig
import com.stripe.hcaptcha.config.HCaptchaSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowSystemClock
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.test.Test

@Suppress("LargeClass")
@RunWith(RobolectricTestRunner::class)
internal class DefaultHCaptchaServiceTest {
    @Test
    fun `module shares warmed token without sharing caller dependencies`() {
        val storage = FakeHCaptchaCacheStorage()
        val serviceFactory = ServiceFactory { provider, reporter, starter ->
            HCaptchaModule.provideHCaptchaService(provider, reporter, starter, storage)
        }
        val siteKey = "site-key"
        runScenario(serviceFactory = serviceFactory) {
            hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha("warmed-token")
            val attach = createScenario(testScope, serviceFactory = serviceFactory)

            assertThat(attach.service).isNotSameInstanceAs(service)

            service.warmUp(activity, siteKey, null)
            webViewStarter.awaitCall()
            hCaptchaProvider.awaitCall()
            assertThat(captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.Init(siteKey))
            assertThat(captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(siteKey))
            assertThat(captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.Success(siteKey))

            val result = attach.service.performPassiveHCaptcha(attach.activity, siteKey, null, null)

            assertThat(result).isEqualTo(HCaptchaService.Result.Success("warmed-token"))
            assertThat(storage.value).isEqualTo(CachedResult.Idle)
            assertThat(attach.captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
            assertThat(attach.captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = true, siteKey))
            attach.ensureAllEventsConsumed()
        }
    }

    @Test
    fun `performPassiveHCaptcha waits for WebView startup before setup`() = runScenario(
        webViewStarter = FakeWebViewStarter(completeImmediately = false)
    ) {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()
        val result = async {
            service.performPassiveHCaptcha(activity, TEST_SITE_KEY, null, null)
        }

        val startup = webViewStarter.awaitCall()
        val hCaptcha = hCaptchaProvider.awaitCall()
        assertThat(startup.context).isSameInstanceAs(activity)

        verify(hCaptcha, never()).setup(any(), any())

        startup.continuation.resume(Unit)

        assertThat(result.await()).isEqualTo(HCaptchaService.Result.Success("token"))
        verify(hCaptcha).setup(any(), any())
        assertSuccessfulAttachEvents()
    }

    @Test
    fun `warmUp waits for WebView startup before setup`() = runScenario(
        webViewStarter = FakeWebViewStarter(completeImmediately = false)
    ) {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()
        val job = launch {
            service.warmUp(activity, TEST_SITE_KEY, null)
        }

        val startup = webViewStarter.awaitCall()
        val hCaptcha = hCaptchaProvider.awaitCall()
        verify(hCaptcha, never()).setup(any(), any())

        startup.continuation.resume(Unit)
        job.join()

        verify(hCaptcha).setup(any(), any())
        assertSuccessfulVerificationEvents()
    }

    @Test
    fun `cancellation during WebView startup prevents setup after startup completes`() = runScenario(
        webViewStarter = FakeWebViewStarter(completeImmediately = false)
    ) {
        val job = launch {
            service.performPassiveHCaptcha(activity, TEST_SITE_KEY, null, null)
        }

        val startup = webViewStarter.awaitCall()
        val hCaptcha = hCaptchaProvider.awaitCall()
        job.cancel()
        job.join()

        startup.continuation.resume(Unit)
        testScope.runCurrent()

        verify(hCaptcha, never()).setup(any(), any())
        verify(hCaptcha).reset()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertCancellationErrorEvent()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))
    }

    @Test
    fun `WebView startup failure returns failure without setting up HCaptcha`() = runScenario(
        webViewStarter = FakeWebViewStarter(completeImmediately = false)
    ) {
        val result = async {
            service.performPassiveHCaptcha(activity, TEST_SITE_KEY, null, null)
        }

        val startup = webViewStarter.awaitCall()
        val hCaptcha = hCaptchaProvider.awaitCall()
        val exception = IllegalStateException("WebView startup failed")
        startup.continuation.resumeWithException(exception)

        val failure = result.await() as HCaptchaService.Result.Failure
        assertThat(failure.error).isInstanceOf<IllegalStateException>()
        assertThat(failure.error.message).isEqualTo(exception.message)

        verify(hCaptcha, never()).setup(any(), any())
        verify(hCaptcha).reset()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        // Coroutine stack trace recovery may copy the exception, so match by type and message.
        val errorCall = captchaEventsReporter.awaitCall() as FakeCaptchaEventsReporter.Call.Error
        assertThat(errorCall.siteKey).isEqualTo(TEST_SITE_KEY)
        assertThat(errorCall.error).isInstanceOf<IllegalStateException>()
        assertThat(errorCall.error?.message).isEqualTo(exception.message)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))
    }

    @Test
    fun `performPassiveHCaptcha calls hCaptchaProvider`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()

        service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall()
        assertSuccessfulAttachEvents()
    }

    @Test
    fun `performPassiveHCaptcha configures HCaptcha with correct settings`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()

        service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = TEST_RQ_DATA,
            tokenTimeoutSeconds = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        val configCaptor = argumentCaptor<HCaptchaConfig>()
        verify(hCaptchaProvider.awaitCall()).setup(any(), configCaptor.capture())
        with(configCaptor.firstValue) {
            assertThat(siteKey).isEqualTo(TEST_SITE_KEY)
            assertThat(size).isEqualTo(HCaptchaSize.INVISIBLE)
            assertThat(rqdata).isEqualTo(TEST_RQ_DATA)
            assertThat(disableHardwareAcceleration).isTrue()
            assertThat(host).isEqualTo("stripecdn.com")
        }
        assertSuccessfulAttachEvents()
    }

    @Test
    fun `performPassiveHCaptcha returns success when HCaptcha succeeds`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()

        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall()

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Success(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))

        assertThat(result).isInstanceOf(HCaptchaService.Result.Success::class.java)
        assertThat((result as HCaptchaService.Result.Success).token).isEqualTo("token")
    }

    @Test
    fun `performPassiveHCaptcha returns failure when HCaptcha fails`() = runScenario {
        val exception = HCaptchaException(HCaptchaError.NETWORK_ERROR)
        hCaptchaProvider.hCaptchaHandler = SetupFailedHCaptcha(exception)

        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall()

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Error(exception, TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))

        assertThat(result).isInstanceOf(HCaptchaService.Result.Failure::class.java)
        assertThat((result as HCaptchaService.Result.Failure).error).isEqualTo(exception)
    }

    @Test
    fun `performPassiveHCaptcha calls reset after successful completion`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()

        service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        webViewStarter.awaitCall()
        verify(hCaptchaProvider.awaitCall()).reset()
        assertSuccessfulAttachEvents()
    }

    @Test
    fun `performPassiveHCaptcha calls reset after failed completion`() = runScenario {
        val exception = HCaptchaException(HCaptchaError.NETWORK_ERROR)
        hCaptchaProvider.hCaptchaHandler = SetupFailedHCaptcha(exception)

        service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        verify(hCaptchaProvider.awaitCall()).reset()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Error(exception, TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))
    }

    @Test
    fun `performPassiveHCaptcha calls reset on coroutine cancellation`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupHangingHCaptcha

        val job = launch {
            service.performPassiveHCaptcha(
                activity,
                siteKey = TEST_SITE_KEY,
                rqData = null,
                tokenTimeoutSeconds = null
            )
        }

        val hCaptcha = hCaptchaProvider.awaitCall()
        assertThat(webViewStarter.awaitCall()).isNotNull()
        job.cancel()
        job.join()

        verify(hCaptcha, times(2)).reset()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertCancellationErrorEvent()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))
    }

    @Test
    fun `performPassiveHCaptcha returns failure when startVerification throws exception`() = runScenario {
        val expectedException = RuntimeException("Test exception")
        hCaptchaProvider.hCaptchaHandler = SetupExceptionDuringSetup(expectedException)

        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Error(expectedException, TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))

        assertThat(result).isInstanceOf(HCaptchaService.Result.Failure::class.java)
        assertThat((result as HCaptchaService.Result.Failure).error).isEqualTo(expectedException)
        verify(hCaptchaProvider.awaitCall(), atLeastOnce()).reset()
    }

    @Test
    fun `performPassiveHCaptcha clears cache to Idle state after successful completion`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()

        // First warmUp to populate cache with Success state
        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall()
        assertSuccessfulVerificationEvents()

        // Perform the passive hCaptcha which should clear cache
        service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = true, TEST_SITE_KEY))

        // Verify a subsequent warmUp call goes through (would be skipped if cache wasn't cleared)
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha("new-token")
        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall() // This would not be called if cache wasn't cleared
        assertSuccessfulVerificationEvents()
    }

    @Test
    fun `performPassiveHCaptcha clears cache to Idle state after failed completion`() = runScenario {
        val exception = HCaptchaException(HCaptchaError.NETWORK_ERROR)
        hCaptchaProvider.hCaptchaHandler = SetupFailedHCaptcha(exception)

        // First warmUp to populate cache with Failure state
        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        webViewStarter.awaitCall()
        hCaptchaProvider.awaitCall()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Error(exception, TEST_SITE_KEY))

        // Perform the passive hCaptcha which should clear cache
        service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = true, TEST_SITE_KEY))

        // Verify a subsequent warmUp call goes through (would be skipped if cache wasn't cleared)
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha("recovery-token")
        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall() // This would not be called if cache wasn't cleared
        assertSuccessfulVerificationEvents()
    }

    @Test
    fun `performPassiveHCaptcha clears cache to Idle state after timeout exception`() = runScenario {
        // Setup hCaptcha that will hang (causing timeout)
        hCaptchaProvider.hCaptchaHandler = SetupHangingHCaptcha

        // Perform passive hCaptcha that should timeout and clear cache
        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall()

        assertThat(result).isInstanceOf(HCaptchaService.Result.Failure::class.java)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        val timeoutCall = captchaEventsReporter.awaitCall() as FakeCaptchaEventsReporter.Call.Error
        assertThat(timeoutCall.siteKey).isEqualTo(TEST_SITE_KEY)
        assertThat(timeoutCall.error).isInstanceOf<TimeoutCancellationException>()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))

        // Verify a subsequent warmUp call goes through (would be skipped if cache wasn't cleared)
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha("recovery-token")
        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()
        hCaptchaProvider.awaitCall() // This would not be called if cache wasn't cleared
        assertSuccessfulVerificationEvents()
    }

    @Test
    fun `warmUp calls hCaptchaProvider and updates cache on success`() = runScenario {
        val expectedToken = "warm-up-token"
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha(expectedToken)

        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = TEST_RQ_DATA
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        hCaptchaProvider.awaitCall()

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Success(TEST_SITE_KEY))

        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = TEST_RQ_DATA,
            tokenTimeoutSeconds = null
        )

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = true, TEST_SITE_KEY))

        assertThat(result).isInstanceOf(HCaptchaService.Result.Success::class.java)
        assertThat((result as HCaptchaService.Result.Success).token).isEqualTo(expectedToken)
    }

    @Test
    fun `performPassiveHCaptcha fetches new token when site key does not match cached token`() = runScenario {
        testTokenCacheKeyMismatch(siteKey = "new-site-key")
    }

    @Test
    fun `performPassiveHCaptcha fetches new token when rqData does not match cached token`() = runScenario {
        testTokenCacheKeyMismatch(rqData = "new-rq-data")
    }

    @Test
    fun `performPassiveHCaptcha fetches new token when cached rqData is null`() = runScenario {
        testTokenCacheKeyMismatch(warmUpRqData = null)
    }

    @Test
    fun `performPassiveHCaptcha fetches new token when requested rqData is null`() = runScenario {
        testTokenCacheKeyMismatch(rqData = null)
    }

    private suspend fun Scenario.testTokenCacheKeyMismatch(
        warmUpRqData: String? = TEST_RQ_DATA,
        siteKey: String = TEST_SITE_KEY,
        rqData: String? = TEST_RQ_DATA
    ) {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha("cached-token")

        service.warmUp(activity, siteKey = TEST_SITE_KEY, rqData = warmUpRqData)
        webViewStarter.awaitCall()
        hCaptchaProvider.awaitCall()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Success(TEST_SITE_KEY))

        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha("fresh-token")

        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = siteKey,
            rqData = rqData,
            tokenTimeoutSeconds = null
        )

        assertThat(result).isEqualTo(HCaptchaService.Result.Success("fresh-token"))
        assertThat(webViewStarter.awaitCall().context).isSameInstanceAs(activity)
        val configCaptor = argumentCaptor<HCaptchaConfig>()
        verify(hCaptchaProvider.awaitCall()).setup(any(), configCaptor.capture())
        assertThat(configCaptor.firstValue.siteKey).isEqualTo(siteKey)
        assertThat(configCaptor.firstValue.rqdata).isEqualTo(rqData)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(siteKey))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(siteKey))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Success(siteKey))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = true, siteKey))
    }

    @Test
    fun `warmUp updates cache on failure`() = runScenario {
        val expectedException = HCaptchaException(HCaptchaError.NETWORK_ERROR)
        hCaptchaProvider.hCaptchaHandler = SetupFailedHCaptcha(expectedException)

        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        hCaptchaProvider.awaitCall()

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Error(expectedException, TEST_SITE_KEY))

        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = null
        )

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = true, TEST_SITE_KEY))

        assertThat(result).isInstanceOf(HCaptchaService.Result.Failure::class.java)
        assertThat((result as HCaptchaService.Result.Failure).error).isEqualTo(expectedException)
    }

    @Test
    fun `performPassiveHCaptcha fetches new token when cached token is expired`() = runScenario {
        testTokenExpiration(
            elapsedSeconds = 31,
            tokenTimeoutSeconds = 30,
            shouldFetchNewToken = true
        )
    }

    @Test
    fun `performPassiveHCaptcha uses cached token when not expired`() = runScenario {
        testTokenExpiration(
            elapsedSeconds = 29,
            tokenTimeoutSeconds = 30,
            shouldFetchNewToken = false
        )
    }

    private suspend fun Scenario.testTokenExpiration(
        elapsedSeconds: Long,
        tokenTimeoutSeconds: Int,
        shouldFetchNewToken: Boolean
    ) {
        val warmUpToken = "warm-up-token"
        val freshToken = "fresh-token"

        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha(warmUpToken)

        service.warmUp(activity, siteKey = TEST_SITE_KEY, rqData = null)
        webViewStarter.awaitCall()
        hCaptchaProvider.awaitCall()
        assertSuccessfulVerificationEvents()

        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha(freshToken)
        ShadowSystemClock.advanceBy(elapsedSeconds, TimeUnit.SECONDS)

        val result = service.performPassiveHCaptcha(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null,
            tokenTimeoutSeconds = tokenTimeoutSeconds
        )

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        if (shouldFetchNewToken) {
            webViewStarter.awaitCall()
            hCaptchaProvider.awaitCall()
            assertSuccessfulVerificationEvents()
        }
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = true, TEST_SITE_KEY))

        val expectedToken = if (shouldFetchNewToken) freshToken else warmUpToken
        assertThat(result).isInstanceOf(HCaptchaService.Result.Success::class.java)
        assertThat((result as HCaptchaService.Result.Success).token).isEqualTo(expectedToken)
    }

    @Test
    fun `warmUp skips execution when cache is in Loading state`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupHangingHCaptcha

        // Start first warmUp that will hang (Loading state)
        val firstWarmUpJob = launch {
            service.warmUp(
                activity,
                siteKey = TEST_SITE_KEY,
                rqData = null
            )
        }

        val firstHCaptcha = hCaptchaProvider.awaitCall()
        assertThat(webViewStarter.awaitCall()).isNotNull()

        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )

        hCaptchaProvider.ensureAllEventsConsumed()

        verify(firstHCaptcha).verifyWithHCaptcha(any())

        firstWarmUpJob.cancel()
        firstWarmUpJob.join()

        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertCancellationErrorEvent()
    }

    @Test
    fun `warmUp skips execution when cache has Success state`() = runScenario {
        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()

        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        hCaptchaProvider.awaitCall()
        assertSuccessfulVerificationEvents()

        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
    }

    @Test
    fun `warmUp allows execution when cache is in Failure state`() = runScenario {
        val exception = HCaptchaException(HCaptchaError.NETWORK_ERROR)
        hCaptchaProvider.hCaptchaHandler = SetupFailedHCaptcha(exception)

        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        hCaptchaProvider.awaitCall()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Error(exception, TEST_SITE_KEY))

        hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha()

        service.warmUp(
            activity,
            siteKey = TEST_SITE_KEY,
            rqData = null
        )
        assertThat(webViewStarter.awaitCall()).isNotNull()

        val secondHCaptcha = hCaptchaProvider.awaitCall()
        verify(secondHCaptcha).verifyWithHCaptcha(any())
        assertSuccessfulVerificationEvents()
    }

    @Test
    fun `mintUncached mints a fresh token even when a matching token is saved`() {
        val saved = CachedResult.Success(
            token = "saved-token",
            createdAt = SystemClock.elapsedRealtime(),
            siteKey = TEST_SITE_KEY,
            rqData = TEST_RQ_DATA,
        )
        runMintUncachedScenario(saved) { storage ->
            hCaptchaProvider.hCaptchaHandler = SetupSuccessfulHCaptcha("fresh-token")

            val result = service.mintUncached(RuntimeEnvironment.getApplication(), TEST_SITE_KEY, TEST_RQ_DATA)

            assertThat(result).isEqualTo(HCaptchaService.Result.Success("fresh-token"))
            assertThat(storage.value).isEqualTo(saved)
            webViewStarter.awaitCall()
            hCaptchaProvider.awaitCall()
            assertThat(captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
            assertSuccessfulVerificationEvents()
            assertMintAttachEnd(timedOut = false)
        }
    }

    @Test
    fun `mintUncached reports ordinary failure without a timeout`() = runMintUncachedScenario(CachedResult.Idle) {
        val exception = HCaptchaException(HCaptchaError.NETWORK_ERROR)
        hCaptchaProvider.hCaptchaHandler = SetupFailedHCaptcha(exception)

        val result = service.mintUncached(activity, TEST_SITE_KEY, null)

        assertThat(result).isEqualTo(HCaptchaService.Result.Failure(exception))
        webViewStarter.awaitCall()
        hCaptchaProvider.awaitCall()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Error(exception, TEST_SITE_KEY))
        assertMintAttachEnd(timedOut = false)
    }

    @Test
    fun `mintUncached returns failure after the six-second limit`() =
        runMintUncachedScenario(CachedResult.Idle) { storage ->
            hCaptchaProvider.hCaptchaHandler = SetupHangingHCaptcha

            val result = service.mintUncached(activity, TEST_SITE_KEY, null)

            assertThat(result).isInstanceOf<HCaptchaService.Result.Failure>()
            assertThat(testScope.currentTime).isEqualTo(DefaultHCaptchaService.TIMEOUT.inWholeMilliseconds)
            webViewStarter.awaitCall()
            hCaptchaProvider.awaitCall()
            assertThat(captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
            assertThat(captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
            assertThat(captchaEventsReporter.awaitCall())
                .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
            val timeoutCall = captchaEventsReporter.awaitCall() as FakeCaptchaEventsReporter.Call.Error
            assertThat(timeoutCall.siteKey).isEqualTo(TEST_SITE_KEY)
            assertThat(timeoutCall.error).isInstanceOf<TimeoutCancellationException>()
            assertMintAttachEnd(timedOut = true)
            assertThat(storage.value).isEqualTo(CachedResult.Idle)
        }

    private fun runMintUncachedScenario(
        storedResult: CachedResult,
        block: suspend Scenario.(storage: FakeHCaptchaCacheStorage) -> Unit,
    ) {
        val storage = FakeHCaptchaCacheStorage().apply { value = storedResult }
        val serviceFactory = ServiceFactory { provider, reporter, starter ->
            DefaultHCaptchaService(
                hCaptchaProvider = provider,
                captchaEventsReporter = reporter,
                webViewStarter = starter,
                storage = storage
            )
        }
        runScenario(serviceFactory = serviceFactory) {
            block(storage)
        }
    }

    private suspend fun Scenario.assertSuccessfulVerificationEvents() {
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Init(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Execute(TEST_SITE_KEY))
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.Success(TEST_SITE_KEY))
    }

    private suspend fun Scenario.assertSuccessfulAttachEvents() {
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachStart)
        assertSuccessfulVerificationEvents()
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(FakeCaptchaEventsReporter.Call.AttachEnd(isReady = false, TEST_SITE_KEY))
    }

    private suspend fun Scenario.assertMintAttachEnd(timedOut: Boolean) {
        assertThat(captchaEventsReporter.awaitCall())
            .isEqualTo(
                FakeCaptchaEventsReporter.Call.AttachEnd(
                    isReady = false,
                    siteKey = TEST_SITE_KEY,
                    cacheSkipped = true,
                    timedOut = timedOut,
                )
            )
    }

    private suspend fun Scenario.assertCancellationErrorEvent() {
        val errorCall = captchaEventsReporter.awaitCall() as FakeCaptchaEventsReporter.Call.Error
        assertThat(errorCall.siteKey).isEqualTo(TEST_SITE_KEY)
        assertThat(errorCall.error).isInstanceOf<CancellationException>()
    }

    private fun runScenario(
        webViewStarter: FakeWebViewStarter = FakeWebViewStarter(),
        serviceFactory: ServiceFactory = DEFAULT_SERVICE_FACTORY,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val scenario = createScenario(this, webViewStarter, serviceFactory)

        scenario.block()

        scenario.ensureAllEventsConsumed()
    }

    private fun createScenario(
        testScope: TestScope,
        webViewStarter: FakeWebViewStarter = FakeWebViewStarter(),
        serviceFactory: ServiceFactory = DEFAULT_SERVICE_FACTORY,
    ): Scenario {
        val hCaptchaProvider = FakeHCaptchaProvider()
        val captchaEventsReporter = FakeCaptchaEventsReporter()
        return Scenario(
            activity = mock(),
            hCaptchaProvider = hCaptchaProvider,
            service = serviceFactory.create(hCaptchaProvider, captchaEventsReporter, webViewStarter),
            captchaEventsReporter = captchaEventsReporter,
            webViewStarter = webViewStarter,
            testScope = testScope,
        )
    }

    private class Scenario(
        val activity: FragmentActivity,
        val hCaptchaProvider: FakeHCaptchaProvider,
        val service: HCaptchaService,
        val captchaEventsReporter: FakeCaptchaEventsReporter,
        val webViewStarter: FakeWebViewStarter,
        val testScope: TestScope,
    ) : CoroutineScope by testScope {
        fun ensureAllEventsConsumed() {
            webViewStarter.ensureAllEventsConsumed()
            hCaptchaProvider.ensureAllEventsConsumed()
            captchaEventsReporter.ensureAllEventsConsumed()
        }
    }

    private fun interface ServiceFactory {
        fun create(
            hCaptchaProvider: HCaptchaProvider,
            captchaEventsReporter: CaptchaEventsReporter,
            webViewStarter: WebViewStarter,
        ): HCaptchaService
    }

    companion object {
        private const val TEST_SITE_KEY = "test-site-key"
        private const val TEST_RQ_DATA = "test-rq-data"

        private val DEFAULT_SERVICE_FACTORY = ServiceFactory { provider, reporter, starter ->
            DefaultHCaptchaService(
                hCaptchaProvider = provider,
                captchaEventsReporter = reporter,
                webViewStarter = starter,
                storage = FakeHCaptchaCacheStorage()
            )
        }
    }
}
