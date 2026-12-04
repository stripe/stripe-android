package com.stripe.android.networktesting

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RequestMatchersTest {

    @Test
    fun `stripeApiKey requires the default integration beta`() {
        val request = createRequest(
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
                "Stripe-Version" to "2020-03-02",
            ),
        )
        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey rejects missing tokens`() {
        val matcher = RequestMatchers.stripeApiKey(betas = setOf("example=v1"))
        val request = createRequest(
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )
        assertThat(matcher.matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey rejects a different token value`() {
        val matcher = RequestMatchers.stripeApiKey(betas = setOf("example=v1"))
        val request = createRequest(
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
                "Stripe-Version" to "2020-03-02;example=v2",
            ),
        )
        assertThat(matcher.matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey rejects partial tokens`() {
        val matcher = RequestMatchers.stripeApiKey(betas = setOf("example=v1"))
        val request = createRequest(
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
                "Stripe-Version" to "2020-03-02;prefix_example=v1",
            ),
        )
        assertThat(matcher.matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey allows built-in tokens`() {
        val matcher = RequestMatchers.stripeApiKey(betas = setOf("example=v1"))
        val request = createRequest(
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
                "Stripe-Version" to "2020-03-02;built_in=v2;example=v1",
            ),
        )
        assertThat(matcher.matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches analytics credentials when betas are configured`() {
        val matcher = RequestMatchers.stripeApiKey(betas = setOf("example=v1"))
        val request = createRequest(
            path = "/?publishable_key=${TestApiKeys.PUBLISHABLE}",
            headers = mapOf(
                "original-host" to "q.stripe.com",
            ),
        )
        assertThat(matcher.matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey allows unconfigured sessions`() {
        val matcher = RequestMatchers.stripeApiKey(betas = emptySet())
        val request = createRequest(
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
                "Stripe-Version" to "2020-03-02",
            ),
        )
        assertThat(matcher.matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey rejects invalid credentials despite matching betas`() {
        val matcher = RequestMatchers.stripeApiKey(betas = setOf("example=v1"))
        val request = createRequest(
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer pk_test_incorrect",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
                "Stripe-Version" to "2020-03-02;example=v1",
            ),
        )
        assertThat(matcher.matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey rejects invalid analytics credentials when betas are configured`() {
        val matcher = RequestMatchers.stripeApiKey(betas = setOf("example=v1"))
        val request = createRequest(
            headers = mapOf("original-host" to "q.stripe.com"),
        )
        assertThat(matcher.matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey matches publishable key for API request`() {
        val request = createRequest(
            path = "/v1/payment_intents/pi_123",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches live publishable key for API request`() {
        val request = createRequest(
            path = "/v1/payment_intents/pi_123",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.LIVE_PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey rejects missing authorization for API request`() {
        val request = createRequest(
            path = "/v1/payment_intents/pi_123",
            headers = mapOf("original-host" to "api.stripe.com"),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey rejects incorrect authorization for API request`() {
        val request = createRequest(
            path = "/v1/payment_intents/pi_123",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.EPHEMERAL}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey matches ephemeral key for retrieving payment methods`() {
        val request = createRequest(
            path = "/v1/payment_methods?type=card",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.EPHEMERAL}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches publishable key for creating payment method`() {
        val request = createRequest(
            path = "/v1/payment_methods",
            method = "POST",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches ephemeral key for payment method mutation`() {
        val request = createRequest(
            path = "/v1/payment_methods/pm_123/detach",
            method = "POST",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.EPHEMERAL}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches ephemeral key for customer request`() {
        val request = createRequest(
            path = "/v1/customers/cus_123",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.EPHEMERAL}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches ephemeral key for confirmation token using saved payment method`() {
        val request = createRequest(
            path = "/v1/confirmation_tokens",
            method = "POST",
            body = "payment_method=pm_123",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.EPHEMERAL}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches publishable key for confirmation token using new payment method`() {
        val request = createRequest(
            path = "/v1/confirmation_tokens",
            method = "POST",
            body = "payment_method_data%5Btype%5D=card",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to TestApiKeys.ACCOUNT,
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey rejects missing Stripe account for API request`() {
        val request = createRequest(
            path = "/v1/payment_intents/pi_123",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey rejects incorrect Stripe account for API request`() {
        val request = createRequest(
            path = "/v1/payment_intents/pi_123",
            headers = mapOf(
                "original-host" to "api.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
                "Stripe-Account" to "acct_456",
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey matches analytics publishable key query parameter`() {
        val request = createRequest(
            path = "/?event=mc_load&publishable_key=${TestApiKeys.PUBLISHABLE}",
            headers = mapOf("original-host" to "q.stripe.com"),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey rejects authorization header for analytics request`() {
        val request = createRequest(
            path = "/?publishable_key=${TestApiKeys.PUBLISHABLE}",
            headers = mapOf(
                "original-host" to "q.stripe.com",
                "Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}",
            ),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey rejects missing publishable key for analytics request`() {
        val request = createRequest(
            path = "/?event=mc_load",
            headers = mapOf("original-host" to "q.stripe.com"),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `stripeApiKey ignores unrelated host`() {
        val request = createRequest(
            path = "/config",
            headers = mapOf("original-host" to "ppm.stripe.com"),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey matches analytics v2 request without authorization`() {
        val request = analyticsV2Request("event_name" to "elements.experiment_exposure")

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isTrue()
    }

    @Test
    fun `stripeApiKey rejects authorization header for analytics v2 request`() {
        val request = analyticsV2Request(
            "event_name" to "elements.experiment_exposure",
            headers = mapOf("Authorization" to "Bearer ${TestApiKeys.PUBLISHABLE}"),
        )

        assertThat(RequestMatchers.stripeApiKey().matches(request)).isFalse()
    }

    @Test
    fun `analyticsPayloadField matches query params for legacy analytics request`() {
        val request = legacyAnalyticsRequest("event" to "mc_load_started", "arb_id" to "id_123")

        assertThat(RequestMatchers.analyticsPayloadField("arb_id", "id_123").matches(request)).isTrue()
        assertThat(RequestMatchers.analyticsPayloadField("arb_id", "id_456").matches(request)).isFalse()
    }

    @Test
    fun `analyticsPayloadField matches body params for analytics v2 request`() {
        val request = analyticsV2Request(
            "event_name" to "elements.experiment_exposure",
            "dimensions-integration_type" to "mpe_android",
        )

        assertThat(
            RequestMatchers.analyticsPayloadField("dimensions-integration_type", "mpe_android").matches(request)
        ).isTrue()
        assertThat(
            RequestMatchers.analyticsPayloadField("dimensions-integration_type", "other").matches(request)
        ).isFalse()
    }

    @Test
    fun `analyticsPayloadField ignores query params for analytics v2 request`() {
        val request = analyticsV2Request(
            "event_name" to "elements.experiment_exposure",
            path = "/0?arb_id=id_123",
        )

        assertThat(RequestMatchers.analyticsPayloadField("arb_id", "id_123").matches(request)).isFalse()
    }

    @Test
    fun `analyticsEventName matches event field for legacy analytics request`() {
        val request = legacyAnalyticsRequest("event" to "mc_load_started")

        assertThat(RequestMatchers.analyticsEventName("mc_load_started").matches(request)).isTrue()
        assertThat(RequestMatchers.analyticsEventName("mc_load_succeeded").matches(request)).isFalse()
    }

    @Test
    fun `analyticsEventName matches event_name field for analytics v2 request`() {
        val request = analyticsV2Request("event_name" to "elements.experiment_exposure")

        assertThat(RequestMatchers.analyticsEventName("elements.experiment_exposure").matches(request)).isTrue()
        assertThat(RequestMatchers.analyticsEventName("mc_load_started").matches(request)).isFalse()
    }

    @Test
    fun `analyticsEventName does not match event field for analytics v2 request`() {
        val request = analyticsV2Request("event" to "elements.experiment_exposure")

        assertThat(RequestMatchers.analyticsEventName("elements.experiment_exposure").matches(request)).isFalse()
    }

    @Test
    fun `bodyPart matches plain args and pre-encoded args`() {
        val request = postWithFormBody("billing_details[email]" to "foo@bar.com")

        val plain = RequestMatchers.bodyPart("billing_details[email]", "foo@bar.com")
        val encoded = RequestMatchers.bodyPart("billing_details%5Bemail%5D", "foo%40bar.com")

        assertThat(plain.matches(request)).isTrue()
        assertThat(encoded.matches(request)).isTrue()
    }

    @Test
    fun `bodyPart fails on wrong value or missing key`() {
        val request = postWithFormBody("billing_details[email]" to "foo@bar.com")

        val wrongValue = RequestMatchers.bodyPart("billing_details[email]", "wrong@bar.com")
        val missingKey = RequestMatchers.bodyPart("nonexistent_key", "foo@bar.com")

        assertThat(wrongValue.matches(request)).isFalse()
        assertThat(missingKey.matches(request)).isFalse()
    }

    @Test
    fun `bodyPart regex matches against decoded value`() {
        val request = postWithFormBody("user_agent" to "stripe-android/1.2.3;PaymentSheet")
        val matcher = RequestMatchers.bodyPart(
            "user_agent",
            Regex("stripe-android/\\d+\\.\\d+\\.\\d+;PaymentSheet")
        )
        assertThat(matcher.matches(request)).isTrue()
    }

    @Test
    fun `bodyPart handles plus sign encoding correctly`() {
        // Literal + in value (phone number) — preserved, not treated as space
        val phoneRequest = postWithFormBody("phone" to "+11234567890")
        assertThat(RequestMatchers.bodyPart("phone", "+11234567890").matches(phoneRequest)).isTrue()

        // Space in value — encoded as + in form body, decoded back to space
        val nameRequest = postWithFormBody("name" to "John Doe")
        assertThat(RequestMatchers.bodyPart("name", "John Doe").matches(nameRequest)).isTrue()

        // Backward compat: urlEncode("John Doe") produces "John+Doe", must still match via fallback
        assertThat(RequestMatchers.bodyPart("name", "John+Doe").matches(nameRequest)).isTrue()
    }

    @Test
    fun `hasBodyPart matches plain and pre-encoded keys`() {
        val request = postWithFormBody("billing_details[name]" to "Jane")

        val plain = RequestMatchers.hasBodyPart("billing_details[name]")
        val encoded = RequestMatchers.hasBodyPart("billing_details%5Bname%5D")

        assertThat(plain.matches(request)).isTrue()
        assertThat(encoded.matches(request)).isTrue()
    }

    @Test
    fun `doesNotContainBodyPartsWithPrefix rejects matching body parts`() {
        val request = postWithFormBody(
            "shipping[name]" to "Jenny Rosen",
            "shipping[address][line1]" to "510 Townsend St",
        )

        val matcher = RequestMatchers.doesNotContainBodyPartsWithPrefix("shipping[")

        assertThat(matcher.matches(request)).isFalse()
    }

    @Test
    fun `doesNotContainBodyPartsWithPrefix matches when no body parts have the prefix`() {
        val request = postWithFormBody("billing_details[name]" to "Jenny Rosen")

        val matcher = RequestMatchers.doesNotContainBodyPartsWithPrefix("shipping[")

        assertThat(matcher.matches(request)).isTrue()
    }

    @Test
    fun `query matches plain and pre-encoded keys`() {
        val request = getWithQuery("deferred_intent[on_behalf_of]" to "acct_123")

        val plain = RequestMatchers.query("deferred_intent[on_behalf_of]", "acct_123")
        val encoded = RequestMatchers.query("deferred_intent%5Bon_behalf_of%5D", "acct_123")

        assertThat(plain.matches(request)).isTrue()
        assertThat(encoded.matches(request)).isTrue()
    }

    @Test
    fun `composite diagnose reports per-matcher pass and fail`() {
        val request = postWithFormBody(
            "billing_details[email]" to "actual@test.com",
            path = "/v1/payment_intents/confirm",
        )

        val composite = RequestMatchers.composite(
            RequestMatchers.path("/v1/payment_intents/confirm"),
            RequestMatchers.method("POST"),
            RequestMatchers.bodyPart("billing_details[email]", "expected@test.com"),
        ) as CompositeRequestMatcher

        assertThat(composite.matches(request)).isFalse()
        assertThat(composite.diagnose(request).lines()).containsExactly(
            "  + PASS: path(/v1/payment_intents/confirm)",
            "  + PASS: method(POST)",
            "  - FAIL: bodyPart(billing_details[email], expected@test.com)",
        ).inOrder()
    }

    @Test
    fun `bodyParams and queryParams parse and decode correctly`() {
        val postRequest = postWithFormBody(
            "key1" to "value1",
            "billing_details[email]" to "foo@bar.com",
        )
        assertThat(postRequest.bodyParams).isEqualTo(
            mapOf("key1" to "value1", "billing_details[email]" to "foo@bar.com")
        )

        val queryRequest = getWithQuery("deferred_intent[mode]" to "setup", "type" to "card")
        assertThat(queryRequest.queryParams).isEqualTo(
            mapOf("deferred_intent[mode]" to "setup", "type" to "card")
        )

        val emptyRequest = createRequest()
        assertThat(emptyRequest.bodyParams).isEmpty()
        assertThat(emptyRequest.queryParams).isEmpty()
    }

    private fun postWithFormBody(
        vararg params: Pair<String, String>,
        path: String = "/v1/test",
    ): TestRecordedRequest {
        return TestRecordedRequest(
            MockRecordedRequestBuilder()
                .path(path)
                .method("POST")
                .formBody(*params)
                .build()
        )
    }

    private fun legacyAnalyticsRequest(vararg params: Pair<String, String>): TestRecordedRequest {
        val queryString = (params.toList() + ("publishable_key" to TestApiKeys.PUBLISHABLE))
            .joinToString("&") { (key, value) ->
                "${java.net.URLEncoder.encode(key, "UTF-8")}=${java.net.URLEncoder.encode(value, "UTF-8")}"
            }
        return createRequest(
            path = "/?$queryString",
            headers = mapOf("original-host" to "q.stripe.com"),
        )
    }

    private fun analyticsV2Request(
        vararg params: Pair<String, String>,
        path: String = "/0",
        headers: Map<String, String> = emptyMap(),
    ): TestRecordedRequest {
        return TestRecordedRequest(
            MockRecordedRequestBuilder()
                .path(path)
                .method("POST")
                .formBody(*params)
                .apply {
                    (mapOf("original-host" to "r.stripe.com") + headers)
                        .forEach { (name, value) -> header(name, value) }
                }
                .build()
        )
    }

    private fun getWithQuery(vararg params: Pair<String, String>): TestRecordedRequest {
        val queryString = params.joinToString("&") { (key, value) ->
            "${java.net.URLEncoder.encode(key, "UTF-8")}=${java.net.URLEncoder.encode(value, "UTF-8")}"
        }
        return createRequest(path = "/v1/test?$queryString")
    }

    private fun createRequest(
        path: String = "/v1/test",
        body: String = "",
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
    ): TestRecordedRequest {
        return TestRecordedRequest(
            MockRecordedRequestBuilder()
                .path(path)
                .body(body)
                .method(method)
                .apply {
                    (mapOf("Stripe-Version" to "2020-03-02;integration_beta=v1") + headers)
                        .forEach { (name, value) -> header(name, value) }
                }
                .build()
        )
    }
}
