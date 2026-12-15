package com.stripe.android.paymentsheet.verticalmode

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.RadioButton
import androidx.compose.material.RadioButtonDefaults
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stripe.android.core.images.image
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentelement.AppearanceAPIAdditionsPreview
import com.stripe.android.paymentsheet.PaymentSheet.Appearance
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded.RowStyle
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutionIcons
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutions
import com.stripe.android.paymentsheet.toTextStyle
import com.stripe.android.paymentsheet.ui.DefaultPaymentMethodLabel
import com.stripe.android.paymentsheet.ui.PaymentMethodIcon
import com.stripe.android.paymentsheet.ui.PromoBadge
import com.stripe.android.paymentsheet.ui.enabledStateAlpha
import com.stripe.android.ui.core.elements.PaymentMethodMessagePromotionText
import com.stripe.android.uicore.DefaultStripeTheme
import com.stripe.android.uicore.getBorderStroke
import com.stripe.android.uicore.image.DefaultStripeImageLoader
import com.stripe.android.uicore.stripeColors
import com.stripe.android.uicore.stripeThemeIsDark
import com.stripe.android.uicore.R as StripeUiCoreR

@Suppress("LongMethod")
@Composable
internal fun PaymentMethodRowButton(
    isEnabled: Boolean,
    isSelected: Boolean,
    isClickable: Boolean = isEnabled,
    shouldShowDefaultBadge: Boolean,
    iconContent: @Composable RowScope.() -> Unit,
    title: String,
    subtitle: String?,
    promoText: String?,
    onClick: () -> Unit,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    appearance: Appearance.Embedded = Appearance.Embedded(RowStyle.FloatingButton.default),
    promotionProvider: (() -> PaymentMethodMessagePromotion?)?,
    featuredInstitutions: FeaturedInstitutions?,
    isExpanded: Boolean,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val defaultPadding = if (subtitle != null) {
        8.dp
    } else {
        12.dp
    }

    val contentPaddingValues = appearance.getPaddingValues(defaultPadding)

    RowButtonOuterContent(
        appearance = appearance,
        isEnabled = isEnabled,
        isSelected = isSelected,
        contentPaddingValues = contentPaddingValues,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(
                when (appearance.style) {
                    is RowStyle.FlatWithRadio, is RowStyle.FlatWithCheckmark -> Modifier.selectable(
                        selected = isSelected,
                        enabled = isClickable,
                        onClick = onClick,
                    )
                    is RowStyle.FlatWithDisclosure, is RowStyle.FloatingButton -> Modifier.clickable(
                        enabled = isClickable,
                        onClick = onClick
                    ).semantics {
                        role = Role.Button
                        if (isSelected) {
                            selected = true
                        }
                    }
                }
            ),
        trailingContent = trailingContent,
        onClick = onClick
    ) { displayTrailingContent ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(ROW_CONTENT_HORIZONTAL_SPACING.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val innerContent: @Composable (Modifier) -> Unit = { innerContentModifier ->
                RowButtonInnerContent(
                    isEnabled = isEnabled,
                    shouldShowDefaultBadge = shouldShowDefaultBadge,
                    iconContent = iconContent,
                    title = title,
                    subtitle = subtitle,
                    promotionProvider = promotionProvider,
                    isExpanded = isExpanded,
                    isSelected = isSelected,
                    contentDescription = contentDescription,
                    appearance = appearance,
                    modifier = innerContentModifier,
                )
            }

            // The incentive promo badge replaces the featured institution icons.
            if (promoText == null && featuredInstitutions != null) {
                RowButtonContentWithTrailingBadge(
                    content = { innerContent(Modifier) },
                    badge = {
                        FeaturedInstitutionIcons(
                            featuredInstitutions = featuredInstitutions,
                            modifier = if (appearance.style.hasEndIcon()) {
                                Modifier.padding(end = ROW_CONTENT_HORIZONTAL_SPACING.dp)
                            } else {
                                Modifier
                            },
                        )
                    },
                    modifier = Modifier.weight(1f, fill = true),
                )
            } else {
                innerContent(
                    if (appearance.style.shouldAddModifierWeight()) {
                        Modifier.weight(1f, fill = true)
                    } else {
                        Modifier
                    }
                )

                if (promoText != null) {
                    PromoBadge(promoText)
                }
            }

            if (trailingContent != null && displayTrailingContent) {
                trailingContent()
            }
        }
    }
}

/**
 * Lays out [content] at the start and [badge] at the end. Unlike a [Row], [content] is measured first, so the badge
 * only gets the space that's left and gives up space before the labels do.
 */
@Composable
private fun RowButtonContentWithTrailingBadge(
    content: @Composable () -> Unit,
    badge: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        contents = listOf(content, badge),
        modifier = modifier,
    ) { (contentMeasurables, badgeMeasurables), constraints ->
        val spacing = ROW_CONTENT_HORIZONTAL_SPACING.dp.roundToPx()
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val contentPlaceables = contentMeasurables.map { it.measure(looseConstraints) }
        val contentWidth = contentPlaceables.maxOfOrNull { it.width } ?: 0

        val badgeMaxWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - contentWidth - spacing).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val badgePlaceables = badgeMeasurables.map {
            it.measure(looseConstraints.copy(maxWidth = badgeMaxWidth))
        }
        val badgeWidth = badgePlaceables.maxOfOrNull { it.width } ?: 0

        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            contentWidth + spacing + badgeWidth
        }
        val height = (contentPlaceables + badgePlaceables).maxOfOrNull { it.height }
            ?.coerceIn(constraints.minHeight, constraints.maxHeight)
            ?: constraints.minHeight

        layout(width, height) {
            contentPlaceables.forEach { it.placeRelative(0, (height - it.height) / 2) }
            badgePlaceables.forEach { it.placeRelative(width - it.width, (height - it.height) / 2) }
        }
    }
}

@Composable
private fun RowButtonOuterContent(
    appearance: Appearance.Embedded,
    isEnabled: Boolean,
    isSelected: Boolean,
    contentPaddingValues: PaddingValues,
    modifier: Modifier,
    trailingContent: @Composable (RowScope.() -> Unit)?,
    onClick: () -> Unit,
    rowContent: @Composable (displayTrailingContent: Boolean) -> Unit
) {
    when (appearance.style) {
        is RowStyle.FloatingButton -> {
            RowButtonFloatingOuterContent(
                isEnabled = isEnabled,
                isSelected = isSelected,
                contentPaddingValues = contentPaddingValues,
                modifier = modifier,
            ) {
                rowContent(true)
            }
        }
        is RowStyle.FlatWithCheckmark -> {
            RowButtonCheckmarkOuterContent(
                isSelected = isSelected,
                contentPaddingValues = contentPaddingValues,
                trailingContent = trailingContent,
                style = appearance.style,
                modifier = modifier
            ) {
                rowContent(false)
            }
        }
        is RowStyle.FlatWithDisclosure -> {
            RowButtonDisclosureOuterContent(
                contentPaddingValues = contentPaddingValues,
                trailingContent = trailingContent,
                style = appearance.style,
                modifier = modifier
            ) {
                rowContent(false)
            }
        }
        is RowStyle.FlatWithRadio -> {
            RowButtonRadioOuterContent(
                isEnabled = isEnabled,
                isSelected = isSelected,
                contentPaddingValues = contentPaddingValues,
                onClick = onClick,
                style = appearance.style,
                modifier = modifier
            ) {
                rowContent(true)
            }
        }
    }
}

@Composable
private fun RowButtonFloatingOuterContent(
    isEnabled: Boolean,
    isSelected: Boolean,
    contentPaddingValues: PaddingValues,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .then(
                modifier.alpha(alpha = enabledStateAlpha(isEnabled))
            ),
        shape = MaterialTheme.shapes.medium,
        backgroundColor = MaterialTheme.stripeColors.component,
        border = MaterialTheme.getBorderStroke(isSelected),
        elevation = if (isSelected) 1.5.dp else 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPaddingValues),
            verticalArrangement = Arrangement.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun RowButtonRadioOuterContent(
    isEnabled: Boolean,
    isSelected: Boolean,
    contentPaddingValues: PaddingValues,
    onClick: () -> Unit,
    modifier: Modifier,
    style: RowStyle.FlatWithRadio,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = style.getColors(MaterialTheme.stripeThemeIsDark)
    Row(
        modifier = modifier.padding(contentPaddingValues)
    ) {
        RadioButton(
            selected = isSelected,
            onClick = onClick,
            enabled = isEnabled,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .size(20.dp),
            colors = RadioButtonDefaults.colors(
                selectedColor = Color(colors.selectedColor),
                unselectedColor = Color(colors.unselectedColor)
            )
        )
        Spacer(Modifier.width(ROW_CONTENT_HORIZONTAL_SPACING.dp))
        Column(
            modifier = Modifier
                .align(Alignment.CenterVertically),
            verticalArrangement = Arrangement.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun RowButtonCheckmarkOuterContent(
    isSelected: Boolean,
    contentPaddingValues: PaddingValues,
    trailingContent: (@Composable RowScope.() -> Unit)?,
    modifier: Modifier,
    style: RowStyle.FlatWithCheckmark,
    content: @Composable ColumnScope.() -> Unit,
) {
    RowButtonWithEndIconOuterContent(
        contentPaddingValues = contentPaddingValues,
        trailingContent = trailingContent,
        modifier = modifier,
        iconContent = {
            if (isSelected) {
                Icon(
                    painter = painterResource(StripeUiCoreR.drawable.stripe_ic_checkmark),
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = style.checkmarkInsetDp.dp)
                        .offset(3.dp),
                    tint = Color(style.getColors(MaterialTheme.stripeThemeIsDark).checkmarkColor)
                )
            }
        },
        content = content
    )
}

@Composable
private fun RowButtonDisclosureOuterContent(
    contentPaddingValues: PaddingValues,
    trailingContent: (@Composable RowScope.() -> Unit)?,
    modifier: Modifier,
    style: RowStyle.FlatWithDisclosure,
    content: @Composable ColumnScope.() -> Unit,
) {
    RowButtonWithEndIconOuterContent(
        contentPaddingValues = contentPaddingValues,
        trailingContent = trailingContent,
        modifier = modifier,
        iconContent = {
            Icon(
                painter = painterResource(style.disclosureIconRes),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.CenterVertically),
                tint = Color(style.getColors(MaterialTheme.stripeThemeIsDark).disclosureColor)
            )
        },
        content = content
    )
}

@Composable
private fun RowButtonWithEndIconOuterContent(
    contentPaddingValues: PaddingValues,
    trailingContent: (@Composable RowScope.() -> Unit)?,
    modifier: Modifier,
    iconContent: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier = modifier.padding(contentPaddingValues),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            content()
            Row {
                if (trailingContent != null) {
                    val width = UIConstants.iconWidth + ROW_CONTENT_HORIZONTAL_SPACING.dp
                    Spacer(
                        modifier = Modifier
                            .width(width)
                    )
                    trailingContent()
                }
            }
        }
        iconContent()
    }
}

/**
 * Icon, title, and subtitle if provided. Common across all PaymentMethodRowButton configurations
 */
@Composable
private fun RowButtonInnerContent(
    isEnabled: Boolean,
    shouldShowDefaultBadge: Boolean,
    iconContent: @Composable RowScope.() -> Unit,
    title: String,
    subtitle: String?,
    promotionProvider: (() -> PaymentMethodMessagePromotion?)?,
    isExpanded: Boolean,
    isSelected: Boolean,
    contentDescription: String? = null,
    appearance: Appearance.Embedded,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        Spacer(Modifier.size(appearance.paymentMethodIconMargins?.startDp?.dp ?: 0.dp))
        iconContent()
        Spacer(Modifier.size(appearance.paymentMethodIconMargins?.endDp?.dp ?: ROW_CONTENT_HORIZONTAL_SPACING.dp))

        TitleContent(
            title = title,
            subtitle = subtitle,
            promotionProvider = promotionProvider,
            isExpanded = isExpanded,
            isEnabled = isEnabled,
            isSelected = isSelected,
            contentDescription = contentDescription,
            appearance = appearance
        )

        if (shouldShowDefaultBadge) {
            DefaultPaymentMethodLabel(
                modifier = Modifier
                    .padding(start = ROW_CONTENT_HORIZONTAL_SPACING.dp, top = 4.dp, end = 6.dp, bottom = 4.dp)
            )
        }
    }
}

@OptIn(AppearanceAPIAdditionsPreview::class)
@Composable
private fun TitleContent(
    title: String,
    subtitle: String?,
    promotionProvider: (() -> PaymentMethodMessagePromotion?)?,
    isExpanded: Boolean,
    isEnabled: Boolean,
    isSelected: Boolean,
    contentDescription: String?,
    appearance: Appearance.Embedded,
) {
    val titleColor = appearance.style.getTitleTextColor()
    Column {
        Text(
            text = title,
            style = appearance.titleFont?.toTextStyle()
                ?: MaterialTheme.typography.body1.copy(fontWeight = FontWeight.Medium),
            color = if (isEnabled) titleColor else titleColor.copy(alpha = 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
        )

        if (promotionProvider == null) {
            if (subtitle != null) {
                Subtitle(
                    appearance = appearance,
                    subtitle = subtitle,
                    isEnabled = isEnabled
                )
            }
        } else {
            AnimatedVisibility(isSelected && isExpanded) {
                val promotion = promotionProvider()
                if (promotion != null) {
                    PaymentMethodMessagePromotionText(promotion)
                } else if (subtitle != null) {
                    // Fallback to subtitle on click if promotion wasn't fetched successfully
                    Subtitle(
                        appearance = appearance,
                        subtitle = subtitle,
                        isEnabled = isEnabled
                    )
                }
            }
        }
    }
}

@OptIn(AppearanceAPIAdditionsPreview::class)
@Composable
private fun Subtitle(
    appearance: Appearance.Embedded,
    subtitle: String?,
    isEnabled: Boolean
) {
    if (subtitle != null) {
        val subtitleTextColor = appearance.style.getSubtitleTextColor()
        Text(
            text = subtitle,
            style = appearance.subtitleFont?.toTextStyle()
                ?: MaterialTheme.typography.caption.copy(fontWeight = FontWeight.Normal),
            color = if (isEnabled) subtitleTextColor else subtitleTextColor.copy(alpha = 0.6f),
        )
    }
}

@Composable
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview
private fun ButtonPreview() {
    DefaultStripeTheme {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PaymentMethodRowButton(
                isEnabled = true,
                isSelected = true,
                shouldShowDefaultBadge = true,
                iconContent = {
                    PaymentMethodIcon(
                        icon = com.stripe.android.ui.core.R.drawable.stripe_ic_paymentsheet_pm_card.image,
                        placeholder = null,
                        imageLoader = DefaultStripeImageLoader(LocalContext.current.applicationContext),
                        iconRequiresTinting = true,
                        placeholderRequiresTinting = false,
                        modifier = Modifier.height(22.dp).width(22.dp),
                        contentAlignment = Alignment.Center,
                    )
                },
                title = "•••• 4242",
                subtitle = null,
                promoText = null,
                onClick = {},
                appearance = Appearance.Embedded.default,
                promotionProvider = { null },
                featuredInstitutions = null,
                trailingContent = { Text("Edit") },
                isExpanded = false
            )
            PaymentMethodRowButton(
                isEnabled = false,
                isSelected = false,
                shouldShowDefaultBadge = false,
                iconContent = {
                    PaymentMethodIcon(
                        icon = com.stripe.android.ui.core.R.drawable.stripe_ic_paymentsheet_pm_card.image,
                        placeholder = null,
                        imageLoader = DefaultStripeImageLoader(LocalContext.current.applicationContext),
                        iconRequiresTinting = true,
                        placeholderRequiresTinting = false,
                        modifier = Modifier.height(22.dp).width(22.dp),
                        contentAlignment = Alignment.Center,
                    )
                },
                title = "•••• 4242",
                subtitle = null,
                promoText = null,
                onClick = {},
                appearance = Appearance.Embedded.default,
                promotionProvider = { null },
                featuredInstitutions = null,
                trailingContent = { Text("Edit") },
                isExpanded = false

            )
        }
    }
}

@Composable
private fun RowStyle.getTitleTextColor() = when (this) {
    is RowStyle.FloatingButton -> MaterialTheme.stripeColors.onComponent
    else -> MaterialTheme.colors.onSurface
}

@Composable
private fun RowStyle.getSubtitleTextColor() = when (this) {
    is RowStyle.FloatingButton -> MaterialTheme.stripeColors.placeholderText
    else -> MaterialTheme.stripeColors.subtitle
}

private fun RowStyle.hasEndIcon(): Boolean {
    return when (this) {
        is RowStyle.FlatWithCheckmark,
        is RowStyle.FlatWithDisclosure -> true
        else -> false
    }
}

private fun RowStyle.shouldAddModifierWeight(): Boolean {
    return when (this) {
        is RowStyle.FlatWithCheckmark,
        is RowStyle.FlatWithDisclosure -> false
        else -> true
    }
}

private fun Appearance.Embedded.getPaddingValues(defaultPadding: Dp): PaddingValues {
    return PaddingValues(
        start = style.getHorizontalInsets(),
        top = style.getVerticalInsets() + defaultPadding + (paymentMethodIconMargins?.topDp?.dp ?: 0.dp),
        end = style.getHorizontalInsets(),
        bottom = style.getVerticalInsets() + defaultPadding + (paymentMethodIconMargins?.bottomDp?.dp ?: 0.dp)
    )
}

private fun RowStyle.getVerticalInsets(): Dp = when (this) {
    is RowStyle.FloatingButton -> additionalInsetsDp.dp
    is RowStyle.FlatWithCheckmark -> additionalVerticalInsetsDp.dp
    is RowStyle.FlatWithDisclosure -> additionalVerticalInsetsDp.dp
    is RowStyle.FlatWithRadio -> additionalVerticalInsetsDp.dp
}

private fun RowStyle.getHorizontalInsets(): Dp = when (this) {
    is RowStyle.FloatingButton -> ROW_CONTENT_HORIZONTAL_SPACING.dp
    is RowStyle.FlatWithCheckmark -> horizontalInsetsDp.dp
    is RowStyle.FlatWithDisclosure -> horizontalInsetsDp.dp
    is RowStyle.FlatWithRadio -> horizontalInsetsDp.dp
}

private const val ROW_CONTENT_HORIZONTAL_SPACING = 12
