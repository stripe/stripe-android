package com.stripe.android.crypto.onramp.example.store

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.stripe.android.crypto.onramp.example.model.OnrampUserData
import kotlinx.serialization.json.Json

internal const val ONRAMP_PREFS_NAME = "onramp_prefs"

/**
 * Stores the backend session for returning-user Link sign-in.
 *
 * `SharedPreferences` keeps this example simple. A real app should keep the session token in
 * platform-protected storage, such as values encrypted with a key from the Android Keystore.
 */
internal class OnrampUserDataStore(
    context: Context,
    private val prefs: SharedPreferences = context.getSharedPreferences(
        ONRAMP_PREFS_NAME,
        Context.MODE_PRIVATE
    ),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    fun save(userData: OnrampUserData) {
        prefs.edit {
            putString(USER_DATA_KEY, json.encodeToString(OnrampUserData.serializer(), userData))
        }
    }

    fun load(): OnrampUserData? {
        // Discard credentials from the previous demo backend.
        prefs.edit { remove(LEGACY_USER_DATA_KEY) }

        val serialized = prefs.getString(USER_DATA_KEY, null) ?: return null
        return runCatching {
            json.decodeFromString(OnrampUserData.serializer(), serialized)
        }.getOrNull()
    }

    fun clear() {
        prefs.edit { remove(USER_DATA_KEY) }
    }
}

private const val USER_DATA_KEY = "onramp_backend_session"
private const val LEGACY_USER_DATA_KEY = "onramp_user_data"
