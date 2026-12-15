package com.stripe.android.ui.core.elements

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.stripe.android.ui.core.R
import com.stripe.android.uicore.elements.SectionCard
import com.stripe.android.uicore.stripeColors

internal const val INLINE_CARD_SCAN_TEST_TAG = "inline_card_scan"

@Composable
internal fun InlineCardScanElement() {
    val cameraIcon = painterResource(R.drawable.stripe_ic_photo_camera)
    SectionCard(modifier = Modifier.padding(bottom = 8.dp)) {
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
