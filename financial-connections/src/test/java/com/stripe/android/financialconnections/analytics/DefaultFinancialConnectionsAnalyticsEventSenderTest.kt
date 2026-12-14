package com.stripe.android.financialconnections.analytics

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.networking.AnalyticsRequest
import com.stripe.android.core.networking.AnalyticsRequestV2
import com.stripe.android.financialconnections.ApiKeyFixtures
import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.analytics.FinancialConnectionsEvent.Metadata
import com.stripe.android.financialconnections.analytics.FinancialConnectionsEvent.Name
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
internal class DefaultFinancialConnectionsAnalyticsEventSenderTest {

    @Test
    fun `public event uses the analytics executor with the merchant payload and common parameters`() = runTest {
        val requests = Turbine<AnalyticsRequest>()
        val sender = createSender(requests)
        val manifest = ApiKeyFixtures.sessionManifest().copy(id = "fcsess_analytics")
        val event = FinancialConnectionsEvent(Name.OPEN, Metadata(), manifest.id)

        sender.send(
            FinancialConnectionsAnalyticsEvent.ExternalOnEventEmitted(event, Pane.ACCOUNT_PICKER),
            manifest
        )

        val request = requests.awaitItem()
        assertThat(request).isInstanceOf(AnalyticsRequestV2::class.java)
        assertThat(request.eventName).isEqualTo("linked_accounts.external_on_event.emitted")
        val params = request.params
        assertThat(params.getValue("las_id")).isEqualTo(manifest.id)
        assertThat(params.getValue("key")).isEqualTo(ApiKeyFixtures.DEFAULT_PUBLISHABLE_KEY)
        assertThat(params.getValue("stripe_account"))
            .isEqualTo(ApiKeyFixtures.DEFAULT_STRIPE_ACCOUNT)
        assertThat(params.getValue("navigator_language")).isEqualTo("en-US")
        assertThat(params.getValue("product")).isEqualTo(manifest.product.value)
        assertThat(params.getValue("livemode")).isEqualTo(manifest.livemode.toString())
        val payload = Json.parseToJsonElement(params.getValue("event_payload") as String).jsonObject
        assertThat(payload.getValue("name").jsonPrimitive.content).isEqualTo("open")
        assertThat(payload.getValue("financialConnectionsSessionId").jsonPrimitive.content).isEqualTo(manifest.id)
        assertThat(params.getValue("context_source")).isEqualTo("native_sdk")
        assertThat(params.getValue("context_pane")).isEqualTo("account_picker")
        requests.ensureAllEventsConsumed()
    }

    @Test
    fun `existing analytics retains its name and event parameters`() = runTest {
        val requests = Turbine<AnalyticsRequest>()
        val sender = createSender(requests)
        val manifest = ApiKeyFixtures.sessionManifest()

        sender.send(FinancialConnectionsAnalyticsEvent.PaneLoaded(Pane.CONSENT), manifest)

        val request = requests.awaitItem()
        assertThat(request).isInstanceOf(AnalyticsRequestV2::class.java)
        assertThat(request.eventName).isEqualTo("linked_accounts.pane.loaded")
        assertThat(request.params.getValue("pane")).isEqualTo("consent")
        assertThat(request.params.getValue("las_id")).isEqualTo(manifest.id)
        requests.ensureAllEventsConsumed()
    }

    private fun createSender(requests: Turbine<AnalyticsRequest>) = DefaultFinancialConnectionsAnalyticsEventSender(
        configuration = FinancialConnectionsSheetConfiguration(
            financialConnectionsSessionClientSecret = ApiKeyFixtures.DEFAULT_FINANCIAL_CONNECTIONS_SESSION_SECRET,
            apiConfiguration = ApiKeyFixtures.DEFAULT_API_CONFIG,
            preCollectedConsent = null,
            themeMode = ThemeMode.Automatic,
        ),
        locale = Locale.US,
        context = ApplicationProvider.getApplicationContext<Application>(),
        requestExecutor = { request -> requests.add(request) }
    )
}
