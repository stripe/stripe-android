package com.stripe.android.identity.ui

import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.MediatorLiveData
import androidx.navigation.NavController
import androidx.navigation.NavOptionsBuilder
import androidx.test.core.app.ApplicationProvider
import com.stripe.android.identity.R
import com.stripe.android.identity.TestApplication
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory.Companion.SCREEN_NAME_DOC_CHOOSE_ID
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory.Companion.SCREEN_NAME_DOC_WARMUP
import com.stripe.android.identity.analytics.ScreenTracker
import com.stripe.android.identity.navigation.DocumentScanDestination
import com.stripe.android.identity.navigation.DocumentUploadDestination
import com.stripe.android.identity.networking.Resource
import com.stripe.android.identity.networking.models.VerificationPage
import com.stripe.android.identity.networking.models.VerificationPageStaticContentDocumentCapturePage
import com.stripe.android.identity.networking.models.VerificationPageStaticContentDocumentSelectPage
import com.stripe.android.identity.viewmodel.IdentityViewModel
import com.stripe.android.testing.createComposeCleanupRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, sdk = [Build.VERSION_CODES.Q])
class DocWarmupScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val onContinueClickMock: () -> Unit = mock()

    private val mockNavController = mock<NavController>()
    private val mockScreenTracker = mock<ScreenTracker>()
    private val mockAnalyticsRequestFactory = mock<IdentityAnalyticsRequestFactory>()
    private val mockDocumentCapture = mock<VerificationPageStaticContentDocumentCapturePage> {
        on { digitalIdUploadEnabled } doReturn true
    }
    private val mockVerificationPage = mock<VerificationPage> {
        on { documentCapture } doReturn mockDocumentCapture
        on { documentSelect } doReturn DOCUMENT_SELECT_PAGE
    }
    private val mockIdentityViewModel = mock<IdentityViewModel> {
        on { screenTracker } doReturn mockScreenTracker
        on { identityAnalyticsRequestFactory } doReturn mockAnalyticsRequestFactory
        on { verificationPage } doReturn MediatorLiveData(Resource.success(mockVerificationPage))
    }

    @Test
    fun verifyContentVisibleAndButtonClick() {
        setDocWarmupView(offersDigitalIdUpload = false)
        with(composeTestRule) {
            onNodeWithTag(DOC_FRONT_ACCEPTED_IDS_TAG).assertExists()
            onNodeWithTag(DOC_FRONT_ACCEPTED_IDS_TAG).assertTextEquals(
                "${context.getString(R.string.stripe_accepted_forms_of_id_include)} " +
                    "${context.getString(R.string.stripe_passport)}, " +
                    "${context.getString(R.string.stripe_driver_license)}, " +
                    "${context.getString(R.string.stripe_government_id)}."
            )
            onNodeWithTag(DOC_FRONT_UPLOAD_DIGITAL_ID_BUTTON_TAG).assertDoesNotExist()
            onNodeWithTag(DOC_FRONT_CONTINUE_BUTTON_TAG).onChildAt(0).performClick()
            verify(onContinueClickMock).invoke()
        }
    }

    @Test
    fun verifyImReadyScansPhysicalId() {
        whenever(mockDocumentCapture.digitalIdUploadEnabled).thenReturn(false)
        setDocWarmupScreen()
        with(composeTestRule) {
            onNodeWithTag(DOC_FRONT_CONTINUE_BUTTON_TAG).onChildAt(0).performClick()

            verify(mockAnalyticsRequestFactory, never()).havePhysicalIdClicked()
            verify(mockScreenTracker).screenTransitionStart(eq(SCREEN_NAME_DOC_WARMUP), any())
            verify(mockNavController).navigate(
                eq(DocumentScanDestination.routeWithArgs),
                any<NavOptionsBuilder.() -> Unit>()
            )
        }
    }

    @Test
    fun verifyDigitalIdChoiceContent() {
        setDocWarmupView(offersDigitalIdUpload = true)
        with(composeTestRule) {
            onNodeWithText(context.getString(R.string.stripe_doc_choose_id_warmup_title)).assertExists()
            onNodeWithText(context.getString(R.string.stripe_digital_id_upload_hint)).assertExists()
            onNodeWithText(context.getString(R.string.stripe_doc_front_warmup_body)).assertDoesNotExist()
            onNodeWithTag(DOC_FRONT_CONTINUE_BUTTON_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun verifyDigitalIdChoiceOpensDigitalIdUpload() {
        setDocWarmupScreen()
        with(composeTestRule) {
            onNodeWithTag(DOC_FRONT_UPLOAD_DIGITAL_ID_BUTTON_TAG).onChildAt(0).performClick()

            verify(mockAnalyticsRequestFactory).haveDigitalIdClicked()
            verify(mockIdentityViewModel).setDigitalIdChosen(eq(true))
            verify(mockIdentityViewModel).trackScreenPresented(isNull(), eq(SCREEN_NAME_DOC_CHOOSE_ID))
            verify(mockScreenTracker).screenTransitionStart(eq(SCREEN_NAME_DOC_CHOOSE_ID), any())
            verify(mockNavController).navigate(
                eq(DocumentUploadDestination.routeWithArgs),
                any<NavOptionsBuilder.() -> Unit>()
            )
            onNodeWithTag(DOC_FRONT_SCAN_PHYSICAL_ID_BUTTON_TAG).onChildAt(0).assertIsNotEnabled()
        }
    }

    @Test
    fun verifyDigitalIdChoiceScansPhysicalId() {
        setDocWarmupScreen()
        with(composeTestRule) {
            onNodeWithTag(DOC_FRONT_SCAN_PHYSICAL_ID_BUTTON_TAG).onChildAt(0).performClick()

            verify(mockAnalyticsRequestFactory).havePhysicalIdClicked()
            verify(mockIdentityViewModel).setDigitalIdChosen(eq(false))
            verify(mockScreenTracker).screenTransitionStart(eq(SCREEN_NAME_DOC_CHOOSE_ID), any())
            verify(mockNavController).navigate(
                eq(DocumentScanDestination.routeWithArgs),
                any<NavOptionsBuilder.() -> Unit>()
            )
            onNodeWithTag(DOC_FRONT_SCAN_PHYSICAL_ID_BUTTON_TAG).onChildAt(0).assertIsNotEnabled()
            onNodeWithTag(DOC_FRONT_UPLOAD_DIGITAL_ID_BUTTON_TAG).onChildAt(0).assertIsNotEnabled()
        }
    }

    private fun setDocWarmupView(offersDigitalIdUpload: Boolean) {
        composeTestRule.setContent {
            DocWarmupView(
                documentSelectPage = DOCUMENT_SELECT_PAGE,
                offersDigitalIdUpload = offersDigitalIdUpload,
                onUploadDigitalIdClick = {},
                onContinueClick = onContinueClickMock
            )
        }
    }

    private fun setDocWarmupScreen() {
        composeTestRule.setContent {
            DocWarmupScreen(
                navController = mockNavController,
                identityViewModel = mockIdentityViewModel
            )
        }
    }

    private companion object {
        val DOCUMENT_SELECT_PAGE = VerificationPageStaticContentDocumentSelectPage(
            buttonText = "unused text",
            idDocumentTypeAllowlist = mapOf(
                "passport" to "Passport",
                "driving_license" to "Driver's license",
                "id_card" to "Identity card"
            ),
            title = "unused title",
            body = "unused body"
        )
    }
}
