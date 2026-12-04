package com.stripe.android.link.ui

import androidx.annotation.DrawableRes
import androidx.annotation.RestrictTo
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.ContentAlpha
import androidx.compose.material.Icon
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkAppearance
import com.stripe.android.link.LinkLaunchMode
import com.stripe.android.link.theme.DefaultLinkTheme
import com.stripe.android.link.theme.LinkTheme
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.SetupIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentsheet.R
import com.stripe.android.ui.core.Amount
import com.stripe.android.ui.core.R as uiCoreR

@Composable
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
fun PrimaryButton(
    modifier: Modifier = Modifier,
    label: String,
    state: PrimaryButtonState,
    onButtonClick: () -> Unit,
    allowedDisabledClicks: Boolean = false,
    onDisabledButtonClick: () -> Unit = {},
    @DrawableRes iconStart: Int? = null,
    @DrawableRes iconEnd: Int? = null
) {
    CompositionLocalProvider(
        LocalContentAlpha provides
            if (state == PrimaryButtonState.Disabled) ContentAlpha.disabled else ContentAlpha.high
    ) {
        Box(modifier) {
            Button(
                onClick = onButtonClick,
                modifier = Modifier
                    .height(LinkTheme.shapes.primaryButtonHeight)
                    .fillMaxWidth()
                    .testTag(PrimaryButtonTag),
                enabled = state == PrimaryButtonState.Enabled,
                elevation = ButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                shape = LinkTheme.shapes.primaryButton,
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = LinkTheme.colors.buttonPrimary,
                    contentColor = LinkTheme.colors.onButtonPrimary,
                    disabledBackgroundColor = LinkTheme.colors.buttonPrimary,
                    disabledContentColor = LinkTheme.colors.onButtonPrimary.copy(alpha = ContentAlpha.disabled),
                ),
                // Padding is applied inside the sheen so that the gradient covers the whole button.
                contentPadding = PaddingValues(0.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PrimaryButtonSheen)
                        .padding(ButtonDefaults.ContentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    PrimaryContent(
                        state = state,
                        label = label,
                        iconStart = iconStart,
                        iconEnd = iconEnd,
                    )
                }
            }

            DisabledButton(
                state = state,
                allowedDisabledClicks = allowedDisabledClicks,
                onDisabledButtonClick = onDisabledButtonClick,
            )
        }
    }
}

@Composable
private fun PrimaryContent(
    state: PrimaryButtonState,
    label: String,
    @DrawableRes iconStart: Int? = null,
    @DrawableRes iconEnd: Int? = null
) {
    when (state) {
        PrimaryButtonState.Processing -> LinkSpinner(
            modifier = Modifier
                .size(20.dp)
                .semantics { testTag = ProgressIndicatorTestTag },
            backgroundColor = LinkTheme.colors.onButtonPrimary.copy(alpha = 0.2f),
            strokeWidth = 4.dp,
            filledColor = LinkTheme.colors.onButtonPrimary,
        )
        // Keep showing the label, e.g. the current total, with a spinner in place of the end icon.
        PrimaryButtonState.Updating -> PrimaryLabelRow(
            label = label,
            start = { PrimaryButtonIcon(iconStart) },
            end = { PrimaryButtonEndSpinner() },
        )
        PrimaryButtonState.Completed -> Icon(
            painter = painterResource(id = R.drawable.stripe_link_complete),
            contentDescription = null,
            modifier = Modifier
                .size(24.dp)
                .semantics {
                    testTag = CompletedIconTestTag
                },
            tint = LinkTheme.colors.onButtonPrimary
        )
        PrimaryButtonState.Enabled,
        PrimaryButtonState.Disabled -> PrimaryLabelRow(
            label = label,
            start = { PrimaryButtonIcon(iconStart) },
            end = { PrimaryButtonIcon(iconEnd) },
        )
    }
}

@Composable
private fun PrimaryLabelRow(
    label: String,
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        start()
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = LinkTheme.colors.onButtonPrimary
                .copy(alpha = LocalContentAlpha.current),
            textAlign = TextAlign.Center,
            style = LinkTheme.typography.bodyEmphasized,
        )
        end()
    }
}

@Composable
private fun PrimaryButtonEndSpinner() {
    // Take up the icon slot's size so the label stays centered, and let the spinner overflow it.
    Box(
        modifier = Modifier
            .width(PrimaryButtonIconWidth)
            .height(PrimaryButtonIconHeight),
        contentAlignment = Alignment.Center
    ) {
        LinkSpinner(
            modifier = Modifier
                .requiredSize(PrimaryButtonEndSpinnerSize)
                .semantics { testTag = ProgressIndicatorTestTag },
            backgroundColor = LinkTheme.colors.onButtonPrimary.copy(alpha = 0.2f),
            strokeWidth = 3.dp,
            filledColor = LinkTheme.colors.onButtonPrimary,
        )
    }
}

@Composable
private fun BoxScope.DisabledButton(
    state: PrimaryButtonState,
    allowedDisabledClicks: Boolean,
    onDisabledButtonClick: () -> Unit,
) {
    if (state == PrimaryButtonState.Disabled && allowedDisabledClicks) {
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    detectTapGestures { onDisabledButtonClick.invoke() }
                }
        )
    }
}

@Composable
private fun PrimaryButtonIcon(
    @DrawableRes icon: Int?
) {
    Box(
        modifier = Modifier
            .width(PrimaryButtonIconWidth)
            .height(PrimaryButtonIconHeight),
        contentAlignment = Alignment.Center
    ) {
        icon?.let { icon ->
            Icon(
                painter = painterResource(id = icon),
                contentDescription = null,
                modifier = Modifier
                    .width(PrimaryButtonIconWidth)
                    .height(PrimaryButtonIconHeight),
                tint = LinkTheme.colors.onButtonPrimary.copy(alpha = LocalContentAlpha.current)
            )
        }
    }
}

/**
 * Represent the possible states for the primary button on a Link screen.
 *
 * @property isBlocking Whether being in this state should block user interaction with all other
 *                      UI elements.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
enum class PrimaryButtonState(val isBlocking: Boolean) {
    Enabled(false),
    Disabled(false),
    Processing(true),
    Completed(true),

    /**
     * Shows a spinner without blocking other UI elements, e.g. while the total is updated for a new billing address.
     */
    Updating(false),
}

/**
 * @param amount The total to show instead of the intent's amount, e.g. after it was updated for the billing address.
 */
internal fun completePaymentButtonLabel(
    stripeIntent: StripeIntent,
    linkLaunchMode: LinkLaunchMode,
    amount: Long?,
): ResolvableString = when (linkLaunchMode) {
    is LinkLaunchMode.Full,
    is LinkLaunchMode.Confirmation -> when (stripeIntent) {
        is PaymentIntent -> {
            Amount(
                amount ?: requireNotNull(stripeIntent.amount),
                requireNotNull(stripeIntent.currency)
            ).buildPayButtonLabel()
        }
        is SetupIntent -> {
            uiCoreR.string.stripe_continue_button_label.resolvableString
        }
    }
    is LinkLaunchMode.PaymentMethodSelection,
    is LinkLaunchMode.Authentication,
    is LinkLaunchMode.Authorization -> uiCoreR.string.stripe_continue_button_label.resolvableString
}

/** Subtle top-to-bottom sheen drawn over the primary button background. */
private val PrimaryButtonSheen = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)
)

private val PrimaryButtonIconWidth = 13.dp
private val PrimaryButtonIconHeight = 16.dp
private val PrimaryButtonEndSpinnerSize = 18.dp
internal const val ProgressIndicatorTestTag = "CircularProgressIndicator"
internal const val CompletedIconTestTag = "CompletedIcon"
internal const val PrimaryButtonTag = "PrimaryButtonTag"
private const val PreviewButtonHeight = 64f

@Composable
@PreviewLightDark
private fun PrimaryButtonPreview() {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            null,
            LinkAppearance()
                .darkColors(
                    LinkAppearance.Colors()
                        .primary(Color.Yellow)
                        .contentOnPrimary(Color.DarkGray)
                        .borderSelected(Color.Yellow)
                )
                .style(LinkAppearance.Style.ALWAYS_DARK)
                .primaryButton(
                    LinkAppearance.PrimaryButton()
                        .cornerRadiusDp(0f)
                        .heightDp(PreviewButtonHeight)
                )
        ).forEach { appearance ->
            DefaultLinkTheme(appearance = appearance?.build()) {
                PrimaryButton(
                    label = "Testing",
                    state = PrimaryButtonState.Enabled,
                    onButtonClick = { },
                    iconEnd = uiCoreR.drawable.stripe_ic_lock
                )
                PrimaryButton(
                    label = "Testing",
                    state = PrimaryButtonState.Processing,
                    onButtonClick = { },
                    iconEnd = uiCoreR.drawable.stripe_ic_lock
                )
            }
        }
    }
}
