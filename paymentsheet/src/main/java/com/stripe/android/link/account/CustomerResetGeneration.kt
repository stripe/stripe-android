package com.stripe.android.link.account

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.UUID
import javax.inject.Inject

/**
 * An application-scoped marker that changes every time `PaymentSheet.resetCustomer` is called.
 *
 * Customer-scoped state records the marker it was created under and is discarded once the marker changes. The marker
 * is an opaque random token stored in its own preferences file, so it survives activity recreation and process death.
 * It never stores credentials or account data and never references the objects that compare against it.
 */
internal class CustomerResetGeneration @Inject constructor(
    context: Context,
) {
    private val applicationContext = context.applicationContext

    private val sharedPreferences: SharedPreferences by lazy {
        applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Returns the current marker, creating one if none exists yet.
     */
    fun current(): String = synchronized(lock) {
        sharedPreferences.getString(KEY, null) ?: newMarker().also { marker ->
            // Losing an unflushed initial marker only discards restored state, so an asynchronous write is enough.
            sharedPreferences.edit { putString(KEY, marker) }
        }
    }

    /**
     * Replaces the marker so all customer-scoped state captured before this call is treated as stale.
     */
    fun advance() {
        synchronized(lock) {
            // Commit synchronously so a reset can't be lost if the process dies right after it.
            sharedPreferences.edit(commit = true) { putString(KEY, newMarker()) }
        }
    }

    private companion object {
        const val FILE_NAME = "PaymentSheet_CustomerResetGeneration"
        const val KEY = "generation"

        val lock = Any()

        fun newMarker(): String = UUID.randomUUID().toString()
    }
}
