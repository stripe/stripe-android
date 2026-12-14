package com.stripe.android.core.utils

import com.stripe.android.core.networking.AnalyticsRequest
import com.stripe.android.core.networking.AnalyticsRequestStorage
import java.util.UUID

internal class FakeAnalyticsRequestStorage : AnalyticsRequestStorage {

    private val store = mutableMapOf<String, AnalyticsRequest>()

    override suspend fun store(request: AnalyticsRequest): String {
        val id = UUID.randomUUID().toString()
        store[id] = request
        return id
    }

    override suspend fun retrieve(id: String): AnalyticsRequest? {
        return store[id]
    }

    fun isEmpty(): Boolean = store.isEmpty()

    override suspend fun delete(id: String) {
        store.remove(id)
    }
}
