package com.stripe.android.link.ui.verification

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.Logger
import com.stripe.android.link.LinkActivityResult
import com.stripe.android.link.LinkLaunchMode
import com.stripe.android.link.TestFactory
import com.stripe.android.link.WebLinkAuthChannel
import com.stripe.android.link.account.FakeLinkAccountManager
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.account.LinkAccountManager
import com.stripe.android.link.analytics.FakeLinkEventsReporter
import com.stripe.android.link.analytics.LinkAuthSurface
import com.stripe.android.link.analytics.LinkEventsReporter
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.theme.DefaultLinkTheme
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.VerificationType
import com.stripe.android.paymentsheet.utils.ViewModelStoreTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeLogger
import com.stripe.android.uicore.utils.collectAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class VerificationScreenTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(dispatcher)

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `title, email and otp should be displayed on screen load`() = runTest(dispatcher) {
        val viewModel = createViewModel(linkBrand = LinkBrand.Link)
        composeTestRule.setContent {
            DefaultLinkTheme {
                VerificationScreen(viewModel)
            }
        }

        onTitleField().assertIsDisplayed()
        onSubtitleTag().assertIsDisplayed()
        onOtpTag().assertIsDisplayed()
        onEmailTag().assertIsDisplayed().assertHasClickAction().assertIsEnabled()
        onErrorTag().assertDoesNotExist()
        onLoaderTag().assertDoesNotExist()
        onResendCodeButtonTag().assertIsDisplayed().assertHasClickAction().assertIsEnabled()
        onVerificationHeaderImageTag().assertDoesNotExist()
        onVerificationHeaderButtonTag().assertDoesNotExist()
    }

    @Test
    fun `title, email, otp and error should be displayed when startVerification fails`() = runTest(dispatcher) {
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.startVerificationResult = Result.failure(RuntimeException(Throwable("oops")))

        val viewModel = createViewModel(linkAccountManager, linkBrand = LinkBrand.Link)

        composeTestRule.setContent {
            DefaultLinkTheme {
                VerificationScreen(viewModel)
            }
        }

        onTitleField().assertIsDisplayed()
        onSubtitleTag().assertIsDisplayed()
        onOtpTag().assertIsDisplayed()
        onEmailTag().assertIsDisplayed().assertHasClickAction().assertIsEnabled()
        onErrorTag().assertIsDisplayed()
        onLoaderTag().assertDoesNotExist()
        onResendCodeButtonTag()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertIsEnabled()
        onVerificationHeaderImageTag().assertDoesNotExist()
        onVerificationHeaderButtonTag().assertDoesNotExist()
    }

    @Test
    fun `title, email, otp and error should be displayed when confirmVerification fails`() = runTest(dispatcher) {
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.confirmVerificationResult = Result.failure(RuntimeException(Throwable("oops")))

        val viewModel = createViewModel(linkAccountManager, linkBrand = LinkBrand.Link)

        composeTestRule.setContent {
            DefaultLinkTheme {
                VerificationScreen(viewModel)
            }
        }

        viewModel.onVerificationCodeEntered("code")

        onTitleField().assertIsDisplayed()
        onSubtitleTag().assertIsDisplayed()
        onOtpTag().assertIsDisplayed()
        onEmailTag().assertIsDisplayed().assertHasClickAction()
            .assertIsEnabled()
        onErrorTag().assertIsDisplayed()
        onLoaderTag().assertDoesNotExist()
        onResendCodeButtonTag()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertIsEnabled()
        onVerificationHeaderImageTag().assertDoesNotExist()
        onVerificationHeaderButtonTag().assertDoesNotExist()
    }

    @Test
    fun `title, email, otp and loader should be displayed when resending code`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            override suspend fun startVerification(
                type: VerificationType,
                accountPhoneNumber: String?,
                isResend: Boolean,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                delay(1500)
                return super.startVerification(type, accountPhoneNumber, isResend, analyticsSurface)
            }
        }

        val viewModel = createViewModel(linkAccountManager, linkBrand = LinkBrand.Link)

        composeTestRule.setContent {
            DefaultLinkTheme {
                VerificationScreen(viewModel)
            }
        }

        viewModel.resendCode()

        onTitleField().assertIsDisplayed()
        onSubtitleTag().assertIsDisplayed()
        onOtpTag().assertIsDisplayed()
        onEmailTag().assertIsDisplayed().assertIsEnabled()
        onErrorTag().assertDoesNotExist()
        onResendCodeButtonTag()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertIsNotEnabled()
        onVerificationHeaderImageTag().assertDoesNotExist()
        onVerificationHeaderButtonTag().assertDoesNotExist()
    }

    @Test
    fun `title, email, otp should be displayed when verification is in process`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            override suspend fun confirmVerification(
                code: String,
                type: VerificationType,
                consentGranted: Boolean?,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                delay(5500)
                return super.confirmVerification(code, type, consentGranted, analyticsSurface)
            }
        }

        val viewModel = createViewModel(linkAccountManager, linkBrand = LinkBrand.Link)

        composeTestRule.setContent {
            DefaultLinkTheme {
                VerificationScreen(viewModel)
            }
        }

        viewModel.otpElement.controller.onAutofillDigit("555555")

        onTitleField().assertIsDisplayed()
        onSubtitleTag().assertIsDisplayed()
        onOtpTag().assertIsDisplayed()
        onEmailTag().assertIsDisplayed().assertHasClickAction().assertIsNotEnabled()
        onErrorTag().assertDoesNotExist()
        onLoaderTag().assertDoesNotExist()
        onResendCodeButtonTag()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertIsNotEnabled()
        onVerificationHeaderImageTag().assertDoesNotExist()
        onVerificationHeaderButtonTag().assertDoesNotExist()
    }

    @Test
    fun `header image and button should be displayed for dialog mode`() = runTest(dispatcher) {
        val viewModel = createViewModel(
            isDialog = true,
            linkBrand = LinkBrand.Link,
        )
        composeTestRule.setContent {
            DefaultLinkTheme {
                val state by viewModel.viewState.collectAsState()
                VerificationDialogBody(
                    modifier = Modifier,
                    state = state,
                    otpElement = viewModel.otpElement,
                    phoneNumberController = viewModel.phoneNumberController,
                    onBack = viewModel::onBack,
                    onNavigateBack = viewModel::onNavigateBack,
                    onEmailCodeClick = viewModel::onEmailCodeClicked,
                    onPhoneNumberSubmitted = viewModel::onPhoneNumberSubmitted,
                    onChangeEmailClick = viewModel::onChangeEmailButtonClicked,
                    onResendCodeClick = viewModel::resendCode,
                    onConsentShown = viewModel::onConsentShown,
                    onFocusRequested = viewModel::onFocusRequested,
                    didShowCodeSentNotification = viewModel::didShowCodeSentNotification,
                )
            }
        }

        onTitleField().assertIsDisplayed()
        onSubtitleTag().assertIsDisplayed()
        onOtpTag().assertIsDisplayed()
        onEmailTag().assertIsDisplayed()
        onErrorTag().assertDoesNotExist()
        onLoaderTag().assertDoesNotExist()
        onResendCodeButtonTag()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertIsEnabled()
        onVerificationHeaderImageTag().assertIsDisplayed()
        onVerificationHeaderButtonTag()
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun `header image content description uses dynamic brand name`() = runTest(dispatcher) {
        val viewModel = createViewModel(
            isDialog = true,
            linkBrand = LinkBrand.Onelink,
        )
        composeTestRule.setContent {
            DefaultLinkTheme {
                val state by viewModel.viewState.collectAsState()
                VerificationDialogBody(
                    modifier = Modifier,
                    state = state,
                    otpElement = viewModel.otpElement,
                    phoneNumberController = viewModel.phoneNumberController,
                    onBack = viewModel::onBack,
                    onNavigateBack = viewModel::onNavigateBack,
                    onEmailCodeClick = viewModel::onEmailCodeClicked,
                    onPhoneNumberSubmitted = viewModel::onPhoneNumberSubmitted,
                    onChangeEmailClick = viewModel::onChangeEmailButtonClicked,
                    onResendCodeClick = viewModel::resendCode,
                    onConsentShown = viewModel::onConsentShown,
                    onFocusRequested = viewModel::onFocusRequested,
                    didShowCodeSentNotification = viewModel::didShowCodeSentNotification,
                )
            }
        }

        onVerificationHeaderImageTag().assertContentDescriptionContains("Onelink")
    }

    @Test
    fun `close button should dismiss verification dialog`() = runTest(dispatcher) {
        var dismissClicked = false
        val viewModel = createViewModel(
            isDialog = true,
            linkBrand = LinkBrand.Link,
            onDismissClicked = {
                dismissClicked = true
            }
        )
        composeTestRule.setContent {
            DefaultLinkTheme {
                val state by viewModel.viewState.collectAsState()
                VerificationDialogBody(
                    modifier = Modifier,
                    state = state,
                    otpElement = viewModel.otpElement,
                    phoneNumberController = viewModel.phoneNumberController,
                    onBack = viewModel::onBack,
                    onNavigateBack = viewModel::onNavigateBack,
                    onEmailCodeClick = viewModel::onEmailCodeClicked,
                    onPhoneNumberSubmitted = viewModel::onPhoneNumberSubmitted,
                    onChangeEmailClick = viewModel::onChangeEmailButtonClicked,
                    onResendCodeClick = viewModel::resendCode,
                    onConsentShown = viewModel::onConsentShown,
                    onFocusRequested = viewModel::onFocusRequested,
                    didShowCodeSentNotification = viewModel::didShowCodeSentNotification,
                )
            }
        }

        onVerificationHeaderButtonTag()
            .performClick()

        assertThat(dismissClicked).isTrue()
    }

    private fun createViewModel(
        linkAccountManager: LinkAccountManager = FakeLinkAccountManager(),
        linkEventsReporter: LinkEventsReporter = VerificationLinkEventsReporter(),
        logger: Logger = FakeLogger(),
        isDialog: Boolean = false,
        onDismissClicked: () -> Unit = {},
        linkLaunchMode: LinkLaunchMode = LinkLaunchMode.PaymentMethodSelection(null),
        linkBrand: LinkBrand,
        dismissWithResult: (LinkActivityResult) -> Unit = {}
    ): VerificationViewModel {
        return VerificationViewModel(
            isTestMode = false,
            linkAccount = TestFactory.LINK_ACCOUNT,
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            linkAccountManager = linkAccountManager,
            linkEventsReporter = linkEventsReporter,
            logger = logger,
            linkLaunchMode = linkLaunchMode,
            webLinkAuthChannel = WebLinkAuthChannel(),
            isDialog = isDialog,
            linkBrand = linkBrand,
            enableMfaAuthFlow = false,
            onVerificationSucceeded = { _ -> },
            setScreenBackHandler = {},
            onChangeEmailRequested = {},
            onDismissClicked = onDismissClicked,
            dismissWithResult = dismissWithResult
        ).also { viewModelStoreRule.track(it) }
    }

    private fun onTitleField() = composeTestRule.onNodeWithTag(VERIFICATION_TITLE_TAG)
    private fun onSubtitleTag() = composeTestRule.onNodeWithTag(VERIFICATION_SUBTITLE_TAG)
    private fun onOtpTag() = composeTestRule.onNodeWithTag(VERIFICATION_OTP_TAG)
    private fun onEmailTag() = composeTestRule.onNodeWithTag(VERIFICATION_CHANGE_EMAIL_TAG)
    private fun onErrorTag() = composeTestRule.onNodeWithTag(VERIFICATION_ERROR_TAG)
    private fun onLoaderTag() = composeTestRule.onNodeWithTag(VERIFICATION_RESEND_LOADER_TAG)
    private fun onResendCodeButtonTag() = composeTestRule.onNodeWithTag(VERIFICATION_RESEND_CODE_BUTTON_TAG)
    private fun onVerificationHeaderImageTag() = composeTestRule.onNodeWithTag(VERIFICATION_HEADER_IMAGE_TAG)
    private fun onVerificationHeaderButtonTag() = composeTestRule.onNodeWithTag(VERIFICATION_HEADER_BUTTON_TAG)

    private class VerificationLinkEventsReporter : FakeLinkEventsReporter() {
        override fun on2FACancel(surface: LinkAuthSurface?) = Unit
    }
}
