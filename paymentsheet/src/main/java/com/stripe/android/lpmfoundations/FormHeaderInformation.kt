package com.stripe.android.lpmfoundations

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import com.stripe.android.core.images.Image
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.ui.IconHelper
import com.stripe.android.uicore.IconStyle

@Stable
internal data class FormHeaderInformation(
    val displayName: ResolvableString,
    val shouldShowIcon: Boolean,
    private val icons: PaymentMethodIcons,
    val promoBadge: String?,
    private val outlinedIcon: Image? = null,
) {
    val iconRequiresTinting: Boolean
        get() = icons.requiresTinting

    val placeholderRequiresTinting: Boolean
        get() = icons.placeholderRequiresTinting

    fun icon(style: IconStyle, isDark: Boolean) = IconHelper.icon(icons, outlinedIcon, style, isDark)

    @Composable
    fun icon() = IconHelper.icon(
        icons = icons,
        outlinedIcon = outlinedIcon
    )

    @Composable
    fun placeholder() = icons.placeholder(IconHelper.isDark())
}
