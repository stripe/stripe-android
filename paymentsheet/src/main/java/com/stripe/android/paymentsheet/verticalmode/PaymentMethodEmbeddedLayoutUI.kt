package com.stripe.android.paymentsheet.verticalmode

import androidx.annotation.RestrictTo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineCardUi
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineVerificationCard
import com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded.RowStyle
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.state.error
import com.stripe.android.paymentsheet.ui.ErrorMessage
import com.stripe.android.ui.core.elements.Mandate
import com.stripe.android.uicore.image.DefaultStripeImageLoader
import com.stripe.android.uicore.image.StripeImageLoader
import com.stripe.android.uicore.strings.resolve
import com.stripe.android.uicore.stripeThemeIsDark
import com.stripe.android.uicore.utils.collectAsState
import org.jetbrains.annotations.VisibleForTesting

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
const val TEST_TAG_PAYMENT_METHOD_EMBEDDED_LAYOUT = "TEST_TAG_PAYMENT_METHOD_EMBEDDED_LAYOUT"

internal const val EMBEDDED_MANDATE_TEXT_TEST_TAG = "EMBEDDED_MANDATE"

internal const val TEST_TAG_EMBEDDED_DIVIDER = "TEST_TAG_EMBEDDED_DIVIDER"

@Composable
internal fun ColumnScope.PaymentMethodEmbeddedLayoutUI(
    interactor: PaymentMethodVerticalLayoutInteractor,
    embeddedViewDisplaysMandateText: Boolean,
    modifier: Modifier = Modifier,
    appearance: Embedded
) {
    val context = LocalContext.current
    val imageLoader = remember {
        DefaultStripeImageLoader(context.applicationContext)
    }

    val state by interactor.state.collectAsState()

    PaymentMethodEmbeddedLayoutUI(
        paymentMethods = state.displayablePaymentMethods,
        displayedSavedPaymentMethod = state.displayedSavedPaymentMethod,
        savedPaymentMethodAction = state.availableSavedPaymentMethodAction,
        selection = state.selection,
        linkBrand = state.linkBrand,
        isEnabled = !state.isProcessing,
        onViewMorePaymentMethods = {
            interactor.handleViewAction(
                PaymentMethodVerticalLayoutInteractor.ViewAction.TransitionToManageSavedPaymentMethods
            )
        },
        onSelectSavedPaymentMethod = {
            interactor.handleViewAction(
                PaymentMethodVerticalLayoutInteractor.ViewAction.SavedPaymentMethodSelected(it.paymentMethod)
            )
        },
        onManageOneSavedPaymentMethod = {
            interactor.handleViewAction(
                PaymentMethodVerticalLayoutInteractor.ViewAction.OnManageOneSavedPaymentMethod(it)
            )
        },
        updatePaymentMethodVisibility = { itemCode, coordinates ->
            interactor.handleViewAction(
                PaymentMethodVerticalLayoutInteractor.ViewAction.UpdatePaymentMethodVisibility(
                    itemCode,
                    coordinates,
                )
            )
        },
        cancelPaymentMethodVisibilityTracking = {
            interactor.handleViewAction(
                PaymentMethodVerticalLayoutInteractor.ViewAction.CancelPaymentMethodVisibilityTracking
            )
        },
        imageLoader = imageLoader,
        linkInlineCard = state.linkInlineCard,
        onLinkInlineCardAction = interactor::handleViewAction,
        modifier = modifier
            .testTag(TEST_TAG_PAYMENT_METHOD_EMBEDDED_LAYOUT),
        appearance = appearance
    )

    EmbeddedMandate(
        embeddedViewDisplaysMandateText = embeddedViewDisplaysMandateText,
        mandate = state.mandate,
    )

    SavedPaymentMethodSelectionError(state.savedPaymentMethodSelectionState)
}

@Composable
private fun SavedPaymentMethodSelectionError(state: SavedPaymentMethodSelectionState) {
    state.error?.let { error ->
        ErrorMessage(
            error = error.resolve(),
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag(EMBEDDED_SAVED_PAYMENT_METHOD_SELECTION_ERROR_TEST_TAG),
        )
    }
}

@VisibleForTesting
@Composable
internal fun PaymentMethodEmbeddedLayoutUI(
    paymentMethods: List<DisplayablePaymentMethod>,
    displayedSavedPaymentMethod: DisplayableSavedPaymentMethod?,
    savedPaymentMethodAction: PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction,
    selection: PaymentMethodVerticalLayoutInteractor.Selection?,
    linkBrand: LinkBrand,
    isEnabled: Boolean,
    onViewMorePaymentMethods: () -> Unit,
    onManageOneSavedPaymentMethod: (DisplayableSavedPaymentMethod) -> Unit,
    onSelectSavedPaymentMethod: (DisplayableSavedPaymentMethod) -> Unit,
    updatePaymentMethodVisibility: (String, LayoutCoordinates) -> Unit = { _, _ -> },
    cancelPaymentMethodVisibilityTracking: () -> Unit = {},
    imageLoader: StripeImageLoader,
    linkInlineCard: PaymentMethodVerticalLayoutInteractor.LinkInlineCard?,
    onLinkInlineCardAction: (PaymentMethodVerticalLayoutInteractor.ViewAction.LinkInlineCardAction) -> Unit,
    appearance: Embedded,
    modifier: Modifier = Modifier,
) {
    val arrangement = if (appearance.style is RowStyle.FloatingButton) {
        Arrangement.spacedBy(appearance.style.spacingDp.dp)
    } else {
        Arrangement.Top
    }

    val paymentMethodCodes = remember(paymentMethods, displayedSavedPaymentMethod) {
        val output = paymentMethods.map { it.code }
        output.plus("saved_${displayedSavedPaymentMethod?.paymentMethod?.id}")
            .takeIf { displayedSavedPaymentMethod != null } ?: output
    }

    // Cancel tracking and any pending dispatches, when the paymentMethods used change
    DisposableEffect(paymentMethodCodes) { onDispose { cancelPaymentMethodVisibilityTracking.invoke() } }

    // The card has its own border, so the separators right next to it are hidden.
    Column(modifier = modifier, verticalArrangement = arrangement) {
        if (appearance.style.topSeparatorEnabled() && linkInlineCard?.isFirst != true) {
            OptionalEmbeddedDivider(appearance.style)
        }

        EmbeddedSavedPaymentMethodRowButton(
            showsDividerBelow = paymentMethods.isNotEmpty() && linkInlineCard?.index != 0,
            displayedSavedPaymentMethod = displayedSavedPaymentMethod,
            savedPaymentMethodAction = savedPaymentMethodAction,
            selection = selection,
            linkBrand = linkBrand,
            isEnabled = isEnabled,
            onViewMorePaymentMethods = onViewMorePaymentMethods,
            onManageOneSavedPaymentMethod = onManageOneSavedPaymentMethod,
            onSelectSavedPaymentMethod = onSelectSavedPaymentMethod,
            updatePaymentMethodVisibility = updatePaymentMethodVisibility,
            appearance = appearance
        )

        EmbeddedNewPaymentMethodRowButtonsLayoutUi(
            paymentMethods = paymentMethods,
            selection = selection,
            isEnabled = isEnabled,
            imageLoader = imageLoader,
            appearance = appearance,
            linkInlineCard = linkInlineCard,
            onLinkInlineCardAction = onLinkInlineCardAction,
            updatePaymentMethodVisibility = updatePaymentMethodVisibility
        )

        if (appearance.style.bottomSeparatorEnabled() && linkInlineCard?.isLast != true) {
            OptionalEmbeddedDivider(appearance.style)
        }
    }
}

@Composable
private fun OptionalEmbeddedDivider(rowStyle: RowStyle) {
    if (rowStyle.hasSeparators()) {
        val color = Color(rowStyle.separatorColor(MaterialTheme.stripeThemeIsDark))
        val thickness = rowStyle.separatorThickness()
        Divider(
            color = color,
            thickness = thickness,
            modifier = Modifier
                .padding(
                    start = rowStyle.startSeparatorInset(),
                    end = rowStyle.endSeparatorInset()
                )
                .testTag(TEST_TAG_EMBEDDED_DIVIDER),
            startIndent = if (rowStyle.startSeparatorHasDefaultInset()) 32.dp else 0.dp
        )
    }
}

@Composable
private fun EmbeddedMandate(
    embeddedViewDisplaysMandateText: Boolean,
    mandate: ResolvableString?,
) {
    if (embeddedViewDisplaysMandateText) {
        Mandate(
            mandateText = mandate?.resolve(),
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag(EMBEDDED_MANDATE_TEXT_TEST_TAG),
        )
    }
}

private fun Embedded.RowStyle.bottomSeparatorEnabled(): Boolean {
    return when (this) {
        is Embedded.RowStyle.FloatingButton -> false
        is Embedded.RowStyle.FlatWithRadio -> bottomSeparatorEnabled
        is Embedded.RowStyle.FlatWithCheckmark -> bottomSeparatorEnabled
        is Embedded.RowStyle.FlatWithDisclosure -> bottomSeparatorEnabled
    }
}

private fun Embedded.RowStyle.topSeparatorEnabled(): Boolean {
    return when (this) {
        is Embedded.RowStyle.FloatingButton -> false
        is Embedded.RowStyle.FlatWithRadio -> topSeparatorEnabled
        is Embedded.RowStyle.FlatWithCheckmark -> topSeparatorEnabled
        is Embedded.RowStyle.FlatWithDisclosure -> topSeparatorEnabled
    }
}

private fun Embedded.RowStyle.separatorThickness(): Dp {
    return when (this) {
        is Embedded.RowStyle.FloatingButton -> 0.dp
        is Embedded.RowStyle.FlatWithRadio -> separatorThicknessDp.dp
        is Embedded.RowStyle.FlatWithCheckmark -> separatorThicknessDp.dp
        is Embedded.RowStyle.FlatWithDisclosure -> separatorThicknessDp.dp
    }
}

internal fun Embedded.RowStyle.separatorColor(isDarkMode: Boolean): Int {
    return when (this) {
        is Embedded.RowStyle.FloatingButton -> 0
        is Embedded.RowStyle.FlatWithRadio -> getColors(isDarkMode).separatorColor
        is Embedded.RowStyle.FlatWithCheckmark -> getColors(isDarkMode).separatorColor
        is Embedded.RowStyle.FlatWithDisclosure -> getColors(isDarkMode).separatorColor
    }
}

private fun Embedded.RowStyle.startSeparatorInset(): Dp {
    return when (this) {
        is Embedded.RowStyle.FloatingButton -> 0.dp
        is Embedded.RowStyle.FlatWithRadio -> startSeparatorInsetDp.dp
        is Embedded.RowStyle.FlatWithCheckmark -> startSeparatorInsetDp.dp
        is Embedded.RowStyle.FlatWithDisclosure -> startSeparatorInsetDp.dp
    }
}

private fun Embedded.RowStyle.endSeparatorInset(): Dp {
    return when (this) {
        is Embedded.RowStyle.FloatingButton -> 0.dp
        is Embedded.RowStyle.FlatWithRadio -> endSeparatorInsetDp.dp
        is Embedded.RowStyle.FlatWithCheckmark -> endSeparatorInsetDp.dp
        is Embedded.RowStyle.FlatWithDisclosure -> endSeparatorInsetDp.dp
    }
}

@Composable
internal fun EmbeddedSavedPaymentMethodRowButton(
    showsDividerBelow: Boolean,
    displayedSavedPaymentMethod: DisplayableSavedPaymentMethod?,
    savedPaymentMethodAction: PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction,
    selection: PaymentMethodVerticalLayoutInteractor.Selection?,
    linkBrand: LinkBrand,
    isEnabled: Boolean,
    onViewMorePaymentMethods: () -> Unit,
    onManageOneSavedPaymentMethod: (DisplayableSavedPaymentMethod) -> Unit,
    onSelectSavedPaymentMethod: (DisplayableSavedPaymentMethod) -> Unit,
    updatePaymentMethodVisibility: (String, LayoutCoordinates) -> Unit = { _, _ -> },
    appearance: Embedded,
) {
    if (displayedSavedPaymentMethod != null) {
        SavedPaymentMethodRowButton(
            displayableSavedPaymentMethod = displayedSavedPaymentMethod,
            linkBrand = linkBrand,
            isEnabled = isEnabled,
            isSelected = selection?.isSaved == true,
            trailingContent = {
                SavedPaymentMethodTrailingContent(
                    isEnabled = isEnabled,
                    viewMoreShowChevron = appearance.style.viewMoreShowsChevron,
                    savedPaymentMethodAction = savedPaymentMethodAction,
                    onViewMorePaymentMethods = onViewMorePaymentMethods,
                    onManageOneSavedPaymentMethod = { onManageOneSavedPaymentMethod(displayedSavedPaymentMethod) },
                )
            },
            modifier = Modifier.onGloballyPositioned { coordinates ->
                updatePaymentMethodVisibility("saved", coordinates)
            },
            onClick = { onSelectSavedPaymentMethod(displayedSavedPaymentMethod) },
            appearance = appearance
        )

        if (showsDividerBelow) OptionalEmbeddedDivider(appearance.style)
    }
}

internal const val EMBEDDED_SAVED_PAYMENT_METHOD_SELECTION_ERROR_TEST_TAG =
    "embedded_saved_payment_method_selection_error"

@Composable
internal fun EmbeddedNewPaymentMethodRowButtonsLayoutUi(
    paymentMethods: List<DisplayablePaymentMethod>,
    selection: PaymentMethodVerticalLayoutInteractor.Selection?,
    isEnabled: Boolean,
    imageLoader: StripeImageLoader,
    appearance: Embedded,
    linkInlineCard: PaymentMethodVerticalLayoutInteractor.LinkInlineCard?,
    onLinkInlineCardAction: (PaymentMethodVerticalLayoutInteractor.ViewAction.LinkInlineCardAction) -> Unit,
    updatePaymentMethodVisibility: (String, LayoutCoordinates) -> Unit = { _, _ -> },
) {
    val selectedIndex = remember(selection, paymentMethods) {
        if (selection is PaymentMethodVerticalLayoutInteractor.Selection.New) {
            val code = selection.code
            paymentMethods.indexOfFirst { it.code == code }
        } else {
            -1
        }
    }

    paymentMethods.forEachIndexed { index, item ->
        val isSelected = index == selectedIndex
        val row = @Composable {
            EmbeddedNewPaymentMethodRowButton(
                item = item,
                isSelected = isSelected,
                selection = selection,
                isEnabled = isEnabled,
                imageLoader = imageLoader,
                appearance = appearance,
                updatePaymentMethodVisibility = updatePaymentMethodVisibility,
            )
        }

        if (item.code == PaymentMethod.Type.Link.code) {
            AnimatedContent(
                targetState = linkInlineCard?.ui,
                transitionSpec = {
                    val animationSpec = tween<Float>(durationMillis = EMBEDDED_LINK_INLINE_CARD_ANIMATION_MILLIS)
                    fadeIn(animationSpec) togetherWith fadeOut(animationSpec) using null
                },
                label = "EmbeddedLinkInlineCard",
                // Only showing or hiding the card fades. The outgoing card keeps its last state while it fades out.
                contentKey = { it != null },
            ) { card ->
                if (card != null) {
                    EmbeddedLinkInlineCardSlot(
                        card = card,
                        appearance = appearance,
                        onAction = onLinkInlineCardAction,
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            updatePaymentMethodVisibility(item.code, coordinates)
                        },
                    )
                } else {
                    row()
                }
            }
        } else {
            row()
        }

        val isNextToCard = linkInlineCard != null &&
            (index == linkInlineCard.index || index + 1 == linkInlineCard.index)
        if (index != paymentMethods.lastIndex && !isNextToCard) OptionalEmbeddedDivider(appearance.style)
    }
}

@Composable
private fun EmbeddedNewPaymentMethodRowButton(
    item: DisplayablePaymentMethod,
    isSelected: Boolean,
    selection: PaymentMethodVerticalLayoutInteractor.Selection?,
    isEnabled: Boolean,
    imageLoader: StripeImageLoader,
    appearance: Embedded,
    updatePaymentMethodVisibility: (String, LayoutCoordinates) -> Unit,
) {
    if (
        isSelected && selection is PaymentMethodVerticalLayoutInteractor.Selection.New && selection.canBeChanged
    ) {
        val displayablePaymentMethod = item.copy(
            subtitle = selection.changeDetails ?: item.subtitle,
            // Featured institution icons give way to the "Change" button, which the disclosure style never shows.
            featuredInstitutions = item.featuredInstitutions.takeIf {
                appearance.style is RowStyle.FlatWithDisclosure
            },
        )
        NewPaymentMethodRowButton(
            isEnabled = isEnabled,
            isSelected = true,
            displayablePaymentMethod = displayablePaymentMethod,
            imageLoader = imageLoader,
            appearance = appearance,
            trailingContent = {
                if (appearance.style !is RowStyle.FlatWithDisclosure) {
                    EmbeddedNewPaymentMethodTrailingContent(
                        showChevron = appearance.style !is RowStyle.FlatWithCheckmark,
                    )
                }
            },
            modifier = Modifier.onGloballyPositioned { coordinates ->
                updatePaymentMethodVisibility(item.code, coordinates)
            },
        )
    } else {
        NewPaymentMethodRowButton(
            isEnabled = isEnabled,
            isSelected = isSelected,
            displayablePaymentMethod = item,
            imageLoader = imageLoader,
            appearance = appearance,
            modifier = Modifier.onGloballyPositioned { coordinates ->
                updatePaymentMethodVisibility(item.code, coordinates)
            },
        )
    }
}

@Composable
private fun EmbeddedLinkInlineCardSlot(
    card: EmbeddedLinkInlineCardUi,
    appearance: Embedded,
    onAction: (PaymentMethodVerticalLayoutInteractor.ViewAction.LinkInlineCardAction) -> Unit,
    modifier: Modifier,
) {
    // Flat rows have no spacing between them, so the card gets its own.
    val verticalPadding = if (appearance.style.hasSeparators()) EmbeddedLinkInlineCardVerticalPadding else 0.dp
    Box(modifier = modifier.padding(vertical = verticalPadding)) {
        EmbeddedLinkInlineVerificationCard(
            state = card.state,
            otpElement = card.otpElement,
            linkBrand = card.linkBrand,
            rowStyle = appearance.style,
            onCodeTapped = {
                onAction(PaymentMethodVerticalLayoutInteractor.ViewAction.LinkInlineCardAction.CodeTapped)
            },
            onClose = { onAction(PaymentMethodVerticalLayoutInteractor.ViewAction.LinkInlineCardAction.Close) },
            onSwitchAccount = {
                onAction(PaymentMethodVerticalLayoutInteractor.ViewAction.LinkInlineCardAction.SwitchAccount)
            },
            onAction = { action ->
                onAction(PaymentMethodVerticalLayoutInteractor.ViewAction.LinkInlineCardAction.ActionTapped(action))
            },
        )
    }
}

private val EmbeddedLinkInlineCardVerticalPadding = 8.dp

private const val EMBEDDED_LINK_INLINE_CARD_ANIMATION_MILLIS = 250

private val RowStyle.viewMoreShowsChevron: Boolean
    get() = when (this) {
        is RowStyle.FloatingButton -> true
        is RowStyle.FlatWithRadio -> true
        is RowStyle.FlatWithCheckmark -> false
        is RowStyle.FlatWithDisclosure -> false
    }

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
const val TEST_TAG_CHANGE = "TEST_TAG_CHANGE"

@Composable
internal fun EmbeddedNewPaymentMethodTrailingContent(
    showChevron: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .testTag(TEST_TAG_CHANGE)
            .padding(vertical = 4.dp)
            .wrapContentHeight()
    ) {
        Text(
            stringResource(id = com.stripe.android.uicore.R.string.stripe_change),
            color = MaterialTheme.colors.primary,
            style = MaterialTheme.typography.subtitle1,
            fontWeight = FontWeight.Medium,
        )
        if (showChevron) {
            Icon(
                painter = painterResource(R.drawable.stripe_ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colors.primary,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
            )
        }
    }
}
