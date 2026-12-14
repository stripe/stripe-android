package com.stripe.android.core.networking

import android.content.Context
import androidx.annotation.RestrictTo
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

private const val AnalyticsRequestStorageName = "StripeAnalyticsRequestV2Storage"

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface AnalyticsRequestStorage {
    suspend fun store(request: AnalyticsRequest): String
    suspend fun retrieve(id: String): AnalyticsRequest?
    suspend fun delete(id: String)
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class RealAnalyticsRequestStorage private constructor(
    private val context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AnalyticsRequestStorage {

    private val sharedPrefs by lazy {
        context.getSharedPreferences(
            AnalyticsRequestStorageName,
            Context.MODE_PRIVATE,
        )
    }

    @Inject constructor(context: Context) : this(
        context = context,
        dispatcher = Dispatchers.IO,
    )

    override suspend fun store(request: AnalyticsRequest): String = withContext(dispatcher) {
        val id = UUID.randomUUID().toString()
        val encodedRequest = encode(request)

        sharedPrefs.edit {
            putString(id, encodedRequest)
        }

        id
    }

    override suspend fun retrieve(id: String): AnalyticsRequest? = withContext(dispatcher) {
        val encodedRequest = sharedPrefs.getString(id, null)
            ?: return@withContext null

        decode(encodedRequest)
    }

    override suspend fun delete(id: String) = withContext(dispatcher) {
        sharedPrefs.edit {
            remove(id)
        }
    }

    private companion object {
        fun encode(request: AnalyticsRequest): String {
            return Json.encodeToString(AnalyticsRequest.serializer(), request)
        }

        fun decode(encodedRequest: String): AnalyticsRequest? {
            return runCatching {
                Json.decodeFromString(AnalyticsRequest.serializer(), encodedRequest)
            }.recoverCatching {
                Json.decodeFromString(AnalyticsRequestV2.serializer(), encodedRequest)
            }.getOrNull()
        }
    }
}
