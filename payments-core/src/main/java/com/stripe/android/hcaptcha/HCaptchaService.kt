package com.stripe.android.hcaptcha

import android.content.Context
import androidx.annotation.RestrictTo
import androidx.fragment.app.FragmentActivity

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface HCaptchaService {
    suspend fun warmUp(
        activity: FragmentActivity,
        siteKey: String,
        rqData: String?,
    )

    suspend fun performPassiveHCaptcha(
        activity: FragmentActivity,
        siteKey: String,
        rqData: String?,
        tokenTimeoutSeconds: Int?
    ): Result

    /**
     * Mints a passive token for one request. Never reads or writes the cache used by [warmUp] and
     * [performPassiveHCaptcha], so it cannot take confirm's warmed token.
     *
     * Applies the same six-second limit as [performPassiveHCaptcha] and returns [Result.Failure] on timeout.
     *
     * Shares the passive captcha analytics events with [warmUp] (init, execute, success or error, and their
     * duration). The attach event reports latency, that the cache was skipped, and whether the mint timed out.
     *
     * Runs in a WebView that is never attached to a window, so [context] does not need to be an activity.
     * Must be called on the main thread.
     */
    suspend fun mintUncached(
        context: Context,
        siteKey: String,
        rqData: String?
    ): Result

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    sealed interface Result {
        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        data class Success(val token: String) : Result

        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        data class Failure(val error: Throwable) : Result
    }
}
