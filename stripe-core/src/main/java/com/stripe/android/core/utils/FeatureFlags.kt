package com.stripe.android.core.utils

import androidx.annotation.RestrictTo
import com.stripe.android.core.BuildConfig

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
object FeatureFlags {
    // Add any feature flags here
    val paymentSheetUsesSheetActivity = FeatureFlag("PaymentSheet uses Sheet Activity")
    val nativeLinkEnabled = FeatureFlag("Native Link")
    val nativeLinkAttestationEnabled = FeatureFlag("Native Link Attestation")
    val instantDebitsIncentives = FeatureFlag("Instant Bank Payments Incentives")
    val financialConnectionsFullSdkUnavailable = FeatureFlag("FC Full SDK Unavailable")
    val forceEnableNativeFinancialConnections = FeatureFlag("Force enable FC Native")
    val showInlineOtpInWalletButtons = FeatureFlag("Show Inline Signup in Wallet Buttons")
    val forceEnableLinkPaymentSelectionHint = FeatureFlag("Link: Force enable payment selection hint")
    val forceLinkWebAuth = FeatureFlag("Link: Force web auth")
    val forceOnelink = FeatureFlag("Link: Force Onelink brand")
    val forceOnelinkConsumer = FeatureFlag("Link: Force Onelink consumer")
    val embeddedInlineLinkOtp = FeatureFlag("Link: Embedded inline OTP")
    val embeddedInlineLinkOtpForceDialog = FeatureFlag("Link: Embedded inline OTP force dialog")
    val enableKlarnaFormRemoval = FeatureFlag("Remove forms from Klarna")
    val disableNfcScanning = FeatureFlag("Disable NFC Scanning")
    val inlineCardScan = FeatureFlag("Inline card scanning")
    val disableNfcScanningSecurity = FeatureFlag("Disable NFC Scanning Security")
    val disablePassiveCaptchaWarmup = FeatureFlag("Disable Passive Captcha Warm-Up")
    val forceTapToAddWithTerminal = FeatureFlag("Tap to Add: Force Terminal integration to be available")
    val serverPaymentMethodAvailabilityEnabled = FeatureFlag("Enable mobile_session sidecar")
    val sendAnalyticsToR = FeatureFlag("Send analytics to r.stripe.com")
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class FeatureFlag(
    val name: String,
) {

    private var overrideEnabledValue: Boolean? = null

    val isEnabled: Boolean
        get() = if (BuildConfig.DEBUG) {
            overrideEnabledValue ?: false
        } else {
            false
        }

    val value: Flag
        get() {
            if (BuildConfig.DEBUG.not()) {
                return Flag.NotSet
            }
            return when (overrideEnabledValue) {
                true -> Flag.Enabled
                false -> Flag.Disabled
                null -> Flag.NotSet
            }
        }

    fun setEnabled(isEnabled: Boolean) {
        overrideEnabledValue = isEnabled
    }

    fun reset() {
        overrideEnabledValue = null
    }

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    sealed interface Flag {
        data object Enabled : Flag
        data object Disabled : Flag
        data object NotSet : Flag
    }
}
