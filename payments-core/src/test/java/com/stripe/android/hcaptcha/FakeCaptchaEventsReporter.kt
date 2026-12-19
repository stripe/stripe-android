package com.stripe.android.hcaptcha

import app.cash.turbine.Turbine
import com.stripe.android.hcaptcha.analytics.CaptchaEventsReporter

internal class FakeCaptchaEventsReporter : CaptchaEventsReporter {
    private val calls = Turbine<Call>()

    override fun init(siteKey: String) {
        calls.add(Call.Init(siteKey))
    }

    override fun execute(siteKey: String) {
        calls.add(Call.Execute(siteKey))
    }

    override fun success(siteKey: String) {
        calls.add(Call.Success(siteKey))
    }

    override fun error(error: Throwable?, siteKey: String) {
        calls.add(Call.Error(error, siteKey))
    }

    override fun attachStart() {
        calls.add(Call.AttachStart)
    }

    override fun attachEnd(
        siteKey: String,
        isReady: Boolean,
        cacheSkipped: Boolean,
        timedOut: Boolean,
    ) {
        calls.add(Call.AttachEnd(isReady, siteKey, cacheSkipped, timedOut))
    }

    suspend fun awaitCall(): Call = calls.awaitItem()

    fun ensureAllEventsConsumed() {
        calls.ensureAllEventsConsumed()
    }

    sealed interface Call {
        val siteKey: String

        data class Init(override val siteKey: String) : Call

        data class Execute(override val siteKey: String) : Call

        data class Success(override val siteKey: String) : Call

        data class Error(val error: Throwable?, override val siteKey: String) : Call

        data object AttachStart : Call {
            override val siteKey: String
                get() = ""
        }

        data class AttachEnd(
            val isReady: Boolean,
            override val siteKey: String,
            val cacheSkipped: Boolean = false,
            val timedOut: Boolean = false,
        ) : Call
    }
}
