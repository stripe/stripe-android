package com.stripe.android.paymentsheet.ui

import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import com.stripe.android.core.images.Image
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.uicore.IconStyle
import com.stripe.android.uicore.LocalIconStyle
import com.stripe.android.uicore.stripeThemeIsDark

internal object IconHelper {
    @Composable
    fun icon(
        icons: PaymentMethodIcons,
        outlinedIcon: Image?,
    ): Image = icon(icons, outlinedIcon, LocalIconStyle.current, isDark())

    fun icon(icons: PaymentMethodIcons, outlinedIcon: Image?, style: IconStyle, isDark: Boolean): Image {
        val filled = icons.image(isDark)
        return when (style) {
            IconStyle.Filled -> filled
            IconStyle.Outlined -> outlinedIcon ?: filled
        }
    }

    @Composable
    fun isDark(): Boolean = MaterialTheme.stripeThemeIsDark
}
