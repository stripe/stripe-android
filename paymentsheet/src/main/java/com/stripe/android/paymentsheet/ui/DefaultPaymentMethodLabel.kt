package com.stripe.android.paymentsheet.ui

import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.stripe.android.paymentsheet.R
import com.stripe.android.uicore.stripeColors

@Composable
internal fun DefaultPaymentMethodLabel(
    modifier: Modifier,
) {
    Text(
        modifier = modifier
            .testTag(
                TEST_TAG_DEFAULT_PAYMENT_METHOD_LABEL
            ),
        text = stringResource(id = R.string.stripe_wallet_default),
        style = MaterialTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.stripeColors.placeholderText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

internal const val TEST_TAG_DEFAULT_PAYMENT_METHOD_LABEL = "default_payment_method_label"
