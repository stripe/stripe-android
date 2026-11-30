package com.stripe.android.identity.networking

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.exception.APIException
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import com.stripe.android.identity.utils.DefaultIdentityIO
import com.stripe.android.identity.utils.IdentityIO
import com.stripe.android.mlcore.impl.InterpreterWrapperImpl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.Mockito.mockConstruction
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
class DefaultIdentityModelFetcherTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `cached model validation closes its temporary interpreter`() = runTest {
        val file = temporaryFolder.newFile("model.tflite")
        val modelUrl = "https://example.com/model.tflite"
        val identityIO = mock<IdentityIO>()
        whenever(identityIO.createTFLiteFile(modelUrl)).thenReturn(file)
        val fetcher = DefaultIdentityModelFetcher(mock(), identityIO, mock())

        mockConstruction(InterpreterWrapperImpl::class.java).use { interpreters ->
            assertThat(fetcher.fetchIdentityModel(modelUrl)).isEqualTo(file)
            verify(interpreters.constructed().single()).close()
        }
    }

    @Test
    fun `downloads the model next to the cache and moves it in after validating it`() = runScenario(
        modelContent = VALID_MODEL
    ) {
        val fetchedModel = fetcher.fetchIdentityModel(MODEL_URL)

        val downloadCall = repository.downloadModelCalls.awaitItem()
        assertThat(downloadCall.modelUrl).isEqualTo(MODEL_URL)
        assertThat(downloadCall.outputFile).isEqualTo(File("${modelFile.path}.download"))
        assertThat(downloadCall.outputFile.exists()).isFalse()
        assertThat(fetchedModel).isEqualTo(modelFile)
        assertThat(modelFile.readText()).isEqualTo(VALID_MODEL)
    }

    @Test
    fun `returns a valid cached model without downloading`() = runScenario {
        modelFile.writeText(VALID_MODEL)

        assertThat(fetcher.fetchIdentityModel(MODEL_URL)).isEqualTo(modelFile)
    }

    @Test
    fun `replaces an invalid cached model with a valid download`() = runScenario(modelContent = VALID_MODEL) {
        modelFile.writeText("truncated")

        assertThat(fetcher.fetchIdentityModel(MODEL_URL)).isEqualTo(modelFile)

        assertThat(repository.downloadModelCalls.awaitItem().modelUrl).isEqualTo(MODEL_URL)
        assertThat(modelFile.readText()).isEqualTo(VALID_MODEL)
    }

    @Test
    fun `does not cache an invalid download`() = runScenario(modelContent = "truncated") {
        val error = assertFailsWith<IllegalStateException> {
            fetcher.fetchIdentityModel(MODEL_URL)
        }

        assertThat(error.message).isEqualTo("Invalid TFLite model, likely a corrupted download")
        assertThat(repository.downloadModelCalls.awaitItem().outputFile.exists()).isFalse()
        assertThat(modelFile.exists()).isFalse()
    }

    @Test
    fun `does not cache an error response`() {
        val downloadError = APIException(message = "Downloading returns error response")
        runScenario(modelContent = "error body", modelDownloadError = downloadError) {
            val error = assertFailsWith<APIException> {
                fetcher.fetchIdentityModel(MODEL_URL)
            }

            assertThat(error).isSameInstanceAs(downloadError)
            assertThat(repository.downloadModelCalls.awaitItem().outputFile.exists()).isFalse()
            assertThat(modelFile.exists()).isFalse()
        }
    }

    @Test
    fun `concurrent fetches of the same model download it once`() {
        val modelDownloadGate = CompletableDeferred<Unit>()
        runScenario(modelContent = VALID_MODEL, modelDownloadGate = modelDownloadGate) {
            coroutineScope {
                val fetches = List(2) { async { fetcher.fetchIdentityModel(MODEL_URL) } }

                assertThat(repository.downloadModelCalls.awaitItem().modelUrl).isEqualTo(MODEL_URL)
                modelDownloadGate.complete(Unit)

                assertThat(fetches.awaitAll()).containsExactly(modelFile, modelFile)
            }
        }
    }

    private fun runScenario(
        modelContent: String = "",
        modelDownloadError: Throwable? = null,
        modelDownloadGate: Deferred<Unit> = CompletableDeferred(Unit),
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val identityIO = DefaultIdentityIO(ApplicationProvider.getApplicationContext())
        val repository = FakeIdentityRepository(
            modelContent = modelContent,
            modelDownloadError = modelDownloadError,
            modelDownloadGate = modelDownloadGate,
        )
        val fetcher = DefaultIdentityModelFetcher(
            identityRepository = repository,
            identityIO = identityIO,
            identityAnalyticsRequestFactory = mock<IdentityAnalyticsRequestFactory>(),
            loadModel = { file -> check(file.readText() == VALID_MODEL) { "Not a TFLite model" } },
        )

        Scenario(
            fetcher = fetcher,
            repository = repository,
            modelFile = identityIO.createTFLiteFile(MODEL_URL),
        ).apply { block() }

        repository.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val fetcher: DefaultIdentityModelFetcher,
        val repository: FakeIdentityRepository,
        val modelFile: File,
    )

    private companion object {
        const val MODEL_URL = "https://b.stripecdn.com/gelato/assets/abc123/model.tflite"
        const val VALID_MODEL = "valid model"
    }
}
