package com.stripe.android.paymentsheet.ui

import androidx.annotation.DrawableRes
import androidx.annotation.RestrictTo
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.stripe.android.core.images.IdentifierImage
import com.stripe.android.core.images.Image
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.paymentsheet.ui.IconHelper.isDark
import com.stripe.android.paymentsheet.utils.image
import com.stripe.android.uicore.image.StripeImage
import com.stripe.android.uicore.image.StripeImageLoader

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
const val TEST_TAG_ICON_FROM_RES = "PaymentMethodIconFomRes"

@Composable
internal fun PaymentMethodIcon(
    icon: Image,
    placeholder: Image?,
    imageLoader: StripeImageLoader,
    iconRequiresTinting: Boolean,
    placeholderRequiresTinting: Boolean,
    modifier: Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
) {
    val isDark = isDark()
    val colorFilter = tintColorFilter(iconRequiresTinting, isDark)
    val placeholderColorFilter = tintColorFilter(placeholderRequiresTinting, isDark)
    val iconModifier = Modifier.fillMaxSize()

    Box(modifier = modifier, contentAlignment = contentAlignment) {
        IconFromImage(icon, imageLoader, colorFilter, contentAlignment, iconModifier) {
            if (placeholder != null) {
                IconFromImage(placeholder, imageLoader, placeholderColorFilter, contentAlignment, iconModifier)
            }
        }
    }
}

@Composable
private fun tintColorFilter(requiresTinting: Boolean, isDark: Boolean): ColorFilter? {
    return remember(requiresTinting, isDark) {
        if (requiresTinting) {
            val tintColor = if (isDark) Color.White else Color.Black
            ColorFilter.tint(tintColor)
        } else {
            null
        }
    }
}

@Composable
private fun IconFromImage(
    image: Image,
    imageLoader: StripeImageLoader,
    colorFilter: ColorFilter?,
    alignment: Alignment,
    modifier: Modifier,
    placeholder: @Composable () -> Unit = {},
) {
    when (image) {
        is IdentifierImage -> {
            PaymentMethodIconFromResource(
                iconRes = image.id,
                colorFilter = colorFilter,
                alignment = alignment,
                modifier = modifier,
            )
        }
        is UrlImage -> {
            StripeImage(
                url = image.url,
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                alignment = alignment,
                modifier = modifier,
                disableAnimations = true,
                loadingContent = { placeholder() },
                errorContent = { placeholder() },
            )
        }
        is ScaledImage -> {
            IconFromImage(
                image = image.image(),
                imageLoader = imageLoader,
                colorFilter = colorFilter,
                alignment = alignment,
                modifier = modifier,
                placeholder = placeholder,
            )
        }
    }
}

@Composable
internal fun PaymentMethodIconFromResource(
    @DrawableRes iconRes: Int,
    colorFilter: ColorFilter?,
    alignment: Alignment,
    modifier: Modifier,
) {
    if (iconRes != 0) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = colorFilter,
            alignment = alignment,
            modifier = modifier.testTag(TEST_TAG_ICON_FROM_RES)
        )
    }
}
