package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.stripe.android.core.exception.StripeException
import com.stripe.android.financialconnections.R
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.features.common.FullScreenGenericLoading
import com.stripe.android.financialconnections.presentation.Async.Fail
import com.stripe.android.financialconnections.presentation.Async.Loading
import com.stripe.android.financialconnections.presentation.paneViewModel
import com.stripe.android.financialconnections.ui.FinancialConnectionsPreview
import com.stripe.android.financialconnections.ui.TextResource
import com.stripe.android.financialconnections.ui.components.AnnotatedText
import com.stripe.android.financialconnections.ui.components.FinancialConnectionsButton
import com.stripe.android.financialconnections.ui.components.clickableSingle
import com.stripe.android.financialconnections.ui.sdui.fromHtml
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.colors
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.typography
import com.stripe.android.financialconnections.ui.theme.Layout
import com.stripe.android.financialconnections.ui.theme.StripeThemeForConnections
import com.stripe.android.financialconnections.ui.theme.Theme
import com.stripe.android.financialconnections.ui.theme.isLink
import com.stripe.android.uicore.elements.TextField
import com.stripe.android.uicore.elements.TextFieldController
import com.stripe.android.uicore.elements.TextFieldSection
import com.stripe.android.uicore.utils.collectAsState

@Composable
internal fun ManualEntryAmountsVerificationScreen() {
    val viewModel: ManualEntryAmountsVerificationViewModel = paneViewModel {
        ManualEntryAmountsVerificationViewModel.factory(it)
    }
    val state by viewModel.stateFlow.collectAsState()
    val isValidForm by viewModel.isValidForm.collectAsState()

    // The microdeposits were already sent: going back isn't supported.
    BackHandler(true) {}

    ManualEntryAmountsVerificationContent(
        state = state,
        firstAmountController = viewModel.firstAmountController,
        secondAmountController = viewModel.secondAmountController,
        isValidForm = isValidForm,
        onFirstAmountFocused = viewModel::onFirstAmountFocused,
        onSecondAmountFocused = viewModel::onSecondAmountFocused,
        onHavingTroubleClick = viewModel::onHavingTroubleClick,
        onSubmit = viewModel::onSubmit,
        autoFocus = true,
    )
}

@Composable
private fun ManualEntryAmountsVerificationContent(
    state: ManualEntryAmountsVerificationState,
    firstAmountController: TextFieldController,
    secondAmountController: TextFieldController,
    isValidForm: Boolean,
    onFirstAmountFocused: () -> Unit,
    onSecondAmountFocused: () -> Unit,
    onHavingTroubleClick: () -> Unit,
    onSubmit: () -> Unit,
    autoFocus: Boolean,
) {
    val payload = state.payload()
    if (payload == null) {
        FullScreenGenericLoading()
        return
    }
    val loading = state.verifyMicrodeposit is Loading
    val verifyError = (state.verifyMicrodeposit as? Fail)?.error
    val firstFocusRequester = remember { FocusRequester() }

    if (autoFocus) {
        LaunchedEffect(Unit) { firstFocusRequester.requestFocus() }
    }

    Layout(
        // The inline error sits right above the CTA: a footer shadow would read as a divider above it.
        showFooterShadowWhenScrollable = false,
        body = {
            Header(title = payload.title, message = payload.message)
            Spacer(modifier = Modifier.size(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(
                    controller = firstAmountController,
                    enabled = !loading,
                    imeAction = ImeAction.Next,
                    onFocused = onFirstAmountFocused,
                    focusRequester = firstFocusRequester,
                    testTag = FIRST_AMOUNT_TEST_TAG,
                )
                AmountField(
                    controller = secondAmountController,
                    enabled = !loading,
                    imeAction = ImeAction.Done,
                    onFocused = onSecondAmountFocused,
                    focusRequester = remember { FocusRequester() },
                    testTag = SECOND_AMOUNT_TEST_TAG,
                )
            }
            state.havingTroubleLinkLabel?.let { label ->
                Spacer(modifier = Modifier.size(24.dp))
                HavingTroubleLink(
                    label = label,
                    enabled = !loading,
                    onClick = onHavingTroubleClick,
                )
            }
        },
        footer = {
            Footer(
                ctaLabel = payload.ctaLabel,
                errorMessage = state.errorMessage
                    ?: verifyError?.let { (it as? StripeException)?.message }
                    ?: verifyError?.let { stringResource(R.string.stripe_error_generic_title) },
                enabled = isValidForm,
                loading = loading,
                onSubmit = onSubmit,
            )
        },
    )
}

@Composable
private fun Header(title: String, message: String?) {
    Spacer(modifier = Modifier.size(8.dp))
    Text(
        text = title,
        style = typography.headingXLarge,
        color = colors.textDefault,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    message?.let {
        Spacer(modifier = Modifier.size(8.dp))
        val text = remember(it) { TextResource.Text(fromHtml(it)) }
        AnnotatedText(
            text = text,
            onClickableTextClick = {},
            defaultStyle = typography.bodyMedium.copy(
                color = colors.textSubdued,
                textAlign = TextAlign.Center,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * An amount field, styled like the other text fields of the Link design system (e.g. the Link signup email).
 */
@Composable
private fun AmountField(
    controller: TextFieldController,
    enabled: Boolean,
    imeAction: ImeAction,
    onFocused: () -> Unit,
    focusRequester: FocusRequester,
    testTag: String,
) {
    var focused by remember { mutableStateOf(false) }
    val focusedBackground = linkFocusedFieldBackground()
    StripeThemeForConnections(
        componentBackground = focusedBackground.takeIf { focused },
    ) {
        TextFieldSection(
            textFieldController = controller,
            isSelected = focused,
        ) {
            TextField(
                textFieldController = controller,
                enabled = enabled,
                imeAction = imeAction,
                focusRequester = focusRequester,
                modifier = Modifier
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) onFocused()
                    }
                    .resourceIdTestTag(testTag),
            )
        }
    }
}

/**
 * The Link DS 3.0 field background while focused, or null outside the Link theme. Read eagerly, not inside a
 * focus-dependent branch, so that focus changes don't recreate the field (and drop focus).
 */
@Composable
private fun linkFocusedFieldBackground(): Color? {
    val isLink = FinancialConnectionsTheme.theme.isLink
    val background = colors.background
    return background.takeIf { isLink }
}

@Composable
private fun HavingTroubleLink(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        style = typography.labelLargeEmphasized,
        color = colors.textDefault,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clickableSingle(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp)
            .resourceIdTestTag(HAVING_TROUBLE_LINK_TEST_TAG),
    )
}

@Composable
private fun Footer(
    ctaLabel: String,
    errorMessage: String?,
    enabled: Boolean,
    loading: Boolean,
    onSubmit: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        errorMessage?.let {
            Text(
                text = it,
                style = typography.bodySmall,
                color = colors.textCritical,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .resourceIdTestTag(ERROR_MESSAGE_TEST_TAG),
            )
        }
        FinancialConnectionsButton(
            enabled = enabled,
            loading = loading,
            onClick = onSubmit,
            modifier = Modifier
                .fillMaxWidth()
                .resourceIdTestTag(VERIFY_BUTTON_TEST_TAG),
        ) {
            Text(text = ctaLabel)
        }
    }
}

internal const val FIRST_AMOUNT_TEST_TAG = "instant_microdeposit_first_amount"
internal const val SECOND_AMOUNT_TEST_TAG = "instant_microdeposit_second_amount"
internal const val HAVING_TROUBLE_LINK_TEST_TAG = "instant_microdeposit_having_trouble_link"
internal const val ERROR_MESSAGE_TEST_TAG = "instant_microdeposit_error_message"
internal const val VERIFY_BUTTON_TEST_TAG = "instant_microdeposit_verify_button"

@Preview(group = "Manual Entry Amounts Verification")
@Composable
internal fun ManualEntryAmountsVerificationPreview(
    @PreviewParameter(ManualEntryAmountsVerificationPreviewParameterProvider::class)
    previewState: ManualEntryAmountsVerificationPreviewState,
) {
    FinancialConnectionsPreview(theme = Theme.Link(ThemeMode.Automatic)) {
        ManualEntryAmountsVerificationContent(
            state = previewState.state,
            firstAmountController = remember(previewState) {
                MicrodepositAmountConfig.createController(previewState.firstAmount)
            },
            secondAmountController = remember(previewState) {
                MicrodepositAmountConfig.createController(previewState.secondAmount)
            },
            isValidForm = previewState.firstAmount.length == MicrodepositAmountConfig.AMOUNT_DIGITS &&
                previewState.secondAmount.length == MicrodepositAmountConfig.AMOUNT_DIGITS,
            onFirstAmountFocused = {},
            onSecondAmountFocused = {},
            onHavingTroubleClick = {},
            onSubmit = {},
            autoFocus = false,
        )
    }
}
