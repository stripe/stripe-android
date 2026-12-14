package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stripe.android.financialconnections.features.common.IconSize
import com.stripe.android.financialconnections.features.common.ShapedIcon
import com.stripe.android.financialconnections.ui.TextResource
import com.stripe.android.financialconnections.ui.components.AnnotatedText
import com.stripe.android.financialconnections.ui.components.FinancialConnectionsButton
import com.stripe.android.financialconnections.ui.sdui.fromHtml
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.colors
import com.stripe.android.financialconnections.ui.theme.FinancialConnectionsTheme.typography

/**
 * Status layout used by the instant microdeposit panes (sending, failed): an icon, a title and a message,
 * vertically centered (scrolling if needed), and a single primary call to action pinned to the bottom.
 */
@Composable
internal fun InstantMicrodepositStatusContent(
    icon: Painter,
    title: String,
    message: String?,
    ctaLabel: String,
    ctaLoading: Boolean,
    onCtaClick: () -> Unit,
    onClickableTextClick: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ShapedIcon(
                    painter = icon,
                    iconSize = IconSize.Large,
                    contentDescription = null,
                )
                Text(
                    text = title,
                    style = typography.headingXLarge,
                    color = colors.textDefault,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                message?.let {
                    val text = remember(it) { TextResource.Text(fromHtml(it)) }
                    AnnotatedText(
                        text = text,
                        onClickableTextClick = onClickableTextClick,
                        defaultStyle = typography.bodyMedium.copy(
                            color = colors.textSubdued,
                            textAlign = TextAlign.Center,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        FinancialConnectionsButton(
            loading = ctaLoading,
            onClick = onCtaClick,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 24.dp)
                .fillMaxWidth()
                .resourceIdTestTag(STATUS_CTA_TEST_TAG),
        ) {
            Text(text = ctaLabel)
        }
    }
}

internal const val STATUS_CTA_TEST_TAG = "instant_microdeposit_status_cta"
