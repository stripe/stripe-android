package com.stripe.android.identity.networking

import app.cash.turbine.Turbine
import com.stripe.android.core.model.StripeFile
import com.stripe.android.core.model.StripeFilePurpose
import com.stripe.android.core.networking.AnalyticsRequestV2
import com.stripe.android.identity.networking.models.ClearDataParam
import com.stripe.android.identity.networking.models.CollectedDataParam
import com.stripe.android.identity.networking.models.VerificationPage
import com.stripe.android.identity.networking.models.VerificationPageData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import java.io.File

internal class FakeIdentityRepository(
    private val modelContent: String = "",
    private val modelDownloadError: Throwable? = null,
    private val modelDownloadGate: Deferred<Unit> = CompletableDeferred(Unit),
) : IdentityRepository {
    val downloadModelCalls = Turbine<DownloadModelCall>()

    override suspend fun downloadModel(modelUrl: String, outputFile: File): File {
        downloadModelCalls.add(DownloadModelCall(modelUrl, outputFile))
        modelDownloadGate.await()
        // Like StripeConnection.FileConnection, write the body before reporting an error response.
        outputFile.writeText(modelContent)
        modelDownloadError?.let { throw it }
        return outputFile
    }

    override suspend fun retrieveVerificationPage(id: String, ephemeralKey: String): VerificationPage =
        error("Not implemented")

    override suspend fun postVerificationPageData(
        id: String,
        ephemeralKey: String,
        collectedDataParam: CollectedDataParam,
        clearDataParam: ClearDataParam
    ): VerificationPageData = error("Not implemented")

    override suspend fun postVerificationPageSubmit(id: String, ephemeralKey: String): VerificationPageData =
        error("Not implemented")

    override suspend fun verifyTestVerificationSession(
        id: String,
        ephemeralKey: String,
        simulateDelay: Boolean
    ): VerificationPageData = error("Not implemented")

    override suspend fun unverifyTestVerificationSession(
        id: String,
        ephemeralKey: String,
        simulateDelay: Boolean
    ): VerificationPageData = error("Not implemented")

    override suspend fun generatePhoneOtp(id: String, ephemeralKey: String): VerificationPageData =
        error("Not implemented")

    override suspend fun cannotVerifyPhoneOtp(id: String, ephemeralKey: String): VerificationPageData =
        error("Not implemented")

    override suspend fun uploadImage(
        verificationId: String,
        ephemeralKey: String,
        imageFile: File,
        filePurpose: StripeFilePurpose,
        onSuccessExecutionTimeBlock: (Long) -> Unit
    ): StripeFile = error("Not implemented")

    override suspend fun downloadFile(fileUrl: String): File = error("Not implemented")

    override suspend fun sendAnalyticsRequest(analyticsRequestV2: AnalyticsRequestV2) = error("Not implemented")

    fun ensureAllEventsConsumed() {
        downloadModelCalls.ensureAllEventsConsumed()
    }

    data class DownloadModelCall(val modelUrl: String, val outputFile: File)
}
