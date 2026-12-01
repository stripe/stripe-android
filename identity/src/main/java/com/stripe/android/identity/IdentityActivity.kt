package com.stripe.android.identity

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AlertDialog
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.core.content.res.use
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import com.stripe.android.camera.CameraPermissionCheckingActivity
import com.stripe.android.camera.framework.time.asEpochMillisecondsComparableTimeMark
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.injection.Injectable
import com.stripe.android.core.injection.Injector
import com.stripe.android.core.injection.UIContext
import com.stripe.android.core.injection.injectWithFallback
import com.stripe.android.identity.IdentityVerificationSheet.VerificationFlowResult
import com.stripe.android.identity.injection.DaggerIdentityActivityFallbackComponent
import com.stripe.android.identity.injection.IdentityActivitySubcomponent
import com.stripe.android.identity.navigation.ConfirmationDestination
import com.stripe.android.identity.navigation.ConsentDestination
import com.stripe.android.identity.navigation.ErrorDestination
import com.stripe.android.identity.navigation.ErrorDestination.Companion.ARG_SHOULD_FAIL
import com.stripe.android.identity.navigation.IdentityNavGraph
import com.stripe.android.identity.navigation.IndividualWelcomeDestination
import com.stripe.android.identity.navigation.navigateToFinalErrorScreen
import com.stripe.android.identity.ui.IdentityTheme
import com.stripe.android.identity.ui.IdentityTopBarState
import com.stripe.android.identity.viewmodel.IdentityViewModel
import javax.inject.Inject
import javax.inject.Provider
import kotlin.coroutines.CoroutineContext
import com.google.android.material.R as MaterialR

/**
 * Host activity to perform Identity verification.
 */
internal class IdentityActivity :
    CameraPermissionCheckingActivity(),
    VerificationFlowFinishable,
    FallbackUrlLauncher,
    Injectable<Context> {
    @VisibleForTesting
    internal lateinit var navController: NavController

    private lateinit var onBackPressedCallback: IdentityOnBackPressedHandler

    @VisibleForTesting
    internal var viewModelFactory: ViewModelProvider.Factory =
        IdentityViewModel.IdentityViewModelFactory(
            { application },
            { uiContext },
            { workContext },
            { subcomponent },
            { finishWithResult(it) }
        )

    private val starterArgs: IdentityVerificationSheetContract.Args by lazy {
        requireNotNull(IdentityVerificationSheetContract.Args.fromIntent(intent)) {
            EMPTY_ARG_ERROR
        }
    }

    private val identityViewModel: IdentityViewModel by viewModels { viewModelFactory }

    private lateinit var fallbackUrlLauncher: ActivityResultLauncher<Intent>

    lateinit var subcomponent: IdentityActivitySubcomponent

    @Inject
    lateinit var subComponentBuilderProvider: Provider<IdentityActivitySubcomponent.Factory>

    @Inject
    @UIContext
    lateinit var uiContext: CoroutineContext

    @Inject
    @IOContext
    lateinit var workContext: CoroutineContext

    override fun fallbackInitialize(arg: Context): Injector? {
        DaggerIdentityActivityFallbackComponent.factory()
            .create(arg).inject(this)
        return null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PRESENTED, true)
    }

    @ExperimentalMaterialApi
    override fun onCreate(savedInstanceState: Bundle?) {
        ensureCompatibleTheme()
        super.onCreate(savedInstanceState)
        restrictOrientationOnPhones(resources.configuration)
        enableEdgeToEdge()
        injectWithFallback(
            starterArgs.injectorKey,
            this.applicationContext
        )
        subcomponent = subComponentBuilderProvider.get()
            .create(
                args = starterArgs,
                cameraPermissionEnsureable = this,
                appSettingsOpenable = this,
                verificationFlowFinishable = this,
                identityViewModelFactory = viewModelFactory,
                viewModelStoreOwner = this,
                fallbackUrlLauncher = this,
            )
        identityViewModel.retrieveAndBufferVerificationPage()
        identityViewModel.initializeTfLite()
        identityViewModel.registerActivityResultCaller(this)
        fallbackUrlLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            identityViewModel.observeForVerificationPage(
                this,
                onSuccess = {
                    finishWithResult(
                        if (it.submitted) {
                            identityViewModel.identityAnalyticsRequestFactory
                                .verificationSucceeded(
                                    isFromFallbackUrl = true,
                                    lastScreenName = identityViewModel.analyticsLastScreenName
                                )
                            VerificationFlowResult.Completed
                        } else {
                            identityViewModel.identityAnalyticsRequestFactory
                                .verificationCanceled(
                                    isFromFallbackUrl = true,
                                    lastScreenName = identityViewModel.analyticsLastScreenName
                                )
                            VerificationFlowResult.Canceled
                        }
                    )
                },
                onFailure = {
                    identityViewModel.identityAnalyticsRequestFactory.verificationFailed(
                        isFromFallbackUrl = true,
                        throwable = IllegalStateException(it),
                        lastScreenName = identityViewModel.analyticsLastScreenName
                    )
                    finishWithResult(VerificationFlowResult.Failed(IllegalStateException(it)))
                }
            )
        }

        identityViewModel.observeForVerificationPage(
            this,
            onSuccess = {
                if (savedInstanceState?.getBoolean(KEY_PRESENTED, false) != true) {
                    identityViewModel.identityAnalyticsRequestFactory.sheetPresented()
                }
            },
            onFailure = {
                identityViewModel.errorCause.postValue(it)
                navController.navigateToFinalErrorScreen(this)
            }
        )

        identityViewModel.screenTracker.screenTransitionStart(
            startedAt = starterArgs.presentTime.asEpochMillisecondsComparableTimeMark()
        )
        supportActionBar?.hide()

        setContent {
            var topBarState by remember {
                mutableStateOf(IdentityTopBarState.GO_BACK)
            }
            IdentityTheme(
                brandColor = starterArgs.brandColor,
                primaryButtonStyle = starterArgs.primaryButtonStyle,
                secondaryButtonStyle = starterArgs.secondaryButtonStyle
            ) {
                val statusBarBackground = MaterialTheme.colors.background
                val useDarkStatusBarIcons =
                    statusBarBackground.luminance() > LIGHT_STATUS_BAR_LUMINANCE_THRESHOLD
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView)
                        .isAppearanceLightStatusBars = useDarkStatusBarIcons
                }
                IdentityNavGraph(
                    identityViewModel = identityViewModel,
                    fallbackUrlLauncher = this,
                    appSettingsOpenable = this,
                    cameraPermissionEnsureable = this,
                    verificationFlowFinishable = this,
                    documentScanViewModelFactory = subcomponent.documentScanViewModelFactory,
                    selfieScanViewModelFactory = subcomponent.selfieScanViewModelFactory,
                    topBarState = topBarState,
                    onTopBarNavigationClick = {
                        onBackPressedCallback.handleOnBackPressed()
                    },
                ) {
                    this.navController = it
                    onBackPressedCallback =
                        IdentityOnBackPressedHandler(
                            this,
                            navController,
                            identityViewModel
                        )
                    onBackPressedDispatcher.addCallback(this, onBackPressedCallback)

                    navController.addOnDestinationChangedListener { _, destination, args ->
                        // Note: args is a Bundle created from arguments in route
                        onBackPressedCallback.updateState(destination, args)
                        topBarState = updateTopBarState(destination, args)
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        restrictOrientationOnPhones(newConfig)
    }

    /**
     * Keeps phones in portrait because the camera screens don't fit a landscape phone's height.
     * Uses the smallest width, which doesn't change on rotation (unlike the current width and
     * height), and the same 600dp boundary above which Android 17 ignores orientation requests.
     */
    @VisibleForTesting
    internal fun restrictOrientationOnPhones(configuration: Configuration) {
        requestedOrientation = if (configuration.smallestScreenWidthDp < LARGE_SCREEN_MIN_WIDTH_DP) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    @VisibleForTesting
    internal fun ensureCompatibleTheme() {
        // Preserve supported host themes so Identity can continue to inherit their styling.
        // Other hosts need a Material theme for both AppCompat and the Compose theme adapter.
        val isMaterialTheme = obtainStyledAttributes(intArrayOf(MaterialR.attr.isMaterialTheme)).use {
            it.hasValue(0)
        }
        if (!isMaterialTheme) {
            setTheme(MaterialR.style.Theme_MaterialComponents_DayNight_NoActionBar)
        }
    }

    override fun finishWithResult(result: VerificationFlowResult) {
        identityViewModel.identityAnalyticsRequestFactory.sheetClosed(
            sessionResult = result.toAnalyticsSessionResult(),
            lastScreenName = identityViewModel.analyticsLastScreenName
        )
        setResult(
            Activity.RESULT_OK,
            Intent().putExtras(result.toBundle())
        )
        finish()
    }

    /**
     * Display the permission rational dialog without writing PERMISSION_RATIONALE_SHOWN, this would
     * prevent [showPermissionDeniedDialog] from being called and always trigger
     * [CameraPermissionCheckingActivity.requestCameraPermission].
     */
    override fun showPermissionRationaleDialog() {
        identityViewModel.identityAnalyticsRequestFactory.cameraPermissionRationaleShown()
        val builder = AlertDialog.Builder(this)
        builder.setMessage(R.string.stripe_camera_permission_rationale)
            .setPositiveButton(R.string.stripe_ok) { _, _ ->
                requestCameraPermission()
            }
        builder.show()
    }

    // This should have neve been invoked as PERMISSION_RATIONALE_SHOWN is never written.
    // Identity has its own CameraPermissionDeniedFragment to handle this case.
    override fun showPermissionDeniedDialog() {
        // no-op
    }

    private fun updateTopBarState(destination: NavDestination, args: Bundle?) =
        // Toggle the navigation button UI
        when (destination.route) {
            ConsentDestination.ROUTE.route -> {
                IdentityTopBarState.CLOSE
            }

            ConfirmationDestination.ROUTE.route -> {
                IdentityTopBarState.CLOSE
            }

            ErrorDestination.ROUTE.route -> {
                if (args?.getBoolean(ARG_SHOULD_FAIL, false) == true) {
                    IdentityTopBarState.CLOSE
                } else {
                    IdentityTopBarState.GO_BACK
                }
            }

            IndividualWelcomeDestination.ROUTE.route -> {
                IdentityTopBarState.CLOSE
            }

            else -> {
                IdentityTopBarState.GO_BACK
            }
        }

    override fun launchFallbackUrl(fallbackUrl: String) {
        val customTabsIntent = CustomTabsIntent.Builder()
            .build()
        customTabsIntent.intent.data = Uri.parse(fallbackUrl)
        fallbackUrlLauncher.launch(customTabsIntent.intent)
    }

    private companion object {
        const val EMPTY_ARG_ERROR =
            "IdentityActivity was started without arguments"

        const val KEY_PRESENTED = "presented"

        const val LIGHT_STATUS_BAR_LUMINANCE_THRESHOLD = 0.5f

        const val LARGE_SCREEN_MIN_WIDTH_DP = 600
    }
}

private fun VerificationFlowResult.toAnalyticsSessionResult(): String = when (this) {
    VerificationFlowResult.Completed -> "completed"
    VerificationFlowResult.Canceled -> "canceled"
    is VerificationFlowResult.Failed -> "failed"
}
