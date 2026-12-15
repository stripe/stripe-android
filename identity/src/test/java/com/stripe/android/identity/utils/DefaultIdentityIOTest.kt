package com.stripe.android.identity.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
internal class DefaultIdentityIOTest {
    @Test
    fun `createTestModeFileToUpload creates document front placeholder`() = runScenario(
        image = TestModeImage.DOCUMENT_FRONT,
        assetPath = "stripe_identity_test_mode/document_front.png"
    ) {
        assertThat(file.name).isEqualTo("stripe_identity_test_mode_document_front.png")
        assertThat(file.readBytes()).isEqualTo(assetBytes)
    }

    @Test
    fun `createTestModeFileToUpload creates document back placeholder`() = runScenario(
        image = TestModeImage.DOCUMENT_BACK,
        assetPath = "stripe_identity_test_mode/document_back.png"
    ) {
        assertThat(file.name).isEqualTo("stripe_identity_test_mode_document_back.png")
        assertThat(file.readBytes()).isEqualTo(assetBytes)
    }

    @Test
    fun `createTestModeFileToUpload creates selfie placeholder`() = runScenario(
        image = TestModeImage.SELFIE,
        assetPath = "stripe_identity_test_mode/selfie.png"
    ) {
        assertThat(file.name).isEqualTo("stripe_identity_test_mode_selfie.png")
        assertThat(file.readBytes()).isEqualTo(assetBytes)
    }

    @Test
    fun `createModelFile gives each model version its own file`() {
        // Given two versions of a model whose URLs differ only in a deep folder
        val identityIO = DefaultIdentityIO(ApplicationProvider.getApplicationContext())

        // When files are created for both URLs
        val version1 = identityIO.createModelFile(
            "https://b.stripecdn.com/gelato/assets/face_landmarker/1/face_landmarker.task"
        )
        val version2 = identityIO.createModelFile(
            "https://b.stripecdn.com/gelato/assets/face_landmarker/2/face_landmarker.task"
        )

        // Then each version is cached in its own file, named after the URL path
        assertThat(version1.name).isEqualTo("gelato_assets_face_landmarker_1_face_landmarker.task")
        assertThat(version2.name).isEqualTo("gelato_assets_face_landmarker_2_face_landmarker.task")
    }

    private fun runScenario(
        image: TestModeImage,
        assetPath: String,
        block: Scenario.() -> Unit
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assetBytes = context.assets.open(assetPath).use { it.readBytes() }
        val file = DefaultIdentityIO(context).createTestModeFileToUpload(image)

        Scenario(
            file = file,
            assetBytes = assetBytes
        ).apply(block)
    }

    private data class Scenario(
        val file: File,
        val assetBytes: ByteArray
    )
}
