package com.stripe.android.paymentsheet.verticalmode

import androidx.compose.runtime.Composable
import com.stripe.android.core.images.Image
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutions
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.ui.IconHelper

internal data class DisplayablePaymentMethod(
    val code: PaymentMethodCode,
    val syntheticCode: String = code,
    val displayName: ResolvableString,
    private val icons: PaymentMethodIcons,
    val subtitle: ResolvableString? = null,
    val promoBadge: String? = null,
    val promotionProvider: (() -> PaymentMethodMessagePromotion?)? = null,
    val featuredInstitutions: FeaturedInstitutions? = null,
    val isExpanded: Boolean,
    val onClick: () -> Unit,
    private val outlinedIcon: Image? = null,
) {
    val iconRequiresTinting: Boolean
        get() = icons.requiresTinting

    val placeholderRequiresTinting: Boolean
        get() = icons.placeholderRequiresTinting

    @Composable
    fun icon() = IconHelper.icon(icons, outlinedIcon)

    @Composable
    fun placeholder() = icons.placeholder(IconHelper.isDark())
}
