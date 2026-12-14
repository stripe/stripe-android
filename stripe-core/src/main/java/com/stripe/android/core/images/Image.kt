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

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Parcelize
data class ScaledImage(
    val first: Item,
    val additional: List<Item>
) : Image {

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    @Parcelize
    data class Item(val image: UrlImage, val scale: Int) : Parcelable

    fun withScale(scale: Int): UrlImage {
        val items = sequenceOf(first) + additional
        val selected = items.filter { it.scale >= scale }.minByOrNull { it.scale }
            ?: items.maxBy { it.scale }
        return selected.image
    }

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    companion object {
        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        fun create(images: List<Item>): ScaledImage? {
            val first = images.firstOrNull() ?: return null
            return ScaledImage(first, additional = images.drop(1))
        }
    }
}
