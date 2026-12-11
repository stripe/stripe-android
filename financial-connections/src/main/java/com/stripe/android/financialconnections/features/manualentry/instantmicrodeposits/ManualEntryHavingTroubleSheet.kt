package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.features.common.FooterButton
import com.stripe.android.financialconnections.features.common.FooterButtons
import com.stripe.android.financialconnections.presentation.paneViewModel
import com.stripe.android.financialconnections.ui.FinancialConnectionsPreview
import com.stripe.android.financialconnections.ui.TextResource
import com.stripe.android.financialconnections.ui.components.AnnotatedText
import com.stripe.android.financialconnections.ui.sdui.fromHtml
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.colors
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.typography
import com.stripe.android.financialconnections.ui.theme.LazyLayout
import com.stripe.android.financialconnections.ui.theme.Theme
import com.stripe.android.uicore.utils.collectAsState

@Composable
internal fun ManualEntryHavingTroubleSheet() {
    val viewModel: ManualEntryHavingTroubleViewModel = paneViewModel {
        ManualEntryHavingTroubleViewModel.factory(it)
    }
    val state by viewModel.stateFlow.collectAsState()
    state.content?.let { content ->
        ManualEntryHavingTroubleSheetContent(
            content = content,
            onDismissClick = viewModel::onDismissClick,
            onVerifyLaterClick = viewModel::onVerifyLaterClick,
        )
    }
}

@Composable
private fun ManualEntryHavingTroubleSheetContent(
    content: ManualEntryHavingTroubleState.Content,
    onDismissClick: () -> Unit,
    onVerifyLaterClick: () -> Unit,
) {
    LazyLayout(
        modifier = Modifier
            .fillMaxWidth()
            .background(color = colors.background),
        inModal = true,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        footer = {
            FooterButtons(
                preferSideBySide = true,
                stackedSpacing = 8.dp,
                primary = FooterButton(
                    onClick = onDismissClick,
                    enabled = true,
                    loading = false,
                    testTag = HAVING_TROUBLE_DISMISS_TEST_TAG,
                    content = { Text(text = content.dismissLabel) },
                ),
                secondary = content.verifyLaterLabel?.let { label ->
                    FooterButton(
                        onClick = onVerifyLaterClick,
                        enabled = true,
                        loading = false,
                        testTag = HAVING_TROUBLE_VERIFY_LATER_TEST_TAG,
                        content = { Text(text = label) },
                    )
                },
            )
        },
    ) {
        item {
            Text(
                text = content.title,
                style = typography.headingMedium,
                color = colors.textDefault,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            val message = remember(content.message) { TextResource.Text(fromHtml(content.message)) }
            AnnotatedText(
                text = message,
                onClickableTextClick = {},
                defaultStyle = typography.bodyMedium.copy(color = colors.textSubdued),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

internal const val HAVING_TROUBLE_DISMISS_TEST_TAG = "instant_microdeposit_having_trouble_dismiss"
internal const val HAVING_TROUBLE_VERIFY_LATER_TEST_TAG = "instant_microdeposit_having_trouble_verify_later"

@Preview(group = "Manual Entry Having Trouble")
@Composable
internal fun ManualEntryHavingTroubleFirstDrawerPreview() {
    FinancialConnectionsPreview(theme = Theme.Link(ThemeMode.Automatic)) {
        ManualEntryHavingTroubleSheetContent(
            content = InstantMicrodepositPreviewData.havingTroubleContent(stillHavingTrouble = false),
            onDismissClick = {},
            onVerifyLaterClick = {},
        )
    }
}

@Preview(group = "Manual Entry Having Trouble")
@Composable
internal fun ManualEntryHavingTroubleSecondDrawerPreview() {
    FinancialConnectionsPreview(theme = Theme.Link(ThemeMode.Automatic)) {
        ManualEntryHavingTroubleSheetContent(
            content = InstantMicrodepositPreviewData.havingTroubleContent(stillHavingTrouble = true),
            onDismissClick = {},
            onVerifyLaterClick = {},
        )
    }
}
