package com.stripe.android.link.utils

import com.stripe.android.link.LinkConfiguration
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.paymentsheet.PaymentSheet

/**
 * The merchant's `defaultBillingDetails` that fill in billing details missing from saved Link payment details.
 *
 * When `attachDefaultsToPaymentMethod` is enabled, PaymentMethods created from the payment form carry the merchant's
 * default billing details. Saved Link payment details have billing details of their own, so those take priority and
 * the defaults only fill what Link is missing. These values are attached to the PaymentMethod for this payment only;
 * they are never saved to the customer's Link payment details.
 */
internal data class LinkAttachedBillingDetails(
    /** The default name, used when the Link payment details have no billing name. */
    val name: String?,
    /**
     * The default phone number. Link payment details don't store a billing phone number, so callers should only use
     * this when Link didn't provide one.
     */
    val phone: String?,
    /**
     * The default address, used when Link only has a country, or when every address field Link has matches it and it
     * adds at least one field. The default address replaces Link's address as a whole, so street, ZIP, and country
     * are never mixed between two addresses.
     */
    val address: PaymentSheet.Address?,
) {
    companion object {
        /**
         * Returns `null` when `attachDefaultsToPaymentMethod` is disabled or the defaults don't add anything.
         */
        fun create(
            paymentDetails: ConsumerPaymentDetails.PaymentDetails,
            configuration: LinkConfiguration,
        ): LinkAttachedBillingDetails? {
            if (!configuration.billingDetailsCollectionConfiguration.attachDefaultsToPaymentMethod) {
                return null
            }
            val defaults = configuration.defaultBillingDetails ?: return null
            val linkAddress = paymentDetails.billingAddress

            val attached = LinkAttachedBillingDetails(
                name = defaults.name.nonEmpty().takeIf { linkAddress?.name.nonEmpty() == null },
                phone = defaults.phone.nonEmpty(),
                address = defaults.address?.let { address(filling = linkAddress, with = it) },
            )
            return attached.takeIf { it.name != null || it.phone != null || it.address != null }
        }

        /**
         * Returns [with] if it contains every address field Link has, with matching values, plus at least one more.
         * Also returns [with] if Link only has a country and the default has a country plus more, since a
         * country-only Link address may have come from the device region rather than from the customer.
         * Otherwise returns `null` and Link's address is kept.
         */
        fun address(
            filling: ConsumerPaymentDetails.BillingAddress?,
            with: PaymentSheet.Address,
        ): PaymentSheet.Address? {
            val country = filling?.countryCode?.value.nonEmpty() to with.country.nonEmpty()
            val otherFields = listOf(
                filling?.line1.nonEmpty() to with.line1.nonEmpty(),
                filling?.line2.nonEmpty() to with.line2.nonEmpty(),
                filling?.locality.nonEmpty() to with.city.nonEmpty(),
                filling?.administrativeArea.nonEmpty() to with.state.nonEmpty(),
                filling?.postalCode.nonEmpty() to with.postalCode.nonEmpty(),
            )

            val linkHasOnlyCountry = country.first != null && otherFields.all { it.first == null }
            val defaultHasCountryAndMore = country.second != null && otherFields.any { it.second != null }
            if (linkHasOnlyCountry && defaultHasCountryAndMore) {
                // Link saves the device region when no country was collected, so the merchant's address is the more
                // reliable one.
                return with
            }

            var addsField = false
            for ((linkValue, defaultValue) in otherFields + country) {
                when {
                    // The default is a different address than the one Link has.
                    linkValue != null && defaultValue != null -> {
                        if (!linkValue.equals(defaultValue, ignoreCase = true)) {
                            return null
                        }
                    }
                    // Replacing Link's address would drop a field Link has.
                    linkValue != null -> return null
                    defaultValue != null -> addsField = true
                }
            }
            return with.takeIf { addsField }
        }
    }
}

/** The trimmed value, or `null` if it's missing or blank. */
private fun String?.nonEmpty(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
