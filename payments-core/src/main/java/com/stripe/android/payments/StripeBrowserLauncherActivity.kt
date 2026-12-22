package com.stripe.android.payments

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePaddingRelative
import com.stripe.android.auth.PaymentBrowserAuthContract
import com.stripe.android.core.exception.StripeException
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.view.PaymentAuthWebViewActivity

/**
 * A transparent activity that launches [PaymentBrowserAuthContract.Args.url] in either
 * Custom Tabs (if available) or a browser.
 *
 * The eventual replacement for [PaymentAuthWebViewActivity].
 *
 * [StripeBrowserLauncherActivity] will only be used when the following are true:
 * - Custom Tabs are available or Chrome is installed
 * - the confirmation request's `return_url` is set to [DefaultReturnUrl.value]
 *
 * See [BrowserCapabilities] and [PaymentBrowserAuthContract.Args.hasDefaultReturnUrl].
 * When [PaymentBrowserAuthContract.Args.preferNativeApp] is set, it first tries to open the URL
 * in a non-browser app that handles it on Android 11 and later.
 */
internal class StripeBrowserLauncherActivity : AppCompatActivity() {
    private val args: PaymentBrowserAuthContract.Args? by lazy {
        PaymentBrowserAuthContract.parseArgs(intent)
    }

    private val viewModel: StripeBrowserLauncherViewModel by viewModels {
        StripeBrowserLauncherViewModel.Factory(requireNotNull(args))
    }

    private var wasStopped = false
    private var launchedNativeApp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val args = args
        if (args == null) {
            finish()
            ErrorReporter.createFallbackInstance(
                applicationContext,
                apiConfigurationProvider = { error("StripeBrowserLauncherActivity was started without arguments.") },
            )
                .report(
                    errorEvent = ErrorReporter.ExpectedErrorEvent.BROWSER_LAUNCHER_NULL_ARGS,
                )
            return
        }

        if (viewModel.hasLaunched) {
            finishWithSuccess(args)
        } else if (args.shouldUseNativeAppLauncher(DefaultReturnUrl.create(this)) && tryLaunchNativeApp(args)) {
            viewModel.hasLaunched = true
            launchedNativeApp = true
        } else {
            launchBrowser(args)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePaddingRelative(bottom = systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The default return URL's proxy starts this singleTask Activity without new arguments.
        if (launchedNativeApp) {
            args?.let(::finishWithSuccess)
        }
    }

    override fun onStop() {
        super.onStop()
        wasStopped = true
    }

    override fun onResume() {
        super.onResume()
        if (launchedNativeApp && wasStopped) {
            args?.let(::finishWithSuccess)
        }
    }

    private fun tryLaunchNativeApp(args: PaymentBrowserAuthContract.Args): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(args.url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
        val launched = try {
            // A new-task launch for result returns immediately, before authentication completes.
            // Wait for the return intent or a manual switch back instead.
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
        viewModel.logNativeAppLaunch(launched)
        return launched
    }

    private fun launchBrowser(args: PaymentBrowserAuthContract.Args) {
        val contract = ActivityResultContracts.StartActivityForResult()
        val launcher = registerForActivityResult(contract) {
            finishWithSuccess(args)
        }

        val intent = viewModel.createLaunchIntent(args)

        try {
            launcher.launch(intent)
            viewModel.hasLaunched = true
        } catch (e: ActivityNotFoundException) {
            ErrorReporter.createFallbackInstance(
                applicationContext,
                apiConfigurationProvider = { args.apiConfiguration },
            )
                .report(
                    errorEvent = ErrorReporter.ExpectedErrorEvent.BROWSER_LAUNCHER_ACTIVITY_NOT_FOUND,
                    stripeException = StripeException.create(e),
                )
            finishWithFailure(args)
        } catch (e: SecurityException) {
            ErrorReporter.createFallbackInstance(
                applicationContext,
                apiConfigurationProvider = { args.apiConfiguration },
            )
                .report(
                    errorEvent = ErrorReporter.ExpectedErrorEvent.BROWSER_LAUNCHER_ACTIVITY_NOT_FOUND,
                    stripeException = StripeException.create(e),
                )
            finishWithFailure(args)
        }
    }

    private fun finishWithSuccess(args: PaymentBrowserAuthContract.Args) {
        if (isFinishing) return
        setResult(
            Activity.RESULT_OK,
            viewModel.getResultIntent(args)
        )
        finish()
    }

    private fun finishWithFailure(args: PaymentBrowserAuthContract.Args) {
        setResult(
            Activity.RESULT_OK,
            viewModel.getFailureIntent(args)
        )
        finish()
    }
}
