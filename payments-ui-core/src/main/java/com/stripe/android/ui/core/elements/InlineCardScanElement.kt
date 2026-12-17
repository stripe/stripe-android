package com.stripe.android.ui.core.elements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.stripe.android.ui.core.R
import com.stripe.android.uicore.elements.SectionCard
import com.stripe.android.uicore.stripeColors

internal const val INLINE_CARD_SCAN_TEST_TAG = "inline_card_scan"

@Composable
internal fun InlineCardScanElement(enabled: Boolean, onEnterManually: () -> Unit) {
    val enterManuallyLabel = stringResource(R.string.stripe_scan_enter_manually)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CardScanPlaceholder()
        OutlinedButton(
            onClick = onEnterManually,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(enterManuallyLabel)
        }
    }
}

@Composable
private fun CardScanPlaceholder() {
    val cameraIcon = painterResource(R.drawable.stripe_ic_photo_camera)
    SectionCard {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .testTag(INLINE_CARD_SCAN_TEST_TAG),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = cameraIcon,
                contentDescription = null,
                tint = MaterialTheme.stripeColors.placeholderText,
            )
        }
    }
}
