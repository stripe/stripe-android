package com.stripe.android.link.ui.verification

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.stripe.android.uicore.utils.collectAsState

@Composable
internal fun VerificationScreen(
    viewModel: VerificationViewModel
) {
    val state by viewModel.viewState.collectAsState()

    // Takes precedence over the screen-level back handler in LinkContent while there's a previous step.
    BackHandler(enabled = state.authFlow?.canGoBack == true, onBack = viewModel::onNavigateBack)

    VerificationBody(
        state = state,
        otpElement = viewModel.otpElement,
        phoneNumberController = viewModel.phoneNumberController,
        onBack = viewModel::onBack,
        onNavigateBack = viewModel::onNavigateBack,
        onChangeEmailClick = viewModel::onChangeEmailButtonClicked,
        onResendCodeClick = viewModel::resendCode,
        onEmailCodeClick = viewModel::onEmailCodeClicked,
        onPhoneNumberSubmitted = viewModel::onPhoneNumberSubmitted,
        onFocusRequested = viewModel::onFocusRequested,
        didShowCodeSentNotification = viewModel::didShowCodeSentNotification,
        onConsentShown = viewModel::onConsentShown
    )
}
