package com.stripe.android.paymentsheet.model

import android.content.Context
import com.stripe.android.core.images.IdentifierImage
import com.stripe.android.model.LinkBrand
import com.stripe.android.paymentsheet.PaymentOptionCardArtDrawableLoader
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.ui.isDarkTheme
import com.stripe.android.uicore.isSystemDarkTheme
import javax.inject.Inject

internal fun interface PaymentOptionFactory {
    fun create(
        selection: PaymentSelection,
        linkBrand: LinkBrand?,
        appearance: PaymentSheet.Appearance,
    ): PaymentOption
}

internal class DefaultPaymentOptionFactory @Inject constructor(
    private val iconLoader: PaymentSelection.IconLoader,
    private val cardArtDrawableLoader: PaymentOptionCardArtDrawableLoader,
    private val context: Context,
) : PaymentOptionFactory {
    override fun create(
        selection: PaymentSelection,
        linkBrand: LinkBrand?,
        appearance: PaymentSheet.Appearance,
    ): PaymentOption {
        val icons = selection.icons
        val paymentOptionResource = DefaultPaymentOptionResource(
            appearance = appearance,
            loader = { packet ->
                val useDarkThemeIcon = packet.appearance.shouldUseDarkThemeIcon(
                    isSystemDarkTheme = packet.isSystemDarkTheme,
                    context = context,
                )
                cardArtDrawableLoader.load(selection) ?: iconLoader.load(
                    icons = icons,
                    useDarkThemeIcon = useDarkThemeIcon,
                    scale = packet.scale
                )
            }
        )

        return PaymentOption(
            drawableResourceId = (icons?.light as? IdentifierImage)?.id
                ?: (icons?.placeholder as? IdentifierImage)?.id
                ?: 0,
            label = selection.label(linkBrand).resolve(context),
            paymentMethodType = selection.paymentMethodType,
            _labels = PaymentOptionLabelsFactory.create(context, selection, linkBrand),
            billingDetails = selection.billingDetails?.toPaymentSheetBillingDetails(),
            _shippingDetails = selection.shippingDetails,
            paymentOptionResource = paymentOptionResource
        )
    }
}

internal fun PaymentSheet.Appearance.shouldUseDarkThemeIcon(
    isSystemDarkTheme: Boolean?,
    context: Context,
): Boolean {
    val isSystemDarkTheme = isSystemDarkTheme ?: context.isSystemDarkTheme()
    return shouldUseDarkThemeIcon(isSystemDarkTheme)
}

internal fun PaymentSheet.Appearance.shouldUseDarkThemeIcon(isSystemDarkTheme: Boolean): Boolean {
    return themeMode.isDarkTheme(isSystemDarkTheme)
}

internal val PaymentSelection.shippingDetails: AddressDetails?
    get() = when (this) {
        is PaymentSelection.CustomPaymentMethod,
        is PaymentSelection.ExternalPaymentMethod,
        is PaymentSelection.GooglePay,
        is PaymentSelection.New.Card,
        is PaymentSelection.New.GenericPaymentMethod,
        is PaymentSelection.New.USBankAccount,
        is PaymentSelection.Saved -> {
            null
        }
        is PaymentSelection.Link -> {
            makeAddressDetails()
        }
    }

private fun PaymentSelection.Link.makeAddressDetails(): AddressDetails? {
    return shippingAddress?.let { address ->
        AddressDetails(
            name = address.address.name,
            phoneNumber = address.unredactedPhoneNumber,
            address = PaymentSheet.Address(
                line1 = address.address.line1,
                line2 = address.address.line2,
                city = address.address.locality,
                state = address.address.administrativeArea,
                postalCode = address.address.postalCode,
                country = address.address.countryCode?.value,
            ),
            isCheckboxSelected = null,
        )
    }
}
