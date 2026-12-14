package com.stripe.android.hcaptcha

import android.os.Handler
import app.cash.turbine.Turbine
import com.stripe.hcaptcha.HCaptcha
import com.stripe.hcaptcha.HCaptchaException
import com.stripe.hcaptcha.HCaptchaTokenResponse
import com.stripe.hcaptcha.task.OnFailureListener
import com.stripe.hcaptcha.task.OnSuccessListener
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

internal class FakeHCaptchaProvider : HCaptchaProvider {
    var hCaptchaHandler: HCaptchaHandler = HCaptchaHandler {}
    private val calls = Turbine<HCaptcha>()

    override fun get(): HCaptcha {
        val hCaptcha = mock<HCaptcha>()
        hCaptchaHandler.handle(hCaptcha)
        calls.add(hCaptcha)
        return hCaptcha
    }

    suspend fun awaitCall(): HCaptcha {
        return calls.awaitItem()
    }

    fun ensureAllEventsConsumed() = calls.ensureAllEventsConsumed()

    fun interface HCaptchaHandler {
        fun handle(hCaptcha: HCaptcha)
    }
}

private object SetupHCaptchaChaining : FakeHCaptchaProvider.HCaptchaHandler {
    override fun handle(hCaptcha: HCaptcha) {
        whenever(hCaptcha.addOnSuccessListener(any())).doReturn(hCaptcha)
        whenever(hCaptcha.addOnFailureListener(any())).doReturn(hCaptcha)
        whenever(hCaptcha.setup(any(), any())).doReturn(hCaptcha)
    }
}

internal class SetupSuccessfulHCaptcha(
    private val token: String = "token"
) : FakeHCaptchaProvider.HCaptchaHandler {
    override fun handle(hCaptcha: HCaptcha) {
        SetupHCaptchaChaining.handle(hCaptcha)

        whenever(hCaptcha.verifyWithHCaptcha(any())).then {
            val successCaptor = argumentCaptor<OnSuccessListener<HCaptchaTokenResponse>>()
            verify(hCaptcha).addOnSuccessListener(successCaptor.capture())
            successCaptor.firstValue.onSuccess(createHCaptchaTokenResponse(token))
            hCaptcha
        }
    }

    private fun createHCaptchaTokenResponse(token: String): HCaptchaTokenResponse {
        return HCaptchaTokenResponse(token, mock<Handler>())
    }
}

internal object SetupHangingHCaptcha : FakeHCaptchaProvider.HCaptchaHandler {
    override fun handle(hCaptcha: HCaptcha) {
        SetupHCaptchaChaining.handle(hCaptcha)

        whenever(hCaptcha.verifyWithHCaptcha(any())).doReturn(hCaptcha)
    }
}

internal class SetupExceptionDuringSetup(
    private val exception: Throwable
) : FakeHCaptchaProvider.HCaptchaHandler {
    override fun handle(hCaptcha: HCaptcha) {
        whenever(hCaptcha.addOnSuccessListener(any())).doReturn(hCaptcha)
        whenever(hCaptcha.addOnFailureListener(any())).doReturn(hCaptcha)
        whenever(hCaptcha.setup(any(), any())).thenThrow(exception)
    }
}

internal class SetupFailedHCaptcha(
    private val exception: HCaptchaException
) : FakeHCaptchaProvider.HCaptchaHandler {
    override fun handle(hCaptcha: HCaptcha) {
        SetupHCaptchaChaining.handle(hCaptcha)

        whenever(hCaptcha.verifyWithHCaptcha(any())).then {
            val failureCaptor = argumentCaptor<OnFailureListener>()
            verify(hCaptcha).addOnFailureListener(failureCaptor.capture())
            failureCaptor.firstValue.onFailure(exception)
            hCaptcha
        }
    }
}
