package com.stripe.android.paymentsheet.verticalmode

import androidx.annotation.RestrictTo
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.stripe.android.core.images.Image
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutions
import com.stripe.android.paymentsheet.ui.PaymentMethodIcon
import com.stripe.android.paymentsheet.verticalmode.UIConstants.iconHeight
import com.stripe.android.uicore.image.StripeImageLoader
import com.stripe.android.uicore.strings.resolve

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
const val TEST_TAG_NEW_PAYMENT_METHOD_ROW_BUTTON = "TEST_TAG_NEW_PAYMENT_METHOD_ROW_BUTTON"

@Composable
internal fun NewPaymentMethodRowButton(
    isEnabled: Boolean,
    isSelected: Boolean,
    displayablePaymentMethod: DisplayablePaymentMethod,
    imageLoader: StripeImageLoader,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    appearance: Embedded = Embedded(Embedded.RowStyle.FloatingButton.default)
) {
    NewPaymentMethodRowButton(
        isEnabled = isEnabled,
        isSelected = isSelected,
        icon = displayablePaymentMethod.icon(),
        placeholder = displayablePaymentMethod.placeholder(),
        imageLoader = imageLoader,
        title = displayablePaymentMethod.displayName.resolve(),
        subtitle = displayablePaymentMethod.subtitle?.resolve(),
        promoText = displayablePaymentMethod.promoBadge,
        iconRequiresTinting = displayablePaymentMethod.iconRequiresTinting,
        placeholderRequiresTinting = displayablePaymentMethod.placeholderRequiresTinting,
        onClick = displayablePaymentMethod.onClick,
        modifier = modifier.testTag(
            "${TEST_TAG_NEW_PAYMENT_METHOD_ROW_BUTTON}_${displayablePaymentMethod.syntheticCode}"
        ),
        appearance = appearance,
        trailingContent = trailingContent,
        promotionProvider = displayablePaymentMethod.promotionProvider,
        featuredInstitutions = displayablePaymentMethod.featuredInstitutions,
        isExpanded = displayablePaymentMethod.isExpanded
    )
}

@Composable
internal fun NewPaymentMethodRowButton(
    isEnabled: Boolean,
    isSelected: Boolean,
    icon: Image,
    placeholder: Image?,
    imageLoader: StripeImageLoader,
    title: String,
    subtitle: String?,
    promoText: String?,
    iconRequiresTinting: Boolean,
    placeholderRequiresTinting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    appearance: Embedded = Embedded(Embedded.RowStyle.FloatingButton.default),
    promotionProvider: (() -> PaymentMethodMessagePromotion?)? = null,
    featuredInstitutions: FeaturedInstitutions? = null,
    isExpanded: Boolean
) {
    PaymentMethodRowButton(
        isEnabled = isEnabled,
        isSelected = isSelected,
        shouldShowDefaultBadge = false,
        iconContent = {
            PaymentMethodIcon(
                icon = icon,
                placeholder = placeholder,
                imageLoader = imageLoader,
                iconRequiresTinting = iconRequiresTinting,
                placeholderRequiresTinting = placeholderRequiresTinting,
                modifier = Modifier
                    .height(iconHeight)
                    .width(UIConstants.iconWidth),
                contentAlignment = Alignment.Center,
            )
        },
        title = title,
        subtitle = subtitle,
        promoText = promoText,
        onClick = onClick,
        modifier = modifier,
        appearance = appearance,
        trailingContent = trailingContent,
        promotionProvider = promotionProvider,
        featuredInstitutions = featuredInstitutions,
        isExpanded = isExpanded
    )
}
