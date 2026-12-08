package com.stripe.android.core.images

import androidx.annotation.RestrictTo

@get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
val Int.image: Image
    get() = IdentifierImage(this)

@get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
val String.image: Image
    get() = UrlImage(this)
