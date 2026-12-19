package com.stripe.android.payments

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.auth.PaymentBrowserAuthContract
import com.stripe.android.core.ApiConfiguration
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class StripeBrowserLauncherActivityTest {
    private val contract = PaymentBrowserAuthContract()

    @Test
    fun `start with no args should finish with no setResult`() {
        ActivityScenario.launchActivityForResult(
            StripeBrowserLauncherActivity::class.java,
            Bundle.EMPTY
        ).use { activityScenario ->
            assertThat(activityScenario.state).isEqualTo(Lifecycle.State.DESTROYED)
            val result = parseResult(activityScenario)
            assertThat(result.clientSecret).isNull()
            assertThat(result.flowOutcome).isEqualTo(0)
            assertThat(result.exception).isNull()
            assertThat(result.canCancelSource).isFalse()
            assertThat(result.sourceId).isNull()
            assertThat(result.source).isNull()
            assertThat(result.stripeAccountId).isNull()
        }
    }

    @Test
    @Config(sdk = [30])
    fun `native launch waits for stop and resume before returning success`() {
        val args = createArgs()
        runScenario(args) { scenario ->
            scenario.onActivity { activity ->
                val started = shadowOf(activity).nextStartedActivity
                assertThat(started.action).isEqualTo(Intent.ACTION_VIEW)
                assertThat(started.data).isEqualTo(Uri.parse(args.url))
                assertThat(started.categories).contains(Intent.CATEGORY_BROWSABLE)
                assertThat(started.`package`).isNull()
                assertThat(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isNotEqualTo(0)
                assertThat(started.flags and Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER).isNotEqualTo(0)
                assertThat(activity.isFinishing).isFalse()
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { assertThat(it.isFinishing).isTrue() }
            // Robolectric marks finish() but does not drive the Activity's destruction.
            scenario.moveToState(Lifecycle.State.DESTROYED)

            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_OK)
            assertThat(parseResult(scenario).clientSecret).isEqualTo(args.clientSecret)
        }
    }

    @Test
    @Config(sdk = [30])
    fun `native return without stopping finishes with the existing result exactly once`() {
        val args = createArgs()
        runScenario(args) { scenario ->
            scenario.onActivity { activity ->
                assertThat(shadowOf(activity).nextStartedActivity.action).isEqualTo(Intent.ACTION_VIEW)
                assertThat(activity.isFinishing).isFalse()
                val returnIntent = Intent(context, StripeBrowserLauncherActivity::class.java)
                val instrumentation = InstrumentationRegistry.getInstrumentation()

                // Deliver the proxy's return while still resumed, without an intervening onStop.
                instrumentation.callActivityOnNewIntent(activity, returnIntent)
                assertThat(activity.isFinishing).isTrue()
                val result = shadowOf(activity).resultIntent
                assertThat(shadowOf(activity).resultCode).isEqualTo(Activity.RESULT_OK)
                assertThat(contract.parseResult(Activity.RESULT_OK, result).clientSecret).isEqualTo(args.clientSecret)

                instrumentation.callActivityOnNewIntent(activity, returnIntent)
                assertThat(shadowOf(activity).resultIntent).isSameInstanceAs(result)
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.moveToState(Lifecycle.State.DESTROYED)
            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_OK)
            assertThat(parseResult(scenario).clientSecret).isEqualTo(args.clientSecret)
        }
    }

    @Test
    @Config(sdk = [30])
    fun `recreating native launcher returns existing result without relaunching`() {
        val args = createArgs()
        runScenario(args) { scenario ->
            scenario.onActivity {
                assertThat(shadowOf(it).nextStartedActivity.action).isEqualTo(Intent.ACTION_VIEW)
            }
            scenario.recreate()
            scenario.onActivity {
                assertThat(it.isFinishing).isTrue()
                assertThat(shadowOf(it).nextStartedActivity).isNull()
            }
            scenario.moveToState(Lifecycle.State.DESTROYED)

            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_OK)
            assertThat(parseResult(scenario).clientSecret).isEqualTo(args.clientSecret)
        }
    }

    @Test
    @Config(sdk = [30])
    fun `ActivityNotFoundException from native launch falls back to Custom Tab`() {
        assertBrowserLaunch(createArgs(), installedHandler = InstalledHandler.Browser)
    }

    @Test
    @Config(sdk = [29])
    fun `Android 10 skips native handoff even with an installed handler`() {
        assertBrowserLaunch(createArgs())
    }

    @Test
    @Config(sdk = [30])
    fun `custom return URL does not attempt native launch`() {
        assertBrowserLaunch(createArgs().copy(returnUrl = "example://return"))
    }

    @Test
    @Config(sdk = [30])
    fun `missing return URL does not attempt native launch`() {
        assertBrowserLaunch(createArgs().copy(returnUrl = null))
    }

    @Test
    @Config(sdk = [30])
    fun `forced WebView does not attempt native launch`() {
        assertBrowserLaunch(createArgs().copy(forceInAppWebView = true))
    }

    @Test
    @Config(sdk = [30])
    fun `instant app does not attempt native launch`() {
        assertBrowserLaunch(createArgs().copy(isInstantApp = true))
    }

    @Test
    @Config(sdk = [30])
    fun `without native preference browser behavior is unchanged`() {
        runScenario(createArgs().copy(preferNativeApp = false)) { scenario ->
            scenario.onActivity { activity ->
                val shadow = shadowOf(activity)
                val started = shadow.nextStartedActivityForResult
                assertThat(started.intent.action).isEqualTo(Intent.ACTION_VIEW)
                shadow.receiveResult(started.intent, Activity.RESULT_CANCELED, null)
            }
            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_OK)
            assertThat(parseResult(scenario).clientSecret).isEqualTo(createArgs().clientSecret)
        }
    }

    private fun assertBrowserLaunch(
        args: PaymentBrowserAuthContract.Args,
        installedHandler: InstalledHandler = InstalledHandler.NativeApp,
    ) {
        runScenario(args, installedHandler) { scenario ->
            scenario.onActivity { activity ->
                val started = shadowOf(activity).nextStartedActivityForResult.intent
                assertThat(started.action).isEqualTo(Intent.ACTION_VIEW)
                assertThat(started.hasExtra(androidx.browser.customtabs.CustomTabsIntent.EXTRA_SESSION)).isTrue()
                assertThat(started.flags and Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER).isEqualTo(0)
                assertThat(activity.isFinishing).isFalse()
            }
        }
    }

    private fun nativeIntent(args: PaymentBrowserAuthContract.Args): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(args.url))
            .addCategory(Intent.CATEGORY_BROWSABLE)

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Suppress("DEPRECATION")
    private fun registerHandler(intent: Intent) {
        shadowOf(context.packageManager).addResolveInfoForIntent(
            intent,
            ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = if (intent.categories?.contains(Intent.CATEGORY_BROWSABLE) == true) {
                        "com.example.nativeapp"
                    } else {
                        "com.android.chrome"
                    }
                    name = "PaymentActivity"
                }
            }
        )
    }

    private fun createArgs() = PaymentBrowserAuthContract.Args(
        objectId = "pi_example",
        requestCode = 50000,
        clientSecret = "pi_example_secret_example",
        url = "https://www.paypay.ne.jp/authorize",
        returnUrl = DefaultReturnUrl.create(context).value,
        apiConfiguration = ApiConfiguration.State(ApiKeyFixtures.FAKE_PUBLISHABLE_KEY, null),
        statusBarColor = null,
        isInstantApp = false,
        preferNativeApp = true,
    )

    private enum class InstalledHandler { NativeApp, Browser }

    private fun runScenario(
        args: PaymentBrowserAuthContract.Args,
        installedHandler: InstalledHandler = InstalledHandler.NativeApp,
        block: (ActivityScenario<StripeBrowserLauncherActivity>) -> Unit,
    ) {
        registerHandler(Intent(Intent.ACTION_VIEW, Uri.parse(args.url)))
        if (installedHandler == InstalledHandler.NativeApp) {
            registerHandler(nativeIntent(args))
        }
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        // Robolectric otherwise delivers a service connection with a null component name.
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
            ComponentName("com.android.chrome", "CustomTabsService"),
            Binder(),
        )
        ActivityScenario.launchActivityForResult<StripeBrowserLauncherActivity>(
            Intent(context, StripeBrowserLauncherActivity::class.java).putExtras(args.toBundle())
        ).use(block)
    }

    private fun parseResult(activityScenario: ActivityScenario<*>): PaymentFlowResult.Unvalidated {
        return contract.parseResult(0, activityScenario.result.resultData)
    }
}
