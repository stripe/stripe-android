package com.stripe.android.paymentsheet.model

import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.graphics.drawable.ShapeDrawable
import android.os.Parcelable
import androidx.annotation.VisibleForTesting
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.images.IdentifierImage
import com.stripe.android.core.images.Image
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.orEmpty
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkExpressMode
import com.stripe.android.link.LinkPaymentMethod
import com.stripe.android.link.ui.inline.UserInput
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.model.Address
import com.stripe.android.model.CardBrand
import com.stripe.android.model.ConfirmPaymentIntentParams
import com.stripe.android.model.ConsumerShippingAddress
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.LinkMode
import com.stripe.android.model.LinkPaymentDetails
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethod.Type.USBankAccount
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodExtraParams
import com.stripe.android.model.PaymentMethodOptionsParams
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.paymentdatacollection.ach.BankFormScreenState
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountTextBuilder
import com.stripe.android.paymentsheet.ui.createCardLabel
import com.stripe.android.paymentsheet.ui.getCardBrandIcon
import com.stripe.android.paymentsheet.ui.getLabel
import com.stripe.android.paymentsheet.ui.getLinkIconArrow
import com.stripe.android.paymentsheet.ui.getSavedPaymentMethodIcon
import com.stripe.android.uicore.image.StripeImageLoader
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import javax.inject.Inject
import com.stripe.android.R as StripeR
import com.stripe.android.ui.core.R as StripeUiCoreR

internal sealed class PaymentSelection : Parcelable {

    var hasAcknowledgedSepaMandate: Boolean = false

    abstract val icons: PaymentMethodIcons?

    abstract val requiresConfirmation: Boolean

    abstract fun mandateText(
        merchantName: String,
        isSetupFlow: Boolean,
    ): ResolvableString?

    @Parcelize
    data object GooglePay : PaymentSelection() {
        override val icons: PaymentMethodIcons
            get() = PaymentMethodIcons(R.drawable.stripe_google_pay_mark)

        override val requiresConfirmation: Boolean
            get() = false

        override fun mandateText(
            merchantName: String,
            isSetupFlow: Boolean,
        ): ResolvableString? {
            return null
        }
    }

    @Parcelize
    data class Link(
        val brand: LinkBrand,
        val linkExpressMode: LinkExpressMode = LinkExpressMode.DISABLED,
        val selectedPayment: LinkPaymentMethod? = null,
        val shippingAddress: ConsumerShippingAddress? = null,
    ) : PaymentSelection() {
        override val icons: PaymentMethodIcons
            get() = PaymentMethodIcons(getLinkIconArrow())

        override val requiresConfirmation: Boolean
            get() = false

        val billingDetails: PaymentMethod.BillingDetails?
            get() = selectedPayment?.let {
                val billingAddress = it.details.billingAddress
                PaymentMethod.BillingDetails(
                    address = Address(
                        city = billingAddress?.locality,
                        country = billingAddress?.countryCode?.value,
                        line1 = billingAddress?.line1,
                        line2 = billingAddress?.line2,
                        postalCode = billingAddress?.postalCode,
                        state = billingAddress?.administrativeArea,
                    ),
                    email = it.details.billingEmailAddress,
                    phone = it.billingPhone,
                    name = billingAddress?.name,
                )
            }

        override fun mandateText(
            merchantName: String,
            isSetupFlow: Boolean,
        ): ResolvableString? {
            return null
        }
    }

    @Parcelize
    data class ExternalPaymentMethod(
        val type: String,
        val billingDetails: PaymentMethod.BillingDetails?,
        val label: ResolvableString,
        override val icons: PaymentMethodIcons?,
    ) : PaymentSelection() {
        override val requiresConfirmation: Boolean
            get() = false

        override fun mandateText(
            merchantName: String,
            isSetupFlow: Boolean
        ): ResolvableString? {
            return null
        }
    }

    @Parcelize
    data class CustomPaymentMethod(
        val id: String,
        val billingDetails: PaymentMethod.BillingDetails?,
        val label: ResolvableString,
        override val icons: PaymentMethodIcons?,
    ) : PaymentSelection() {
        override val requiresConfirmation: Boolean
            get() = false

        override fun mandateText(
            merchantName: String,
            isSetupFlow: Boolean
        ): ResolvableString? {
            return null
        }
    }

    @Parcelize
    data class Saved(
        val paymentMethod: PaymentMethod,
        val paymentMethodOptionsParams: PaymentMethodOptionsParams? = null,
        val linkInput: UserInput? = null,
    ) : PaymentSelection() {
        override val icons: PaymentMethodIcons
            get() = PaymentMethodIcons(getSavedIcon(this))

        val showMandateAbovePrimaryButton: Boolean
            get() {
                return paymentMethod.type == PaymentMethod.Type.SepaDebit
            }

        override val requiresConfirmation: Boolean
            get() = paymentMethod.type == USBankAccount ||
                paymentMethod.type == PaymentMethod.Type.SepaDebit

        override fun mandateText(
            merchantName: String,
            isSetupFlow: Boolean,
        ): ResolvableString? {
            return when (paymentMethod.type) {
                USBankAccount -> {
                    USBankAccountTextBuilder.buildMandateAndMicrodepositsText(
                        merchantName = merchantName,
                        isVerifyingMicrodeposits = false,
                        isSaveForFutureUseSelected = false,
                        isInstantDebits = false,
                        isSetupFlow = isSetupFlow,
                        forceSetupFutureUseBehavior = false,
                        sellerBusinessName = null,
                    )
                }
                PaymentMethod.Type.SepaDebit -> {
                    resolvableString(StripeUiCoreR.string.stripe_sepa_mandate, merchantName)
                }
                else -> {
                    null
                }
            }
        }
    }

    enum class CustomerRequestedSave(val setupFutureUsage: ConfirmPaymentIntentParams.SetupFutureUsage?) {
        RequestReuse(ConfirmPaymentIntentParams.SetupFutureUsage.OffSession),
        RequestNoReuse(ConfirmPaymentIntentParams.SetupFutureUsage.Blank),
        NoRequest(null)
    }

    sealed class New : PaymentSelection() {

        abstract val paymentMethodCreateParams: PaymentMethodCreateParams
        abstract val paymentMethodOptionsParams: PaymentMethodOptionsParams?
        abstract val paymentMethodExtraParams: PaymentMethodExtraParams?
        abstract val customerRequestedSave: CustomerRequestedSave

        override val requiresConfirmation: Boolean
            get() = false

        override fun mandateText(
            merchantName: String,
            isSetupFlow: Boolean,
        ): ResolvableString? {
            return null
        }

        @Parcelize
        data class Card(
            override val paymentMethodCreateParams: PaymentMethodCreateParams,
            val brand: CardBrand,
            override val customerRequestedSave: CustomerRequestedSave,
            override val paymentMethodOptionsParams: PaymentMethodOptionsParams? = null,
            override val paymentMethodExtraParams: PaymentMethodExtraParams? = null,
            val linkInput: UserInput? = null,
        ) : New() {
            override val icons: PaymentMethodIcons
                get() = PaymentMethodIcons(brand.getCardBrandIcon())

            @IgnoredOnParcel
            val last4: String = paymentMethodCreateParams.cardLast4().orEmpty()
        }

        @Parcelize
        data class USBankAccount(
            val label: String,
            override val icons: PaymentMethodIcons?,
            val input: Input,
            val screenState: BankFormScreenState,
            val instantDebits: InstantDebitsInfo?,
            override val paymentMethodCreateParams: PaymentMethodCreateParams,
            override val customerRequestedSave: CustomerRequestedSave,
            override val paymentMethodOptionsParams: PaymentMethodOptionsParams? = null,
            override val paymentMethodExtraParams: PaymentMethodExtraParams? = null,
        ) : New() {

            override fun mandateText(
                merchantName: String,
                isSetupFlow: Boolean,
            ): ResolvableString? {
                return screenState.linkedBankAccount?.mandateText
            }

            @Parcelize
            data class InstantDebitsInfo(
                val paymentMethod: PaymentMethod,
                val linkMode: LinkMode?,
            ) : Parcelable

            @Parcelize
            data class Input(
                val name: String,
                val email: String?,
                val phone: String?,
                val address: Address?,
                val saveForFutureUse: Boolean,
            ) : Parcelable
        }

        @Parcelize
        data class GenericPaymentMethod(
            val label: ResolvableString,
            override val icons: PaymentMethodIcons?,
            override val paymentMethodCreateParams: PaymentMethodCreateParams,
            override val customerRequestedSave: CustomerRequestedSave,
            override val paymentMethodOptionsParams: PaymentMethodOptionsParams? = null,
            override val paymentMethodExtraParams: PaymentMethodExtraParams? = null,
        ) : New()
    }

    class IconLoader @Inject constructor(
        private val resources: Resources,
        private val imageLoader: StripeImageLoader,
        private val errorReporter: ErrorReporter,
    ) {
        suspend fun load(
            icons: PaymentMethodIcons?,
            useDarkThemeIcon: Boolean,
            scale: Int
        ): Drawable {
            if (icons == null) return emptyDrawable
            val image = icons.image(useDarkThemeIcon)
            return loadImage(image, scale) ?: icons.placeholder(useDarkThemeIcon)
                ?.let { loadImage(it, scale) }
                ?: emptyDrawable
        }

        private suspend fun loadImage(
            image: Image,
            scale: Int
        ): Drawable? {
            return when (image) {
                is IdentifierImage -> {
                    loadImageHelper(image)
                }
                is UrlImage -> {
                    loadImageHelper(image)
                }
                is ScaledImage -> {
                    loadImageHelper(image.withScale(scale))
                }
            }
        }

        private suspend fun loadImageHelper(image: Image): Drawable? {
            return when (image) {
                is IdentifierImage -> {
                    runCatching {
                        ResourcesCompat.getDrawable(resources, image.id, null)
                    }.onFailure { error ->
                        errorReporter.report(
                            errorEvent = ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_ICON_RESOURCE_LOAD_FAILURE,
                            stripeException = StripeException.create(error),
                        )
                    }.getOrNull()
                }
                is UrlImage -> {
                    imageLoader.load(image.url).getOrNull()?.toDrawable(resources)
                }
                is ScaledImage -> null
            }
        }

        companion object {
            @VisibleForTesting
            val emptyDrawable = ShapeDrawable()
        }
    }
}

/**
 * Checks availability only. Selection precedence and any form, mandate, or configuration compatibility
 * checks belong to the caller.
 */
internal fun PaymentSelection.isSupportedBy(
    paymentMethodMetadata: PaymentMethodMetadata,
    paymentMethods: List<PaymentMethod>?,
): Boolean {
    val allowedTypes = PaymentMethodsResolver.create(paymentMethodMetadata).supportedTypes

    return when (this) {
        is PaymentSelection.New -> paymentMethodCreateParams.typeCode in allowedTypes
        is PaymentSelection.Saved -> {
            paymentMethod.type?.code in allowedTypes && paymentMethod in (paymentMethods ?: emptyList())
        }
        is PaymentSelection.GooglePay -> paymentMethodMetadata.isGooglePayReady
        is PaymentSelection.Link -> paymentMethodMetadata.linkState != null
        is PaymentSelection.ExternalPaymentMethod -> type in allowedTypes
        is PaymentSelection.CustomPaymentMethod -> id in allowedTypes
    }
}

internal val PaymentSelection.isLink: Boolean
    get() = when (this) {
        is PaymentSelection.GooglePay -> false
        is PaymentSelection.Link -> true
        is PaymentSelection.New.Card -> linkInput != null
        is PaymentSelection.New -> false
        is PaymentSelection.Saved -> linkInput != null
        is PaymentSelection.CustomPaymentMethod,
        is PaymentSelection.ExternalPaymentMethod -> false
    }

internal val PaymentSelection.isSaved: Boolean
    get() = when (this) {
        is PaymentSelection.Saved -> true
        else -> false
    }

private fun getSavedIcon(selection: PaymentSelection.Saved): Int {
    if (selection.paymentMethod.isLinkCardBrand) {
        return getLinkIconArrow()
    }

    return selection.paymentMethod.getSavedPaymentMethodIcon(
        // Any brand is fine if `forPaymentOption` is true, only showing the icon (no text).
        linkBrand = LinkBrand.Link,
        forPaymentOption = true,
    )
}

internal fun PaymentSelection.label(linkBrand: LinkBrand?): ResolvableString =
    when (this) {
        is PaymentSelection.ExternalPaymentMethod -> label
        is PaymentSelection.CustomPaymentMethod -> label
        PaymentSelection.GooglePay -> StripeR.string.stripe_google_pay.resolvableString
        is PaymentSelection.Link -> brand.brandName().resolvableString
        is PaymentSelection.New.Card -> createCardLabel(last4).orEmpty()
        is PaymentSelection.New.GenericPaymentMethod -> label
        is PaymentSelection.New.USBankAccount -> label.resolvableString
        is PaymentSelection.Saved -> getSavedLabel(this, linkBrand).orEmpty()
    }

private fun getSavedLabel(selection: PaymentSelection.Saved, linkBrand: LinkBrand?): ResolvableString? {
    return selection.paymentMethod.getLabel(
        // Fallback is safe: Link passthrough PMs only exist when Link is enabled, so linkBrand is always non-null
        // in practice. The null case guards against construction sites that don't have Link state available.
        linkBrand = linkBrand ?: LinkBrand.Link,
        canShowSublabel = true,
    )
}

internal val PaymentSelection.paymentMethodType: String
    get() = when (this) {
        is PaymentSelection.ExternalPaymentMethod -> type
        is PaymentSelection.CustomPaymentMethod -> id
        PaymentSelection.GooglePay -> "google_pay"
        is PaymentSelection.Link -> "link"
        is PaymentSelection.New -> paymentMethodCreateParams.typeCode
        is PaymentSelection.Saved -> paymentMethod.type?.code ?: "card"
    }

internal val PaymentSelection.billingDetails: PaymentMethod.BillingDetails?
    get() = when (this) {
        is PaymentSelection.ExternalPaymentMethod -> billingDetails
        is PaymentSelection.CustomPaymentMethod -> billingDetails
        PaymentSelection.GooglePay -> null
        is PaymentSelection.Link -> billingDetails
        is PaymentSelection.New.USBankAccount ->
            instantDebits?.paymentMethod?.billingDetails ?: paymentMethodCreateParams.billingDetails
        is PaymentSelection.New -> paymentMethodCreateParams.billingDetails
        is PaymentSelection.Saved -> paymentMethod.billingDetails
    }

internal fun PaymentMethod.BillingDetails.toPaymentSheetBillingDetails(): PaymentSheet.BillingDetails {
    return PaymentSheet.BillingDetails(
        address = PaymentSheet.Address(
            city = address?.city,
            country = address?.country,
            line1 = address?.line1,
            line2 = address?.line2,
            postalCode = address?.postalCode,
            state = address?.state
        ),
        email = email,
        name = name,
        phone = phone
    )
}

internal fun PaymentSelection.Saved.mandateTextFromPaymentMethodMetadata(
    metadata: PaymentMethodMetadata
): ResolvableString? = mandateText(
    metadata.merchantName,
    metadata.hasIntentToSetup(paymentMethod.type?.code ?: "")
).takeIf { metadata.mandateAllowed(paymentMethod.type) }

/**
 * If setup_future_usage is set at the top level to "off_session" the payment method will
 * inherit this value so sending [ConfirmPaymentIntentParams.SetupFutureUsage.OnSession] and
 * [ConfirmPaymentIntentParams.SetupFutureUsage.Blank] have no effect.
 * If setup_future_usage is set to "on_session" at either the top level or payment_method_options level it can
 * only be updated to "off_session". This method will always return the [ConfirmPaymentIntentParams.SetupFutureUsage]
 * value if it is [ConfirmPaymentIntentParams.SetupFutureUsage.OffSession]. Otherwise it will return null if
 * @param hasIntentToSetup is true
 */
internal fun PaymentSelection.CustomerRequestedSave.getSetupFutureUseValue(
    hasIntentToSetup: Boolean
): ConfirmPaymentIntentParams.SetupFutureUsage? {
    return when (setupFutureUsage) {
        ConfirmPaymentIntentParams.SetupFutureUsage.OffSession -> setupFutureUsage
        else -> setupFutureUsage.takeIf { !hasIntentToSetup }
    }
}

private val PaymentMethod.isLinkCardBrand: Boolean
    get() = type == PaymentMethod.Type.Card && linkPaymentDetails is LinkPaymentDetails.BankAccount
