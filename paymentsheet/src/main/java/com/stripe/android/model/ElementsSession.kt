package com.stripe.android.model

import com.stripe.android.core.model.StripeModel
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.model.PaymentMethod.Type.Link
import com.stripe.android.paymentsheet.model.MobileSession
import kotlinx.parcelize.Parcelize
import java.util.UUID

private val LinkSupportedFundingSources = setOf("card", "bank_account")

@Parcelize
internal data class ElementsSession(
    val linkSettings: LinkSettings?,
    val externalPaymentMethodData: String?,
    val stripeIntent: StripeIntent,
    val orderedPaymentMethodTypesAndWallets: List<String>,
    val flags: Map<Flag, Boolean>,
    val experimentsData: ExperimentsData?,
    val customer: Customer?,
    val merchantCountry: String?,
    val merchantLogoUrl: String?,
    val cardBrandChoice: CardBrandChoice?,
    val isGooglePayEnabled: Boolean,
    val sessionsError: Throwable? = null,
    val customPaymentMethods: List<CustomPaymentMethod>,
    val elementsSessionId: String,
    private val passiveCaptcha: PassiveCaptchaParams?,
    val elementsSessionConfigId: String?,
    val accountId: String?,
    val merchantId: String?,
    val mobileSession: MobileSession.Session?,
) : StripeModel {

    val linkBrand: LinkBrand
        // Safeguard against the server failing to return brand by defaulting to Link.
        get() = linkSettings?.linkBrand ?: LinkBrand.Link

    val linkPassthroughModeEnabled: Boolean
        get() = linkSettings?.linkPassthroughModeEnabled ?: false

    val linkFlags: Map<String, Boolean>
        get() = linkSettings?.linkFlags ?: emptyMap()

    val disableLinkSignup: Boolean
        get() = linkSettings?.disableLinkSignup ?: false

    val isLinkEnabled: Boolean
        get() {
            val allowsLink = Link.code in stripeIntent.paymentMethodTypes
            val hasValidFundingSource = stripeIntent.linkFundingSources.any { it in LinkSupportedFundingSources }
            return (allowsLink && hasValidFundingSource) || linkPassthroughModeEnabled
        }

    val useAttestationEndpointsForLink: Boolean
        get() = linkSettings?.useAttestationEndpoints ?: false

    val suppressLink2faModal: Boolean
        get() = linkSettings?.suppress2faModal ?: false

    val disableRuxInFlowController: Boolean
        get() = linkSettings?.disableLinkRuxInFlowController ?: false

    val enableLinkInSpm: Boolean
        get() = flags[Flag.ELEMENTS_ENABLE_LINK_SPM] == true

    val allowLinkDefaultOptIn: Boolean
        get() = linkSettings?.linkFlags?.get("link_mobile_disable_default_opt_in") != true

    val linkEnableDisplayableDefaultValuesInEce: Boolean
        get() = linkSettings?.linkEnableDisplayableDefaultValuesInEce ?: false

    val passiveCaptchaParams: PassiveCaptchaParams?
        get() {
            return passiveCaptcha.takeIf {
                flags[Flag.ELEMENTS_ENABLE_PASSIVE_CAPTCHA] == true
            }
        }

    val linkSignUpOptInFeatureEnabled: Boolean
        get() = linkSettings?.linkSignUpOptInFeatureEnabled ?: false

    val linkSignUpOptInInitialValue: Boolean
        get() = linkSettings?.linkSignUpOptInInitialValue ?: false

    val enableAttestationOnIntentConfirmation: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_ATTEST_ON_INTENT_CONFIRMATION] == true

    val enableCardFundFiltering: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_CARD_FUND_FILTERING] == true

    val isTapToAddEnabled: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_ANDROID_TAP_TO_ADD_ENABLED] == true

    val isNfcScanningEnabled: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_ANDROID_NFC_SCANNING_ENABLED] == true

    val preferNfcOverCameraScan: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_ANDROID_PREFER_NFC_OVER_CAMERA_SCAN] == true

    val isLinkInlineSignupWithSavedPaymentMethodsEnabled: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_LINK_INLINE_SIGNUP_WITH_SAVED_PM_ENABLED] == true

    val isStripeCardScanAllowed: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_ALLOW_STRIPECARDSCAN] == true

    val isGoogleCardScanAllowed: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_ALLOW_GOOGLECARDSCAN] ?: true

    val enableMlKitCardScan: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_CARDSCAN_USE_MLKIT] == true

    val disableSsdOcrCardScan: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_CARDSCAN_DISABLE_SSDOCR] == true

    val onBehalfOf: String?
        get() = accountId.takeIf { !it.equals(merchantId) }

    val forceVerticalPaymentMethodLayout: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_FORCE_VERTICAL_PAYMENT_METHOD_LAYOUT] == true

    val shouldUseAutocompleteProxyEndpoints: Boolean
        get() = flags[Flag.OCS_MOBILE_SHOULD_USE_AUTOCOMPLETE_PROXY_ENDPOINTS] == true

    val isAnalyticsToRStripeEnabled: Boolean
        get() = FeatureFlags.sendAnalyticsToR.isEnabled && flags[Flag.OCS_MOBILE_ENABLE_ANALYTICS_TO_R] == true

    // Killswitch: a missing flag means the feature is enabled.
    val isFeaturedInstitutionsEnabled: Boolean
        get() = flags[Flag.ELEMENTS_MOBILE_FEATURED_INSTITUTIONS_KILLSWITCH] != true

    @Parcelize
    data class LinkSettings(
        val linkFundingSources: List<String>,
        val linkPassthroughModeEnabled: Boolean,
        val linkMode: LinkMode?,
        val linkFlags: Map<String, Boolean>,
        val disableLinkSignup: Boolean,
        val linkConsumerIncentive: LinkConsumerIncentive?,
        val useAttestationEndpoints: Boolean,
        val suppress2faModal: Boolean,
        val disableLinkRuxInFlowController: Boolean,
        val linkEnableDisplayableDefaultValuesInEce: Boolean,
        val linkSignUpOptInFeatureEnabled: Boolean,
        val linkSignUpOptInInitialValue: Boolean,
        val linkSupportedPaymentMethodsOnboardingEnabled: List<String>,
        val linkBrand: LinkBrand,
    ) : StripeModel

    @Parcelize
    data class ExperimentsData(
        val arbId: String,
        val experimentAssignments: Map<ExperimentAssignment, String>
    ) : StripeModel

    @Parcelize
    data class CardBrandChoice(
        val eligible: Boolean,
        val preferredNetworks: List<String>,
    ) : StripeModel

    @Parcelize
    sealed interface CustomPaymentMethod : StripeModel {
        val type: String

        @Parcelize
        data class Available(
            override val type: String,
            val displayName: String,
            val logoUrl: String,
        ) : CustomPaymentMethod

        @Parcelize
        data class Unavailable(
            override val type: String,
            val error: String,
        ) : CustomPaymentMethod
    }

    @Parcelize
    data class Customer(
        val paymentMethods: List<PaymentMethod>,
        val defaultPaymentMethod: String?,
        val email: String?,
        val session: Session,
    ) : StripeModel {
        @Parcelize
        data class Session(
            val id: String,
            val liveMode: Boolean,
            val apiKey: String,
            val apiKeyExpiry: Int,
            val customerId: String,
            val components: Components,
        ) : StripeModel

        @Parcelize
        data class Components(
            val mobilePaymentElement: MobilePaymentElement,
            val customerSheet: CustomerSheet,
        ) : StripeModel {
            sealed interface MobilePaymentElement : StripeModel {
                @Parcelize
                data object Disabled : MobilePaymentElement

                @Parcelize
                data class Enabled(
                    val isPaymentMethodSaveEnabled: Boolean,
                    val paymentMethodRemove: PaymentMethodRemoveFeature,
                    val paymentMethodRemoveLast: PaymentMethodRemoveLastFeature,
                    val allowRedisplayOverride: PaymentMethod.AllowRedisplay?,
                    val isPaymentMethodSetAsDefaultEnabled: Boolean,
                ) : MobilePaymentElement {
                    val canRemoveLastPaymentMethod: Boolean
                        get() = paymentMethodRemoveLast.canRemoveLastPaymentMethod
                }
            }

            sealed interface CustomerSheet : StripeModel {
                @Parcelize
                data object Disabled : CustomerSheet

                @Parcelize
                data class Enabled(
                    val paymentMethodRemove: PaymentMethodRemoveFeature,
                    val paymentMethodRemoveLast: PaymentMethodRemoveLastFeature,
                    val isPaymentMethodSyncDefaultEnabled: Boolean,
                ) : CustomerSheet {
                    val canRemoveLastPaymentMethod: Boolean
                        get() = paymentMethodRemoveLast.canRemoveLastPaymentMethod
                }
            }

            enum class PaymentMethodRemoveFeature {
                Enabled,
                Partial,
                Disabled,
            }

            enum class PaymentMethodRemoveLastFeature {
                Enabled,
                Disabled,
                NotProvided;

                val canRemoveLastPaymentMethod: Boolean
                    get() = this == Enabled || this == NotProvided
            }
        }
    }

    /**
     * Flags declared here will be parsed and include in the [ElementsSession] object.
     */
    enum class Flag(val flagValue: String) {
        ELEMENTS_DISABLE_FC_LITE("elements_disable_fc_lite"),
        ELEMENTS_PREFER_FC_LITE("elements_prefer_fc_lite"),
        ELEMENTS_DISABLE_LINK_GLOBAL_HOLDBACK_LOOKUP("elements_disable_link_global_holdback_lookup"),
        ELEMENTS_ENABLE_LINK_SPM("elements_enable_link_spm"),
        ELEMENTS_ENABLE_PASSIVE_CAPTCHA("elements_enable_passive_captcha"),
        ELEMENTS_MOBILE_FORCE_SETUP_FUTURE_USE_BEHAVIOR_AND_NEW_MANDATE_TEXT(
            "elements_mobile_force_setup_future_use_behavior_and_new_mandate_text"
        ),
        ELEMENTS_MOBILE_ATTEST_ON_INTENT_CONFIRMATION("elements_mobile_attest_on_intent_confirmation"),
        ELEMENTS_MOBILE_CARD_FUND_FILTERING("elements_mobile_card_funding_filtering"),
        ELEMENTS_MOBILE_ANDROID_TAP_TO_ADD_ENABLED("elements_mobile_android_tap_to_add_enabled"),
        ELEMENTS_MOBILE_ANDROID_NFC_SCANNING_ENABLED("elements_mobile_android_nfc_scanning_enabled"),
        ELEMENTS_MOBILE_ANDROID_PREFER_NFC_OVER_CAMERA_SCAN(
            "elements_mobile_android_prefer_nfc_over_camera_scan"
        ),
        ELEMENTS_MOBILE_LINK_INLINE_SIGNUP_WITH_SAVED_PM_ENABLED(
            "elements_mobile_link_inline_signup_with_saved_pm_enabled"
        ),
        ELEMENTS_MOBILE_ALLOW_STRIPECARDSCAN("elements_mobile_allow_stripecardscan"),
        ELEMENTS_MOBILE_ALLOW_GOOGLECARDSCAN("elements_mobile_allow_googlecardscan"),
        ELEMENTS_MOBILE_CARDSCAN_USE_MLKIT("elements_mobile_cardscan_use_mlkit"),
        ELEMENTS_MOBILE_CARDSCAN_DISABLE_SSDOCR("elements_mobile_cardscan_disable_ssdocr"),
        ELEMENTS_MOBILE_FORCE_VERTICAL_PAYMENT_METHOD_LAYOUT(
            "elements_mobile_force_vertical_payment_method_layout"
        ),
        OCS_MOBILE_SHOULD_USE_AUTOCOMPLETE_PROXY_ENDPOINTS(
            "ocs_mobile_should_use_autocomplete_proxy_endpoints"
        ),
        ELEMENTS_MOBILE_FEATURED_INSTITUTIONS_KILLSWITCH(
            "elements_mobile_featured_institutions_killswitch"
        ),
        OCS_MOBILE_ENABLE_ANALYTICS_TO_R("ocs_mobile_enable_analytics_to_r"),
    }

    /**
     * Experiments declared here will be parsed and include in the [ElementsSession] object.
     */
    enum class ExperimentAssignment(val experimentValue: String) {
        LINK_GLOBAL_HOLD_BACK("link_global_holdback"),
        LINK_GLOBAL_HOLD_BACK_AA("link_global_holdback_aa"),
        LINK_AB_TEST("link_ab_test"),
        OCS_MOBILE_NFC_SCANNING_FEATURE_HOLDBACK("ocs_mobile_nfc_scanning_feature_holdback"),
        OCS_MOBILE_PAYMENT_METHOD_MESSAGING_PROMOTIONS("ocs_mobile_payment_method_messaging_promotions"),
        OCS_MOBILE_REMOVE_PRIMARY_BUTTON_PADLOCK("ocs_mobile_remove_primary_button_padlock"),
        OCS_MOBILE_PRESELECT_LINK("ocs_mobile_preselect_link"),
        OCS_MOBILE_EMBEDDED_LINK_INLINE_OTP("ocs_mobile_embedded_link_inline_otp"),
        CONNECTIONS_FC_LITE_VS_NATIVE("connections_fc_lite_vs_native"),
        CONNECTIONS_FC_LITE_VS_NATIVE_AA("connections_fc_lite_vs_native_aa"),
    }

    companion object {
        fun createFromFallback(
            stripeIntent: StripeIntent,
            sessionsError: Throwable?,
            elementsSessionId: String = UUID.randomUUID().toString(),
        ): ElementsSession {
            return ElementsSession(
                linkSettings = null,
                externalPaymentMethodData = null,
                flags = emptyMap(),
                stripeIntent = stripeIntent,
                orderedPaymentMethodTypesAndWallets = stripeIntent.paymentMethodTypes,
                experimentsData = null,
                customer = null,
                customPaymentMethods = listOf(),
                merchantCountry = null,
                merchantLogoUrl = null,
                cardBrandChoice = null,
                isGooglePayEnabled = true,
                sessionsError = sessionsError,
                elementsSessionId = elementsSessionId,
                passiveCaptcha = null,
                elementsSessionConfigId = null,
                accountId = null,
                merchantId = null,
                mobileSession = null,
            )
        }
    }
}
