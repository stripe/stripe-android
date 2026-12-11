package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import com.stripe.android.financialconnections.R
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.features.common.FullScreenGenericLoading
import com.stripe.android.financialconnections.presentation.paneViewModel
import com.stripe.android.financialconnections.ui.FinancialConnectionsPreview
import com.stripe.android.financialconnections.ui.theme.Theme
import com.stripe.android.uicore.utils.collectAsState

@Composable
internal fun ManualEntryFailedScreen() {
    val viewModel: ManualEntryFailedViewModel = paneViewModel { ManualEntryFailedViewModel.factory(it) }
    val state by viewModel.stateFlow.collectAsState()

    // Swallow system back unless going back can still lead to a successful verification.
    BackHandler(enabled = !state.allowBackNavigation) {}

    ManualEntryFailedContent(
        state = state,
        onCtaClick = viewModel::onCtaClick,
    )
}

@Composable
private fun ManualEntryFailedContent(
    state: ManualEntryFailedState,
    onCtaClick: () -> Unit,
) {
    val payload = state.payload()
    if (payload == null) {
        FullScreenGenericLoading()
        return
    }
    InstantMicrodepositStatusContent(
        icon = painterResource(
            when (payload.failureType) {
                FailureType.DeferredVerification,
                FailureType.SendingFailure -> R.drawable.stripe_ic_clock
                FailureType.VerificationFailure,
                FailureType.Unknown -> R.drawable.stripe_ic_warning
            }
        ),
        title = payload.title,
        message = payload.message,
        ctaLabel = payload.ctaLabel,
        ctaLoading = state.ctaLoading,
        onCtaClick = onCtaClick,
        onClickableTextClick = {},
    )
}

@Preview(group = "Manual Entry Failed")
@Composable
internal fun ManualEntryFailedPreview(
    @PreviewParameter(ManualEntryFailedPreviewParameterProvider::class) state: ManualEntryFailedState,
) {
    FinancialConnectionsPreview(theme = Theme.Link(ThemeMode.Automatic)) {
        ManualEntryFailedContent(
            state = state,
            onCtaClick = {},
        )
    }
}
