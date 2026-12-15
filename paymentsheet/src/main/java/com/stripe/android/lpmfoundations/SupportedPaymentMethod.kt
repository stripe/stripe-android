package com.stripe.android.lpmfoundations

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.stripe.android.core.images.Image
import com.stripe.android.core.images.image
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodDefinition
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutions
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.paymentsheet.ui.IconHelper
import com.stripe.android.paymentsheet.verticalmode.DisplayablePaymentMethod

internal data class SupportedPaymentMethod(
    /**
     * This describes the PaymentMethod Type as described
     * https://stripe.com/docs/api/payment_intents/create#create_payment_intent-payment_method_types
     */
    val code: PaymentMethodCode,
    val syntheticCode: String = code,
    /** This describes the name that appears under the selector. */
    val displayName: ResolvableString,
    val icons: PaymentMethodIcons,
    /** The subtitle, or marketing copy for an LPM. */
    val subtitle: ResolvableString? = null,
    /** This describes the outlined version in the LPM selector. */
    val outlinedIcon: Image? = null,
) {
    constructor(
        paymentMethodDefinition: PaymentMethodDefinition,
        @StringRes displayNameResource: Int,
        @DrawableRes iconResource: Int,
        @DrawableRes iconResourceNight: Int?,
        iconRequiresTinting: Boolean = false,
        subtitle: ResolvableString? = null,
        @DrawableRes outlinedIconResource: Int? = null,
    ) : this(
        code = paymentMethodDefinition.type.code,
        displayNameResource = displayNameResource,
        iconResource = iconResource,
        iconResourceNight = iconResourceNight,
        iconRequiresTinting = iconRequiresTinting,
        subtitle = subtitle,
        outlinedIconResource = outlinedIconResource,
    )

    constructor(
        code: PaymentMethodCode,
        syntheticCode: PaymentMethodCode = code,
        @StringRes displayNameResource: Int,
        @DrawableRes iconResource: Int,
        @DrawableRes iconResourceNight: Int?,
        iconRequiresTinting: Boolean = false,
        subtitle: ResolvableString? = null,
        @DrawableRes outlinedIconResource: Int? = null,
    ) : this(
        code = code,
        syntheticCode = syntheticCode,
        displayName = displayNameResource.resolvableString,
        icons = PaymentMethodIcons(
            light = iconResource,
            dark = iconResourceNight,
            requiresTinting = iconRequiresTinting,
        ),
        subtitle = subtitle,
        outlinedIcon = outlinedIconResource?.image,
    )

    fun asFormHeaderInformation(
        incentive: PaymentMethodIncentive?,
    ): FormHeaderInformation {
        return FormHeaderInformation(
            displayName = displayName,
            shouldShowIcon = true,
            icons = icons,
            outlinedIcon = outlinedIcon,
            promoBadge = incentive?.displayText,
        )
    }

    fun asDisplayablePaymentMethod(
        customerSavedPaymentMethods: List<PaymentMethod>,
        incentive: PaymentMethodIncentive?,
        promotionProvider: (() -> PaymentMethodMessagePromotion?)? = null,
        featuredInstitutions: FeaturedInstitutions? = null,
        isExpanded: Boolean,
        onClick: () -> Unit,
    ): DisplayablePaymentMethod {
        fun isTypeAndHasCustomerSavedPaymentMethodsOfType(type: PaymentMethod.Type): Boolean {
            return customerSavedPaymentMethods.any { it.type == type } && code == type.code
        }

        val displayName = if (isTypeAndHasCustomerSavedPaymentMethodsOfType(PaymentMethod.Type.Card)) {
            R.string.stripe_paymentsheet_new_card.resolvableString
        } else {
            displayName
        }

        return DisplayablePaymentMethod(
            code = code,
            syntheticCode = syntheticCode,
            displayName = displayName,
            icons = icons,
            outlinedIcon = outlinedIcon,
            subtitle = subtitle,
            promoBadge = incentive?.displayText,
            promotionProvider = promotionProvider,
            featuredInstitutions = featuredInstitutions,
            onClick = onClick,
            isExpanded = isExpanded
        )
    }

    /** Indicates if the lpm icon in the selector requires tinting. */
    val iconRequiresTinting: Boolean
        get() = icons.requiresTinting

    val placeholderRequiresTinting: Boolean
        get() = icons.placeholderRequiresTinting

    @Composable
    fun icon() = IconHelper.icon(icons, outlinedIcon)

    @Composable
    fun placeholder() = icons.placeholder(IconHelper.isDark())
}
