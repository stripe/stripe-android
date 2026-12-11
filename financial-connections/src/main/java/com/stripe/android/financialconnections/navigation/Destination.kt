package com.stripe.android.financialconnections.navigation

import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.stripe.android.financialconnections.features.accountpicker.AccountPickerScreen
import com.stripe.android.financialconnections.features.accountupdate.AccountUpdateRequiredModal
import com.stripe.android.financialconnections.features.attachpayment.AttachPaymentScreen
import com.stripe.android.financialconnections.features.consent.ConsentScreen
import com.stripe.android.financialconnections.features.error.ErrorScreen
import com.stripe.android.financialconnections.features.exit.ExitModal
import com.stripe.android.financialconnections.features.genericerror.GenericErrorScreen
import com.stripe.android.financialconnections.features.institutionpicker.InstitutionPickerScreen
import com.stripe.android.financialconnections.features.linkaccountpicker.LinkAccountPickerScreen
import com.stripe.android.financialconnections.features.manualentry.ManualEntryScreen
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntryAmountsVerificationScreen
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntryFailedScreen
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntryHavingTroubleSheet
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntrySendingMicrodepositScreen
import com.stripe.android.financialconnections.features.manualentrysuccess.ManualEntrySuccessScreen
import com.stripe.android.financialconnections.features.networkinglinkloginwarmup.NetworkingLinkLoginWarmupScreen
import com.stripe.android.financialconnections.features.networkinglinksignup.NetworkingLinkSignupScreen
import com.stripe.android.financialconnections.features.networkinglinkverification.NetworkingLinkVerificationScreen
import com.stripe.android.financialconnections.features.networkingsavetolinkverification.NetworkingSaveToLinkVerificationScreen
import com.stripe.android.financialconnections.features.notice.NoticeSheet
import com.stripe.android.financialconnections.features.partnerauth.PartnerAuthScreen
import com.stripe.android.financialconnections.features.reset.ResetScreen
import com.stripe.android.financialconnections.features.streamlinedconsent.IDConsentContentScreen
import com.stripe.android.financialconnections.features.streamlinedconsent.StreamlinedConsentScreen
import com.stripe.android.financialconnections.features.success.SuccessScreen
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.navigation.bottomsheet.LifecycleAwareContent
import com.stripe.android.financialconnections.navigation.bottomsheet.bottomSheet
import com.stripe.android.financialconnections.presentation.parentViewModel

/**
 * Represents a destination in the financial connections flow.
 *
 * @param route The route of the destination.
 * @param logPaneLaunched Whether the destination is a real pane that should log the pane launched event.
 */
internal sealed class Destination(
    protected val route: String,
    val logPaneLaunched: Boolean,
    extraArgs: List<NamedNavArgument> = emptyList(),
    protected val composable: @Composable (NavBackStackEntry) -> Unit
) {

    val arguments = listOf(
        navArgument(KEY_REFERRER) {
            type = NavType.StringType
            nullable = true
        },
    ) + extraArgs

    val fullRoute: String by lazy {
        val placeholders = arguments.map { it.name }.associateWith { "{$it}" }
        route.appendParamValues(placeholders)
    }

    @Composable
    fun Composable(navBackStackEntry: NavBackStackEntry) {
        val viewModel = parentViewModel()
        // prevents the launched event to be re-triggered on configuration changes
        var paneLaunchedTriggered by rememberSaveable { mutableStateOf(false) }
        if (!paneLaunchedTriggered) {
            LaunchedEffect(Unit) {
                viewModel.onPaneLaunched(
                    referrer = referrer(navBackStackEntry.arguments),
                    pane = navBackStackEntry.destination.pane
                )
                paneLaunchedTriggered = true
            }
        }
        composable(navBackStackEntry)
    }

    /**
     * Builds the navigation route with provided [referrer].
     */
    operator fun invoke(
        referrer: Pane,
        extraArgs: Map<String, String?> = emptyMap()
    ): String = route.appendParamValues(extraArgs.plus(KEY_REFERRER to referrer.value))

    data object InstitutionPicker : Destination(
        route = Pane.INSTITUTION_PICKER.value,
        logPaneLaunched = true,
        composable = { InstitutionPickerScreen(it) },
    )

    data object Consent : Destination(
        route = Pane.CONSENT.value,
        logPaneLaunched = true,
        composable = { ConsentScreen() },
    )

    data object IDConsentContent : Destination(
        route = Pane.ID_CONSENT_CONTENT.value,
        logPaneLaunched = true,
        composable = { IDConsentContentScreen() },
    )

    data object StreamlinedConsent : Destination(
        route = Pane.STREAMLINED_CONSENT.value,
        logPaneLaunched = true,
        composable = { StreamlinedConsentScreen() },
    )

    data object PartnerAuthDrawer : Destination(
        route = Pane.PARTNER_AUTH_DRAWER.value,
        logPaneLaunched = true,
        composable = {
            PartnerAuthScreen(
                pane = Pane.PARTNER_AUTH,
                inModal = true,
                autoLaunchAuthSession = false,
            )
        }
    )

    data object PartnerAuth : Destination(
        route = Pane.PARTNER_AUTH.value,
        extraArgs = listOf(
            navArgument(KEY_AUTO_LAUNCH_AUTH_SESSION) {
                type = NavType.StringType
                nullable = true
            }
        ),
        logPaneLaunched = true,
        composable = {
            PartnerAuthScreen(
                pane = Pane.PARTNER_AUTH,
                inModal = false,
                autoLaunchAuthSession = autoLaunchAuthSession(it.arguments),
            )
        }
    )

    data object AccountPicker : Destination(
        route = Pane.ACCOUNT_PICKER.value,
        logPaneLaunched = true,
        composable = { AccountPickerScreen() }
    )

    data object Success : Destination(
        route = Pane.SUCCESS.value,
        logPaneLaunched = true,
        composable = { SuccessScreen() }
    )

    data object ManualEntry : Destination(
        route = Pane.MANUAL_ENTRY.value,
        logPaneLaunched = true,
        composable = { ManualEntryScreen() }
    )

    data object AttachLinkedPaymentAccount : Destination(
        route = Pane.ATTACH_LINKED_PAYMENT_ACCOUNT.value,
        logPaneLaunched = true,
        composable = { AttachPaymentScreen() }
    )

    data object NetworkingLinkSignup : Destination(
        route = Pane.NETWORKING_LINK_SIGNUP_PANE.value,
        logPaneLaunched = true,
        composable = { NetworkingLinkSignupScreen() }
    )

    data object LinkLogin : Destination(
        route = Pane.LINK_LOGIN.value,
        logPaneLaunched = true,
        composable = { NetworkingLinkSignupScreen() }
    )

    data object NetworkingLinkLoginWarmup : Destination(
        route = Pane.NETWORKING_LINK_LOGIN_WARMUP.value,
        extraArgs = listOf(
            navArgument(KEY_NEXT_PANE_ON_DISABLE_NETWORKING) {
                type = NavType.StringType
                nullable = true
            }
        ),
        logPaneLaunched = true,
        composable = { NetworkingLinkLoginWarmupScreen(it) }
    )

    data object NetworkingLinkVerification : Destination(
        route = Pane.NETWORKING_LINK_VERIFICATION.value,
        logPaneLaunched = true,
        composable = { NetworkingLinkVerificationScreen() }
    )

    data object NetworkingSaveToLinkVerification : Destination(
        route = Pane.NETWORKING_SAVE_TO_LINK_VERIFICATION.value,
        logPaneLaunched = true,
        composable = { NetworkingSaveToLinkVerificationScreen() }
    )

    data object LinkAccountPicker : Destination(
        route = Pane.LINK_ACCOUNT_PICKER.value,
        logPaneLaunched = true,
        composable = { LinkAccountPickerScreen() },
    )

    data object Reset : Destination(
        route = Pane.RESET.value,
        logPaneLaunched = true,
        composable = { ResetScreen() }
    )

    data object Exit : Destination(
        route = Pane.EXIT.value,
        logPaneLaunched = false,
        composable = { ExitModal(it) }
    )

    data object Notice : Destination(
        route = Pane.NOTICE.value,
        logPaneLaunched = false,
        composable = { NoticeSheet(it) },
    )

    data object AccountUpdateRequired : Destination(
        route = Pane.ACCOUNT_UPDATE_REQUIRED.value,
        logPaneLaunched = false,
        composable = { AccountUpdateRequiredModal(it) },
    )

    data object Error : Destination(
        route = Pane.UNEXPECTED_ERROR.value,
        logPaneLaunched = false,
        composable = { ErrorScreen() }
    )

    data object UnknownPane : Destination(
        route = Pane.UNKNOWN.value,
        logPaneLaunched = false,
        composable = { ErrorScreen() }
    )

    data object GenericError : Destination(
        route = Pane.GENERIC_ERROR.value,
        logPaneLaunched = true,
        composable = { GenericErrorScreen() }
    )

    data object BankAuthRepair : Destination(
        route = Pane.BANK_AUTH_REPAIR.value,
        logPaneLaunched = true,
        composable = {
            PartnerAuthScreen(
                pane = Pane.BANK_AUTH_REPAIR,
                inModal = false,
                autoLaunchAuthSession = false,
            )
        }
    )

    data object ManualEntrySuccess : Destination(
        route = Pane.MANUAL_ENTRY_SUCCESS.value,
        logPaneLaunched = true,
        composable = { ManualEntrySuccessScreen(pane = Pane.MANUAL_ENTRY_SUCCESS) }
    )

    data object ManualEntrySendingMicrodeposit : Destination(
        route = Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE.value,
        logPaneLaunched = true,
        composable = { ManualEntrySendingMicrodepositScreen() }
    )

    data object ManualEntryAmountsVerification : Destination(
        route = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE.value,
        logPaneLaunched = true,
        composable = { ManualEntryAmountsVerificationScreen() }
    )

    data object ManualEntryHavingTroubleDrawer : Destination(
        route = Pane.MANUAL_ENTRY_HAVING_TROUBLE_DRAWER.value,
        logPaneLaunched = false,
        composable = { ManualEntryHavingTroubleSheet() }
    )

    data object ManualEntryFailed : Destination(
        route = Pane.MANUAL_ENTRY_FAILED_PANE.value,
        logPaneLaunched = true,
        composable = { ManualEntryFailedScreen() }
    )

    data object ManualEntrySuccessPane : Destination(
        route = Pane.MANUAL_ENTRY_SUCCESS_PANE.value,
        logPaneLaunched = true,
        composable = { ManualEntrySuccessScreen(pane = Pane.MANUAL_ENTRY_SUCCESS_PANE) }
    )

    companion object {
        internal fun referrer(args: Bundle?): Pane? = args
            ?.getString(KEY_REFERRER)
            ?.let { value -> Pane.entries.firstOrNull { it.value == value } }

        internal fun autoLaunchAuthSession(args: Bundle?): Boolean = args
            ?.getString(KEY_AUTO_LAUNCH_AUTH_SESSION)
            .toBoolean()

        const val KEY_REFERRER = "referrer"
        const val KEY_NEXT_PANE_ON_DISABLE_NETWORKING = "next_pane_on_disable_networking"
        const val KEY_AUTO_LAUNCH_AUTH_SESSION = "auto_launch_auth_session"
    }
}

internal fun String.appendParamValues(params: Map<String, String?>): String {
    if (params.isEmpty()) return this
    val uriBuilder = Uri.parse(this).buildUpon()
    params.forEach { (key, value) ->
        if (value != null) uriBuilder.appendQueryParameter(key, value)
    }
    return uriBuilder.build().toString()
}

internal fun NavGraphBuilder.composable(
    destination: Destination,
    deepLinks: List<NavDeepLink> = emptyList(),
) {
    composable(
        route = destination.fullRoute,
        arguments = destination.arguments,
        deepLinks = deepLinks,
        content = { destination.Composable(navBackStackEntry = it) }
    )
}

internal fun NavGraphBuilder.bottomSheet(
    destination: Destination,
    deepLinks: List<NavDeepLink> = emptyList(),
) {
    bottomSheet(
        route = destination.fullRoute,
        arguments = destination.arguments,
        deepLinks = deepLinks,
        content = { navBackStackEntry ->
            LifecycleAwareContent(navBackStackEntry) {
                destination.Composable(navBackStackEntry = navBackStackEntry)
            }
        }
    )
}
