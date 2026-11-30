package com.stripe.android.identity.networking

import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import com.stripe.android.identity.utils.IdentityIO
import com.stripe.android.mlcore.base.InterpreterOptionsWrapper
import com.stripe.android.mlcore.impl.InterpreterWrapperImpl
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

internal class DefaultIdentityModelFetcher(
    private val identityRepository: IdentityRepository,
    private val identityIO: IdentityIO,
    private val identityAnalyticsRequestFactory: IdentityAnalyticsRequestFactory,
    private val loadModel: (File) -> Unit
) : IdentityModelFetcher {
    @Inject constructor(
        identityRepository: IdentityRepository,
        identityIO: IdentityIO,
        identityAnalyticsRequestFactory: IdentityAnalyticsRequestFactory
    ) : this(
        identityRepository,
        identityIO,
        identityAnalyticsRequestFactory,
        loadModel = { modelFile ->
            InterpreterWrapperImpl(modelFile, InterpreterOptionsWrapper.Builder().build()).close()
        }
    )

    override suspend fun fetchIdentityModel(modelUrl: String): File {
        // Use the filename as a look up key
        val modelFile = identityIO.createTFLiteFile(modelUrl)
        // IdentityActivity.onCreate fetches the models again after a configuration change, possibly while the
        // first download is still running. Waiting for it lets the later fetch reuse the cached model.
        return downloadLocks.getOrPut(modelFile.path) { Mutex() }.withLock {
            if (modelFile.exists() && validateModel(modelFile)) {
                modelFile
            } else {
                downloadAndCache(modelUrl, modelFile)
            }
        }
    }

    // Only a validated download replaces the cached model, so an error body or an interrupted download never
    // sits where the next fetch looks.
    private suspend fun downloadAndCache(modelUrl: String, modelFile: File): File {
        val downloadFile = File("${modelFile.path}.download")
        try {
            identityRepository.downloadModel(modelUrl, downloadFile)
            check(validateModel(downloadFile)) { "Invalid TFLite model, likely a corrupted download" }
            if (!downloadFile.renameTo(modelFile)) {
                throw IOException("Failed to move the downloaded model to ${modelFile.path}")
            }
            return modelFile
        } finally {
            downloadFile.delete()
        }
    }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun validateModel(modelFile: File): Boolean {
        return try {
            loadModel(modelFile)
            true
        } catch (e: Exception) {
            identityAnalyticsRequestFactory.genericError(
                throwable = e,
                overrideMessage = "Failed to validate TFLite model: ${modelFile.name}",
                additionalMetadata = mapOf(
                    IdentityAnalyticsRequestFactory.PARAM_ERROR_CONTEXT to
                        IdentityAnalyticsRequestFactory.ERROR_CONTEXT_MODEL_LOADING,
                    IdentityAnalyticsRequestFactory.PARAM_ML_MODEL_STAGE to
                        IdentityAnalyticsRequestFactory.MODEL_LOADING_STAGE_VALIDATE,
                    IdentityAnalyticsRequestFactory.PARAM_FILE_NAME to modelFile.name
                )
            )
            false
        }
    }

    private companion object {
        // Process-wide because the cache file is: a relaunched verification flow gets a new fetcher while the
        // previous flow's download can still be running.
        val downloadLocks = ConcurrentHashMap<String, Mutex>()
    }
}
