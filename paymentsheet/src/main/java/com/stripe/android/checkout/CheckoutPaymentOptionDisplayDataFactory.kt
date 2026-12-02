package com.stripe.android.checkout

import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import com.stripe.android.checkout.CheckoutElementsController.Session.PaymentOptionDisplayData
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentelement.embedded.content.NullUiDefinitionFactoryHelper
import com.stripe.android.paymentsheet.PaymentOptionCardArtDrawableLoader
import com.stripe.android.paymentsheet.model.DefaultPaymentOptionResource
import com.stripe.android.paymentsheet.model.PaymentOptionLabelsFactory
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.billingDetails
import com.stripe.android.paymentsheet.model.darkThemeIconUrl
import com.stripe.android.paymentsheet.model.drawableResourceId
import com.stripe.android.paymentsheet.model.drawableResourceIdNight
import com.stripe.android.paymentsheet.model.lightThemeIconUrl
import com.stripe.android.paymentsheet.model.mandateTextFromPaymentMethodMetadata
import com.stripe.android.paymentsheet.model.paymentMethodType
import com.stripe.android.paymentsheet.model.shouldUseDarkThemeIcon
import javax.inject.Inject

@OptIn(CheckoutSessionPreview::class)
internal fun interface CheckoutPaymentOptionDisplayDataFactory {
    fun create(
        selection: PaymentSelection?,
        paymentMethodMetadata: PaymentMethodMetadata?,
        mandateState: CheckoutMandateState,
    ): PaymentOptionDisplayData?
}

@OptIn(CheckoutSessionPreview::class)
internal class DefaultCheckoutPaymentOptionDisplayDataFactory @Inject constructor(
    private val iconLoader: PaymentSelection.IconLoader,
    private val cardArtDrawableLoader: PaymentOptionCardArtDrawableLoader,
    private val context: Context,
    private val linkAccountHolder: LinkAccountHolder,
) : CheckoutPaymentOptionDisplayDataFactory {
    override fun create(
        selection: PaymentSelection?,
        paymentMethodMetadata: PaymentMethodMetadata?,
        mandateState: CheckoutMandateState,
    ): PaymentOptionDisplayData? {
        if (selection == null || paymentMethodMetadata == null) {
            return null
        }

        val mandate = when (selection) {
            is PaymentSelection.New -> {
                PaymentMethodUIResolver(paymentMethodMetadata).formElementsForCode(
                    code = selection.paymentMethodType,
                    uiDefinitionFactoryArgumentsFactory = NullUiDefinitionFactoryHelper.nullEmbeddedUiDefinitionFactory
                )?.firstNotNullOfOrNull { it.mandateText }
            }
            is PaymentSelection.Saved -> selection.mandateTextFromPaymentMethodMetadata(paymentMethodMetadata)
            is PaymentSelection.CustomPaymentMethod,
            is PaymentSelection.ExternalPaymentMethod,
            is PaymentSelection.GooglePay,
            is PaymentSelection.Link -> null
        }
        val mandateText = mandate?.let { AnnotatedString(it.resolve(context)) }

        val labels = PaymentOptionLabelsFactory.create(
            context = context,
            selection = selection,
            linkBrand = paymentMethodMetadata.effectiveLinkBrand(
                linkAccountHolder.linkAccountInfo.value.account
            ),
        )

        return PaymentOptionDisplayData(
            paymentOptionResource = DefaultPaymentOptionResource(
                appearance = paymentMethodMetadata.appearance,
            ) { packet ->
                val useDarkThemeIcon = packet.appearance.shouldUseDarkThemeIcon(
                    isSystemDarkTheme = packet.isSystemDarkTheme,
                    context = context,
                )
                cardArtDrawableLoader.load(selection) ?: iconLoader.load(
                    drawableResourceId = selection.drawableResourceId,
                    drawableResourceIdNight = selection.drawableResourceIdNight,
                    lightThemeIconUrl = selection.lightThemeIconUrl,
                    darkThemeIconUrl = selection.darkThemeIconUrl,
                    useDarkThemeIcon = useDarkThemeIcon,
                )
            },
            label = labels.label,
            sublabel = labels.sublabel,
            billingDetails = selection.billingDetails?.toCheckoutBillingDetails(),
            paymentMethodType = selection.paymentMethodType,
            mandateTextProvider = {
                if (mandateText != null && selection is PaymentSelection.Saved) {
                    mandateState.recordMandateTextAccess(selection.paymentMethod)
                }
                mandateText
            },
        )
    }
}

@OptIn(CheckoutSessionPreview::class)
private fun PaymentMethod.BillingDetails.toCheckoutBillingDetails(): PaymentOptionDisplayData.BillingDetails {
    return PaymentOptionDisplayData.BillingDetails(
        address = address?.let { modelAddress ->
            PaymentOptionDisplayData.BillingDetails.Address(
                city = modelAddress.city,
                country = modelAddress.country,
                line1 = modelAddress.line1,
                line2 = modelAddress.line2,
                postalCode = modelAddress.postalCode,
                state = modelAddress.state,
            )
        },
        email = email,
        name = name,
        phone = phone,
    )
}
