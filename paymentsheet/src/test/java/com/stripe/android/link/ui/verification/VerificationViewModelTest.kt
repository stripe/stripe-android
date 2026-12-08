package com.stripe.android.link.ui.verification

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.Logger
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkAccountUpdate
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
import com.stripe.android.link.model.ConsentPresentation
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.model.LinkAuthIntentInfo
import com.stripe.android.model.ConsentUi
import com.stripe.android.model.ConsumerSession
import com.stripe.android.model.ConsumerSessionRefresh
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.VerificationType
import com.stripe.android.paymentsheet.utils.ViewModelStoreTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class VerificationViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(dispatcher)

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `init starts verification with link account manager`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            var callCount = 0
            override suspend fun startVerification(
                type: VerificationType,
                accountPhoneNumber: String?,
                isResend: Boolean,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                callCount += 1
                return Result.success(TestFactory.LINK_ACCOUNT)
            }
        }

        val vm = createViewModel(
            linkAccountManager = linkAccountManager
        )

        assertThat(linkAccountManager.callCount).isEqualTo(1)
        assertThat(vm.viewState.value.isProcessingWebAuth).isFalse()
    }

    @Test
    fun `When startVerification fails then an error message is shown`() = runTest(dispatcher) {
        val errorMessage = "Error message"
        val linkAccountManager = FakeLinkAccountManager()
        linkAccountManager.startVerificationResult = Result.failure(RuntimeException(errorMessage))

        val viewModel = createViewModel(linkAccountManager = linkAccountManager)

        assertThat(viewModel.viewState.value.errorMessage).isEqualTo(errorMessage.resolvableString)
    }

    @Test
    fun `When confirmVerification succeeds then it navigates to Wallet`() =
        runTest(dispatcher) {
            val onVerificationSucceededCalls = arrayListOf<Unit>()
            val viewModel = createViewModel(
                onVerificationSucceeded = { onVerificationSucceededCalls.add(Unit) }
            )
            viewModel.onVerificationCodeEntered("code")

            assertThat(onVerificationSucceededCalls).hasSize(1)
        }

    @Test
    fun `When confirmVerification fails then an error message is shown`() =
        runTest(dispatcher) {
            val errorMessage = "Error message"
            val linkAccountManager = FakeLinkAccountManager()

            linkAccountManager.confirmVerificationResult = Result.failure(RuntimeException(errorMessage))

            val viewModel = createViewModel(
                linkAccountManager = linkAccountManager
            )
            viewModel.onVerificationCodeEntered("code")

            assertThat(viewModel.viewState.value.errorMessage).isEqualTo(errorMessage.resolvableString)
        }

    @Test
    fun `When a new code is typed after confirmVerification fails then the error is cleared`() =
        runTest(dispatcher) {
            val linkAccountManager = FakeLinkAccountManager()
            linkAccountManager.confirmVerificationResult = Result.failure(RuntimeException("Error message"))
            val viewModel = createViewModel(linkAccountManager = linkAccountManager)
            viewModel.onVerificationCodeEntered("code")
            assertThat(viewModel.viewState.value.errorMessage).isEqualTo("Error message".resolvableString)

            viewModel.otpElement.controller.onValueChanged(0, "1")

            assertThat(viewModel.viewState.value.errorMessage).isNull()
        }

    @Test
    fun `When confirmVerification fails then code is cleared`() = runTest(dispatcher) {
        val linkEventsReporter = object : FakeLinkEventsReporter() {
            override fun on2FAFailure(verificationType: String, surface: LinkAuthSurface?) = Unit
        }
        val linkAccountManager = object : FakeLinkAccountManager() {
            var codeUsed: String? = null
            override suspend fun confirmVerification(
                code: String,
                type: VerificationType,
                consentGranted: Boolean?,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                codeUsed = code
                return Result.failure(RuntimeException("Error"))
            }
        }

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkEventsReporter = linkEventsReporter
        )
        viewModel.onVerificationCodeEntered("555555")

        assertThat(linkAccountManager.codeUsed).isEqualTo("555555")
        assertThat(viewModel.otpElement.controller.fieldValue.value).isEqualTo("")
    }

    @Test
    fun `onChangeEmailClicked delegates to onChangeEmailRequested without logging out`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            var callCount = 0
            override suspend fun logOut(): Result<ConsumerSession> {
                callCount += 1
                return super.logOut()
            }
        }

        val onChangeEmailRequestedCalls = arrayListOf<Unit>()
        fun onChangeEmailRequested() {
            onChangeEmailRequestedCalls.add(Unit)
        }

        createViewModel(
            linkAccountManager = linkAccountManager,
            onChangeEmailRequested = ::onChangeEmailRequested,
        ).onChangeEmailButtonClicked()

        assertThat(linkAccountManager.callCount).isEqualTo(0)
        assertThat(onChangeEmailRequestedCalls).containsExactly(Unit)
    }

    @Test
    fun `Resending code is reflected in state`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            override suspend fun startVerification(
                type: VerificationType,
                accountPhoneNumber: String?,
                isResend: Boolean,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                delay(100)
                return super.startVerification(type, accountPhoneNumber, isResend, analyticsSurface)
            }
        }

        val viewModel = createViewModel(linkAccountManager = linkAccountManager)

        viewModel.viewState.test {
            val originalState = awaitItem()
            assertThat(originalState.isSendingNewCode).isFalse()
            assertThat(originalState.didSendNewCode).isFalse()

            viewModel.resendCode()

            val intermediateState = awaitItem()
            assertThat(intermediateState.isSendingNewCode).isTrue()
            assertThat(intermediateState.didSendNewCode).isFalse()

            // The delay in the FakeLinkAccountManager will cause the state to be updated

            val finalState = awaitItem()
            assertThat(finalState.isSendingNewCode).isFalse()
            assertThat(finalState.didSendNewCode).isTrue()
        }
    }

    @Test
    fun `Failing to resend code is reflected in state`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            override suspend fun startVerification(
                type: VerificationType,
                accountPhoneNumber: String?,
                isResend: Boolean,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                delay(100)
                return Result.failure(RuntimeException("error"))
            }
        }

        val viewModel = createViewModel(linkAccountManager = linkAccountManager)

        viewModel.viewState.test {
            val originalState = awaitItem()
            assertThat(originalState.isSendingNewCode).isFalse()
            assertThat(originalState.didSendNewCode).isFalse()
            assertThat(originalState.errorMessage).isNull()

            viewModel.resendCode()

            val intermediateState = awaitItem()
            assertThat(intermediateState.isSendingNewCode).isTrue()
            assertThat(intermediateState.didSendNewCode).isFalse()
            assertThat(intermediateState.errorMessage).isNull()

            // The delay in the FakeLinkAccountManager will cause the state to be updated

            val finalState = awaitItem()
            assertThat(finalState.isSendingNewCode).isFalse()
            assertThat(finalState.didSendNewCode).isFalse()
            assertThat(finalState.errorMessage).isEqualTo("error".resolvableString)
        }
    }

    @Test
    fun `LinkAccount consent presentation affects viewState consentSection`() = runTest(dispatcher) {
        val consentSection = ConsentUi.ConsentSection("Hello")
        run {
            val vm = createViewModel(linkAccount = linkAccountWithInlineConsent(consentSection))
            assertThat(vm.viewState.value.consentSection).isEqualTo(consentSection)
        }

        run {
            val vm = createViewModel(linkAccount = linkAccountWithFullscreenConsent())
            assertThat(vm.viewState.value.consentSection).isNull()
        }
    }

    @Test
    fun `onConsentShown allows consent to be granted in verification`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            var consentGrantedValue: Boolean? = null
            override suspend fun confirmVerification(
                code: String,
                type: VerificationType,
                consentGranted: Boolean?,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                consentGrantedValue = consentGranted
                return Result.success(TestFactory.LINK_ACCOUNT)
            }
        }
        val viewModel = createViewModel(linkAccountManager = linkAccountManager)

        // First verify without consent shown
        viewModel.onVerificationCodeEntered("123456")
        assertThat(linkAccountManager.consentGrantedValue).isNull()

        // Reset and test with consent shown
        linkAccountManager.consentGrantedValue = null
        viewModel.onConsentShown()
        viewModel.onVerificationCodeEntered("123456")
        assertThat(linkAccountManager.consentGrantedValue).isTrue()
    }

    @Test
    fun `confirmVerification success behavior varies by launch mode`() = runTest(dispatcher) {
        // Authentication mode should dismiss with result
        run {
            var resultCaptured: LinkActivityResult? = null
            val dismissWithResult = { result: LinkActivityResult -> resultCaptured = result }
            val viewModel = createViewModel(
                linkLaunchMode = LinkLaunchMode.Authentication(),
                dismissWithResult = dismissWithResult
            )
            viewModel.onVerificationCodeEntered("123456")
            assertThat(resultCaptured).isInstanceOf(LinkActivityResult.Completed::class.java)
        }

        // Authorization mode with inline consent should dismiss with consent granted
        run {
            var result: LinkActivityResult? = null
            val linkAccountManager = object : FakeLinkAccountManager() {
                override suspend fun confirmVerification(
                code: String,
                type: VerificationType,
                consentGranted: Boolean?,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                    return Result.success(linkAccountWithInlineConsent())
                }
            }
            val viewModel = createViewModel(
                linkAccountManager = linkAccountManager,
                linkLaunchMode = LinkLaunchMode.Authorization("auth_123"),
                dismissWithResult = { result = it }
            )
            viewModel.onVerificationCodeEntered("123456")
            val completedResult = result as? LinkActivityResult.Completed
            assertThat(completedResult?.authorizationConsentGranted).isTrue()
        }

        // PaymentMethodSelection mode should call onVerificationSucceeded
        run {
            var onVerificationSucceededCalls = 0
            var result: LinkActivityResult? = null
            val viewModel = createViewModel(
                linkLaunchMode = LinkLaunchMode.PaymentMethodSelection(null),
                onVerificationSucceeded = { onVerificationSucceededCalls += 1 },
                dismissWithResult = { result = it }
            )
            viewModel.onVerificationCodeEntered("123456")
            assertThat(onVerificationSucceededCalls).isEqualTo(1)
            assertThat(result).isNull()
        }
    }

    @Test
    fun `Authorization mode with inline consent and onConsentShown works end to end`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            var consentGrantedValue: Boolean? = null
            override suspend fun confirmVerification(
                code: String,
                type: VerificationType,
                consentGranted: Boolean?,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                consentGrantedValue = consentGranted
                return Result.success(linkAccountWithInlineConsent(mock()))
            }
        }

        var result: LinkActivityResult? = null
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkLaunchMode = LinkLaunchMode.Authorization("auth_123"),
            dismissWithResult = { result = it }
        )

        viewModel.onConsentShown()
        viewModel.onVerificationCodeEntered("123456")

        // Verify consent was passed correctly
        assertThat(linkAccountManager.consentGrantedValue).isTrue()

        // Verify correct result
        val completedResult = result as? LinkActivityResult.Completed
        assertThat(completedResult?.authorizationConsentGranted).isTrue()
    }

    @Test
    fun `When confirmVerification succeeds then consentGranted parameter is passed correctly`() = runTest(dispatcher) {
        val linkAccountManager = object : FakeLinkAccountManager() {
            var consentGrantedValue: Boolean? = null
            override suspend fun confirmVerification(
                code: String,
                type: VerificationType,
                consentGranted: Boolean?,
                analyticsSurface: LinkAuthSurface?,
            ): Result<LinkAccount> {
                consentGrantedValue = consentGranted
                return Result.success(TestFactory.LINK_ACCOUNT)
            }
        }
        var onVerificationSucceededCalls = 0
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            onVerificationSucceeded = { onVerificationSucceededCalls += 1 },
        )

        // Test without consent shown
        viewModel.onVerificationCodeEntered("123456")
        assertThat(linkAccountManager.consentGrantedValue).isNull()
        assertThat(onVerificationSucceededCalls).isEqualTo(1)

        // Reset and test with consent shown
        linkAccountManager.consentGrantedValue = null
        onVerificationSucceededCalls = 0
        viewModel.onConsentShown()
        viewModel.onVerificationCodeEntered("654321")
        assertThat(linkAccountManager.consentGrantedValue).isTrue()
        assertThat(onVerificationSucceededCalls).isEqualTo(1)
    }

    @Test
    fun `web auth is started`() = runTest(dispatcher) {
        val webLinkAuthChannel = WebLinkAuthChannel()
        webLinkAuthChannel.requests.test {
            val linkAccount = LinkAccount(TestFactory.CONSUMER_SESSION_WITH_WEB_AUTH)
            val linkAccountHolder = LinkAccountHolder(SavedStateHandle())
            val viewModel = createViewModel(
                linkAccount = linkAccount,
                linkAccountHolder = linkAccountHolder,
                webLinkAuthChannel = webLinkAuthChannel,
            )
            assertThat(awaitItem()).isEqualTo(linkAccount.webviewOpenUrl)
            assertThat(viewModel.viewState.value.isProcessingWebAuth).isTrue()
            assertThat(linkAccountHolder.linkAccountInfo.value)
                .isEqualTo(LinkAccountUpdate.Value(linkAccount.copy(viewedWebviewOpenUrl = true)))
        }
    }

    @Test
    fun `web auth refreshes consumer when URL already consumed`() = runTest(dispatcher) {
        val webLinkAuthChannel = WebLinkAuthChannel()
        val newWebAuthUrl = "https://new_auth.stripe.com/mobile/67890"
        val newConsumerSession = TestFactory.CONSUMER_SESSION_WITH_WEB_AUTH.copy(
            mobileFallbackWebviewParams = TestFactory.MOBILE_FALLBACK_WEBVIEW_PARAMS.copy(
                webviewOpenUrl = newWebAuthUrl
            )
        )
        val refreshedAccount = LinkAccount(newConsumerSession)

        val linkAccountHolder = LinkAccountHolder(SavedStateHandle())
        val linkAccountManager = object : FakeLinkAccountManager(linkAccountHolder = linkAccountHolder) {
            override suspend fun refreshConsumer(): Result<ConsumerSessionRefresh> {
                linkAccountHolder.set(LinkAccountUpdate.Value(refreshedAccount))
                return Result.success(
                    ConsumerSessionRefresh(
                        consumerSession = newConsumerSession,
                        linkAuthIntent = null
                    )
                )
            }
        }

        webLinkAuthChannel.requests.test {
            val consumedAccount = LinkAccount(TestFactory.CONSUMER_SESSION_WITH_WEB_AUTH)
                .copy(viewedWebviewOpenUrl = true)

            val viewModel = createViewModel(
                linkAccount = consumedAccount,
                linkAccountHolder = linkAccountHolder,
                linkAccountManager = linkAccountManager,
                webLinkAuthChannel = webLinkAuthChannel,
            )

            assertThat(awaitItem()).isEqualTo(newWebAuthUrl)
            assertThat(viewModel.viewState.value.isProcessingWebAuth).isTrue()
            assertThat(linkAccountHolder.linkAccountInfo.value)
                .isEqualTo(LinkAccountUpdate.Value(refreshedAccount.copy(viewedWebviewOpenUrl = true)))
        }
    }

    @Test
    fun `web auth fails when refresh consumer fails`() = runTest(dispatcher) {
        val refreshError = RuntimeException("Failed to refresh consumer")
        val linkAccountManager = object : FakeLinkAccountManager() {
            override suspend fun refreshConsumer(): Result<ConsumerSessionRefresh> {
                return Result.failure(refreshError)
            }
        }

        var dismissedResult: LinkActivityResult? = null
        val dismissWithResult = { result: LinkActivityResult -> dismissedResult = result }

        val consumedAccount = LinkAccount(TestFactory.CONSUMER_SESSION_WITH_WEB_AUTH).copy(
            viewedWebviewOpenUrl = true
        )

        val viewModel = createViewModel(
            linkAccount = consumedAccount,
            linkAccountManager = linkAccountManager,
            dismissWithResult = dismissWithResult,
        )

        val failedResult = dismissedResult as? LinkActivityResult.Failed
        assertThat(failedResult).isNotNull()
        assertThat(failedResult?.error).isEqualTo(refreshError)
        assertThat(failedResult?.linkAccountUpdate).isEqualTo(LinkAccountUpdate.None)
        assertThat(viewModel.viewState.value.isProcessingWebAuth).isTrue()
    }

    @Test
    fun `test mode is exposed in verification state`() {
        assertThat(createViewModel(isTestMode = true).viewState.value.isTestMode).isTrue()
    }

    @Test
    fun `live mode is exposed in verification state`() {
        assertThat(createViewModel(isTestMode = false).viewState.value.isTestMode).isFalse()
    }

    // Utility functions for test setup
    private fun linkAccountWithInlineConsent(consentSection: ConsentUi.ConsentSection = mock()) =
        TestFactory.LINK_ACCOUNT.copy(
            linkAuthIntentInfo = LinkAuthIntentInfo("auth_123", ConsentPresentation.Inline(consentSection))
        )

    private fun linkAccountWithFullscreenConsent() =
        TestFactory.LINK_ACCOUNT.copy(
            linkAuthIntentInfo = LinkAuthIntentInfo("auth_123", ConsentPresentation.FullScreen(mock()))
        )

    private fun createViewModel(
        isTestMode: Boolean = false,
        linkAccount: LinkAccount = TestFactory.LINK_ACCOUNT,
        linkAccountHolder: LinkAccountHolder = LinkAccountHolder(SavedStateHandle()),
        linkAccountManager: LinkAccountManager = FakeLinkAccountManager(),
        linkEventsReporter: LinkEventsReporter = FakeLinkEventsReporter(),
        logger: Logger = FakeLogger(),
        linkLaunchMode: LinkLaunchMode = LinkLaunchMode.PaymentMethodSelection(null),
        webLinkAuthChannel: WebLinkAuthChannel = WebLinkAuthChannel(),
        onVerificationSucceeded: (refresh: ConsumerSessionRefresh?) -> Unit = {},
        onChangeEmailRequested: () -> Unit = {},
        onDismissClicked: () -> Unit = {},
        dismissWithResult: (LinkActivityResult) -> Unit = { },
    ): VerificationViewModel {
        return VerificationViewModel(
            isTestMode = isTestMode,
            linkAccount = linkAccount,
            linkAccountHolder = linkAccountHolder,
            linkAccountManager = linkAccountManager,
            linkEventsReporter = linkEventsReporter,
            logger = logger,
            linkLaunchMode = linkLaunchMode,
            webLinkAuthChannel = webLinkAuthChannel,
            isDialog = false,
            linkBrand = LinkBrand.Link,
            enableMfaAuthFlow = false,
            onVerificationSucceeded = onVerificationSucceeded,
            setScreenBackHandler = {},
            onChangeEmailRequested = onChangeEmailRequested,
            onDismissClicked = onDismissClicked,
            dismissWithResult = dismissWithResult
        ).also { viewModelStoreRule.track(it) }
    }
}
