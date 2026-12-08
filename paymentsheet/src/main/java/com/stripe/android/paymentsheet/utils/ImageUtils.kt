package com.stripe.android.paymentsheet.utils

import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import kotlin.math.ceil

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Composable
fun ScaledImage.image(): UrlImage {
    val scale = imageScale()
    return withScale(scale)
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Composable
fun imageScale(): Int = ceil(LocalDensity.current.density).toInt()
