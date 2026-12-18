package com.stripe.android.payments

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.auth.PaymentBrowserAuthContract
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.browser.BrowserCapabilities
import com.stripe.android.core.networking.AnalyticsRequest
import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.networking.PaymentAnalyticsRequestFactory
import com.stripe.android.testing.ViewModelStoreTestRule
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test

@RunWith(RobolectricTestRunner::class)
class StripeBrowserLauncherViewModelTest {
    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val analyticsRequests = Turbine<AnalyticsRequest>()
    private val analyticsRequestExecutor = AnalyticsRequestExecutor {
        analyticsRequests.add(it)
    }
    private val analyticsRequestFactory = PaymentAnalyticsRequestFactory(
        context = application,
        publishableKeyProvider = { ApiKeyFixtures.FAKE_PUBLISHABLE_KEY },
    )

    private val savedStateHandle = SavedStateHandle()

    @Test
    fun `createLaunchIntent() sets URL and logs Custom Tabs event`() {
        val viewModel = createViewModel()
        val launchIntent = viewModel.createLaunchIntent(ARGS)

        assertThat(launchIntent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(launchIntent.data).isEqualTo(Uri.parse("https://bank.com"))
        assertThat(analyticsRequests.takeItem().params["event"])
            .isEqualTo("stripe_android.auth_with_customtabs")
        analyticsRequests.ensureAllEventsConsumed()
    }

    @Test
    fun `logCapabilities() should log expected event when not using Chrome Custom Tabs`() {
        val viewModel = createViewModel(browserCapabilities = BrowserCapabilities.Unknown)

        viewModel.createLaunchIntent(ARGS)
        assertThat(analyticsRequests.takeItem().params["event"])
            .isEqualTo("stripe_android.auth_with_defaultbrowser")
        analyticsRequests.ensureAllEventsConsumed()
    }

    @Test
    fun `getResultIntent() with shouldCancelSource=true should include expected PaymentFlowResult`() {
        val viewModel = createViewModel()
        val intent = viewModel.getResultIntent(
            ARGS.copy(shouldCancelSource = true)
        )
        val result = intent.getParcelableExtra<PaymentFlowResult.Unvalidated>("extra_args")
        assertThat(result)
            .isEqualTo(
                PaymentFlowResult.Unvalidated(
                    clientSecret = "pi_1F7J1aCRMbs6FrXfaJcvbxF6_secret_mIuDLsSfoo1m6s",
                    canCancelSource = true,
                    sourceId = "",
                    stripeAccountId = "acct_123",
                )
            )
    }

    @Test
    fun `hasLaunched should set entry on savedStateHandle`() {
        val viewModel = createViewModel()
        assertThat(
            savedStateHandle.contains(StripeBrowserLauncherViewModel.KEY_HAS_LAUNCHED)
        ).isFalse()

        viewModel.hasLaunched = true

        assertThat(
            savedStateHandle.contains(StripeBrowserLauncherViewModel.KEY_HAS_LAUNCHED)
        ).isTrue()
    }

    @Test
    fun `native launch success logs native app event`() {
        createViewModel().logNativeAppLaunch(true)

        assertThat(analyticsRequests.takeItem().params["event"])
            .isEqualTo("stripe_android.auth_with_nativeapp")
        analyticsRequests.ensureAllEventsConsumed()
    }

    @Test
    fun `native launch failure logs unavailable event`() {
        createViewModel().logNativeAppLaunch(false)

        assertThat(analyticsRequests.takeItem().params["event"])
            .isEqualTo("stripe_android.auth_nativeapp_unavailable")
        analyticsRequests.ensureAllEventsConsumed()
    }

    private fun createViewModel(
        browserCapabilities: BrowserCapabilities = BrowserCapabilities.CustomTabs,
    ): StripeBrowserLauncherViewModel {
        return StripeBrowserLauncherViewModel(
            analyticsRequestExecutor = analyticsRequestExecutor,
            paymentAnalyticsRequestFactory = analyticsRequestFactory,
            browserCapabilities = browserCapabilities,
            customTabsPackage = null,
            resolveErrorMessage = "Unable to resolve things",
            savedStateHandle = savedStateHandle,
        ).also { viewModelStoreRule.track(it) }
    }

    private companion object {
        private val ARGS = PaymentBrowserAuthContract.Args(
            objectId = "pi_1F7J1aCRMbs6FrXfaJcvbxF6",
            requestCode = 50000,
            clientSecret = "pi_1F7J1aCRMbs6FrXfaJcvbxF6_secret_mIuDLsSfoo1m6s",
            url = "https://bank.com",
            statusBarColor = Color.RED,
            apiConfiguration = ApiConfiguration.State(ApiKeyFixtures.FAKE_PUBLISHABLE_KEY, "acct_123"),
            isInstantApp = false,
            preferNativeApp = false,
        )
    }
}
