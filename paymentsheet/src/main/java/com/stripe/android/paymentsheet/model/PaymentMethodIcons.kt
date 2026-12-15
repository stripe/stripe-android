package com.stripe.android.paymentsheet.model

import android.os.Parcelable
import androidx.annotation.DrawableRes
import com.stripe.android.core.images.Image
import com.stripe.android.core.images.image
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class PaymentMethodIcons(
    val light: Image,
    val dark: Image? = null,
    val placeholder: Image? = null,
    val placeholderNight: Image? = null,
    val requiresTinting: Boolean = false,
    val placeholderRequiresTinting: Boolean = false,
) : Parcelable {
    constructor(
        @DrawableRes light: Int,
        @DrawableRes dark: Int? = null,
        @DrawableRes placeholder: Int? = null,
        @DrawableRes placeholderNight: Int? = null,
        requiresTinting: Boolean = false,
    ) : this(
        light = light.image,
        dark = dark?.image,
        placeholder = placeholder?.image,
        placeholderNight = placeholderNight?.image,
        requiresTinting = requiresTinting,
    )

    constructor(
        light: String,
        dark: String? = null,
        @DrawableRes placeholder: Int? = null,
        @DrawableRes placeholderNight: Int? = null,
        requiresTinting: Boolean = false,
    ) : this(
        light = light.image,
        dark = dark?.image,
        placeholder = placeholder?.image,
        placeholderNight = placeholderNight?.image,
        requiresTinting = requiresTinting,
    )

    fun image(isDark: Boolean): Image {
        return if (isDark) {
            dark ?: light
        } else {
            light
        }
    }

    fun placeholder(isDark: Boolean): Image? {
        return if (isDark) {
            placeholderNight ?: placeholder
        } else {
            placeholder
        }
    }
}
