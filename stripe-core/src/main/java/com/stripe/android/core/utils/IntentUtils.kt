package com.stripe.android.core.utils

import android.content.Intent
import android.os.Parcelable
import androidx.annotation.RestrictTo
import androidx.core.content.IntentCompat

/**
 * Reads a Stripe [Parcelable] from an activity result [Intent].
 *
 * AndroidX saves a result that it can't deliver yet and replays it later. If that result goes
 * through saved instance state, the replayed [Intent] comes back without a class loader for its
 * extras and can only resolve framework classes. Reading a Stripe class from it throws
 * `BadParcelableException`. Setting the loader first matches what the framework does when it
 * delivers a result directly.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun <T : Parcelable> Intent.getParcelableResultExtra(key: String, clazz: Class<T>): T? {
    setExtrasClassLoader(clazz.classLoader)
    return IntentCompat.getParcelableExtra(this, key, clazz)
}
