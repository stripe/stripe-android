package com.stripe.android.model.parsers

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.model.StripeJsonUtils
import com.stripe.android.core.model.parsers.ModelJsonParser
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.isInstanceOf
import com.stripe.android.model.CardBrand
import com.stripe.android.model.DeferredIntentParams
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.ElementsSessionFixtures
import com.stripe.android.model.ElementsSessionFixtures.PAYMENT_METHODS_WITH_LINK_DETAILS
import com.stripe.android.model.ElementsSessionFixtures.createPaymentIntentWithCustomerSession
import com.stripe.android.model.ElementsSessionFixtures.createWithCustomPaymentMethods
import com.stripe.android.model.ElementsSessionParams
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.LinkConsumerIncentive
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.SetupIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.FeatureFlagTestRule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class ElementsSessionJsonParserTest {

    private val errorReporter = FakeErrorReporter()

    @After
    fun tearDown() {
        errorReporter.ensureAllEventsConsumed()
    }

    @get:Rule
    val incentivesFeatureFlagRule = FeatureFlagTestRule(
        featureFlag = FeatureFlags.instantDebitsIncentives,
        isEnabled = false,
    )

    @Test
    fun parsePaymentIntent_shouldCreateObjectWithOrderedPaymentMethods() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON
        )
        val orderedPaymentMethods =
            ModelJsonParser.jsonArrayToList(
                ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON
                    .optJSONObject("payment_method_preference")!!
                    .optJSONArray("ordered_payment_method_types")
            )

        assertThat(elementsSession?.stripeIntent?.id)
            .isEqualTo("pi_3JTDhYIyGgrkZxL71IDUGKps")
        assertThat(elementsSession?.stripeIntent?.paymentMethodTypes)
            .containsExactlyElementsIn(orderedPaymentMethods)
            .inOrder()
        assertThat(elementsSession?.linkSettings?.linkPassthroughModeEnabled).isFalse()
    }

    @Test
    fun `parses merchant country`() {
        assertThat(parseMerchantCountry { put("merchant_country", "BR") }).isEqualTo("BR")
    }

    @Test
    fun `missing merchant country is null`() {
        assertThat(parseMerchantCountry { remove("merchant_country") }).isNull()
    }

    @Test
    fun `JSON null merchant country is null`() {
        assertThat(parseMerchantCountry { put("merchant_country", JSONObject.NULL) }).isNull()
    }

    @Test
    fun `blank merchant country is null`() {
        assertThat(parseMerchantCountry { put("merchant_country", "") }).isNull()
    }

    @Test
    fun parseSetupIntent_shouldCreateObjectWithOrderedPaymentMethods() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.SetupIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_SETUP_INTENT_JSON
        )
        val orderedPaymentMethods =
            ModelJsonParser.jsonArrayToList(
                ElementsSessionFixtures.EXPANDED_SETUP_INTENT_JSON
                    .optJSONObject("payment_method_preference")!!
                    .optJSONArray("ordered_payment_method_types")
            )

        assertThat(elementsSession?.stripeIntent?.id)
            .isEqualTo("seti_1JTDqGIyGgrkZxL7reCXkpr5")
        assertThat(elementsSession?.stripeIntent?.paymentMethodTypes)
            .containsExactlyElementsIn(orderedPaymentMethods)
            .inOrder()
    }

    @Test
    fun parsePaymentIntent_shouldCreateObjectLinkFundingSources() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_LINK_FUNDING_SOURCES_JSON
        )!!

        assertThat(elementsSession.stripeIntent.linkFundingSources)
            .containsExactly("card", "bank_account")
        assertThat(elementsSession.linkSettings?.linkPassthroughModeEnabled).isTrue()
    }

    @Test
    fun parsePaymentIntent_shouldCreateMapLinkFlags() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_LINK_FUNDING_SOURCES_JSON
        )!!

        assertThat(elementsSession.linkSettings?.linkFlags).containsExactlyEntriesIn(
            mapOf(
                "link_authenticated_change_event_enabled" to false,
                "link_bank_incentives_enabled" to false,
                "link_bank_onboarding_enabled" to false,
                "link_email_verification_login_enabled" to false,
                "link_financial_incentives_experiment_enabled" to false,
                "link_local_storage_login_enabled" to true,
                "link_only_for_payment_method_types_enabled" to false,
                "link_passthrough_mode_enabled" to true,
            )
        )
        assertThat(elementsSession.linkSettings?.linkPassthroughModeEnabled).isTrue()
    }

    @Test
    fun parsePaymentIntent_shouldDisableLinkSignUp() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_SETUP_INTENT_WITH_LINK_SIGNUP_DISABLED_JSON
        )!!

        assertThat(elementsSession.linkSettings?.disableLinkSignup).isTrue()
    }

    @Test
    fun parsePaymentIntent_shouldSetDisableLinkSignUpToFalse() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_SETUP_INTENT_WITH_LINK_SIGNUP_DISABLED_FLAG_FALSE_JSON
        )!!

        assertThat(elementsSession.linkSettings?.disableLinkSignup).isFalse()
    }

    @Test
    fun `link_brand is parsed as Link`() {
        val elementsSession = parseElementsSession(createElementsSessionWithLinkBrand("link"))
        assertThat(elementsSession?.linkSettings?.linkBrand).isEqualTo(LinkBrand.Link)
    }

    @Test
    fun `link_brand is parsed as Onelink`() {
        val elementsSession = parseElementsSession(createElementsSessionWithLinkBrand("onelink"))
        assertThat(elementsSession?.linkSettings?.linkBrand).isEqualTo(LinkBrand.Onelink)
    }

    @Test
    fun `unknown link_brand defaults to Link`() {
        val elementsSession = parseElementsSession(createElementsSessionWithLinkBrand("some_future_brand"))
        assertThat(elementsSession?.linkSettings?.linkBrand).isEqualTo(LinkBrand.Link)
    }

    @Test
    fun `missing link_brand defaults to Link`() {
        val elementsSession = parseElementsSession(createElementsSessionWithLinkBrand(linkBrand = null))
        assertThat(elementsSession?.linkSettings?.linkBrand).isEqualTo(LinkBrand.Link)
    }

    @Test
    fun parseSetupIntent_shouldCreateObjectLinkFundingSources() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.SetupIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_SETUP_INTENT_WITH_LINK_FUNDING_SOURCES_JSON
        )!!

        assertThat(elementsSession.stripeIntent.linkFundingSources)
            .containsExactly("card", "bank_account")
        assertThat(elementsSession.linkSettings?.linkPassthroughModeEnabled).isFalse()
    }

    @Test
    fun parseIntentWithOcsMobileExperiment_setsExperimentDataCorrectly() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_EXPERIMENTS_DATA_JSON
        )!!

        assertThat(elementsSession.experimentsData).isNotNull()
        assertThat(elementsSession.experimentsData?.arbId).isEqualTo("232dd033-0b45-4456-b834-ecdcb02ab1fb")
    }

    @Test
    fun `parses primary button padlock experiment assignment`() {
        val variant = "arbitrary_assignment"
        val json = JSONObject(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON.toString()).put(
            "experiments_data",
            JSONObject().put("arb_id", "arb_123").put(
                "experiment_assignments",
                JSONObject().put("ocs_mobile_remove_primary_button_padlock", variant),
            ),
        )
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID,
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(json)

        assertThat(elementsSession?.experimentsData?.arbId).isEqualTo("arb_123")
        assertThat(elementsSession?.experimentsData?.experimentAssignments).containsExactly(
            ElementsSession.ExperimentAssignment.OCS_MOBILE_REMOVE_PRIMARY_BUTTON_PADLOCK, variant,
        )
    }

    @Test
    fun `parses Link preselection experiment assignment`() {
        val variant = "arbitrary_assignment"
        val json = JSONObject(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON.toString()).put(
            "experiments_data",
            JSONObject().put("arb_id", "arb_123").put(
                "experiment_assignments",
                JSONObject().put("ocs_mobile_preselect_link", variant),
            ),
        )
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID,
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(json)

        assertThat(elementsSession?.experimentsData?.arbId).isEqualTo("arb_123")
        assertThat(elementsSession?.experimentsData?.experimentAssignments).containsExactly(
            ElementsSession.ExperimentAssignment.OCS_MOBILE_PRESELECT_LINK, variant,
        )
    }

    @Test
    fun `parses embedded inline Link OTP experiment assignment`() {
        val json = JSONObject(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON.toString()).put(
            "experiments_data",
            JSONObject().put("arb_id", "arb_123").put(
                "experiment_assignments",
                JSONObject().put("ocs_mobile_embedded_link_inline_otp", "treatment"),
            ),
        )
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID,
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(json)

        assertThat(elementsSession?.experimentsData?.experimentAssignments).containsExactly(
            ElementsSession.ExperimentAssignment.OCS_MOBILE_EMBEDDED_LINK_INLINE_OTP, "treatment",
        )
    }

    @Test
    fun `Test ordered payment methods returned in PI payment_method_type variable`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            JSONObject(
                ElementsSessionFixtures.PI_WITH_CARD_AFTERPAY_AU_BECS
            )
        )
        assertThat(parsedData?.stripeIntent?.paymentMethodTypes).isEqualTo(
            listOf(
                "au_becs_debit",
                "afterpay_clearpay",
                "card"
            )
        )
    }

    @Test
    fun `Test ordered payment methods not required in response`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            JSONObject(
                ElementsSessionFixtures.PI_WITH_CARD_AFTERPAY_AU_BECS_NO_ORDERED_LPMS
            )
        )
        // This is the order in the original payment intent
        assertThat(parsedData?.stripeIntent?.paymentMethodTypes).isEqualTo(
            listOf(
                "card",
                "afterpay_clearpay",
                "au_becs_debit"
            )
        )
    }

    @Test
    fun `Test ordered payment methods is not required`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            JSONObject(
                """
                    {
                      "payment_method_preference": {
                         "object": "payment_method_preference",
                         "payment_intent": {
                         }
                      }
                    }
                """.trimIndent()
            )
        )
        assertThat(parsedData?.stripeIntent).isNull()
    }

    @Test
    fun `Test fail to parse the payment intent`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            JSONObject(
                """
                    {
                      "payment_method_preference": {
                         "object": "payment_method_preference",
                         "payment_intent": {
                         }
                      }
                    }
                """.trimIndent()
            )
        )
        assertThat(parsedData?.stripeIntent).isNull()
    }

    @Test
    fun `Test fail to find the payment intent`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            JSONObject(
                """
                    {
                      "payment_method_preference": {
                         "object": "payment_method_preference"
                      }
                    }
                """.trimIndent()
            )
        )
        assertThat(parsedData?.stripeIntent).isNull()
    }

    @Test
    fun `Test PI with country code`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON
        )

        val countryCode = when (val intent = parsedData?.stripeIntent) {
            is PaymentIntent -> intent.countryCode
            is SetupIntent -> intent.countryCode
            null -> null
        }

        assertThat(countryCode).isEqualTo("US")
    }

    @Test
    fun `Test SI with country code`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.SetupIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_SETUP_INTENT_JSON
        )

        val countryCode = when (val intent = parsedData?.stripeIntent) {
            is PaymentIntent -> intent.countryCode
            is SetupIntent -> intent.countryCode
            null -> null
        }

        assertThat(countryCode).isEqualTo("US")
    }

    @Test
    fun `Test omitted setup intent`() {
        val parsedData = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON
        )

        assertThat(
            runCatching {
                UUID.fromString(parsedData?.elementsSessionId)
            }.isSuccess
        ).isTrue()
    }

    @Test
    fun `Test deferred PaymentIntent`() {
        val pmoMap = mapOf(
            "card" to mapOf(
                "setup_future_usage" to "off_session"
            ),
            "affirm" to mapOf(
                "setup_future_usage" to "none"
            )
        )
        val data = ElementsSessionJsonParser(
            ElementsSessionParams.DeferredIntentType(
                mobileSessionConfig = null,
                deferredIntentParams = DeferredIntentParams(
                    mode = DeferredIntentParams.Mode.Payment(
                        amount = 2000,
                        currency = "usd",
                        captureMethod = PaymentIntent.CaptureMethod.Automatic,
                        setupFutureUsage = null,
                        paymentMethodOptionsJsonString = StripeJsonUtils.mapToJsonObject(pmoMap).toString()
                    ),
                    paymentMethodTypes = emptyList(),
                    allowedPaymentMethodTypes = emptyList(),
                    excludedPaymentMethodTypes = emptyList(),
                    paymentMethodConfigurationId = null,
                    onBehalfOf = null,
                    paymentMethodCreationManual = null,
                ),
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
            timeProvider = { 1 }
        ).parse(
            ElementsSessionFixtures.DEFERRED_INTENT_JSON
        )

        val deferredIntent = data?.stripeIntent

        assertThat(data?.elementsSessionId).isEqualTo("elements_session_1t6ejApXCS5")
        assertThat(deferredIntent).isNotNull()
        assertThat(deferredIntent).isEqualTo(
            PaymentIntent(
                id = "elements_session_1t6ejApXCS5",
                clientSecret = null,
                amount = 2000L,
                currency = "usd",
                captureMethod = PaymentIntent.CaptureMethod.Automatic,
                countryCode = "CA",
                created = 1,
                isLiveMode = false,
                setupFutureUsage = null,
                unactivatedPaymentMethods = listOf(),
                paymentMethodTypes = listOf("card", "link", "cashapp"),
                linkFundingSources = listOf("card"),
                paymentMethodOptionsJsonString = "{\"affirm\":{\"setup_future_usage\":\"none\"}," +
                    "\"card\":{\"setup_future_usage\":\"off_session\"}}"
            )
        )
    }

    @Test
    fun `Test deferred SetupIntent`() {
        val data = ElementsSessionJsonParser(
            ElementsSessionParams.DeferredIntentType(
                mobileSessionConfig = null,
                deferredIntentParams = DeferredIntentParams(
                    mode = DeferredIntentParams.Mode.Setup(
                        currency = "usd",
                        setupFutureUsage = StripeIntent.Usage.OffSession,
                    ),
                    paymentMethodTypes = emptyList(),
                    allowedPaymentMethodTypes = emptyList(),
                    excludedPaymentMethodTypes = emptyList(),
                    paymentMethodConfigurationId = null,
                    onBehalfOf = null,
                    paymentMethodCreationManual = null,
                ),
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
            timeProvider = { 1 }
        ).parse(
            ElementsSessionFixtures.DEFERRED_INTENT_JSON
        )

        val deferredIntent = data?.stripeIntent

        assertThat(deferredIntent).isNotNull()
        assertThat(deferredIntent).isEqualTo(
            SetupIntent(
                id = "elements_session_1t6ejApXCS5",
                clientSecret = null,
                cancellationReason = null,
                description = null,
                nextActionData = null,
                paymentMethodId = null,
                paymentMethod = null,
                status = null,
                countryCode = "CA",
                created = 1,
                isLiveMode = false,
                usage = StripeIntent.Usage.OffSession,
                unactivatedPaymentMethods = listOf(),
                paymentMethodTypes = listOf("card", "link", "cashapp"),
                linkFundingSources = listOf("card")
            )
        )
    }

    @Test
    fun `Is eligible for CBC if response says so`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON_WITH_CBC_ELIGIBLE
        val session = parser.parse(intent)

        assertThat(session?.cardBrandChoice?.eligible).isTrue()
        assertThat(session?.cardBrandChoice?.preferredNetworks).isEqualTo(listOf("cartes_bancaires"))
    }

    @Test
    fun `Is not eligible for CBC if response says so`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON_WITH_CBC_NOT_ELIGIBLE
        val session = parser.parse(intent)

        assertThat(session?.cardBrandChoice?.eligible).isFalse()
        assertThat(session?.cardBrandChoice?.preferredNetworks).isEqualTo(listOf("cartes_bancaires"))
    }

    @Test
    fun `Is card brand choice is null if no info in the response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON
        val session = parser.parse(intent)

        assertThat(session?.cardBrandChoice).isNull()
    }

    @Test
    fun `Preferred networks is empty if not passed through response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.SetupIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = ElementsSessionFixtures.EXPANDED_SETUP_INTENT_JSON_WITH_CBC_ELIGIBLE_BUT_NO_NETWORKS
        val session = parser.parse(intent)

        assertThat(session?.cardBrandChoice?.eligible).isTrue()
        assertThat(session?.cardBrandChoice?.preferredNetworks).isEmpty()
    }

    @Test
    fun `ElementsSesssion has no external payment methods when they are not included in response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = listOf("external_venmo"),
                customPaymentMethods = listOf(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON
        val session = parser.parse(intent)

        assertThat(session?.externalPaymentMethodData).isNull()
    }

    @Test
    fun `ElementsSession has external payment methods when they are included in response`() {
        val venmo = "external_venmo"
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = listOf(venmo),
                customPaymentMethods = listOf(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = ElementsSessionFixtures.PAYMENT_INTENT_WITH_EXTERNAL_VENMO_JSON
        val session = parser.parse(intent)

        assertThat(session?.externalPaymentMethodData).contains(venmo)
    }

    @Test
    fun `ElementsSession has ordered payment method types and wallets when in response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = JSONObject(ElementsSessionFixtures.PI_WITH_CARD_AFTERPAY_AU_BECS)
        val session = parser.parse(intent)

        assertThat(session?.orderedPaymentMethodTypesAndWallets).containsExactly(
            "card",
            "apple_pay",
            "google_pay",
            "afterpay_clearpay",
            "au_becs_debit",
        )
    }

    @Test
    fun `ElementsSession has custom payment methods when they are included in response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = listOf(),
                customPaymentMethods = listOf("cpmt_123", "cpmt_456"),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createWithCustomPaymentMethods(
            """
                [
                    {
                        "type": "cpmt_123",
                        "display_name": "CPM #1",
                        "logo_url": "https://image1"
                    },
                    {
                        "type": "cpmt_456",
                        "display_name": "CPM #2",
                        "logo_url": "https://image2"
                    }
                ]
            """.trimIndent()
        )

        val session = parser.parse(intent)

        assertThat(session?.customPaymentMethods).containsExactly(
            ElementsSession.CustomPaymentMethod.Available(
                type = "cpmt_123",
                displayName = "CPM #1",
                logoUrl = "https://image1",
            ),
            ElementsSession.CustomPaymentMethod.Available(
                type = "cpmt_456",
                displayName = "CPM #2",
                logoUrl = "https://image2",
            ),
        )
    }

    @Test
    fun `ElementsSession has no custom payment methods when they are not included in response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = listOf(),
                customPaymentMethods = listOf(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createWithCustomPaymentMethods(customPaymentMethodData = "null")

        val session = parser.parse(intent)

        assertThat(session?.customPaymentMethods).isEmpty()
    }

    @Test
    fun `ElementsSession has expected customer session information in the response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession()
        val elementsSession = parser.parse(intent)

        assertThat(elementsSession?.customer).isEqualTo(
            ElementsSession.Customer(
                email = null,
                session = ElementsSession.Customer.Session(
                    id = "cuss_123",
                    apiKey = "ek_test_1234",
                    apiKeyExpiry = 1713890664,
                    customerId = "cus_1",
                    liveMode = false,
                    components = ElementsSession.Customer.Components(
                        mobilePaymentElement = ElementsSession.Customer.Components.MobilePaymentElement.Enabled(
                            isPaymentMethodSaveEnabled = false,
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            allowRedisplayOverride = PaymentMethod.AllowRedisplay.LIMITED,
                            isPaymentMethodSetAsDefaultEnabled = false,
                        ),
                        customerSheet = ElementsSession.Customer.Components.CustomerSheet.Enabled(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            isPaymentMethodSyncDefaultEnabled = false,
                        ),
                    )
                ),
                defaultPaymentMethod = "pm_123",
                paymentMethods = listOf(
                    PaymentMethod(
                        id = "pm_123",
                        customerId = "cus_1",
                        type = PaymentMethod.Type.Card,
                        code = "card",
                        created = 1550757934255,
                        liveMode = false,
                        billingDetails = null,
                        card = PaymentMethod.Card(
                            brand = CardBrand.Visa,
                            last4 = "4242",
                            expiryMonth = 8,
                            expiryYear = 2032,
                            country = "US",
                            funding = "credit",
                            fingerprint = "fingerprint123",
                            checks = PaymentMethod.Card.Checks(
                                addressLine1Check = "unchecked",
                                cvcCheck = "unchecked",
                                addressPostalCodeCheck = null,
                            ),
                            threeDSecureUsage = PaymentMethod.Card.ThreeDSecureUsage(
                                isSupported = true
                            )
                        )
                    )
                )
            )
        )
    }

    @Test
    fun `ElementsSession has expected customer email in the response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            customerEmail = "customer@example.com",
        )
        val elementsSession = parser.parse(intent)

        assertThat(elementsSession?.customer?.email).isEqualTo("customer@example.com")
    }

    @Test
    fun `ElementsSession sets remove last permissions to 'NotProvided' if null`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            paymentMethodRemoveLastFeature = "null",
        )
        val elementsSession = parser.parse(intent)

        val mobilePaymentElement = elementsSession?.customer?.session?.components?.mobilePaymentElement
        val customerSheet = elementsSession?.customer?.session?.components?.customerSheet

        assertThat(mobilePaymentElement).isNotNull()
        assertThat(mobilePaymentElement)
            .isInstanceOf<ElementsSession.Customer.Components.MobilePaymentElement.Enabled>()
        assertThat(customerSheet).isNotNull()
        assertThat(customerSheet).isInstanceOf<ElementsSession.Customer.Components.CustomerSheet.Enabled>()

        val enabledMobilePaymentElement =
            mobilePaymentElement as ElementsSession.Customer.Components.MobilePaymentElement.Enabled
        val enabledCustomerSheet =
            customerSheet as ElementsSession.Customer.Components.CustomerSheet.Enabled

        assertThat(enabledMobilePaymentElement.paymentMethodRemoveLast)
            .isEqualTo(ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided)
        assertThat(enabledCustomerSheet.paymentMethodRemoveLast)
            .isEqualTo(ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided)
    }

    @Test
    fun `ElementsSession has expected CS information in the response if 'mobile_payment_element' is null`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            passMobilePaymentElement = false,
        )
        val elementsSession = parser.parse(intent)

        assertThat(elementsSession?.customer).isEqualTo(
            ElementsSession.Customer(
                email = null,
                session = ElementsSession.Customer.Session(
                    id = "cuss_123",
                    apiKey = "ek_test_1234",
                    apiKeyExpiry = 1713890664,
                    customerId = "cus_1",
                    liveMode = false,
                    components = ElementsSession.Customer.Components(
                        mobilePaymentElement = ElementsSession.Customer.Components.MobilePaymentElement.Disabled,
                        customerSheet = ElementsSession.Customer.Components.CustomerSheet.Enabled(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            isPaymentMethodSyncDefaultEnabled = false,
                        ),
                    )
                ),
                defaultPaymentMethod = "pm_123",
                paymentMethods = listOf(
                    PaymentMethod(
                        id = "pm_123",
                        customerId = "cus_1",
                        type = PaymentMethod.Type.Card,
                        code = "card",
                        created = 1550757934255,
                        liveMode = false,
                        billingDetails = null,
                        card = PaymentMethod.Card(
                            brand = CardBrand.Visa,
                            last4 = "4242",
                            expiryMonth = 8,
                            expiryYear = 2032,
                            country = "US",
                            funding = "credit",
                            fingerprint = "fingerprint123",
                            checks = PaymentMethod.Card.Checks(
                                addressLine1Check = "unchecked",
                                cvcCheck = "unchecked",
                                addressPostalCodeCheck = null,
                            ),
                            threeDSecureUsage = PaymentMethod.Card.ThreeDSecureUsage(
                                isSupported = true
                            )
                        )
                    )
                )
            )
        )
    }

    @Test
    fun `ElementsSession has expected customer session information in the response if 'customer_sheet' is null`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            passCustomerSheet = false,
        )
        val elementsSession = parser.parse(intent)

        assertThat(elementsSession?.customer).isEqualTo(
            ElementsSession.Customer(
                email = null,
                session = ElementsSession.Customer.Session(
                    id = "cuss_123",
                    apiKey = "ek_test_1234",
                    apiKeyExpiry = 1713890664,
                    customerId = "cus_1",
                    liveMode = false,
                    components = ElementsSession.Customer.Components(
                        mobilePaymentElement = ElementsSession.Customer.Components.MobilePaymentElement.Enabled(
                            isPaymentMethodSaveEnabled = false,
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            allowRedisplayOverride = PaymentMethod.AllowRedisplay.LIMITED,
                            isPaymentMethodSetAsDefaultEnabled = false,
                        ),
                        customerSheet = ElementsSession.Customer.Components.CustomerSheet.Disabled,
                    )
                ),
                defaultPaymentMethod = "pm_123",
                paymentMethods = listOf(
                    PaymentMethod(
                        id = "pm_123",
                        customerId = "cus_1",
                        type = PaymentMethod.Type.Card,
                        code = "card",
                        created = 1550757934255,
                        liveMode = false,
                        billingDetails = null,
                        card = PaymentMethod.Card(
                            brand = CardBrand.Visa,
                            last4 = "4242",
                            expiryMonth = 8,
                            expiryYear = 2032,
                            country = "US",
                            funding = "credit",
                            fingerprint = "fingerprint123",
                            checks = PaymentMethod.Card.Checks(
                                addressLine1Check = "unchecked",
                                cvcCheck = "unchecked",
                                addressPostalCodeCheck = null,
                            ),
                            threeDSecureUsage = PaymentMethod.Card.ThreeDSecureUsage(
                                isSupported = true
                            )
                        )
                    )
                )
            )
        )
    }

    @Test
    fun `ElementsSession has 'unspecified' allow redisplay override`() {
        allowRedisplayTest(
            rawAllowRedisplayValue = "unspecified",
            allowRedisplay = PaymentMethod.AllowRedisplay.UNSPECIFIED,
        )
    }

    @Test
    fun `ElementsSession has 'limited' allow redisplay override`() {
        allowRedisplayTest(
            rawAllowRedisplayValue = "limited",
            allowRedisplay = PaymentMethod.AllowRedisplay.LIMITED,
        )
    }

    @Test
    fun `ElementsSession has 'always' allow redisplay override`() {
        allowRedisplayTest(
            rawAllowRedisplayValue = "always",
            allowRedisplay = PaymentMethod.AllowRedisplay.ALWAYS,
        )
    }

    @Test
    fun `ElementsSession has null allow redisplay override`() {
        allowRedisplayTest(
            rawAllowRedisplayValue = null,
            allowRedisplay = null,
        )
    }

    @Test
    fun `when 'payment_method_remove' is 'enabled', 'paymentMethodRemove' should be 'Disabled' & helper true`() {
        permissionsTest(
            paymentMethodRemoveFeatureValue = "enabled",
            paymentMethodRemoveFeature = ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
        )
    }

    @Test
    fun `when 'payment_method_remove' is 'partial', 'paymentMethodRemove' should be 'Partial' & helper true`() {
        permissionsTest(
            paymentMethodRemoveFeatureValue = "partial",
            paymentMethodRemoveFeature = ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Partial,
        )
    }

    @Test
    fun `when 'payment_method_remove' is 'disabled', 'paymentMethodRemove' should be 'Disabled' & helper false`() {
        permissionsTest(
            paymentMethodRemoveFeatureValue = "disabled",
            paymentMethodRemoveFeature = ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Disabled,
        )
    }

    @Test
    fun `when 'payment_method_remove' is unknown value, 'canRemovePaymentMethods' should be false`() {
        permissionsTest(
            paymentMethodRemoveFeatureValue = "something",
            paymentMethodRemoveFeature = ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Disabled,
        )
    }

    @Test
    fun `when 'payment_method_remove_last' is 'enabled', 'canRemoveLastPaymentMethod' should be true`() {
        permissionsTest(
            paymentMethodRemoveLastFeatureValue = "enabled",
            canRemoveLastPaymentMethod = true,
        )
    }

    @Test
    fun `when 'payment_method_remove_last' is 'disabled', 'canRemoveLastPaymentMethod' should be false`() {
        permissionsTest(
            paymentMethodRemoveLastFeatureValue = "disabled",
            canRemoveLastPaymentMethod = false,
        )
    }

    @Test
    fun `when 'payment_method_remove_last' is unknown value, 'canRemoveLastPaymentMethod' should be false`() {
        permissionsTest(
            paymentMethodRemoveLastFeatureValue = "something",
            canRemoveLastPaymentMethod = false,
        )
    }

    @Test
    fun `when 'payment_method_set_as_default' is enabled, 'isSetAsDefaultEnabled' should be true`() {
        testPaymentMethodSetAsDefault(
            paymentMethodSetAsDefaultValue = "enabled",
            expectedIsSetAsDefaultEnabledValue = true,
        )
    }

    @Test
    fun `when 'payment_method_set_as_default' is disabled, 'isSetAsDefaultEnabled' should be false`() {
        testPaymentMethodSetAsDefault(
            paymentMethodSetAsDefaultValue = "disabled",
            expectedIsSetAsDefaultEnabledValue = false,
        )
    }

    @Test
    fun `when 'payment_method_set_as_default' is invalid value, 'isSetAsDefaultEnabled' should be false`() {
        testPaymentMethodSetAsDefault(
            paymentMethodSetAsDefaultValue = "not an accepted value",
            expectedIsSetAsDefaultEnabledValue = false,
        )
    }

    private fun testPaymentMethodSetAsDefault(
        paymentMethodSetAsDefaultValue: String,
        expectedIsSetAsDefaultEnabledValue: Boolean,
    ) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            paymentMethodSetAsDefaultFeature = paymentMethodSetAsDefaultValue
        )

        val elementsSession = parser.parse(intent)

        val mobilePaymentElementComponent = elementsSession?.customer?.session?.components?.mobilePaymentElement

        assertThat(mobilePaymentElementComponent)
            .isInstanceOf(ElementsSession.Customer.Components.MobilePaymentElement.Enabled::class.java)

        val enabledPaymentElementComponent = mobilePaymentElementComponent as?
            ElementsSession.Customer.Components.MobilePaymentElement.Enabled

        assertThat(enabledPaymentElementComponent?.isPaymentMethodSetAsDefaultEnabled).isEqualTo(
            expectedIsSetAsDefaultEnabledValue
        )
    }

    @Test
    fun `when 'payment_method_sync_default' is enabled, 'isPaymentMethodSyncDefaultEnabled' should be true`() {
        testPaymentMethodSyncDefault(
            paymentMethodSyncDefaultValue = "enabled",
            expectedIsSyncDefaultEnabledValue = true,
        )
    }

    @Test
    fun `when 'payment_method_sync_default' is disabled, 'isPaymentMethodSyncDefaultEnabled' should be false`() {
        testPaymentMethodSyncDefault(
            paymentMethodSyncDefaultValue = "disabled",
            expectedIsSyncDefaultEnabledValue = false,
        )
    }

    @Test
    fun `when 'payment_method_sync_default' is invalid value, 'isPaymentMethodSyncDefaultEnabled' should be false`() {
        testPaymentMethodSyncDefault(
            paymentMethodSyncDefaultValue = "not an accepted value",
            expectedIsSyncDefaultEnabledValue = false,
        )
    }

    private fun testPaymentMethodSyncDefault(
        paymentMethodSyncDefaultValue: String,
        expectedIsSyncDefaultEnabledValue: Boolean,
    ) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            paymentMethodSyncDefaultFeature = paymentMethodSyncDefaultValue,
        )

        val elementsSession = parser.parse(intent)

        val customerSheetComponent = elementsSession?.customer?.session?.components?.customerSheet

        assertThat(customerSheetComponent)
            .isInstanceOf(ElementsSession.Customer.Components.CustomerSheet.Enabled::class.java)

        val enabledCustomerSheetComponent = customerSheetComponent as?
            ElementsSession.Customer.Components.CustomerSheet.Enabled

        assertThat(enabledCustomerSheetComponent?.isPaymentMethodSyncDefaultEnabled).isEqualTo(
            expectedIsSyncDefaultEnabledValue
        )
    }

    @Suppress("LongMethod")
    @Test
    fun `ElementsSession has expected customer session information with customer sheet component in the response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_CUSTOMER_SESSION_AND_CUSTOMER_SHEET_COMPONENT
        val elementsSession = parser.parse(intent)

        assertThat(elementsSession?.customer).isEqualTo(
            ElementsSession.Customer(
                email = null,
                session = ElementsSession.Customer.Session(
                    id = "cuss_123",
                    apiKey = "ek_test_1234",
                    apiKeyExpiry = 1713890664,
                    customerId = "cus_1",
                    liveMode = false,
                    components = ElementsSession.Customer.Components(
                        mobilePaymentElement = ElementsSession.Customer.Components.MobilePaymentElement.Disabled,
                        customerSheet = ElementsSession.Customer.Components.CustomerSheet.Enabled(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            isPaymentMethodSyncDefaultEnabled = false,
                        ),
                    )
                ),
                defaultPaymentMethod = "pm_123",
                paymentMethods = listOf(
                    PaymentMethod(
                        id = "pm_123",
                        customerId = "cus_1",
                        type = PaymentMethod.Type.Card,
                        code = "card",
                        created = 1550757934255,
                        liveMode = false,
                        billingDetails = null,
                        card = PaymentMethod.Card(
                            brand = CardBrand.Visa,
                            last4 = "4242",
                            expiryMonth = 8,
                            expiryYear = 2032,
                            country = "US",
                            funding = "credit",
                            fingerprint = "fingerprint123",
                            checks = PaymentMethod.Card.Checks(
                                addressLine1Check = "unchecked",
                                cvcCheck = "unchecked",
                                addressPostalCodeCheck = null,
                            ),
                            threeDSecureUsage = PaymentMethod.Card.ThreeDSecureUsage(
                                isSupported = true
                            )
                        )
                    )
                )
            )
        )
    }

    @Test
    fun parsePaymentIntent_shouldCreateObjectWithCorrectGooglePayEnabled() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        fun assertIsGooglePayEnabled(expectedValue: Boolean, jsonTransform: JSONObject.() -> Unit) {
            val json = ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON
            json.jsonTransform()
            assertThat(parser.parse(json)?.isGooglePayEnabled).isEqualTo(expectedValue)
        }

        assertIsGooglePayEnabled(true) { remove(ElementsSessionJsonParser.FIELD_GOOGLE_PAY_PREFERENCE) }
        assertIsGooglePayEnabled(true) { put(ElementsSessionJsonParser.FIELD_GOOGLE_PAY_PREFERENCE, "enabled") }
        assertIsGooglePayEnabled(true) { put(ElementsSessionJsonParser.FIELD_GOOGLE_PAY_PREFERENCE, "unknown") }
        assertIsGooglePayEnabled(false) { put(ElementsSessionJsonParser.FIELD_GOOGLE_PAY_PREFERENCE, "disabled") }
    }

    @Test
    fun parsePaymentIntent_excludesUnactivatedPaymentMethodTypesInLiveMode() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            JSONObject(
                ElementsSessionFixtures.PI_WITH_CARD_AFTERPAY_AU_BECS
            )
        )

        assertThat(elementsSession?.stripeIntent?.unactivatedPaymentMethods).containsExactly("au_becs_debit")
    }

    @Test
    fun `Parses Link consumer incentives if feature flag is enabled`() {
        incentivesFeatureFlagRule.setEnabled(true)

        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_LINK_INCENTIVE_JSON
        )

        assertThat(elementsSession?.linkSettings?.linkConsumerIncentive).isEqualTo(
            LinkConsumerIncentive(
                incentiveParams = LinkConsumerIncentive.IncentiveParams(
                    paymentMethod = "link_instant_debits",
                ),
                incentiveDisplayText = "$5",
            )
        )
    }

    @Test
    fun `Does not parse Link consumer incentives if feature flag is disabled`() {
        incentivesFeatureFlagRule.setEnabled(false)

        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_LINK_INCENTIVE_JSON
        )

        assertThat(elementsSession?.linkSettings?.linkConsumerIncentive).isNull()
    }

    @Test
    fun `Parses Native Link flags as enabled`() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_NATIVE_LINK_FLAGS_ENABLED_JSON
        )

        assertThat(elementsSession?.linkSettings?.useAttestationEndpoints).isTrue()
        assertThat(elementsSession?.linkSettings?.suppress2faModal).isTrue()
    }

    @Test
    fun `Parses Native Link flags as disabled`() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_NATIVE_LINK_FLAGS_DISABLED_JSON
        )

        assertThat(elementsSession?.linkSettings?.useAttestationEndpoints).isFalse()
        assertThat(elementsSession?.linkSettings?.suppress2faModal).isFalse()
    }

    @Test
    fun `Parses Native Link flags as disabled when field is omitted`() {
        val elementsSession = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = true,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(
            ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_WITH_LINK_ATTESTATION_ENDPOINTS_MISSING_JSON
        )

        assertThat(elementsSession?.linkSettings?.useAttestationEndpoints).isFalse()
        assertThat(elementsSession?.linkSettings?.suppress2faModal).isFalse()
    }

    @Test
    fun `Parses payment_methods_with_link_details if feature is enabled for merchant`() {
        testPaymentMethodsAndLinkDetails(
            merchantEnabled = true,
            expectedPaymentMethods = 2,
            expectLinkPaymentDetails = true,
        )
    }

    @Test
    fun `Does not parse payment_methods_with_link_details if feature is disabled for merchant`() {
        testPaymentMethodsAndLinkDetails(
            merchantEnabled = false,
            expectedPaymentMethods = 1,
            expectLinkPaymentDetails = false,
        )
    }

    private fun testPaymentMethodsAndLinkDetails(
        merchantEnabled: Boolean,
        expectedPaymentMethods: Int,
        expectLinkPaymentDetails: Boolean,
    ) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = listOf(),
                customPaymentMethods = listOf(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            enableLinkSpm = merchantEnabled,
            paymentMethodsWithLinkDetails = PAYMENT_METHODS_WITH_LINK_DETAILS,
        )
        val session = parser.parse(intent)
        val paymentMethods = session!!.customer!!.paymentMethods

        assertThat(paymentMethods).hasSize(expectedPaymentMethods)
        assertThat(paymentMethods.first().linkPaymentDetails != null).isEqualTo(expectLinkPaymentDetails)
    }

    private fun allowRedisplayTest(
        rawAllowRedisplayValue: String?,
        allowRedisplay: PaymentMethod.AllowRedisplay?,
    ) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(allowRedisplay = rawAllowRedisplayValue)
        val elementsSession = parser.parse(intent)

        val mobilePaymentElementComponent = elementsSession?.customer?.session?.components?.mobilePaymentElement

        val enabledComponent = mobilePaymentElementComponent as?
            ElementsSession.Customer.Components.MobilePaymentElement.Enabled

        assertThat(enabledComponent?.allowRedisplayOverride).isEqualTo(allowRedisplay)
    }

    private fun permissionsTest(
        paymentMethodRemoveFeatureValue: String? = "enabled",
        paymentMethodRemoveLastFeatureValue: String? = "enabled",
        paymentMethodRemoveFeature: ElementsSession.Customer.Components.PaymentMethodRemoveFeature =
            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
        canRemoveLastPaymentMethod: Boolean = true,
    ) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val intent = createPaymentIntentWithCustomerSession(
            paymentMethodRemoveFeature = paymentMethodRemoveFeatureValue,
            paymentMethodRemoveLastFeature = paymentMethodRemoveLastFeatureValue,
        )

        val elementsSession = parser.parse(intent)

        val mobilePaymentElementComponent = elementsSession?.customer?.session?.components?.mobilePaymentElement

        assertThat(mobilePaymentElementComponent)
            .isInstanceOf(ElementsSession.Customer.Components.MobilePaymentElement.Enabled::class.java)

        val enabledPaymentElementComponent = mobilePaymentElementComponent as?
            ElementsSession.Customer.Components.MobilePaymentElement.Enabled

        assertThat(enabledPaymentElementComponent?.paymentMethodRemove).isEqualTo(paymentMethodRemoveFeature)
        assertThat(enabledPaymentElementComponent?.canRemoveLastPaymentMethod).isEqualTo(canRemoveLastPaymentMethod)

        val customerSheetComponent = elementsSession?.customer?.session?.components?.customerSheet

        assertThat(customerSheetComponent)
            .isInstanceOf(ElementsSession.Customer.Components.CustomerSheet.Enabled::class.java)

        val enabledCustomerSheetComponent = customerSheetComponent as?
            ElementsSession.Customer.Components.CustomerSheet.Enabled

        assertThat(enabledCustomerSheetComponent?.paymentMethodRemove).isEqualTo(paymentMethodRemoveFeature)
        assertThat(enabledCustomerSheetComponent?.canRemoveLastPaymentMethod).isEqualTo(canRemoveLastPaymentMethod)
    }

    @Test
    fun `Parses passive captcha when present in response`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON_WITH_PASSIVE_CAPTCHA)

        assertThat(session?.passiveCaptchaParams).isEqualTo(
            PassiveCaptchaParams(
                siteKey = "test_site_key",
                rqData = "test_rq_data",
                tokenTimeoutSeconds = 30
            )
        )
    }

    @Test
    fun `Returns null passive captcha when passive_captcha field is missing`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON_WITHOUT_PASSIVE_CAPTCHA)

        assertThat(session?.passiveCaptchaParams).isNull()
    }

    @Test
    fun `Parses elements_mobile_attest_on_intent_confirmation flag when present`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val json = JSONObject(
            """
            {
              "payment_method_preference": {
                "object": "payment_method_preference",
                "country_code": "US",
                "payment_intent": {
                  "id": "pi_123",
                  "object": "payment_intent",
                  "amount": 1099,
                  "currency": "usd",
                  "status": "requires_payment_method"
                },
                "ordered_payment_method_types": ["card"]
              },
              "flags": {
                "elements_mobile_attest_on_intent_confirmation": true
              }
            }
            """.trimIndent()
        )

        val session = parser.parse(json)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ATTEST_ON_INTENT_CONFIRMATION))
            .isTrue()
    }

    @Test
    fun `Parses elements_mobile_attest_on_intent_confirmation flag as false when disabled`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val json = JSONObject(
            """
            {
              "payment_method_preference": {
                "object": "payment_method_preference",
                "country_code": "US",
                "payment_intent": {
                  "id": "pi_123",
                  "object": "payment_intent",
                  "amount": 1099,
                  "currency": "usd",
                  "status": "requires_payment_method"
                },
                "ordered_payment_method_types": ["card"]
              },
              "flags": {
                "elements_mobile_attest_on_intent_confirmation": false
              }
            }
            """.trimIndent()
        )

        val session = parser.parse(json)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ATTEST_ON_INTENT_CONFIRMATION))
            .isFalse()
    }

    @Test
    fun `Returns null for elements_mobile_attest_on_intent_confirmation flag when not present`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ATTEST_ON_INTENT_CONFIRMATION))
            .isNull()
    }

    @Test
    fun `returns accountId and merchantId`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.PAYMENT_INTENT_WITH_EXTERNAL_VENMO_JSON)!!

        assertThat(session.accountId).isEqualTo("acct_1HvTI7Lu5o3P18Zp")
        assertThat(session.merchantId).isEqualTo("acct_1HvTI7Lu5o3P18Zp")
    }

    @Test
    fun `Parses elements_mobile_card_funding_filtering flag when present and enabled`() {
        testCardFundingFilteringFlag(enabled = true)
    }

    @Test
    fun `Parses elements_mobile_force_vertical_payment_method_layout flag when present and enabled`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val json = JSONObject(
            """
            {
              "payment_method_preference": {
                "object": "payment_method_preference",
                "country_code": "US",
                "payment_intent": {
                  "id": "pi_123",
                  "object": "payment_intent",
                  "amount": 1099,
                  "currency": "usd",
                  "status": "requires_payment_method"
                },
                "ordered_payment_method_types": ["card"]
              },
              "flags": {
                "elements_mobile_force_vertical_payment_method_layout": true
              }
            }
            """.trimIndent()
        )

        val session = parser.parse(json)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_FORCE_VERTICAL_PAYMENT_METHOD_LAYOUT))
            .isTrue()
        assertThat(session?.forceVerticalPaymentMethodLayout).isTrue()
    }

    @Test
    fun `Parses elements_mobile_card_funding_filtering flag as false when disabled`() {
        testCardFundingFilteringFlag(enabled = false)
    }

    @Test
    fun `Returns null for elements_mobile_card_funding_filtering flag when not present`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_CARD_FUND_FILTERING))
            .isNull()
    }

    private fun testCardFundingFilteringFlag(enabled: Boolean) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val json = JSONObject(
            """
            {
              "payment_method_preference": {
                "object": "payment_method_preference",
                "country_code": "US",
                "payment_intent": {
                  "id": "pi_123",
                  "object": "payment_intent",
                  "amount": 1099,
                  "currency": "usd",
                  "status": "requires_payment_method"
                },
                "ordered_payment_method_types": ["card"]
              },
              "flags": {
                "elements_mobile_card_funding_filtering": $enabled
              }
            }
            """.trimIndent()
        )

        val session = parser.parse(json)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_CARD_FUND_FILTERING))
            .isEqualTo(enabled)
    }

    @Test
    fun `parse elements_mobile_android_tap_to_add_enabled flag when present`() {
        testTapToAddEnabledFlag(enabled = true)
        testTapToAddEnabledFlag(enabled = false)
    }

    @Test
    fun `parse elements_mobile_android_tap_to_add_enabled flag when missing`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_TAP_TO_ADD_ENABLED))
            .isNull()
    }

    private fun testTapToAddEnabledFlag(enabled: Boolean) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val json = JSONObject(
            """
            {
              "payment_method_preference": {
                "object": "payment_method_preference",
                "country_code": "US",
                "payment_intent": {
                  "id": "pi_123",
                  "object": "payment_intent",
                  "amount": 1099,
                  "currency": "usd",
                  "status": "requires_payment_method"
                },
                "ordered_payment_method_types": ["card"]
              },
              "flags": {
                "elements_mobile_android_tap_to_add_enabled": $enabled
              }
            }
            """.trimIndent()
        )

        val session = parser.parse(json)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_TAP_TO_ADD_ENABLED))
            .isEqualTo(enabled)
    }

    @Test
    fun `parse elements_mobile_android_nfc_scanning_enabled flag when present`() {
        testNfcScanningEnabledFlag(enabled = true)
        testNfcScanningEnabledFlag(enabled = false)
    }

    @Test
    fun `parse elements_mobile_android_nfc_scanning_enabled flag when missing`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_NFC_SCANNING_ENABLED))
            .isNull()
    }

    private fun testNfcScanningEnabledFlag(enabled: Boolean) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val json = JSONObject(
            """
            {
              "payment_method_preference": {
                "object": "payment_method_preference",
                "country_code": "US",
                "payment_intent": {
                  "id": "pi_123",
                  "object": "payment_intent",
                  "amount": 1099,
                  "currency": "usd",
                  "status": "requires_payment_method"
                },
                "ordered_payment_method_types": ["card"]
              },
              "flags": {
                "elements_mobile_android_nfc_scanning_enabled": $enabled
              }
            }
            """.trimIndent()
        )

        val session = parser.parse(json)

        assertThat(session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_NFC_SCANNING_ENABLED))
            .isEqualTo(enabled)
    }

    @Test
    fun `parse elements_mobile_android_prefer_nfc_over_camera_scan flag when present`() {
        testPreferNfcOverCameraScanFlag(enabled = true)
        testPreferNfcOverCameraScanFlag(enabled = false)
    }

    @Test
    fun `parse elements_mobile_android_prefer_nfc_over_camera_scan flag when missing`() {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val session = parser.parse(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON)

        assertThat(
            session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_PREFER_NFC_OVER_CAMERA_SCAN)
        ).isNull()
    }

    private fun testPreferNfcOverCameraScanFlag(enabled: Boolean) {
        val parser = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        )

        val json = JSONObject(
            """
            {
              "payment_method_preference": {
                "object": "payment_method_preference",
                "country_code": "US",
                "payment_intent": {
                  "id": "pi_123",
                  "object": "payment_intent",
                  "amount": 1099,
                  "currency": "usd",
                  "status": "requires_payment_method"
                },
                "ordered_payment_method_types": ["card"]
              },
              "flags": {
                "elements_mobile_android_prefer_nfc_over_camera_scan": $enabled
              }
            }
            """.trimIndent()
        )

        val session = parser.parse(json)

        assertThat(
            session?.flags?.get(ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_PREFER_NFC_OVER_CAMERA_SCAN)
        ).isEqualTo(enabled)
    }

    // region Card Art Merging

    @Test
    fun `Card art merges into matching payment method`() {
        val json = createElementsSessionWithCardArt(
            cardArt = """
                [
                    {
                        "payment_method": "pm_123",
                        "art_image": { "url": "https://example.com/art.png", "format": "image/png" },
                        "program_name": "Test Program"
                    }
                ]
            """
        )

        val session = parseElementsSession(json)
        val cardArt = session?.customer?.paymentMethods?.first()?.card?.cardArt

        assertThat(cardArt).isNotNull()
        assertThat(cardArt?.artImage?.url).isEqualTo("https://example.com/art.png")
        assertThat(cardArt?.artImage?.format).isEqualTo("image/png")
        assertThat(cardArt?.programName).isEqualTo("Test Program")
    }

    @Test
    fun `Card art with non-matching ID leaves cardArt null`() {
        val json = createElementsSessionWithCardArt(
            cardArt = """
                [
                    {
                        "payment_method": "pm_nonexistent",
                        "art_image": { "url": "https://example.com/art.png", "format": "image/png" },
                        "program_name": "Test Program"
                    }
                ]
            """
        )

        val session = parseElementsSession(json)

        assertThat(session?.customer?.paymentMethods?.first()?.card?.cardArt).isNull()
    }

    @Test
    fun `No card_art key leaves cardArt null`() {
        val json = createElementsSessionWithCardArt(cardArt = null)
        val session = parseElementsSession(json)

        assertThat(session?.customer?.paymentMethods?.first()?.card?.cardArt).isNull()
    }

    @Test
    fun `Empty card_art array leaves cardArt null`() {
        val json = createElementsSessionWithCardArt(cardArt = "[]")
        val session = parseElementsSession(json)

        assertThat(session?.customer?.paymentMethods?.first()?.card?.cardArt).isNull()
    }

    @Test
    fun `Card art partial match only sets art on matching payment method`() {
        val json = createElementsSessionWithCardArt(
            extraPaymentMethod = """
                ,{
                    "id": "pm_456",
                    "created": 1550757934255,
                    "customer": "cus_1",
                    "livemode": false,
                    "type": "card",
                    "card": {
                        "brand": "amex",
                        "last4": "0005",
                        "exp_month": 12,
                        "exp_year": 2030,
                        "funding": "credit"
                    }
                }
            """,
            cardArt = """
                [
                    {
                        "payment_method": "pm_123",
                        "art_image": { "url": "https://example.com/visa.png", "format": "image/png" },
                        "program_name": "Visa Program"
                    }
                ]
            """
        )

        val session = parseElementsSession(json)
        val pms = session?.customer?.paymentMethods

        assertThat(pms).hasSize(2)
        assertThat(pms?.get(0)?.card?.cardArt).isNotNull()
        assertThat(pms?.get(0)?.card?.cardArt?.artImage?.url).isEqualTo("https://example.com/visa.png")
        assertThat(pms?.get(1)?.card?.cardArt).isNull()
    }

    @Test
    fun `Multiple payment methods each get their card art`() {
        val json = createElementsSessionWithCardArt(
            extraPaymentMethod = """
                ,{
                    "id": "pm_456",
                    "created": 1550757934255,
                    "customer": "cus_1",
                    "livemode": false,
                    "type": "card",
                    "card": {
                        "brand": "amex",
                        "last4": "0005",
                        "exp_month": 12,
                        "exp_year": 2030,
                        "funding": "credit"
                    }
                }
            """,
            cardArt = """
                [
                    {
                        "payment_method": "pm_123",
                        "art_image": { "url": "https://example.com/visa.png", "format": "image/png" },
                        "program_name": "Visa Program"
                    },
                    {
                        "payment_method": "pm_456",
                        "art_image": { "url": "https://example.com/amex.png", "format": "image/png" },
                        "program_name": "Amex Program"
                    }
                ]
            """
        )

        val session = parseElementsSession(json)
        val pms = session?.customer?.paymentMethods

        assertThat(pms).hasSize(2)
        assertThat(pms?.get(0)?.card?.cardArt?.artImage?.url).isEqualTo("https://example.com/visa.png")
        assertThat(pms?.get(1)?.card?.cardArt?.artImage?.url).isEqualTo("https://example.com/amex.png")
    }

    @Test
    fun `Card art is not merged into Link passthrough payment methods`() {
        val json = createPaymentIntentWithCustomerSession(enableLinkSpm = true)

        json.getJSONObject("customer").apply {
            put(
                "payment_methods_with_link_details",
                JSONArray().apply {
                    put(
                        createPaymentMethodWithLinkDetailsJson(
                            paymentMethod = createCardPaymentMethodJson(
                                id = "pm_passthrough",
                                last4 = "4242",
                            ),
                            isLinkOrigin = true,
                        )
                    )
                    put(
                        createPaymentMethodWithLinkDetailsJson(
                            paymentMethod = createCardPaymentMethodJson(
                                id = "pm_regular",
                                last4 = "0005",
                            ),
                            isLinkOrigin = false,
                        )
                    )
                }
            )
            put(
                "card_art",
                JSONArray().apply {
                    put(
                        createCardArtJson(
                            paymentMethodId = "pm_passthrough",
                            artUrl = "https://example.com/passthrough.png",
                        )
                    )
                    put(
                        createCardArtJson(
                            paymentMethodId = "pm_regular",
                            artUrl = "https://example.com/regular.png",
                        )
                    )
                }
            )
        }

        val paymentMethods = requireNotNull(parseElementsSession(json)?.customer?.paymentMethods)
        val passthroughPaymentMethod = paymentMethods.first { it.id == "pm_passthrough" }
        val regularPaymentMethod = paymentMethods.first { it.id == "pm_regular" }

        assertThat(paymentMethods).hasSize(2)
        assertThat(passthroughPaymentMethod.isLinkPassthroughMode).isTrue()
        assertThat(passthroughPaymentMethod.card?.cardArt).isNull()
        assertThat(regularPaymentMethod.isLinkPassthroughMode).isFalse()
        assertThat(regularPaymentMethod.card?.cardArt?.artImage?.url)
            .isEqualTo("https://example.com/regular.png")
    }

    @Test
    fun `allows Google card scan when the session enables it`() {
        assertThat(parseWithGoogleCardScanFlag(true).isGoogleCardScanAllowed).isTrue()
    }

    @Test
    fun `disallows Google card scan when the session disables it`() {
        assertThat(parseWithGoogleCardScanFlag(false).isGoogleCardScanAllowed).isFalse()
    }

    @Test
    fun `allows Google card scan when the flag is missing`() {
        assertThat(parseWithGoogleCardScanFlag(null).isGoogleCardScanAllowed).isTrue()
    }

    private fun parseWithGoogleCardScanFlag(enabled: Boolean?): ElementsSession {
        val json = JSONObject(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON.toString())
        json.put("flags", JSONObject().put("elements_mobile_allow_googlecardscan", enabled))
        return requireNotNull(parseElementsSession(json))
    }

    private fun parseElementsSession(json: JSONObject): ElementsSession? {
        return ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                customerSessionClientSecret = "customer_session_client_secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(json)
    }

    private fun createPaymentMethodWithLinkDetailsJson(
        paymentMethod: JSONObject,
        isLinkOrigin: Boolean,
    ): JSONObject {
        return JSONObject().apply {
            put("payment_method", paymentMethod)
            put("link_payment_details", JSONObject.NULL)
            put("is_link_origin", isLinkOrigin)
        }
    }

    private fun createCardPaymentMethodJson(
        id: String,
        last4: String,
    ): JSONObject {
        return JSONObject(CARD_PM_JSON).apply {
            put("id", id)
            getJSONObject("card").put("last4", last4)
        }
    }

    private fun createCardArtJson(
        paymentMethodId: String,
        artUrl: String,
    ): JSONObject {
        return JSONObject().apply {
            put("payment_method", paymentMethodId)
            put(
                "art_image",
                JSONObject().apply {
                    put("url", artUrl)
                    put("format", "image/png")
                }
            )
            put("program_name", "Test Program")
        }
    }

    private fun createElementsSessionWithLinkBrand(linkBrand: String?): JSONObject {
        val linkBrandField = if (linkBrand != null) """"link_brand": "$linkBrand",""" else ""
        return JSONObject(
            """
            {
              "link_settings": {
                $linkBrandField
                "link_bank_enabled": false,
                "link_bank_onboarding_enabled": false
              },
              "payment_method_preference": $PAYMENT_METHOD_PREFERENCE_JSON
            }
            """.trimIndent()
        )
    }

    private fun createElementsSessionWithCardArt(
        cardArt: String? = null,
        extraPaymentMethod: String = "",
    ): JSONObject {
        val cardArtField = if (cardArt != null) "\"card_art\": $cardArt," else ""
        return JSONObject(
            """
            {
              "payment_method_preference": $PAYMENT_METHOD_PREFERENCE_JSON,
              "customer": {
                $cardArtField
                "customer_session": $CUSTOMER_SESSION_JSON,
                "default_payment_method": "pm_123",
                "payment_methods": [$CARD_PM_JSON $extraPaymentMethod]
              }
            }
            """.trimIndent()
        )
    }

    // endregion

    private fun parseMerchantCountry(edit: JSONObject.() -> Unit): String? {
        val json = JSONObject(ElementsSessionFixtures.EXPANDED_PAYMENT_INTENT_JSON.toString()).apply(edit)
        val session = ElementsSessionJsonParser(
            ElementsSessionParams.PaymentIntentType(
                mobileSessionConfig = null,
                clientSecret = "secret",
                externalPaymentMethods = emptyList(),
                customPaymentMethods = emptyList(),
                appId = APP_ID,
            ),
            isLiveMode = false,
            errorReporter = errorReporter,
            useRemoteMobileSession = false,
        ).parse(json)

        return requireNotNull(session).merchantCountry
    }

    companion object {
        private const val APP_ID = "com.app.id"

        private val PAYMENT_METHOD_PREFERENCE_JSON = """
            {
              "object": "payment_method_preference",
              "country_code": "US",
              "ordered_payment_method_types": ["card"],
              "payment_intent": {
                "id": "pi_123", "object": "payment_intent", "amount": 973,
                "client_secret": "pi_1234567", "confirmation_method": "automatic",
                "created": 1630103948, "currency": "eur", "livemode": false,
                "status": "requires_payment_method"
              },
              "type": "payment_intent"
            }
        """.trimIndent()

        private val CUSTOMER_SESSION_JSON = """
            {
              "id": "cuss_123", "api_key": "ek_test_1234", "api_key_expiry": 1713890664,
              "components": {
                "mobile_payment_element": {
                  "enabled": true,
                  "features": { "payment_method_remove": "enabled", "payment_method_save": "disabled", "payment_method_remove_last": "enabled" }
                },
                "customer_sheet": {
                  "enabled": true,
                  "features": { "payment_method_remove": "enabled", "payment_method_remove_last": "enabled" }
                }
              },
              "customer": "cus_1", "livemode": false
            }
        """.trimIndent()

        private val CARD_PM_JSON = """
            {
              "id": "pm_123", "created": 1550757934255, "customer": "cus_1",
              "livemode": false, "type": "card",
              "card": {
                "brand": "visa", "last4": "4242", "exp_month": 8, "exp_year": 2032,
                "country": "US", "funding": "credit", "fingerprint": "fingerprint123",
                "checks": { "address_line1_check": "unchecked", "cvc_check": "unchecked" },
                "three_d_secure_usage": { "supported": true }
              }
            }
        """.trimIndent()
    }
}
