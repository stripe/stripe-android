package com.stripe.hcaptcha

import android.content.Context
import android.util.AndroidRuntimeException
import androidx.annotation.RestrictTo
import com.stripe.hcaptcha.config.HCaptchaConfig
import com.stripe.hcaptcha.config.HCaptchaInternalConfig
import com.stripe.hcaptcha.config.HCaptchaSize
import com.stripe.hcaptcha.task.Task
import com.stripe.hcaptcha.webview.HCaptchaHeadlessWebView

/**
 * hCaptcha client which allows invoking of challenge completion and listening for the result.
 *
 * <pre>
 * Usage example:
 * 1. Get a client either using the site key or customize by passing a config:
 * client = HCaptcha.getClient(this).verifyWithHCaptcha(YOUR_API_SITE_KEY)
 * client = HCaptcha.getClient(this).verifyWithHCaptcha([com.stripe.hcaptcha.config.HCaptchaConfig])
 *
 * // Improve cold start by setting up the hCaptcha client
 * client = HCaptcha.getClient(this).setup([com.stripe.hcaptcha.config.HCaptchaConfig])
 * // ui rendering...
 * // user form fill up...
 * // ready for human verification
 * client.verifyWithHCaptcha();
 * 2. Listen for the result and error events:
 *
 * client.addOnSuccessListener(new OnSuccessListener&lt;HCaptchaTokenResponse&gt;() {
 * @Override
 * public void onSuccess(HCaptchaTokenResponse response) {
 * String userResponseToken = response.getTokenResult();
 * Log.d(TAG, "hCaptcha token: " + userResponseToken);
 * // Validate the user response token using the hCAPTCHA siteverify API
 * }
 * })
 * .addOnFailureListener(new OnFailureListener() {
 * @Override
 * public void onFailure(HCaptchaException e) {
 * Log.d(TAG, "hCaptcha failed: " + e.getMessage() + "(" + e.getStatusCode() + ")");
 * }
 * });
 * </pre>
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface IHCaptcha {

    /**
     * Constructs a new client which runs the challenge in a headless WebView
     *
     * The WebView is never attached to a window, so [context] does not need to be an activity.
     *
     * @param context The Context used to create the WebView
     * @param config Config to customize: size, theme, locale, endpoint, rqdata, etc.
     * @return new [HCaptcha] object
     */
    fun setup(
        context: Context,
        config: HCaptchaConfig
    ): HCaptcha?

    /**
     * Starts a passive captcha challenge using the configuration passed in setup.
     *
     * @param context Any Context; the headless WebView is never attached to a window
     * @return [HCaptcha]
     */
    fun verifyWithHCaptcha(context: Context): HCaptcha?

    /**
     * Force stop verification and release resources.
     */
    fun reset()
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class HCaptcha private constructor(
    private val internalConfig: HCaptchaInternalConfig,
) : Task<HCaptchaTokenResponse>(), IHCaptcha {
    private var captchaVerifier: IHCaptchaVerifier? = null

    override fun setup(context: Context, config: HCaptchaConfig): HCaptcha {
        val listener = HCaptchaStateListener(
            onOpen = { captchaOpened() },
            onSuccess = { token ->
                scheduleCaptchaExpired(config.tokenExpiration)
                setResult(HCaptchaTokenResponse(token, handler))
            },
            onFailure = { exception -> setException(exception) }
        )

        try {
            // The challenge always runs headless, so force the invisible size to avoid behavior collision
            captchaVerifier = HCaptchaHeadlessWebView(
                context = context,
                config = config.copy(size = HCaptchaSize.INVISIBLE),
                internalConfig = internalConfig,
                listener = listener
            )
        } catch (e: AndroidRuntimeException) {
            listener.onFailure(HCaptchaException(HCaptchaError.ERROR))
        }
        return this
    }

    override fun verifyWithHCaptcha(context: Context): HCaptcha? {
        val captchaVerifier = captchaVerifier
            ?: // Cold start at verification time.
            throw IllegalStateException("verifyWithHCaptcha must not be called before setup.")
        handler.removeCallbacksAndMessages(null)
        captchaVerifier.startVerification(context)
        return this
    }

    override fun reset() {
        removeAllListeners()
        captchaVerifier?.let {
            it.reset()
            captchaVerifier = null
        }
    }

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    companion object {
        /**
         * Constructs a new client which runs the challenge in a headless WebView
         *
         * @return new [HCaptcha] object
         */
        fun getClient(
            internalConfig: HCaptchaInternalConfig = HCaptchaInternalConfig()
        ): HCaptcha {
            return HCaptcha(internalConfig)
        }
    }
}
