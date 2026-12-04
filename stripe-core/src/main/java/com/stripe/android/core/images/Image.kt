package com.stripe.android.core.images

import android.os.Parcelable
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Stable
import kotlinx.parcelize.Parcelize

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Stable
sealed interface Image : Parcelable

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Parcelize
data class IdentifierImage(val id: Int) : Image

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Parcelize
data class UrlImage(val url: String) : Image
