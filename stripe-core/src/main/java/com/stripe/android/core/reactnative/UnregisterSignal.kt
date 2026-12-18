package com.stripe.android.core.reactnative

import androidx.annotation.RestrictTo

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@ReactNativeSdkInternal
class UnregisterSignal {
    private val listeners = mutableListOf<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun unregister() {
        val currentListeners = listeners.toList()
        listeners.clear()
        currentListeners.forEach { it.invoke() }
    }
}
