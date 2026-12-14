package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import com.stripe.android.financialconnections.R
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.features.common.FullScreenGenericLoading
import com.stripe.android.financialconnections.presentation.paneViewModel
import com.stripe.android.financialconnections.ui.FinancialConnectionsPreview
import com.stripe.android.financialconnections.ui.theme.Theme
import com.stripe.android.uicore.utils.collectAsState

@Composable
internal fun ManualEntrySendingMicrodepositScreen() {
    val viewModel: ManualEntrySendingMicrodepositViewModel = paneViewModel {
        ManualEntrySendingMicrodepositViewModel.factory(it)
    }
    val state by viewModel.stateFlow.collectAsState()
    ManualEntrySendingMicrodepositContent(
        state = state,
        onContinueClick = viewModel::onContinueClick,
    )
}

@Composable
private fun ManualEntrySendingMicrodepositContent(
    state: ManualEntrySendingMicrodepositState,
    onContinueClick: () -> Unit,
) {
    val payload = state.payload()
    if (payload == null) {
        FullScreenGenericLoading()
        return
    }
    InstantMicrodepositStatusContent(
        icon = painterResource(R.drawable.stripe_ic_send),
        title = payload.title,
        message = payload.message,
        ctaLabel = payload.ctaLabel,
        ctaLoading = false,
        onCtaClick = onContinueClick,
        onClickableTextClick = {},
    )
}

@Preview(group = "Manual Entry Sending Microdeposit")
@Composable
internal fun ManualEntrySendingMicrodepositPreview() {
    FinancialConnectionsPreview(theme = Theme.Link(ThemeMode.Automatic)) {
        ManualEntrySendingMicrodepositContent(
            state = InstantMicrodepositPreviewData.sendingState(),
            onContinueClick = {},
        )
    }
}
