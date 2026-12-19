package com.stripe.android.link.ui.updatecard

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.stripe.android.link.theme.StripeThemeForLink
import com.stripe.android.link.ui.ErrorText
import com.stripe.android.link.ui.LinkLoadingScreen
import com.stripe.android.link.ui.PrimaryButton
import com.stripe.android.link.ui.ScrollableTopLevelColumn
import com.stripe.android.link.ui.wallet.LinkHintMessageView
import com.stripe.android.link.ui.wallet.LinkHintStyle
import com.stripe.android.paymentsheet.ui.CardDetailsEditUI
import com.stripe.android.paymentsheet.ui.EditCardDetailsInteractor
import com.stripe.android.uicore.strings.resolve
import com.stripe.android.uicore.utils.collectAsState

@Composable
internal fun UpdateCardScreen(viewModel: UpdateCardScreenViewModel) {
    val state by viewModel.state.collectAsState()
    val interactor by viewModel.interactor.collectAsState()
    when (val currentInteractor = interactor) {
        null -> LinkLoadingScreen()
        else -> UpdateCardScreenBody(
            interactor = currentInteractor,
            state = state,
            onUpdateClicked = viewModel::onUpdateClicked,
            onDisabledButtonClicked = viewModel::onDisabledUpdateClicked,
        )
    }
}

@Composable
internal fun UpdateCardScreenBody(
    interactor: EditCardDetailsInteractor,
    state: UpdateCardScreenState,
    onUpdateClicked: () -> Unit,
    onDisabledButtonClicked: () -> Unit
) {
    val focusManager = LocalFocusManager.current

    ScrollableTopLevelColumn {
        StripeThemeForLink {
            CardDetailsEditUI(
                editCardDetailsInteractor = interactor,
                spacing = 16.dp,
            )
        }

        state.thisIsYourDefaultHint?.let { hint ->
            LinkHintMessageView(
                modifier = Modifier.padding(top = 16.dp),
                hint = hint,
                style = LinkHintStyle.Outlined,
            )
        }

        state.error?.let {
            ErrorText(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                text = it.resolve(),
            )
        }

        PrimaryButton(
            modifier = Modifier.padding(vertical = 16.dp),
            label = state.primaryButtonLabel.resolve(),
            state = state.primaryButtonState,
            allowedDisabledClicks = true,
            onButtonClick = {
                focusManager.clearFocus()
                onUpdateClicked()
            },
            onDisabledButtonClick = {
                onDisabledButtonClicked()
            }
        )
    }
}
