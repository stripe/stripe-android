package com.stripe.android.crypto.onramp

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.PaymentConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.StripeError
import com.stripe.android.core.exception.APIException
import com.stripe.android.core.exception.InvalidRequestException
import com.stripe.android.core.utils.UserFacingLogger
import com.stripe.android.crypto.onramp.analytics.OnrampAnalyticsEvent
import com.stripe.android.crypto.onramp.analytics.OnrampAnalyticsService
import com.stripe.android.crypto.onramp.di.OnrampComponentHolder
import com.stripe.android.crypto.onramp.exception.AppAttestationException
import com.stripe.android.crypto.onramp.exception.AppAttestationUnavailableException
import com.stripe.android.crypto.onramp.exception.CryptoOnrampApiException
import com.stripe.android.crypto.onramp.exception.InvalidWalletOwnershipChallengeException
import com.stripe.android.crypto.onramp.exception.InvalidWalletOwnershipSignatureException
import com.stripe.android.crypto.onramp.exception.LinkAccountNotVerifiedException
import com.stripe.android.crypto.onramp.exception.MissingConsumerSecretException
import com.stripe.android.crypto.onramp.exception.MissingCryptoCustomerException
import com.stripe.android.crypto.onramp.exception.MissingPaymentMethodException
import com.stripe.android.crypto.onramp.exception.OnrampErrorLogger
import com.stripe.android.crypto.onramp.exception.OnrampNotConfiguredException
import com.stripe.android.crypto.onramp.exception.PaymentFailedException
import com.stripe.android.crypto.onramp.exception.SDKVersion
import com.stripe.android.crypto.onramp.exception.SamsungPayException
import com.stripe.android.crypto.onramp.exception.StripeCryptoOnrampError
import com.stripe.android.crypto.onramp.exception.UncategorizedException
import com.stripe.android.crypto.onramp.exception.UnexpectedException
import com.stripe.android.crypto.onramp.exception.UnsupportedNetworkException
import com.stripe.android.crypto.onramp.exception.WalletNotFoundException
import com.stripe.android.crypto.onramp.exception.WalletOwnershipChallengeExpiredException
import com.stripe.android.crypto.onramp.model.CreatePaymentTokenResponse
import com.stripe.android.crypto.onramp.model.CryptoConsumerWallet
import com.stripe.android.crypto.onramp.model.CryptoCustomerResponse
import com.stripe.android.crypto.onramp.model.CryptoNetwork
import com.stripe.android.crypto.onramp.model.GetOnrampSessionResponse
import com.stripe.android.crypto.onramp.model.GetPlatformSettingsResponse
import com.stripe.android.crypto.onramp.model.IdType
import com.stripe.android.crypto.onramp.model.KycInfo
import com.stripe.android.crypto.onramp.model.KycRetrieveResponse
import com.stripe.android.crypto.onramp.model.LinkUserInfo
import com.stripe.android.crypto.onramp.model.OnrampAttachKycInfoResult
import com.stripe.android.crypto.onramp.model.OnrampAuthorizeResult
import com.stripe.android.crypto.onramp.model.OnrampCheckoutResult
import com.stripe.android.crypto.onramp.model.OnrampCollectPaymentMethodResult
import com.stripe.android.crypto.onramp.model.OnrampConfiguration
import com.stripe.android.crypto.onramp.model.OnrampConfigurationResult
import com.stripe.android.crypto.onramp.model.OnrampCreateCryptoPaymentTokenResult
import com.stripe.android.crypto.onramp.model.OnrampDeleteWalletAddressResult
import com.stripe.android.crypto.onramp.model.OnrampGetWalletOwnershipChallengeResult
import com.stripe.android.crypto.onramp.model.OnrampHasLinkAccountResult
import com.stripe.android.crypto.onramp.model.OnrampLogOutResult
import com.stripe.android.crypto.onramp.model.OnrampPartnerTermsResult
import com.stripe.android.crypto.onramp.model.OnrampRegisterLinkUserResult
import com.stripe.android.crypto.onramp.model.OnrampRegisterWalletAddressResult
import com.stripe.android.crypto.onramp.model.OnrampRetrieveMissingIdentifiersResult
import com.stripe.android.crypto.onramp.model.OnrampSessionClientSecretProvider
import com.stripe.android.crypto.onramp.model.OnrampStartKycVerificationResult
import com.stripe.android.crypto.onramp.model.OnrampStartPartnerTermsResult
import com.stripe.android.crypto.onramp.model.OnrampStartUserAttestationResult
import com.stripe.android.crypto.onramp.model.OnrampStartVerificationResult
import com.stripe.android.crypto.onramp.model.OnrampSubmitIdentifiersResult
import com.stripe.android.crypto.onramp.model.OnrampSubmitWalletOwnershipSignatureResult
import com.stripe.android.crypto.onramp.model.OnrampTokenAuthenticationResult
import com.stripe.android.crypto.onramp.model.OnrampUpdatePhoneNumberResult
import com.stripe.android.crypto.onramp.model.OnrampUserAttestationResult
import com.stripe.android.crypto.onramp.model.OnrampVerifyIdentityResult
import com.stripe.android.crypto.onramp.model.OnrampVerifyKycInfoResult
import com.stripe.android.crypto.onramp.model.PartnerDeclarationType
import com.stripe.android.crypto.onramp.model.PartnerTerms
import com.stripe.android.crypto.onramp.model.PaymentMethodDisplayData
import com.stripe.android.crypto.onramp.model.PaymentMethodType
import com.stripe.android.crypto.onramp.model.RefreshKycInfo
import com.stripe.android.crypto.onramp.model.SamsungPayAvailabilityResult
import com.stripe.android.crypto.onramp.model.StartIdentityVerificationResponse
import com.stripe.android.crypto.onramp.model.UserAttestation
import com.stripe.android.crypto.onramp.model.WalletOwnershipChallenge
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifier
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierAlternativeGroup
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierRequirement
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierRequirements
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierType
import com.stripe.android.crypto.onramp.model.compliance.ComplianceRegulation
import com.stripe.android.crypto.onramp.model.compliance.SubmitIdentifiersResult
import com.stripe.android.crypto.onramp.repositories.CryptoApiRepository
import com.stripe.android.crypto.onramp.samsungpay.SamsungPayResult
import com.stripe.android.crypto.onramp.samsungpay.SamsungPayStatus
import com.stripe.android.crypto.onramp.ui.KycRefreshScreenAction
import com.stripe.android.crypto.onramp.ui.VerifyKycActivityResult
import com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncher
import com.stripe.android.identity.IdentityVerificationSheet.VerificationFlowResult
import com.stripe.android.link.LinkAppearance
import com.stripe.android.link.LinkController
import com.stripe.android.link.PaymentMethodPreviewDetails
import com.stripe.android.link.exceptions.LinkUnavailableException
import com.stripe.android.model.CardBrand
import com.stripe.android.model.CardFunding
import com.stripe.android.model.DateOfBirth
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentsheet.PaymentSheet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.AdditionalAnswers.delegatesTo
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import com.stripe.android.link.exceptions.AppAttestationException as LinkAppAttestationException

@RunWith(RobolectricTestRunner::class)
@Suppress("LargeClass")
class OnrampInteractorTest {
    private val linkController: LinkController = mock()
    private val cryptoApiRepository: CryptoApiRepository = mock()
    private val testAnalyticsService = TestOnrampAnalyticsService()
    private val analyticsServiceFactory: OnrampAnalyticsService.Factory = mock {
        on { create(any()) } doReturn testAnalyticsService
    }
    private val errorLogger = OnrampErrorLogger(NoopUserFacingLogger)
    private val savedStateHandle = SavedStateHandle()

    private val interactor: OnrampInteractor = createInteractor(
        cryptoApiRepository = cryptoApiRepository,
        savedStateHandle = savedStateHandle
    )

    private object NoopUserFacingLogger : UserFacingLogger {
        override fun logWarningWithoutPii(message: String) = Unit
    }

    @Test
    fun `platform settings can be resolved and cached before authentication`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState())
        whenever(cryptoApiRepository.getPlatformSettings(null, null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_pre_auth")))

        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_pre_auth")
        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_pre_auth")

        verify(cryptoApiRepository).getPlatformSettings(null, null)
    }

    @Test
    fun `customer arrival replaces the pre-auth platform key`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState())
        whenever(cryptoApiRepository.getPlatformSettings(null, null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_pre_auth")))
        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_pre_auth")
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_authenticated")))

        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_authenticated")
        verify(cryptoApiRepository).getPlatformSettings("crc_customer", null)
    }

    @Test
    fun `logout clears customer platform key and selected wallet`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_authenticated")))
        interactor.getOrFetchPlatformKey().getOrThrow()
        interactor.onGooglePayPresented("pk_platform_123")
        interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(createCardPaymentMethod())
        )
        assertThat(interactor.state.value.selectedPaymentSource).isNotNull()
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())

        assertThat(interactor.logOut()).isInstanceOf(OnrampLogOutResult.Completed::class.java)
        assertThat(interactor.state.value.cryptoCustomerId).isNull()
        assertThat(interactor.state.value.platformKeyCache).isNull()
        assertThat(interactor.state.value.selectedPaymentSource).isNull()
    }

    @Test
    fun `changing country hint fetches new platform settings`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(countryHint = "US"))
        whenever(cryptoApiRepository.getPlatformSettings(null, "US"))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_us")))
        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_us")
        interactor.configure(createConfigurationState(countryHint = "GB"))
        whenever(cryptoApiRepository.getPlatformSettings(null, "GB"))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_gb")))

        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_gb")
        verify(cryptoApiRepository).getPlatformSettings(null, "GB")
    }

    @Test
    fun `wallet account change returns recoverable error without creating token`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer", countryHint = "GB"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", "GB"))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_gb")))
        interactor.onGooglePayPresented("pk_us")
        interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(createCardPaymentMethod())
        )

        val result = interactor.createCryptoPaymentToken() as OnrampCreateCryptoPaymentTokenResult.Failed

        assertThat(result.error).isInstanceOf(
            com.stripe.android.crypto.onramp.exception.PlatformPayAccountChangedException::class.java
        )
        assertThat((result.error as StripeCryptoOnrampError).code).isEqualTo("platform_pay_account_changed")
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), anyOrNull())
    }

    @Test
    fun `missing wallet collection key blocks token creation even with a cached platform key`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_platform")))
        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_platform")

        val collection = interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(createCardPaymentMethod())
        )

        assertThat(collection).isInstanceOf(OnrampCollectPaymentMethodResult.Completed::class.java)
        val selected = interactor.state.value.selectedPaymentSource as SelectedPaymentSource.GooglePay
        assertThat(selected.platformPublishableKey).isNull()
        val token = interactor.createCryptoPaymentToken() as OnrampCreateCryptoPaymentTokenResult.Failed
        assertThat(token.error).isInstanceOf(
            com.stripe.android.crypto.onramp.exception.PlatformPayAccountChangedException::class.java
        )
        assertThat((token.error as StripeCryptoOnrampError).code).isEqualTo("platform_pay_account_changed")
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), anyOrNull())
    }

    @Test
    fun `recollecting wallet recovers from a missing collection key`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_platform")))
        interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(createCardPaymentMethod())
        )
        assertThat(interactor.createCryptoPaymentToken())
            .isInstanceOf(OnrampCreateCryptoPaymentTokenResult.Failed::class.java)
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), anyOrNull())

        interactor.onGooglePayPresented("pk_platform")
        val paymentMethod = createCardPaymentMethod()
        interactor.handleGooglePayPaymentResult(GooglePayPaymentMethodLauncher.Result.Completed(paymentMethod))
        whenever(cryptoApiRepository.createPaymentToken("crc_customer", paymentMethod.id, null))
            .thenReturn(Result.success(CreatePaymentTokenResponse("cpt_token")))

        val result = interactor.createCryptoPaymentToken() as OnrampCreateCryptoPaymentTokenResult.Completed
        assertThat(result.cryptoPaymentToken).isEqualTo("cpt_token")
        verify(cryptoApiRepository).createPaymentToken("crc_customer", paymentMethod.id, null)
    }

    @Test
    fun `wallet token creation refreshes settings even for the same customer`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_us")))
        interactor.onGooglePayPresented(interactor.getOrFetchPlatformKey().getOrThrow())
        interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(createCardPaymentMethod())
        )
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_gb")))

        val result = interactor.createCryptoPaymentToken() as OnrampCreateCryptoPaymentTokenResult.Failed

        assertThat(result.error).isInstanceOf(
            com.stripe.android.crypto.onramp.exception.PlatformPayAccountChangedException::class.java
        )
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), anyOrNull())
    }

    @Test
    fun `recollecting wallet on the new account allows token creation with hint`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer", countryHint = "GB"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", "GB"))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_gb")))
        interactor.onGooglePayPresented("pk_us")
        interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(createCardPaymentMethod())
        )
        assertThat(interactor.createCryptoPaymentToken())
            .isInstanceOf(OnrampCreateCryptoPaymentTokenResult.Failed::class.java)
        interactor.onGooglePayPresented("pk_gb")
        val paymentMethod = createCardPaymentMethod()
        interactor.handleGooglePayPaymentResult(GooglePayPaymentMethodLauncher.Result.Completed(paymentMethod))
        whenever(cryptoApiRepository.createPaymentToken("crc_customer", paymentMethod.id, "GB"))
            .thenReturn(Result.success(CreatePaymentTokenResponse("cpt_token")))

        assertThat(interactor.createCryptoPaymentToken())
            .isInstanceOf(OnrampCreateCryptoPaymentTokenResult.Completed::class.java)
        verify(cryptoApiRepository).createPaymentToken("crc_customer", paymentMethod.id, "GB")
    }

    @Test
    fun `token creation keeps original hint when configuration changes during platform settings request`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer", countryHint = "US"))
        interactor.onGooglePayPresented("pk_us")
        val paymentMethod = createCardPaymentMethod()
        interactor.handleGooglePayPaymentResult(GooglePayPaymentMethodLauncher.Result.Completed(paymentMethod))
        val settings = CompletableDeferred<Result<GetPlatformSettingsResponse>>()
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", "US"))
            .doSuspendableAnswer { settings.await() }
        whenever(cryptoApiRepository.createPaymentToken("crc_customer", paymentMethod.id, "US"))
            .thenReturn(Result.success(CreatePaymentTokenResponse("cpt_token")))

        val token = async(start = CoroutineStart.UNDISPATCHED) { interactor.createCryptoPaymentToken() }
        verify(cryptoApiRepository).getPlatformSettings("crc_customer", "US")
        assertThat(token.isCompleted).isFalse()
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), anyOrNull())
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer", countryHint = "GB"))
        settings.complete(Result.success(GetPlatformSettingsResponse("pk_us")))

        val result = token.await() as OnrampCreateCryptoPaymentTokenResult.Completed
        assertThat(result.cryptoPaymentToken).isEqualTo("cpt_token")
        verify(cryptoApiRepository).createPaymentToken("crc_customer", paymentMethod.id, "US")
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), eq("GB"))
        // The old response must not be reused for the new configuration.
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", "GB"))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_gb")))
        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_gb")
        verify(cryptoApiRepository).getPlatformSettings("crc_customer", "GB")
    }

    @Test
    fun `Samsung Pay account change prevents token creation`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer"))
        whenever(cryptoApiRepository.createSamsungPayPaymentMethod("credential", "pk_us"))
            .thenReturn(Result.success(createCardPaymentMethod()))
        interactor.handleSamsungPayPaymentResult(SamsungPayResult.Completed("credential", kycInfo = null), "pk_us")
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_gb")))

        val result = interactor.createCryptoPaymentToken() as OnrampCreateCryptoPaymentTokenResult.Failed

        assertThat((result.error as StripeCryptoOnrampError).code).isEqualTo("platform_pay_account_changed")
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), anyOrNull())
    }

    @Test
    fun `Google Pay completion without presentation key preserves collected payment method`() {
        val paymentMethod = createCardPaymentMethod()

        val result = interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(paymentMethod)
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Completed::class.java)
        assertThat((result as OnrampCollectPaymentMethodResult.Completed).displayData.sublabel)
            .isEqualTo("Visa Card \u2066•••• 4242\u2069")
        val selected = interactor.state.value.selectedPaymentSource as SelectedPaymentSource.GooglePay
        assertThat(selected.paymentMethodId).isEqualTo(paymentMethod.id)
        assertThat(selected.platformPublishableKey).isNull()
    }

    @Test
    @Suppress("RestrictedApi")
    fun `Google Pay collection key survives saved state restoration and is consumed on success`() {
        interactor.onGooglePayPresented("pk_collection")
        val restoredHandle = SavedStateHandle.createHandle(savedStateHandle.savedStateProvider().saveState(), null)
        val restoredInteractor = createInteractor(
            cryptoApiRepository = cryptoApiRepository,
            savedStateHandle = restoredHandle,
        )
        val paymentMethod = createCardPaymentMethod()

        val result = restoredInteractor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(paymentMethod)
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Completed::class.java)
        val selected = restoredInteractor.state.value.selectedPaymentSource as SelectedPaymentSource.GooglePay
        assertThat(selected.paymentMethodId).isEqualTo(paymentMethod.id)
        assertThat(selected.platformPublishableKey).isEqualTo("pk_collection")
        assertThat(restoredHandle.contains("onramp_google_pay_platform_key")).isFalse()
    }

    @Test
    fun `Google Pay cancellation clears the pending collection key`() {
        interactor.onGooglePayPresented("pk_collection")
        assertThat(savedStateHandle.contains("onramp_google_pay_platform_key")).isTrue()

        val result = interactor.handleGooglePayPaymentResult(GooglePayPaymentMethodLauncher.Result.Canceled)

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Cancelled::class.java)
        assertThat(savedStateHandle.contains("onramp_google_pay_platform_key")).isFalse()
        assertThat(interactor.state.value.selectedPaymentSource).isNull()
    }

    @Test
    fun `Google Pay failure clears the pending collection key`() {
        interactor.onGooglePayPresented("pk_collection")
        assertThat(savedStateHandle.contains("onramp_google_pay_platform_key")).isTrue()

        val result = interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Failed(
                error = IllegalStateException("Wallet failed"),
                errorCode = GooglePayPaymentMethodLauncher.INTERNAL_ERROR,
            )
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Failed::class.java)
        assertThat(savedStateHandle.contains("onramp_google_pay_platform_key")).isFalse()
        assertThat(interactor.state.value.selectedPaymentSource).isNull()
    }

    @Test
    fun `Google Pay completion uses the presentation key after configuration changes`() = runTest {
        interactor.onGooglePayPresented("pk_us")
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_customer", countryHint = "GB"))
        whenever(cryptoApiRepository.getPlatformSettings("crc_customer", "GB"))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_gb")))
        interactor.getOrFetchPlatformKey().getOrThrow()

        interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(createCardPaymentMethod())
        )

        val selected = interactor.state.value.selectedPaymentSource as SelectedPaymentSource.GooglePay
        assertThat(selected.platformPublishableKey).isEqualTo("pk_us")
    }

    @Test
    fun `Google Pay collection exposes debit`() = runTest {
        assertPlatformPayFunding("debit", CardFunding.Debit, samsungPay = false)
    }

    @Test
    fun `Google Pay collection exposes credit`() = runTest {
        assertPlatformPayFunding("credit", CardFunding.Credit, samsungPay = false)
    }

    @Test
    fun `Google Pay collection exposes prepaid`() = runTest {
        assertPlatformPayFunding("prepaid", CardFunding.Prepaid, samsungPay = false)
    }

    @Test
    fun `Google Pay collection exposes unrecognized funding`() = runTest {
        assertPlatformPayFunding("future", CardFunding.Unknown, samsungPay = false)
    }

    @Test
    fun `Google Pay collection exposes missing funding`() = runTest {
        assertPlatformPayFunding(null, CardFunding.Unknown, samsungPay = false)
    }

    @Test
    fun `Samsung Pay collection exposes debit`() = runTest {
        assertPlatformPayFunding("debit", CardFunding.Debit, samsungPay = true)
    }

    @Test
    fun `Samsung Pay collection exposes credit`() = runTest {
        assertPlatformPayFunding("credit", CardFunding.Credit, samsungPay = true)
    }

    @Test
    fun `Samsung Pay collection exposes prepaid`() = runTest {
        assertPlatformPayFunding("prepaid", CardFunding.Prepaid, samsungPay = true)
    }

    @Test
    fun `Samsung Pay collection exposes unrecognized funding`() = runTest {
        assertPlatformPayFunding("future", CardFunding.Unknown, samsungPay = true)
    }

    @Test
    fun `Samsung Pay collection exposes missing funding`() = runTest {
        assertPlatformPayFunding(null, CardFunding.Unknown, samsungPay = true)
    }

    private suspend fun assertPlatformPayFunding(funding: String?, expected: CardFunding, samsungPay: Boolean) {
        val paymentMethod = createCardPaymentMethod().copy(card = PaymentMethod.Card(funding = funding))
        val result = if (samsungPay) {
            whenever(cryptoApiRepository.createSamsungPayPaymentMethod("credential", "pk_platform"))
                .thenReturn(Result.success(paymentMethod))
            interactor.handleSamsungPayPaymentResult(
                SamsungPayResult.Completed("credential", kycInfo = null), "pk_platform"
            )
        } else {
            interactor.onGooglePayPresented("pk_platform")
            interactor.handleGooglePayPaymentResult(GooglePayPaymentMethodLauncher.Result.Completed(paymentMethod))
        } as OnrampCollectPaymentMethodResult.Completed

        assertThat(result.displayData.cardFunding).isEqualTo(expected)
        verify(cryptoApiRepository, never()).createPaymentToken(any(), any(), anyOrNull())
    }

    @Test
    fun `Google Pay returns contact fields before authentication`() {
        interactor.onGooglePayPresented("pk_platform")
        val paymentMethod = PaymentMethod(
            id = "pm_wallet",
            created = null,
            liveMode = false,
            type = PaymentMethod.Type.Card,
            code = "card",
            billingDetails = PaymentMethod.BillingDetails(
                email = "user@example.com",
                phone = "(212) 555-1234",
                address = com.stripe.android.model.Address(country = "US"),
            ),
        )

        val result = interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(paymentMethod)
        ) as OnrampCollectPaymentMethodResult.Completed

        assertThat(interactor.state.value.cryptoCustomerId).isNull()
        assertThat(result.displayData.cardFunding).isNull()
        assertThat(result.kycInfo?.email).isEqualTo("user@example.com")
        assertThat(result.kycInfo?.phone).isEqualTo("+12125551234")
        assertThat(result.kycInfo?.rawPhone).isEqualTo("(212) 555-1234")
    }

    @Test
    fun `Samsung Pay returns contact information when provided by payment method`() = runTest {
        val paymentMethod = PaymentMethod(
            id = "pm_wallet",
            created = null,
            liveMode = false,
            type = PaymentMethod.Type.Card,
            code = "card",
            billingDetails = PaymentMethod.BillingDetails(email = "user@example.com"),
        )
        whenever(cryptoApiRepository.createSamsungPayPaymentMethod("credential", "pk_platform"))
            .thenReturn(Result.success(paymentMethod))

        val result = interactor.handleSamsungPayPaymentResult(
            SamsungPayResult.Completed("credential", kycInfo = null), "pk_platform"
        ) as OnrampCollectPaymentMethodResult.Completed

        assertThat(result.displayData.cardFunding).isNull()
        assertThat(result.kycInfo?.email).isEqualTo("user@example.com")
    }

    @Test
    fun testConfigureIsSuccessfulAndDoesNotOverwriteAppPaymentConfiguration() = runTest {
        val application = RuntimeEnvironment.getApplication()
        PaymentConfiguration.init(application, "pk_before_configure", "acct_before_configure")
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))

        val result = interactor.configure(createConfigurationState())

        assert(result is OnrampConfigurationResult.Completed)
        val paymentConfiguration = PaymentConfiguration.getInstance(application)
        assertThat(paymentConfiguration.publishableKey).isEqualTo("pk_before_configure")
        assertThat(paymentConfiguration.stripeAccountId).isEqualTo("acct_before_configure")
    }

    @Test
    fun `apiConfiguration throws a Crypto Onramp error before configure`() {
        val error = runCatching { interactor.apiConfiguration() }.exceptionOrNull()

        assertThat(error).isInstanceOf(OnrampNotConfiguredException::class.java)
        val onrampError = error as StripeCryptoOnrampError
        assertThat(onrampError.code).isEqualTo("onramp_not_configured")
        assertThat(onrampError.userMessage).isEqualTo("Something went wrong. Please try again later.")
    }

    @Test
    fun `getOrFetchPlatformKey returns a Crypto Onramp error before configure`() = runTest {
        val result = interactor.getOrFetchPlatformKey()

        assertThat(result.exceptionOrNull()).isInstanceOf(OnrampNotConfiguredException::class.java)
        verify(cryptoApiRepository, never()).getPlatformSettings(anyOrNull(), anyOrNull())
    }

    @Test
    fun `apiConfiguration uses configured publishable key without a connected account`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))

        interactor.configure(createConfigurationState())

        assertThat(interactor.apiConfiguration()).isEqualTo(
            ApiConfiguration.State(publishableKey = "pk_test_12345", stripeAccountId = null)
        )
    }

    @Test
    @Suppress("RestrictedApi")
    fun `apiConfiguration survives saved state restoration before reconfiguring`() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState())
        val restoredHandle = SavedStateHandle.createHandle(savedStateHandle.savedStateProvider().saveState(), null)

        val restoredInteractor = createInteractor(
            cryptoApiRepository = cryptoApiRepository,
            savedStateHandle = restoredHandle,
        )

        assertThat(restoredInteractor.state.value.configurationState).isNull()
        assertThat(restoredInteractor.apiConfiguration().publishableKey).isEqualTo("pk_test_12345")
    }

    @Test
    fun testConfigureMapsLinkAppAttestationExceptionToRichAttestationError() = runTest {
        val linkError = LinkAppAttestationException(IllegalStateException("Attestation failed"))
        whenever(linkController.configure(any())).thenReturn(Result.failure(linkError))

        val result = interactor.configure(createConfigurationState())

        assertThat(result).isInstanceOf(OnrampConfigurationResult.Failed::class.java)

        val error = (result as OnrampConfigurationResult.Failed).error
        assertThat(error).isInstanceOf(AppAttestationUnavailableException::class.java)
        assertThat(error).isNotInstanceOf(CryptoOnrampApiException::class.java)

        val attestationError = error as AppAttestationUnavailableException
        assertAppAttestationUnavailableError(
            attestationError = attestationError,
            underlyingError = linkError,
        )
    }

    @Test
    fun testConfigureMapsLinkUnavailableExceptionToRichAttestationError() = runTest {
        val linkError = LinkUnavailableException(IllegalStateException("Native Link is not available"))
        whenever(linkController.configure(any())).thenReturn(Result.failure(linkError))

        val result = interactor.configure(createConfigurationState())

        assertThat(result).isInstanceOf(OnrampConfigurationResult.Failed::class.java)

        val error = (result as OnrampConfigurationResult.Failed).error
        assertThat(error).isInstanceOf(AppAttestationUnavailableException::class.java)
        assertThat(error).isNotInstanceOf(CryptoOnrampApiException::class.java)

        assertAppAttestationUnavailableError(
            attestationError = error as AppAttestationUnavailableException,
            underlyingError = linkError,
        )
    }

    @Test
    fun testHasLinkAccountIsSuccessful() = runTest {
        val successResult = mock<LinkController.LookupConsumerResult.Success> {
            on { email } doReturn "test@email.com"
            on { isConsumer } doReturn true
        }

        whenever(linkController.lookupConsumer(any())).thenReturn(successResult)

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.hasLinkAccount("test@email.com")

        assert(result is OnrampHasLinkAccountResult.Completed)

        val completed = result as OnrampHasLinkAccountResult.Completed
        assertThat(completed.hasLinkAccount).isTrue()
        verify(linkController).lookupConsumer("test@email.com")

        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.LinkAccountLookupCompleted(hasLinkAccount = true)
        )
    }

    @Test
    fun testRegisterLinkUserIsSuccessful() = runTest {
        whenever(linkController.registerConsumer(any(), any(), any(), any())).thenReturn(
            LinkController.RegisterConsumerResult.Success
        )
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val permissionsResult = CryptoCustomerResponse(id = "customer_123")
        whenever(cryptoApiRepository.createCryptoCustomer(any()))
            .thenReturn(Result.success(permissionsResult))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.registerLinkUser(
            LinkUserInfo(
                email = "email",
                phone = "phone",
                country = "US",
                fullName = "Test User"
            )
        )
        assert(result is OnrampRegisterLinkUserResult.Completed)
        verify(linkController).registerConsumer("email", "phone", "US", "Test User")

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.LinkRegistrationCompleted)
    }

    @Test
    fun testAuthenticateUserWithTokenIsSuccessful() = runTest {
        whenever(linkController.authenticateWithToken("link_auth_token_client_secret"))
            .thenReturn(LinkController.AuthenticateWithTokenResult.Success)
        whenever(cryptoApiRepository.createCryptoCustomer("secret_123"))
            .thenReturn(Result.success(CryptoCustomerResponse(id = "customer_123")))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.authenticateUserWithToken("link_auth_token_client_secret")

        assertThat(result).isInstanceOf(OnrampTokenAuthenticationResult.Completed::class.java)
        assertThat(interactor.state.value.cryptoCustomerId).isEqualTo("customer_123")
        verify(linkController).authenticateWithToken("link_auth_token_client_secret")
        verify(cryptoApiRepository).createCryptoCustomer("secret_123")
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.LinkUserAuthenticationWithTokenCompleted
        )
    }

    @Test
    fun testUpdatePhoneNumberIsSuccessful() = runTest {
        whenever(linkController.updatePhoneNumber(any())).thenReturn(LinkController.UpdatePhoneNumberResult.Success)

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.updatePhoneNumber("+1234567890")

        assert(result is OnrampUpdatePhoneNumberResult.Completed)
        verify(linkController).updatePhoneNumber("+1234567890")

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.LinkPhoneNumberUpdated)
    }

    @Test
    fun testRegisterWalletAddressIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(cryptoApiRepository.setWalletAddress(any(), any(), any()))
            .thenReturn(Result.success(Unit))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.registerWalletAddress(
            walletAddress = "0x1234567890abcdef",
            network = CryptoNetwork.Ethereum
        )

        assert(result is OnrampRegisterWalletAddressResult.Completed)

        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.WalletRegistered(CryptoNetwork.Ethereum)
        )
    }

    @Test
    fun testDeleteWalletAddressIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(cryptoApiRepository.deleteWalletAddress(any(), any()))
            .thenReturn(Result.success(Unit))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.deleteWalletAddress(walletId = "ccw_12345")

        assertThat(result).isInstanceOf(OnrampDeleteWalletAddressResult.Completed::class.java)
        verify(cryptoApiRepository).deleteWalletAddress(
            walletId = "ccw_12345",
            consumerSessionClientSecret = "secret_123"
        )
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.WalletDeleted)
    }

    @Test
    fun testDeleteWalletAddressFailsWithoutConsumerSecret() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(LinkController.State()))

        val result = interactor.deleteWalletAddress(walletId = "ccw_12345")

        assertThat(result).isInstanceOf(OnrampDeleteWalletAddressResult.Failed::class.java)
        assertUnexpectedError<MissingConsumerSecretException>(
            (result as OnrampDeleteWalletAddressResult.Failed).error
        )
    }

    @Test
    fun testGetWalletOwnershipChallengeIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val challenge = WalletOwnershipChallenge(
            challengeId = "woc_123",
            walletAddress = "0x1234567890abcdef",
            network = CryptoNetwork.Ethereum,
            message = "Sign this message",
            expiresAt = "2026-06-16T12:00:00Z"
        )
        whenever(cryptoApiRepository.getWalletOwnershipChallenge(any(), any(), any()))
            .thenReturn(Result.success(challenge))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.getWalletOwnershipChallenge(
            walletAddress = "0x1234567890abcdef",
            network = CryptoNetwork.Ethereum
        )

        assertThat(result).isInstanceOf(OnrampGetWalletOwnershipChallengeResult.Completed::class.java)
        assertThat((result as OnrampGetWalletOwnershipChallengeResult.Completed).challenge)
            .isEqualTo(challenge)
        verify(cryptoApiRepository).getWalletOwnershipChallenge(
            walletAddress = "0x1234567890abcdef",
            network = CryptoNetwork.Ethereum,
            consumerSessionClientSecret = "secret_123"
        )
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.WalletOwnershipChallengeRetrieved(CryptoNetwork.Ethereum)
        )
    }

    @Test
    fun testSubmitWalletOwnershipSignatureIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val consumerWallet = CryptoConsumerWallet(
            id = "ccw_123",
            network = CryptoNetwork.Ethereum,
            walletAddress = "0x1234567890abcdef",
            verifiedOwnership = true
        )
        whenever(cryptoApiRepository.submitWalletOwnershipSignature(any(), any(), any()))
            .thenReturn(Result.success(consumerWallet))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.submitWalletOwnershipSignature(
            challengeId = "woc_123",
            signature = "0xsignature"
        )

        assertThat(result).isInstanceOf(OnrampSubmitWalletOwnershipSignatureResult.Completed::class.java)
        assertThat((result as OnrampSubmitWalletOwnershipSignatureResult.Completed).consumerWallet)
            .isEqualTo(consumerWallet)
        verify(cryptoApiRepository).submitWalletOwnershipSignature(
            challengeId = "woc_123",
            signature = "0xsignature",
            consumerSessionClientSecret = "secret_123"
        )
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.WalletOwnershipVerified(CryptoNetwork.Ethereum)
        )
    }

    @Test
    fun testSubmitWalletOwnershipSignatureMapsInvalidSignatureError() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val backendError = InvalidRequestException(
            stripeError = StripeError(
                type = "invalid_request_error",
                code = "crypto_onramp_invalid_wallet_ownership_signature",
                message = "The submitted signature does not prove ownership of the registered wallet.",
            ),
            requestId = "req_invalid_signature",
            statusCode = 400,
        )
        whenever(cryptoApiRepository.submitWalletOwnershipSignature(any(), any(), any()))
            .thenReturn(Result.failure(backendError))

        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.configure(createConfigurationState())

        val result = interactor.submitWalletOwnershipSignature(
            challengeId = "woc_123",
            signature = "0xsignature"
        )

        assertThat(result).isInstanceOf(OnrampSubmitWalletOwnershipSignatureResult.Failed::class.java)

        val error = (result as OnrampSubmitWalletOwnershipSignatureResult.Failed).error
        assertThat(error).isInstanceOf(InvalidWalletOwnershipSignatureException::class.java)

        val signatureError = error as InvalidWalletOwnershipSignatureException
        assertThat(signatureError.userMessage)
            .isEqualTo("We couldn't verify ownership of this wallet. Please try again.")
        assertThat(signatureError.message)
            .isEqualTo("We couldn't verify ownership of this wallet. Please try again.")
        assertThat(signatureError.code).isEqualTo("crypto_onramp_invalid_wallet_ownership_signature")
        assertThat(signatureError.underlyingError).isSameInstanceAs(backendError)
        assertThat(signatureError.developerMessage)
            .contains("The submitted signature does not prove ownership of the registered wallet.")
        assertThat(signatureError.developerMessage).contains("Code: crypto_onramp_invalid_wallet_ownership_signature")
        assertThat(signatureError.developerMessage).contains("Next step: Sign the exact challenge message")
        assertThat(signatureError.developerMessage).contains("operation: submit_wallet_ownership_signature")
        assertThat(signatureError.developerMessage).contains("request_id: req_invalid_signature")
        assertThat(signatureError.developerMessage).contains("type: invalid_request_error")
    }

    @Test
    fun testSubmitWalletOwnershipSignatureMapsChallengeExpiredError() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val backendError = InvalidRequestException(
            stripeError = StripeError(
                type = "invalid_request_error",
                code = "crypto_onramp_wallet_ownership_challenge_expired",
                message = "The wallet ownership challenge has expired.",
            ),
            requestId = "req_expired_challenge",
            statusCode = 400,
        )
        whenever(cryptoApiRepository.submitWalletOwnershipSignature(any(), any(), any()))
            .thenReturn(Result.failure(backendError))

        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.configure(createConfigurationState())

        val result = interactor.submitWalletOwnershipSignature(
            challengeId = "woc_123",
            signature = "0xsignature"
        )

        assertThat(result).isInstanceOf(OnrampSubmitWalletOwnershipSignatureResult.Failed::class.java)

        val error = (result as OnrampSubmitWalletOwnershipSignatureResult.Failed).error
        assertThat(error).isInstanceOf(WalletOwnershipChallengeExpiredException::class.java)

        val expiredError = error as WalletOwnershipChallengeExpiredException
        assertThat(expiredError.userMessage)
            .isEqualTo("This wallet verification request expired. Please try again.")
        assertThat(expiredError.message)
            .isEqualTo("This wallet verification request expired. Please try again.")
        assertThat(expiredError.code).isEqualTo("crypto_onramp_wallet_ownership_challenge_expired")
        assertThat(expiredError.underlyingError).isSameInstanceAs(backendError)
        assertThat(expiredError.developerMessage).contains("The wallet ownership challenge has expired.")
        assertThat(expiredError.developerMessage).contains("Code: crypto_onramp_wallet_ownership_challenge_expired")
        assertThat(expiredError.developerMessage).contains("Next step: Request a new wallet ownership challenge")
        assertThat(expiredError.developerMessage).contains("operation: submit_wallet_ownership_signature")
        assertThat(expiredError.developerMessage).contains("request_id: req_expired_challenge")
        assertThat(expiredError.developerMessage).contains("type: invalid_request_error")
    }

    @Test
    fun testSubmitWalletOwnershipSignatureMapsInvalidChallengeError() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val backendError = InvalidRequestException(
            stripeError = StripeError(
                type = "invalid_request_error",
                code = "crypto_onramp_invalid_wallet_ownership_challenge",
                message = "The challenge does not exist, belongs to a different authenticated consumer, was already " +
                    "consumed, or is otherwise invalid.",
            ),
            requestId = "req_invalid_challenge",
            statusCode = 400,
        )
        whenever(cryptoApiRepository.submitWalletOwnershipSignature(any(), any(), any()))
            .thenReturn(Result.failure(backendError))

        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.configure(createConfigurationState())

        val result = interactor.submitWalletOwnershipSignature(
            challengeId = "woc_123",
            signature = "0xsignature"
        )

        assertThat(result).isInstanceOf(OnrampSubmitWalletOwnershipSignatureResult.Failed::class.java)

        val error = (result as OnrampSubmitWalletOwnershipSignatureResult.Failed).error
        assertThat(error).isInstanceOf(InvalidWalletOwnershipChallengeException::class.java)

        val challengeError = error as InvalidWalletOwnershipChallengeException
        assertThat(challengeError.userMessage)
            .isEqualTo("This wallet verification request is invalid. Please try again.")
        assertThat(challengeError.message)
            .isEqualTo("This wallet verification request is invalid. Please try again.")
        assertThat(challengeError.code).isEqualTo("crypto_onramp_invalid_wallet_ownership_challenge")
        assertThat(challengeError.underlyingError).isSameInstanceAs(backendError)
        assertThat(challengeError.developerMessage).contains(
            "The challenge does not exist, belongs to a different authenticated consumer, was already consumed, " +
                "or is otherwise invalid."
        )
        assertThat(challengeError.developerMessage).contains("Code: crypto_onramp_invalid_wallet_ownership_challenge")
        assertThat(challengeError.developerMessage).contains("Next step: Request a new challenge")
        assertThat(challengeError.developerMessage).contains("operation: submit_wallet_ownership_signature")
        assertThat(challengeError.developerMessage).contains("request_id: req_invalid_challenge")
        assertThat(challengeError.developerMessage).contains("type: invalid_request_error")
    }

    @Test
    fun testGetWalletOwnershipChallengeMapsWalletNotFoundError() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val backendError = InvalidRequestException(
            stripeError = StripeError(
                type = "invalid_request_error",
                code = "crypto_onramp_wallet_not_found",
                message = "The wallet was not found for the authenticated consumer.",
            ),
            requestId = "req_wallet_not_found",
            statusCode = 400,
        )
        whenever(cryptoApiRepository.getWalletOwnershipChallenge(any(), any(), any()))
            .thenReturn(Result.failure(backendError))

        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.configure(createConfigurationState())

        val result = interactor.getWalletOwnershipChallenge(
            walletAddress = "0x1234567890abcdef",
            network = CryptoNetwork.Ethereum
        )

        assertThat(result).isInstanceOf(OnrampGetWalletOwnershipChallengeResult.Failed::class.java)

        val error = (result as OnrampGetWalletOwnershipChallengeResult.Failed).error
        assertThat(error).isInstanceOf(WalletNotFoundException::class.java)

        val walletNotFoundError = error as WalletNotFoundException
        assertThat(walletNotFoundError.userMessage)
            .isEqualTo("This wallet couldn't be found. Please choose or add a wallet and try again.")
        assertThat(walletNotFoundError.message)
            .isEqualTo("This wallet couldn't be found. Please choose or add a wallet and try again.")
        assertThat(walletNotFoundError.code).isEqualTo("crypto_onramp_wallet_not_found")
        assertThat(walletNotFoundError.underlyingError).isSameInstanceAs(backendError)
        assertThat(walletNotFoundError.developerMessage)
            .contains("The wallet was not found for the authenticated consumer.")
        assertThat(walletNotFoundError.developerMessage).contains("Code: crypto_onramp_wallet_not_found")
        assertThat(walletNotFoundError.developerMessage)
            .contains("Next step: Use a wallet registered to the authenticated consumer")
        assertThat(walletNotFoundError.developerMessage).contains("operation: get_wallet_ownership_challenge")
        assertThat(walletNotFoundError.developerMessage).contains("request_id: req_wallet_not_found")
        assertThat(walletNotFoundError.developerMessage).contains("type: invalid_request_error")
    }

    @Test
    fun testSubmitWalletOwnershipSignatureMapsUnsupportedNetworkError() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val backendError = InvalidRequestException(
            stripeError = StripeError(
                type = "invalid_request_error",
                code = "crypto_onramp_unsupported_network",
                message = "The wallet network is not supported for this operation.",
            ),
            requestId = "req_unsupported_network",
            statusCode = 400,
        )
        whenever(cryptoApiRepository.submitWalletOwnershipSignature(any(), any(), any()))
            .thenReturn(Result.failure(backendError))

        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.configure(createConfigurationState())

        val result = interactor.submitWalletOwnershipSignature(
            challengeId = "woc_123",
            signature = "0xsignature"
        )

        assertThat(result).isInstanceOf(OnrampSubmitWalletOwnershipSignatureResult.Failed::class.java)

        val error = (result as OnrampSubmitWalletOwnershipSignatureResult.Failed).error
        assertThat(error).isInstanceOf(UnsupportedNetworkException::class.java)

        val unsupportedNetworkError = error as UnsupportedNetworkException
        assertThat(unsupportedNetworkError.userMessage)
            .isEqualTo("This wallet network isn't supported. Please choose a different network.")
        assertThat(unsupportedNetworkError.message)
            .isEqualTo("This wallet network isn't supported. Please choose a different network.")
        assertThat(unsupportedNetworkError.code).isEqualTo("crypto_onramp_unsupported_network")
        assertThat(unsupportedNetworkError.underlyingError).isSameInstanceAs(backendError)
        assertThat(unsupportedNetworkError.developerMessage)
            .contains("The wallet network is not supported for this operation.")
        assertThat(unsupportedNetworkError.developerMessage)
            .contains("Code: crypto_onramp_unsupported_network")
        assertThat(unsupportedNetworkError.developerMessage)
            .contains("Next step: Use a network supported by Crypto Onramp")
        assertThat(unsupportedNetworkError.developerMessage)
            .contains("operation: submit_wallet_ownership_signature")
        assertThat(unsupportedNetworkError.developerMessage).contains("request_id: req_unsupported_network")
        assertThat(unsupportedNetworkError.developerMessage).contains("type: invalid_request_error")
    }

    @Test
    fun testRegisterWalletAddressMapsBackendAttestationError() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val backendError = APIException(
            stripeError = StripeError(
                type = "api_error",
                code = "link_failed_to_attest_request",
                message = "App attestation failed",
                extraFields = mapOf(
                    "reason" to "app_not_play_recognized",
                    "user_message" to
                        "This app couldn't be verified. Install it from Google Play " +
                        "and try again."
                )
            ),
            requestId = "req_123",
            statusCode = 400,
        )
        whenever(cryptoApiRepository.setWalletAddress(any(), any(), any())).thenReturn(
            Result.failure(backendError)
        )

        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.configure(createConfigurationState())

        val result = interactor.registerWalletAddress(
            walletAddress = "0x1234567890abcdef",
            network = CryptoNetwork.Ethereum
        )

        assertThat(result).isInstanceOf(OnrampRegisterWalletAddressResult.Failed::class.java)

        val error = (result as OnrampRegisterWalletAddressResult.Failed).error
        assertThat(error).isInstanceOf(AppAttestationException::class.java)

        val attestationError = error as AppAttestationException
        assertAppNotPlayRecognizedAttestationError(
            attestationError = attestationError,
            backendError = backendError,
        )
    }

    @Test
    fun testHasLinkAccountMapsAttestationInvalidRequestError() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val failedResult = mock<LinkController.LookupConsumerResult.Failed> {
            on { email } doReturn "test@example.com"
            on { error } doReturn InvalidRequestException(
                stripeError = StripeError(
                    code = "link_failed_to_attest_request",
                    message = "App attestation failed",
                    extraFields = mapOf(
                        "reason" to "app_not_play_recognized",
                        "user_message" to "This app couldn't be verified. Install it from Google Play and try again."
                    )
                ),
                requestId = "req_456",
                statusCode = 400,
            )
        }
        whenever(linkController.lookupConsumer(any())).thenReturn(failedResult)

        interactor.configure(createConfigurationState())

        val result = interactor.hasLinkAccount("test@example.com")

        assertThat(result).isInstanceOf(OnrampHasLinkAccountResult.Failed::class.java)

        val error = (result as OnrampHasLinkAccountResult.Failed).error
        assertThat(error).isInstanceOf(AppAttestationException::class.java)

        val attestationError = error as AppAttestationException
        assertThat(attestationError.underlyingError.stripeError?.extraFields?.get("reason"))
            .isEqualTo("app_not_play_recognized")
        assertThat(attestationError.underlyingError.stripeError?.extraFields?.get("user_message"))
            .isEqualTo("This app couldn't be verified. Install it from Google Play and try again.")
        assertThat(attestationError.message)
            .isEqualTo(
                "This app couldn't be verified due to an attestation error. Please try again later " +
                    "or contact the developer if the issue persists."
            )
        assertThat(attestationError.developerMessage).contains("Request Context:")
        assertThat(attestationError.developerMessage).contains("operation: has_link_account")
        assertThat(attestationError.developerMessage).contains("mode: test")
        assertThat(attestationError.developerMessage).contains("reason: app_not_play_recognized")
        assertThat(attestationError.developerMessage).contains("request_id: req_456")
        assertThat(attestationError.developerMessage).doesNotContain("type:")
    }

    @Test
    fun testHasLinkAccountMapsUncategorizedInvalidRequestError() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val failedResult = mock<LinkController.LookupConsumerResult.Failed> {
            on { email } doReturn "test@example.com"
            on { error } doReturn InvalidRequestException(
                stripeError = StripeError(
                    code = "email_blocked",
                    message = "This email address can't be used.",
                    docUrl = "https://stripe.com/docs/error-codes/email_blocked",
                    extraFields = mapOf(
                        "reason" to "email_blocked",
                        "user_message" to "This email can't be used. Try another one."
                    )
                ),
                requestId = "req_789",
                statusCode = 400,
            )
        }
        whenever(linkController.lookupConsumer(any())).thenReturn(failedResult)

        interactor.configure(createConfigurationState())

        val result = interactor.hasLinkAccount("test@example.com")

        assertThat(result).isInstanceOf(OnrampHasLinkAccountResult.Failed::class.java)

        val error = (result as OnrampHasLinkAccountResult.Failed).error
        assertThat(error).isInstanceOf(UncategorizedException::class.java)

        val apiError = error as UncategorizedException
        assertThat(apiError.underlyingError.stripeError?.extraFields?.get("reason"))
            .isEqualTo("email_blocked")
        assertThat(apiError.underlyingError.stripeError?.extraFields?.get("user_message"))
            .isEqualTo("This email can't be used. Try another one.")
        assertThat(apiError.userMessage).isEqualTo("Something went wrong. Please try again later.")
        assertThat(apiError.message).isEqualTo("Something went wrong. Please try again later.")
        assertThat(apiError.code).isEqualTo("email_blocked")
        assertThat(apiError.docUrl).isEqualTo("https://stripe.com/docs/error-codes/email_blocked")
        assertThat(apiError.underlyingError).isInstanceOf(InvalidRequestException::class.java)
        val sdkDebugDescription = sdkDebugDescription(apiError.developerMessage)
        assertThat(apiError.developerMessage)
            .isEqualTo(
                """
                This email address can't be used.

                Request Context:
                  operation: has_link_account
                  app_id: ${RuntimeEnvironment.getApplication().packageName}
                  mode: test
                  reason: email_blocked
                  request_id: req_789

                Code: email_blocked
                Next step: Inspect the preserved Stripe API error for details and retry after correcting the request.
                Docs: https://stripe.com/docs/error-codes/email_blocked
                SDK: $sdkDebugDescription
                """.trimIndent()
            )
    }

    @Test
    fun testHasLinkAccountIncludesAdditionalSdkVersionsInDeveloperMessage() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val failedResult = mock<LinkController.LookupConsumerResult.Failed> {
            on { email } doReturn "test@example.com"
            on { error } doReturn InvalidRequestException(
                stripeError = StripeError(
                    code = "link_failed_to_attest_request",
                    message = "App attestation failed",
                    extraFields = mapOf(
                        "reason" to "app_not_play_recognized",
                    )
                ),
                requestId = "req_456",
                statusCode = 400,
            )
        }
        whenever(linkController.lookupConsumer(any())).thenReturn(failedResult)

        interactor.configure(
            createConfigurationState(
                additionalSdkVersions = listOf(
                    SDKVersion(name = "stripe-react-native", version = "1.2.3"),
                ),
            ),
        )

        val result = interactor.hasLinkAccount("test@example.com")

        assertThat(result).isInstanceOf(OnrampHasLinkAccountResult.Failed::class.java)

        val error = (result as OnrampHasLinkAccountResult.Failed).error
        assertThat(error).isInstanceOf(AppAttestationException::class.java)

        val attestationError = error as AppAttestationException
        assertThat(sdkDebugDescription(attestationError.developerMessage))
            .contains("stripe-react-native@1.2.3")
    }

    @Test
    fun uncategorizedExceptionFallsBackToSafeUserMessage() = runTest {
        val application = mock<Application> {
            on { applicationContext } doReturn RuntimeEnvironment.getApplication()
            on { packageName } doReturn "com.example.app"
            on { getString(any()) } doReturn "Something went wrong. Please try again later."
        }
        val interactor = OnrampInteractor(
            application = application,
            linkController = linkController,
            cryptoApiRepository = cryptoApiRepository,
            analyticsServiceFactory = analyticsServiceFactory,
            errorLogger = errorLogger,
            checkoutHandler = OnrampSessionClientSecretProvider { "test_secret" },
            savedStateHandle = SavedStateHandle()
        )

        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val failedResult = mock<LinkController.LookupConsumerResult.Failed> {
            on { email } doReturn "test@example.com"
            on { error } doReturn InvalidRequestException(
                stripeError = StripeError(
                    message = "Developer-facing message"
                ),
                requestId = "req_999",
                statusCode = 400,
            )
        }
        whenever(linkController.lookupConsumer(any())).thenReturn(failedResult)

        interactor.configure(createConfigurationState())

        val result = interactor.hasLinkAccount("test@example.com")

        assertThat(result).isInstanceOf(OnrampHasLinkAccountResult.Failed::class.java)

        val error = (result as OnrampHasLinkAccountResult.Failed).error
        assertThat(error).isInstanceOf(UncategorizedException::class.java)

        val apiError = error as UncategorizedException
        assertThat(apiError.userMessage).isEqualTo("Something went wrong. Please try again later.")
        assertThat(apiError.message).isEqualTo("Something went wrong. Please try again later.")
        assertThat(apiError.code).isEqualTo("uncategorized_api_error")
        assertThat(apiError.developerMessage).contains("Developer-facing message")
        assertThat(apiError.developerMessage).contains("Code: uncategorized_api_error")
        assertThat(apiError.developerMessage).contains("Next step:")
        assertThat(apiError.developerMessage)
            .contains("Inspect the preserved Stripe API error for details and retry after correcting the request.")
        assertThat(apiError.developerMessage).doesNotContain("type:")
    }

    @Test
    fun appAttestationExceptionUsesSingleLocalizedFallbackUserMessage() = runTest {
        val application = mock<Application> {
            on { applicationContext } doReturn RuntimeEnvironment.getApplication()
            on { packageName } doReturn "com.example.app"
            on { getString(any()) } doReturn
                "This app couldn't be verified due to an attestation error. Please try again later or contact the developer if the issue persists."
        }
        val interactor = OnrampInteractor(
            application = application,
            linkController = linkController,
            cryptoApiRepository = cryptoApiRepository,
            analyticsServiceFactory = analyticsServiceFactory,
            errorLogger = errorLogger,
            checkoutHandler = OnrampSessionClientSecretProvider { "test_secret" },
            savedStateHandle = SavedStateHandle()
        )

        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        val failedResult = mock<LinkController.LookupConsumerResult.Failed> {
            on { email } doReturn "test@example.com"
            on { error } doReturn InvalidRequestException(
                stripeError = StripeError(
                    code = "link_failed_to_attest_request",
                    message = "App attestation failed",
                    extraFields = mapOf(
                        "reason" to "android_environment_mismatch"
                    )
                ),
                requestId = "req_attestation_fallback",
                statusCode = 400,
            )
        }
        whenever(linkController.lookupConsumer(any())).thenReturn(failedResult)

        interactor.configure(createConfigurationState())

        val result = interactor.hasLinkAccount("test@example.com")

        assertThat(result).isInstanceOf(OnrampHasLinkAccountResult.Failed::class.java)

        val error = (result as OnrampHasLinkAccountResult.Failed).error
        assertThat(error).isInstanceOf(AppAttestationException::class.java)

        val attestationError = error as AppAttestationException
        assertThat(attestationError.underlyingError.stripeError?.extraFields?.get("reason"))
            .isEqualTo("android_environment_mismatch")
        assertThat(attestationError.developerMessage).doesNotContain("type:")
        assertThat(attestationError.userMessage)
            .isEqualTo(
                "This app couldn't be verified due to an attestation error. Please try " +
                    "again later or contact the developer if the issue persists."
            )
        assertThat(attestationError.message)
            .isEqualTo(
                "This app couldn't be verified due to an attestation error. Please try " +
                    "again later or contact the developer if the issue persists."
            )
        assertThat(attestationError.developerMessage)
            .contains("the Play Integrity distribution channel does not match this Stripe mode")
        assertThat(attestationError.developerMessage).doesNotContain("type:")
    }

    @Test
    fun testAttachKycInfoIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(cryptoApiRepository.collectKycData(any(), any()))
            .thenReturn(Result.success(Unit))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val kycInfo = KycInfo(
            firstName = "Test",
            lastName = "User",
            idNumber = "999-88-7777",
            dateOfBirth = DateOfBirth(day = 1, month = 3, year = 1975),
            address = PaymentSheet.Address(city = "Orlando", state = "FL")
        )
        val result = interactor.attachKycInfo(kycInfo)
        assertThat(result).isInstanceOf(OnrampAttachKycInfoResult.Completed::class.java)

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.KycInfoSubmitted)
    }

    @Test
    fun testRetrieveMissingIdentifiersIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val requirements = ComplianceIdentifierRequirements(
            identifiers = listOf(
                ComplianceIdentifierRequirement(
                    type = ComplianceIdentifierType.MT_NIC,
                    regulation = ComplianceRegulation.EuMica
                )
            ),
            alternatives = listOf(
                ComplianceIdentifierAlternativeGroup(
                    originalMissingIdentifiers = listOf(ComplianceIdentifierType.MT_NIC),
                    alternativeMissingIdentifiers = listOf(ComplianceIdentifierType.MT_PP)
                )
            ),
            carfTinRequired = true
        )
        whenever(cryptoApiRepository.retrieveMissingIdentifiers(any()))
            .thenReturn(Result.success(requirements))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.retrieveMissingIdentifiers()

        assertThat(result).isInstanceOf(OnrampRetrieveMissingIdentifiersResult.Completed::class.java)
        val completed = result as OnrampRetrieveMissingIdentifiersResult.Completed
        assertThat(completed.requirements).isEqualTo(requirements)
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.MissingIdentifiersRetrieved)
    }

    @Test
    fun testSubmitIdentifiersIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val submissionResult = SubmitIdentifiersResult(
            completed = true,
            identifiers = listOf(
                ComplianceIdentifierRequirement(
                    type = ComplianceIdentifierType.MT_NIC,
                    regulation = ComplianceRegulation.EuMica
                )
            ),
            alternatives = listOf(
                ComplianceIdentifierAlternativeGroup(
                    originalMissingIdentifiers = listOf(ComplianceIdentifierType.MT_NIC),
                    alternativeMissingIdentifiers = listOf(ComplianceIdentifierType.MT_PP)
                )
            ),
            invalidIdentifiers = listOf(ComplianceIdentifierType.DE_STN, ComplianceIdentifierType.MT_NIC),
            carfTinRequired = false
        )
        whenever(cryptoApiRepository.submitIdentifiers(any(), any()))
            .thenReturn(Result.success(submissionResult))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.submitIdentifiers(
            listOf(
                ComplianceIdentifier()
                    .type(ComplianceIdentifierType.MT_NIC)
                    .value("mica_123")
            )
        )

        assertThat(result).isInstanceOf(OnrampSubmitIdentifiersResult.Completed::class.java)
        val completed = result as OnrampSubmitIdentifiersResult.Completed
        assertThat(completed.result).isEqualTo(submissionResult)
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.IdentifiersSubmitted(completed = true))
    }

    @Test
    fun testStartUserAttestationIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val attestation = UserAttestation(
            text = "I confirm this declaration.",
            version = "2026-04-23"
        )
        whenever(cryptoApiRepository.retrieveUserAttestation(any()))
            .thenReturn(Result.success(attestation))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.startUserAttestation()

        assertThat(result).isInstanceOf(OnrampStartUserAttestationResult.Completed::class.java)
        val completed = result as OnrampStartUserAttestationResult.Completed
        assertThat(completed.attestation).isEqualTo(attestation)
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.UserAttestationStarted)
    }

    @Test
    fun testStartTermsAndConditionsRequiresPresentation() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val termsAndConditions = PartnerTerms.Required(
            declaration = PartnerTerms.Declaration(
                id = "copt_decl_123",
                type = PartnerDeclarationType.TransactionTerms,
                text = "Please accept these terms.",
            ),
        )
        whenever(cryptoApiRepository.retrievePartnerTerms(any(), any()))
            .thenReturn(Result.success(termsAndConditions))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.startPartnerTerms(PartnerDeclarationType.TransactionTerms)

        assertThat(result).isInstanceOf(OnrampStartPartnerTermsResult.PresentationRequired::class.java)
        val presentationRequired = result as OnrampStartPartnerTermsResult.PresentationRequired
        assertThat(presentationRequired.terms).isEqualTo(termsAndConditions)
        verify(cryptoApiRepository).retrievePartnerTerms(
            any(),
            eq(PartnerDeclarationType.TransactionTerms),
        )
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.TermsAndConditionsStarted)
    }

    @Test
    fun testStartTermsAndConditionsFailsForUnverifiedLinkAccount() = runTest {
        val unverifiedAccount = mockLinkAccount(
            sessionState = LinkController.SessionState.NeedsVerification,
        )
        val linkState = mockLinkStateWithAccount(unverifiedAccount)
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(linkState))
        interactor.onLinkControllerState(linkState)

        val result = interactor.startPartnerTerms(PartnerDeclarationType.TransactionTerms)

        assertThat(result).isInstanceOf(OnrampStartPartnerTermsResult.Failed::class.java)
        val failed = result as OnrampStartPartnerTermsResult.Failed
        assertUnexpectedError<LinkAccountNotVerifiedException>(failed.error)
        verify(cryptoApiRepository, never()).retrievePartnerTerms(any(), any())
    }

    @Test
    fun testStartTermsAndConditionsReturnsNotRequired() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(cryptoApiRepository.retrievePartnerTerms(any(), any()))
            .thenReturn(Result.success(PartnerTerms.NotRequired))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.startPartnerTerms(PartnerDeclarationType.TransactionTerms)

        assertThat(result).isEqualTo(OnrampStartPartnerTermsResult.NotRequired)
    }

    @Test
    fun testStartTermsOfServiceRequiresPresentation() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val termsOfService = PartnerTerms.Required(
            declaration = PartnerTerms.Declaration(
                id = "copt_decl_456",
                type = PartnerDeclarationType.TermsOfService,
                text = "Please accept these terms of service.",
            ),
        )
        whenever(cryptoApiRepository.retrievePartnerTerms(any(), any()))
            .thenReturn(Result.success(termsOfService))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.startPartnerTerms(PartnerDeclarationType.TermsOfService)

        assertThat(result).isInstanceOf(OnrampStartPartnerTermsResult.PresentationRequired::class.java)
        val presentationRequired = result as OnrampStartPartnerTermsResult.PresentationRequired
        assertThat(presentationRequired.terms).isEqualTo(termsOfService)
        verify(cryptoApiRepository).retrievePartnerTerms(
            any(),
            eq(PartnerDeclarationType.TermsOfService),
        )
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.TermsOfServiceStarted)
    }

    @Test
    fun testStartTermsOfServiceReturnsNotRequired() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        whenever(cryptoApiRepository.retrievePartnerTerms(any(), any()))
            .thenReturn(Result.success(PartnerTerms.NotRequired))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.startPartnerTerms(PartnerDeclarationType.TermsOfService)

        assertThat(result).isEqualTo(OnrampStartPartnerTermsResult.NotRequired)
    }

    @Test
    fun testStartIdentityVerificationIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val response = StartIdentityVerificationResponse(
            id = "id_123",
            url = "https://stripe.com",
            ephemeralKey = "ek_test"
        )
        whenever(cryptoApiRepository.startIdentityVerification(any()))
            .thenReturn(Result.success(response))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.startIdentityVerification()
        assert(result is OnrampStartVerificationResult.Completed)

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.IdentityVerificationStarted)
    }

    @Test
    fun testCreateCryptoPaymentTokenIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithSelectedPaymentPreview()))
        interactor.onLinkControllerState(mockLinkStateWithSelectedPaymentPreview())

        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))

        val mockPlatformSettings = mock<GetPlatformSettingsResponse>()
        doReturn("pk_platform_123").whenever(mockPlatformSettings).publishableKey
        whenever(
            cryptoApiRepository.getPlatformSettings(
                cryptoCustomerId = eq("cpt_123"),
                countryHint = anyOrNull()
            )
        ).thenReturn(Result.success(mockPlatformSettings))

        val mockPaymentMethod = createCardPaymentMethod()

        val mockResult = mock<LinkController.CreatePaymentMethodResult.Success> {
            on { paymentMethod } doReturn mockPaymentMethod
        }
        whenever(linkController.createPaymentMethodForOnramp(any())).thenReturn(mockResult)

        val createPaymentTokenResponse = CreatePaymentTokenResponse(id = "crypto_token_123")
        whenever(
            cryptoApiRepository.createPaymentToken(
                cryptoCustomerId = any(), paymentMethod = any(), countryHint = anyOrNull()
            )
        ).thenReturn(Result.success(createPaymentTokenResponse))

        interactor.handlePresentPaymentMethodsResult(
            LinkController.PresentPaymentMethodsResult.Success,
            RuntimeEnvironment.getApplication()
        )

        val result = interactor.createCryptoPaymentToken()
        assertThat(result).isInstanceOf(OnrampCreateCryptoPaymentTokenResult.Completed::class.java)

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.CryptoPaymentTokenCreated(null))
    }

    @Test
    fun testCreateCryptoPaymentTokenForGooglePayIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))

        val mockPlatformSettings = mock<GetPlatformSettingsResponse>()
        doReturn("pk_platform_123").whenever(mockPlatformSettings).publishableKey
        whenever(
            cryptoApiRepository.getPlatformSettings(
                cryptoCustomerId = eq("cpt_123"),
                countryHint = anyOrNull()
            )
        ).thenReturn(Result.success(mockPlatformSettings))

        val mockPaymentMethod = createCardPaymentMethod()

        val mockResult = mock<LinkController.CreatePaymentMethodResult.Success> {
            on { paymentMethod } doReturn mockPaymentMethod
        }
        whenever(linkController.createPaymentMethodForOnramp(any())).thenReturn(mockResult)

        val createPaymentTokenResponse = CreatePaymentTokenResponse(id = "crypto_token_123")
        whenever(
            cryptoApiRepository.createPaymentToken(
                cryptoCustomerId = any(), paymentMethod = any(), countryHint = anyOrNull()
            )
        ).thenReturn(Result.success(createPaymentTokenResponse))

        val pm = PaymentMethod(
            id = "pm_123456789",
            created = 1550757934255L,
            liveMode = false,
            type = PaymentMethod.Type.Card,
            customerId = "cus_AQsHpvKfKwJDrF",
            code = "card"
        )

        interactor.onGooglePayPresented("pk_platform_123")
        interactor.handleGooglePayPaymentResult(
            GooglePayPaymentMethodLauncher.Result.Completed(pm)
        )

        val result = interactor.createCryptoPaymentToken()
        assertThat(result).isInstanceOf(OnrampCreateCryptoPaymentTokenResult.Completed::class.java)

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.CryptoPaymentTokenCreated(null))
    }

    @Test
    fun `Samsung Pay credential creates PaymentMethod and crypto payment token`() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))
        interactor.onCollectPaymentMethod(PaymentMethodType.SamsungPay)

        val platformSettings = mock<GetPlatformSettingsResponse>()
        doReturn("pk_platform_123").whenever(platformSettings).publishableKey
        whenever(
            cryptoApiRepository.getPlatformSettings(
                cryptoCustomerId = eq("cpt_123"),
                countryHint = anyOrNull(),
            ),
        ).thenReturn(Result.success(platformSettings))
        val paymentMethod = createCardPaymentMethod()
        whenever(
            cryptoApiRepository.createSamsungPayPaymentMethod(
                paymentCredential = "{\"method\":\"3DS\"}",
                platformPublishableKey = "pk_platform_123",
            ),
        ).thenReturn(Result.success(paymentMethod))
        whenever(
            cryptoApiRepository.createPaymentToken(
                cryptoCustomerId = "cpt_123",
                paymentMethod = paymentMethod.id,
                countryHint = null,
            ),
        ).thenReturn(Result.success(CreatePaymentTokenResponse(id = "crypto_token_123")))

        val platformPublishableKey = interactor.getOrFetchPlatformKey().getOrThrow()
        val collectionResult = interactor.handleSamsungPayPaymentResult(
            SamsungPayResult.Completed("{\"method\":\"3DS\"}", kycInfo = null),
            platformPublishableKey = platformPublishableKey,
        )
        val tokenResult = interactor.createCryptoPaymentToken()

        assertThat(collectionResult).isInstanceOf(OnrampCollectPaymentMethodResult.Completed::class.java)
        assertThat((collectionResult as OnrampCollectPaymentMethodResult.Completed).displayData.type)
            .isEqualTo(PaymentMethodDisplayData.Type.SamsungPay)
        assertThat(collectionResult.displayData.label).isEqualTo("Samsung Pay")
        assertThat(collectionResult.displayData.sublabel).isEqualTo("Visa Card \u2066•••• 4242\u2069")
        assertThat(interactor.state.value.selectedPaymentSource)
            .isEqualTo(SelectedPaymentSource.SamsungPay(paymentMethod.id, "pk_platform_123"))
        assertThat(tokenResult).isInstanceOf(OnrampCreateCryptoPaymentTokenResult.Completed::class.java)
        verify(cryptoApiRepository).createSamsungPayPaymentMethod(
            paymentCredential = "{\"method\":\"3DS\"}",
            platformPublishableKey = "pk_platform_123",
        )
        verify(cryptoApiRepository).createPaymentToken(
            cryptoCustomerId = "cpt_123",
            paymentMethod = paymentMethod.id,
            countryHint = null,
        )
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.CollectPaymentMethodCompleted(PaymentMethodType.SamsungPay),
        )
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.CryptoPaymentTokenCreated(PaymentMethodType.SamsungPay),
        )
    }

    @Test
    fun `Samsung Pay contact data reaches the client independently of PaymentMethod billing details`() = runTest {
        val contact = KycInfo(
            firstName = "Wallet", lastName = "Tester", idNumber = null,
            idType = IdType.SocialSecurityNumber, dateOfBirth = null, address = null,
            email = "wallet@example.com", phone = "+12125551234", rawPhone = "(212) 555-1234",
        )
        whenever(cryptoApiRepository.createSamsungPayPaymentMethod("credential", "pk_platform"))
            .thenReturn(Result.success(createCardPaymentMethod()))

        val result = interactor.handleSamsungPayPaymentResult(
            SamsungPayResult.Completed("credential", kycInfo = contact), "pk_platform",
        ) as OnrampCollectPaymentMethodResult.Completed

        assertThat(result.kycInfo).isSameInstanceAs(contact)
    }

    @Test
    fun `Samsung Pay cancellation returns canceled without creating PaymentMethod`() = runTest {
        val result = interactor.handleSamsungPayPaymentResult(
            SamsungPayResult.Canceled,
            platformPublishableKey = null,
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Cancelled::class.java)
        verify(cryptoApiRepository, org.mockito.kotlin.never())
            .createSamsungPayPaymentMethod(any(), any())
    }

    @Test
    fun `Samsung Pay completion without platform key fails without creating PaymentMethod`() = runTest {
        val result = interactor.handleSamsungPayPaymentResult(
            SamsungPayResult.Completed("credential", kycInfo = null),
            platformPublishableKey = null,
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Failed::class.java)
        val error = (result as OnrampCollectPaymentMethodResult.Failed).error
        assertThat(error).isInstanceOf(SamsungPayException::class.java)
        val samsungPayError = error as SamsungPayException
        assertThat(samsungPayError.reason).isEqualTo(SamsungPayException.Reason.PlatformKeyUnavailable)
        assertThat(samsungPayError.code).isEqualTo("samsung_pay_platform_key_unavailable")
        assertThat(samsungPayError.underlyingError?.message)
            .contains("platform publishable key")
        verify(cryptoApiRepository, org.mockito.kotlin.never())
            .createSamsungPayPaymentMethod(any(), any())
    }

    @Test
    fun `Samsung Pay SDK failure returns failed collection result`() = runTest {
        val underlyingError = IllegalStateException("Samsung Pay failed")
        val result = interactor.handleSamsungPayPaymentResult(
            SamsungPayResult.Failed(underlyingError),
            platformPublishableKey = null,
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Failed::class.java)
        val error = (result as OnrampCollectPaymentMethodResult.Failed).error
        assertThat(error).isInstanceOf(SamsungPayException::class.java)
        assertThat(error).isInstanceOf(StripeCryptoOnrampError::class.java)
        val samsungPayError = error as SamsungPayException
        assertThat(samsungPayError.reason).isEqualTo(SamsungPayException.Reason.OperationFailed)
        assertThat(samsungPayError.code).isEqualTo("samsung_pay_operation_failed")
        assertThat(samsungPayError.underlyingError).isSameInstanceAs(underlyingError)
        assertThat(samsungPayError.userMessage)
            .isEqualTo("Samsung Pay couldn't be used. Please choose another payment method or try again.")
        assertThat(samsungPayError.developerMessage).contains("Samsung Pay failed")
        assertThat(samsungPayError.developerMessage).contains("Code: samsung_pay_operation_failed")
        assertThat(samsungPayError.developerMessage).contains("operation: collect_payment_method")
    }

    @Test
    fun `Samsung Pay PaymentMethod API failure preserves rich API error`() = runTest {
        val backendError = APIException(
            stripeError = StripeError(
                message = "Token creation failed",
                code = "token_creation_failed",
            ),
        )
        whenever(
            cryptoApiRepository.createSamsungPayPaymentMethod(
                paymentCredential = "credential",
                platformPublishableKey = "pk_platform_123",
            ),
        ).thenReturn(Result.failure(backendError))

        val result = interactor.handleSamsungPayPaymentResult(
            SamsungPayResult.Completed("credential", kycInfo = null),
            platformPublishableKey = "pk_platform_123",
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Failed::class.java)
        val error = (result as OnrampCollectPaymentMethodResult.Failed).error
        assertThat(error).isInstanceOf(UncategorizedException::class.java)
        assertThat((error as UncategorizedException).underlyingError).isSameInstanceAs(backendError)
    }

    @Test
    fun `Samsung Pay unsupported availability returns rich error`() {
        val result = interactor.handleSamsungPayAvailability(SamsungPayStatus.NotSupported)

        assertThat(result).isInstanceOf(SamsungPayAvailabilityResult.Unavailable::class.java)
        val error = (result as SamsungPayAvailabilityResult.Unavailable).error
        assertThat(error.reason).isEqualTo(SamsungPayException.Reason.NotSupported)
        assertThat(error.code).isEqualTo("samsung_pay_not_supported")
        assertThat(error.underlyingError).isNull()
    }

    @Test
    fun `Samsung Pay ready availability returns available`() {
        val result = interactor.handleSamsungPayAvailability(SamsungPayStatus.Ready)

        assertThat(result).isInstanceOf(SamsungPayAvailabilityResult.Available::class.java)
    }

    @Test
    fun `Samsung Pay analytics use the active Elements session`() {
        val event = OnrampAnalyticsEvent.SamsungPayInitialized

        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.trackAnalyticsEvent(event)

        testAnalyticsService.assertContainsEvent(event)
    }

    @Test
    fun testLogOutIsSuccessful() = runTest {
        val mockLogOutSuccess = mock<LinkController.LogOutResult.Success>()
        whenever(linkController.logOut()).thenReturn(mockLogOutSuccess)

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.logOut()
        assert(result is OnrampLogOutResult.Completed)

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.LinkLogout)
    }

    @Test
    fun testHandleAuthorizeResultConsented() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))
        val permissionsResult = CryptoCustomerResponse(id = "customer_123")
        whenever(cryptoApiRepository.createCryptoCustomer(any()))
            .thenReturn(Result.success(permissionsResult))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.handleAuthorizeResult(LinkController.AuthorizeResult.Consented)
        assert(result is OnrampAuthorizeResult.Consented)

        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.LinkAuthorizationCompleted(consented = true)
        )
    }

    @Test
    fun testHandleIdentityVerificationResultCompleted() {
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.handleIdentityVerificationResult(
            VerificationFlowResult.Completed
        )

        assert(result is OnrampVerifyIdentityResult.Completed)

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.IdentityVerificationCompleted)
    }

    @Test
    fun `Link collection exposes debit funding`() = assertLinkFunding("DEBIT", CardFunding.Debit)

    @Test
    fun `Link collection exposes credit funding`() = assertLinkFunding("CREDIT", CardFunding.Credit)

    @Test
    fun `Link collection preserves unknown funding`() = assertLinkFunding("UNKNOWN", CardFunding.Unknown)

    private fun assertLinkFunding(funding: String, expected: CardFunding) {
        val context = RuntimeEnvironment.getApplication()
        val preview = LinkController.PaymentMethodPreview.create(
            context, PaymentMethodPreviewDetails.Card(CardBrand.Visa, funding, "4242")
        )
        whenever(linkController.state(any())).thenReturn(
            MutableStateFlow(LinkController.State(selectedPaymentMethodPreview = preview))
        )
        val result = interactor.handlePresentPaymentMethodsResult(
            LinkController.PresentPaymentMethodsResult.Success, context
        ) as OnrampCollectPaymentMethodResult.Completed

        assertThat(result.displayData.cardFunding).isEqualTo(expected)
    }

    @Test
    fun testHandlePresentPaymentMethodsResultSuccess() {
        val context = RuntimeEnvironment.getApplication()
        val paymentMethodPreview = mockCardPaymentMethodPreview()

        val mockState = LinkController.State(
            internalLinkAccount = null,
            merchantLogoUrl = null,
            selectedPaymentMethodPreview = paymentMethodPreview,
            createdPaymentMethod = null
        )
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockState))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.handlePresentPaymentMethodsResult(
            LinkController.PresentPaymentMethodsResult.Success,
            context
        )
        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Completed::class.java)
        assertThat((result as OnrampCollectPaymentMethodResult.Completed).displayData.cardFunding).isNull()

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.CollectPaymentMethodCompleted(null))
    }

    @Test
    fun testHandlePresentPaymentMethodsResultMissingSelectedPaymentMethod() {
        val context = RuntimeEnvironment.getApplication()
        val mockState = LinkController.State(
            internalLinkAccount = null,
            merchantLogoUrl = null,
            selectedPaymentMethodPreview = null,
            createdPaymentMethod = null
        )
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockState))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.handlePresentPaymentMethodsResult(
            LinkController.PresentPaymentMethodsResult.Success,
            context
        )

        assertThat(result).isInstanceOf(OnrampCollectPaymentMethodResult.Failed::class.java)
        val failed = result as OnrampCollectPaymentMethodResult.Failed
        assertUnexpectedError<MissingPaymentMethodException>(failed.error)
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.CollectPaymentMethod,
                error = failed.error
            )
        )
    }

    @Test
    fun testCollectPaymentMethodFailureMapsError() = runTest {
        val underlyingError = IllegalStateException("Platform key unavailable")
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState())
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.collectPaymentMethodFailure(underlyingError)

        val error = assertUnexpectedError<IllegalStateException>(result.error)
        assertThat(error.underlyingError).isSameInstanceAs(underlyingError)
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.CollectPaymentMethod,
                error = error,
            )
        )
    }

    @Test
    fun testOnAuthorize() {
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        interactor.onAuthorize()

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.LinkAuthorizationStarted)
    }

    @Test
    fun `checkout results wait for an observer and are not replayed`() = runTest {
        interactor.onHandleNextActionCanceled()
        interactor.onHandleNextActionCanceled()

        interactor.checkoutResults.test {
            assertThat(awaitItem()).isInstanceOf(OnrampCheckoutResult.Canceled::class.java)
            assertThat(awaitItem()).isInstanceOf(OnrampCheckoutResult.Canceled::class.java)
            ensureAllEventsConsumed()
        }

        interactor.checkoutResults.test {
            expectNoEvents()
            interactor.onHandleNextActionCanceled()
            assertThat(awaitItem()).isInstanceOf(OnrampCheckoutResult.Canceled::class.java)
            ensureAllEventsConsumed()
        }
    }

    @Test
    fun `successful checkout emits a completed result`() = runTest {
        stubCheckoutRequiresNextAction()
        whenever(cryptoApiRepository.retrievePaymentIntent(any(), any())).thenReturn(
            Result.success(paymentIntentRequiringCard3ds().copy(status = StripeIntent.Status.Succeeded))
        )

        interactor.startCheckout("cos_test_session_id")

        interactor.checkoutResults.test {
            assertThat(awaitItem()).isInstanceOf(OnrampCheckoutResult.Completed::class.java)
            ensureAllEventsConsumed()
        }
    }

    @Test
    fun testOnHandleNextActionError() = runTest {
        val error = RuntimeException("Payment failed")
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        stubCheckoutRequiresNextAction()

        interactor.startCheckout("cos_test_session_id")

        interactor.onHandleNextActionError(error)

        val completedStatus = interactor.state.value.checkoutState?.status
        assertThat(completedStatus).isInstanceOf(CheckoutState.Status.Completed::class.java)
        val result = (completedStatus as CheckoutState.Status.Completed).result
        interactor.checkoutResults.test {
            assertThat(awaitItem()).isSameInstanceAs(result)
            ensureAllEventsConsumed()
        }
        assertThat(result).isInstanceOf(OnrampCheckoutResult.Failed::class.java)
        val unexpectedError = assertUnexpectedError<RuntimeException>(
            (result as OnrampCheckoutResult.Failed).error
        )
        assertThat(unexpectedError.underlyingError).isSameInstanceAs(error)

        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.PerformCheckout,
                error = unexpectedError
            )
        )

        interactor.startCheckout("cos_retry_session_id")

        verify(cryptoApiRepository).getOnrampSession(
            sessionId = "cos_retry_session_id",
            sessionClientSecret = "test_secret"
        )
    }

    @Test
    fun testOnHandleNextActionCanceled() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        stubCheckoutRequiresNextAction()

        interactor.startCheckout("cos_test_session_id")

        interactor.onHandleNextActionCanceled()

        val completedStatus = interactor.state.value.checkoutState?.status
        assertThat(completedStatus).isInstanceOf(CheckoutState.Status.Completed::class.java)
        val result = (completedStatus as CheckoutState.Status.Completed).result
        interactor.checkoutResults.test {
            assertThat(awaitItem()).isSameInstanceAs(result)
            ensureAllEventsConsumed()
        }
        assertThat(result).isInstanceOf(OnrampCheckoutResult.Canceled::class.java)

        interactor.startCheckout("cos_retry_session_id")

        verify(cryptoApiRepository).getOnrampSession(
            sessionId = "cos_retry_session_id",
            sessionClientSecret = "test_secret"
        )
    }

    @Test
    fun markNextActionLaunched_returnsFalseForDuplicateRequiresNextAction() {
        val status = CheckoutState.Status.RequiresNextAction(
            onrampSessionId = "cos_test_session_id",
            paymentIntent = paymentIntentRequiringCard3ds(),
            platformKey = "pk_platform_123"
        )

        assertThat(interactor.markNextActionLaunched(status)).isTrue()
        assertThat(interactor.markNextActionLaunched(status)).isFalse()

        interactor.onHandleNextActionCanceled()

        assertThat(interactor.markNextActionLaunched(status)).isTrue()
    }

    @Test
    fun markNextActionLaunched_returnsFalseAfterInteractorRecreation() {
        val status = CheckoutState.Status.RequiresNextAction(
            onrampSessionId = "cos_test_session_id",
            paymentIntent = paymentIntentRequiringCard3ds(),
            platformKey = "pk_platform_123"
        )

        assertThat(interactor.markNextActionLaunched(status)).isTrue()

        val recreatedInteractor = createInteractor(
            cryptoApiRepository = cryptoApiRepository,
            savedStateHandle = savedStateHandle
        )

        assertThat(recreatedInteractor.markNextActionLaunched(status)).isFalse()
    }

    @Test
    fun markNextActionLaunched_returnsTrueForDifferentNextActionPayloadSameType() {
        val firstStatus = CheckoutState.Status.RequiresNextAction(
            onrampSessionId = "cos_test_session_id",
            paymentIntent = paymentIntentRequiringCard3ds(transactionId = "txn_123"),
            platformKey = "pk_platform_123"
        )
        val secondStatus = CheckoutState.Status.RequiresNextAction(
            onrampSessionId = "cos_test_session_id",
            paymentIntent = paymentIntentRequiringCard3ds(transactionId = "txn_456"),
            platformKey = "pk_platform_123"
        )

        assertThat(interactor.markNextActionLaunched(firstStatus)).isTrue()
        assertThat(interactor.markNextActionLaunched(secondStatus)).isTrue()
    }

    @Test
    fun startCheckout_clearsPreviouslyLaunchedNextActionForSameSession() = runTest {
        val status = CheckoutState.Status.RequiresNextAction(
            onrampSessionId = "cos_test_session_id",
            paymentIntent = paymentIntentRequiringCard3ds(),
            platformKey = "pk_platform_123"
        )

        assertThat(interactor.markNextActionLaunched(status)).isTrue()

        stubCheckoutRequiresNextAction()
        interactor.startCheckout("cos_test_session_id")

        assertThat(interactor.markNextActionLaunched(status)).isTrue()
    }

    @Test
    fun startCheckout_withoutCustomer_failsBeforeFetchingPlatformSettings() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        interactor.startCheckout("cos_test_session_id")

        assertCheckoutFailedWithMissingCustomer()
        verify(cryptoApiRepository, never()).getPlatformSettings(anyOrNull(), anyOrNull())
        verify(cryptoApiRepository, never()).getOnrampSession(any(), any())
    }

    @Test
    fun startCheckout_withoutCustomer_failsWithCachedPreAuthPlatformKey() = runTest {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState())
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(cryptoApiRepository.getPlatformSettings(null, null))
            .thenReturn(Result.success(GetPlatformSettingsResponse("pk_pre_auth")))
        assertThat(interactor.getOrFetchPlatformKey().getOrThrow()).isEqualTo("pk_pre_auth")

        interactor.startCheckout("cos_test_session_id")

        assertCheckoutFailedWithMissingCustomer()
        verify(cryptoApiRepository).getPlatformSettings(null, null)
        verify(cryptoApiRepository, never()).getOnrampSession(any(), any())
    }

    @Test
    fun continueCheckout_afterLogout_failsBeforeFetchingPlatformSettings() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        stubCheckoutRequiresNextAction()
        interactor.startCheckout("cos_test_session_id")
        assertThat(interactor.state.value.checkoutState?.status)
            .isInstanceOf(CheckoutState.Status.RequiresNextAction::class.java)
        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isTrue()
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        assertThat(interactor.state.value.cryptoCustomerId).isNull()

        interactor.continueCheckout()

        val status = interactor.state.value.checkoutState?.status as CheckoutState.Status.Completed
        assertThat(status.result).isInstanceOf(OnrampCheckoutResult.Failed::class.java)
        assertThat(interactor.state.value.cryptoCustomerId).isNull()
        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isFalse()
        verify(cryptoApiRepository).getPlatformSettings(anyOrNull(), anyOrNull())
        verify(cryptoApiRepository).getOnrampSession(any(), any())
    }

    private fun assertCheckoutFailedWithMissingCustomer() {
        assertThat(interactor.state.value.cryptoCustomerId).isNull()
        val status = interactor.state.value.checkoutState?.status
        assertThat(status).isInstanceOf(CheckoutState.Status.Completed::class.java)
        val result = (status as CheckoutState.Status.Completed).result
        assertThat(result).isInstanceOf(OnrampCheckoutResult.Failed::class.java)
        val error = (result as OnrampCheckoutResult.Failed).error
        assertUnexpectedError<MissingCryptoCustomerException>(error)
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.PerformCheckout,
                error = error
            )
        )
        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isFalse()
    }

    @Test
    @Suppress("RestrictedApi")
    fun `pending checkout survives reopening and process restoration`() = runTest {
        OnrampComponentHolder.reset()
        try {
            val application = RuntimeEnvironment.getApplication()
            val original = OnrampComponentHolder.getOrCreate(application, SavedStateHandle())
            val reopenedHost = SavedStateHandle()
            val reopened = OnrampComponentHolder.getOrCreate(application, reopenedHost)
            assertThat(reopened).isSameInstanceAs(original)

            stubCheckoutRequiresNextAction()
            val reopenedInteractor = createInteractor(
                cryptoApiRepository = cryptoApiRepository,
                savedStateHandle = reopened.savedStateHandle,
            )
            reopenedInteractor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))
            reopenedInteractor.startCheckout("cos_test_session_id")
            val pending = reopenedInteractor.state.value.checkoutState?.status
            assertThat(pending).isInstanceOf(CheckoutState.Status.RequiresNextAction::class.java)
            assertThat((pending as CheckoutState.Status.RequiresNextAction).onrampSessionId)
                .isEqualTo("cos_test_session_id")

            // Round-trip the new host's saved state through a Parcel, including PendingCheckout.
            val parcel = Parcel.obtain()
            val restoredHost = try {
                parcel.writeBundle(reopenedHost.savedStateProvider().saveState())
                parcel.setDataPosition(0)
                SavedStateHandle.createHandle(parcel.readBundle(OnrampInteractor::class.java.classLoader), null)
            } finally {
                parcel.recycle()
            }
            OnrampComponentHolder.reset()
            val restored = OnrampComponentHolder.getOrCreate(application, restoredHost)
            val restoredInteractor = createInteractor(
                cryptoApiRepository = cryptoApiRepository,
                savedStateHandle = restored.savedStateHandle,
            )
            assertThat(restored).isNotSameInstanceAs(original)
            assertThat(restoredInteractor.state.value.cryptoCustomerId).isNull()
            assertThat(restoredInteractor.state.value.checkoutState).isNull()

            whenever(cryptoApiRepository.retrievePaymentIntent(any(), any())).thenReturn(
                Result.success(paymentIntentRequiringCard3ds().copy(status = StripeIntent.Status.Succeeded))
            )
            restoredInteractor.continueCheckout()

            assertThat(restoredInteractor.state.value.cryptoCustomerId).isEqualTo("cpt_123")
            val completed = restoredInteractor.state.value.checkoutState?.status
            assertThat(completed).isInstanceOf(CheckoutState.Status.Completed::class.java)
            assertThat((completed as CheckoutState.Status.Completed).result)
                .isInstanceOf(OnrampCheckoutResult.Completed::class.java)
            verify(cryptoApiRepository, times(2)).getOnrampSession(
                sessionId = "cos_test_session_id",
                sessionClientSecret = "test_secret",
            )
            assertThat(restored.savedStateHandle.contains("onramp_pending_checkout")).isFalse()
        } finally {
            OnrampComponentHolder.reset()
        }
    }

    @Test
    fun continueCheckout_recoversPendingCheckoutAfterInteractorRecreation() = runTest {
        stubCheckoutRequiresNextAction()
        interactor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))
        interactor.startCheckout("cos_test_session_id")

        val recoveredRepository: CryptoApiRepository = mock()
        val recreatedInteractor = createInteractor(
            cryptoApiRepository = recoveredRepository,
            savedStateHandle = savedStateHandle
        )

        val mockPlatformSettings = mock<GetPlatformSettingsResponse>()
        doReturn("pk_platform_123").whenever(mockPlatformSettings).publishableKey
        whenever(
            recoveredRepository.getPlatformSettings(
                cryptoCustomerId = eq("cpt_123"),
                countryHint = anyOrNull()
            )
        ).thenReturn(Result.success(mockPlatformSettings))
        whenever(
            recoveredRepository.getOnrampSession(
                sessionId = "cos_test_session_id",
                sessionClientSecret = "test_secret"
            )
        ).thenReturn(
            Result.success(
                GetOnrampSessionResponse(
                    id = "cos_test_session_id",
                    clientSecret = "test_secret",
                    paymentIntentClientSecret = "pi_test_secret"
                )
            )
        )
        whenever(
            recoveredRepository.retrievePaymentIntent(
                clientSecret = "pi_test_secret",
                publishableKey = "pk_platform_123"
            )
        ).thenReturn(Result.success(paymentIntentRequiringCard3ds()))

        recreatedInteractor.continueCheckout()

        assertThat(recreatedInteractor.state.value.cryptoCustomerId).isEqualTo("cpt_123")
        val checkoutStatus = recreatedInteractor.state.value.checkoutState?.status
        assertThat(checkoutStatus).isInstanceOf(CheckoutState.Status.RequiresNextAction::class.java)
        verify(recoveredRepository).getOnrampSession(
            sessionId = "cos_test_session_id",
            sessionClientSecret = "test_secret"
        )
    }

    @Test
    fun continueCheckout_withoutPendingSession_returnsFailedAndTracksError() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        interactor.continueCheckout()

        val checkoutStatus = interactor.state.value.checkoutState?.status
        assertThat(checkoutStatus).isInstanceOf(CheckoutState.Status.Completed::class.java)
        val result = (checkoutStatus as CheckoutState.Status.Completed).result
        interactor.checkoutResults.test {
            assertThat(awaitItem()).isSameInstanceAs(result)
            ensureAllEventsConsumed()
        }
        assertThat(result).isInstanceOf(OnrampCheckoutResult.Failed::class.java)
        val error = (result as OnrampCheckoutResult.Failed).error
        assertUnexpectedError<PaymentFailedException>(error)
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.PerformCheckout,
                error = error
            )
        )
    }

    @Test
    fun startCheckout_requiresPaymentMethod_returnsFailedAndTracksError() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))

        val mockPlatformSettings = mock<GetPlatformSettingsResponse>()
        doReturn("pk_platform_123").whenever(mockPlatformSettings).publishableKey
        whenever(
            cryptoApiRepository.getPlatformSettings(
                cryptoCustomerId = eq("cpt_123"),
                countryHint = anyOrNull()
            )
        ).thenReturn(Result.success(mockPlatformSettings))
        whenever(
            cryptoApiRepository.getOnrampSession(
                sessionId = "cos_test_session_id",
                sessionClientSecret = "test_secret"
            )
        ).thenReturn(
            Result.success(
                GetOnrampSessionResponse(
                    id = "cos_test_session_id",
                    clientSecret = "test_secret",
                    paymentIntentClientSecret = "pi_test_secret"
                )
            )
        )
        whenever(
            cryptoApiRepository.retrievePaymentIntent(
                clientSecret = "pi_test_secret",
                publishableKey = "pk_platform_123"
            )
        ).thenReturn(
            Result.success(
                paymentIntent(status = StripeIntent.Status.RequiresPaymentMethod)
            )
        )

        interactor.startCheckout("cos_test_session_id")

        val checkoutStatus = interactor.state.value.checkoutState?.status
        assertThat(checkoutStatus).isInstanceOf(CheckoutState.Status.Completed::class.java)
        val result = (checkoutStatus as CheckoutState.Status.Completed).result
        interactor.checkoutResults.test {
            assertThat(awaitItem()).isSameInstanceAs(result)
            ensureAllEventsConsumed()
        }
        assertThat(result).isInstanceOf(OnrampCheckoutResult.Failed::class.java)
        val error = (result as OnrampCheckoutResult.Failed).error
        assertUnexpectedError<PaymentFailedException>(error)
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.PerformCheckout,
                error = error
            )
        )
    }

    @Test
    fun testAttachKycInfoFailsMissingSecret() = runTest {
        whenever(
            linkController.state(any())
        ).thenReturn(
            MutableStateFlow(mockLinkStateWithAccount(mockLinkAccountWithoutSecret()))
        )

        val kycInfo = KycInfo(
            firstName = "A",
            lastName = "B",
            idNumber = "111-22-3333",
            dateOfBirth = DateOfBirth(1, 1, 1990),
            address = PaymentSheet.Address(city = "City")
        )

        val result = interactor.attachKycInfo(kycInfo)

        assertThat(result).isInstanceOf(OnrampAttachKycInfoResult.Failed::class.java)
        val failed = result as OnrampAttachKycInfoResult.Failed
        assertUnexpectedError<MissingConsumerSecretException>(failed.error)
    }

    @Test
    fun testRegisterWalletAddressFailsMissingSecret() = runTest {
        whenever(
            linkController.state(any())
        ).thenReturn(
            MutableStateFlow(mockLinkStateWithAccount(mockLinkAccountWithoutSecret()))
        )

        val result = interactor.registerWalletAddress(
            walletAddress = "0xabc",
            network = CryptoNetwork.Bitcoin
        )

        assertThat(result).isInstanceOf(OnrampRegisterWalletAddressResult.Failed::class.java)
        val failed = result as OnrampRegisterWalletAddressResult.Failed
        assertUnexpectedError<MissingConsumerSecretException>(failed.error)
    }

    @Test
    fun testGetWalletOwnershipChallengeFailsMissingSecret() = runTest {
        whenever(
            linkController.state(any())
        ).thenReturn(
            MutableStateFlow(mockLinkStateWithAccount(mockLinkAccountWithoutSecret()))
        )

        val result = interactor.getWalletOwnershipChallenge(
            walletAddress = "0xabc",
            network = CryptoNetwork.Ethereum
        )

        assertThat(result).isInstanceOf(OnrampGetWalletOwnershipChallengeResult.Failed::class.java)
        val failed = result as OnrampGetWalletOwnershipChallengeResult.Failed
        assertUnexpectedError<MissingConsumerSecretException>(failed.error)
    }

    @Test
    fun testSubmitWalletOwnershipSignatureFailsMissingSecret() = runTest {
        whenever(
            linkController.state(any())
        ).thenReturn(
            MutableStateFlow(mockLinkStateWithAccount(mockLinkAccountWithoutSecret()))
        )

        val result = interactor.submitWalletOwnershipSignature(
            challengeId = "woc_123",
            signature = "0xsignature"
        )

        assertThat(result).isInstanceOf(OnrampSubmitWalletOwnershipSignatureResult.Failed::class.java)
        val failed = result as OnrampSubmitWalletOwnershipSignatureResult.Failed
        assertUnexpectedError<MissingConsumerSecretException>(failed.error)
    }

    @Test
    fun testStartKycVerificationIsSuccessful() = runTest {
        whenever(linkController.state(any())).thenReturn(MutableStateFlow(mockLinkStateWithAccount()))

        val response = KycRetrieveResponse(
            firstName = "Test",
            lastName = "User",
            idNumberLastFour = "7777",
            idType = "SOCIAL_SECURITY_NUMBER",
            dateOfBirth = DateOfBirth(1, 1, 1990),
            address = PaymentSheet.Address(city = "City")
        )

        whenever(
            cryptoApiRepository.retrieveKycInfo(
                consumerSessionClientSecret = any()
            )
        ).thenReturn(Result.success(response))

        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.startKycVerification(null)
        assert(result is OnrampStartKycVerificationResult.Completed)

        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.KycVerificationStarted)
    }

    @Test
    fun testHandleVerifyKycResultConfirmedSuccess() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val refreshInfo = RefreshKycInfo(
            firstName = "Jane",
            lastName = "Doe",
            idNumberLastFour = "9999",
            idType = "SOCIAL_SECURITY_NUMBER",
            dateOfBirth = DateOfBirth(2, 2, 1980),
            address = PaymentSheet.Address(city = "Tampa")
        )
        whenever(
            cryptoApiRepository.refreshKycData(
                kycInfo = any(),
                consumerSessionClientSecret = any()
            )
        ).thenReturn(Result.success(Unit))

        val result = interactor.handleVerifyKycResult(
            VerifyKycActivityResult(
                KycRefreshScreenAction.Confirm(info = refreshInfo)
            )
        )

        assertThat(result).isInstanceOf(OnrampVerifyKycInfoResult.Confirmed::class.java)
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.KycVerificationCompleted)
    }

    @Test
    fun testHandleVerifyKycResultConfirmedFailure() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val error = RuntimeException("refresh failed")
        whenever(
            cryptoApiRepository.refreshKycData(
                kycInfo = any(),
                consumerSessionClientSecret = any()
            )
        ).thenReturn(Result.failure(error))

        val refreshInfo = RefreshKycInfo(
            firstName = "Jane",
            lastName = "Doe",
            idNumberLastFour = "9999",
            idType = "SOCIAL_SECURITY_NUMBER",
            dateOfBirth = DateOfBirth(2, 2, 1980),
            address = PaymentSheet.Address(city = "Tampa")
        )

        val result = interactor.handleVerifyKycResult(
            VerifyKycActivityResult(
                KycRefreshScreenAction.Confirm(info = refreshInfo)
            )
        )

        assertThat(result).isInstanceOf(OnrampVerifyKycInfoResult.Failed::class.java)
        val failed = result as OnrampVerifyKycInfoResult.Failed
        val unexpectedError = assertUnexpectedError<RuntimeException>(failed.error)
        assertThat(unexpectedError.underlyingError).isSameInstanceAs(error)
    }

    @Test
    fun testHandleVerifyKycResultConfirmedMissingSecret() = runTest {
        whenever(
            linkController.state(any())
        ).thenReturn(
            MutableStateFlow(mockLinkStateWithAccount(mockLinkAccountWithoutSecret()))
        )

        val refreshInfo = RefreshKycInfo(
            firstName = "Jane",
            lastName = "Doe",
            idNumberLastFour = "9999",
            idType = "SOCIAL_SECURITY_NUMBER",
            dateOfBirth = DateOfBirth(2, 2, 1980),
            address = PaymentSheet.Address(city = "Tampa")
        )

        val result = interactor.handleVerifyKycResult(
            VerifyKycActivityResult(
                KycRefreshScreenAction.Confirm(info = refreshInfo)
            )
        )

        assertThat(result).isInstanceOf(OnrampVerifyKycInfoResult.Failed::class.java)
        val failed = result as OnrampVerifyKycInfoResult.Failed
        assertUnexpectedError<MissingConsumerSecretException>(failed.error)
    }

    @Test
    fun testConfirmUserAttestationSuccess() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(cryptoApiRepository.confirmUserAttestation(any()))
            .thenReturn(Result.success(Unit))

        val result = interactor.confirmUserAttestation()

        assertThat(result).isInstanceOf(OnrampUserAttestationResult.Confirmed::class.java)
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.UserAttestationCompleted)
    }

    @Test
    fun testConfirmTermsAndConditionsSuccess() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(cryptoApiRepository.confirmPartnerTerms(any(), any()))
            .thenReturn(Result.success(Unit))

        val result = interactor.confirmPartnerTerms(
            declarationId = "copt_decl_123",
            declarationType = PartnerDeclarationType.TransactionTerms,
        )

        assertThat(result).isInstanceOf(OnrampPartnerTermsResult.Accepted::class.java)
        verify(cryptoApiRepository).confirmPartnerTerms(any(), eq("copt_decl_123"))
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.TermsAndConditionsCompleted)
    }

    @Test
    fun testConfirmTermsAndConditionsFailsForUnverifiedLinkAccount() = runTest {
        val unverifiedAccount = mockLinkAccount(
            sessionState = LinkController.SessionState.NeedsVerification,
        )
        interactor.onLinkControllerState(mockLinkStateWithAccount(unverifiedAccount))

        val result = interactor.confirmPartnerTerms(
            declarationId = "copt_decl_123",
            declarationType = PartnerDeclarationType.TransactionTerms,
        )

        assertThat(result).isInstanceOf(OnrampPartnerTermsResult.Failed::class.java)
        val failed = result as OnrampPartnerTermsResult.Failed
        assertUnexpectedError<LinkAccountNotVerifiedException>(failed.error)
        verify(cryptoApiRepository, never()).confirmPartnerTerms(any(), any())
    }

    @Test
    fun testConfirmTermsOfServiceSuccess() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(cryptoApiRepository.confirmPartnerTerms(any(), any()))
            .thenReturn(Result.success(Unit))

        val result = interactor.confirmPartnerTerms(
            declarationId = "copt_decl_456",
            declarationType = PartnerDeclarationType.TermsOfService,
        )

        assertThat(result).isInstanceOf(OnrampPartnerTermsResult.Accepted::class.java)
        verify(cryptoApiRepository).confirmPartnerTerms(any(), eq("copt_decl_456"))
        testAnalyticsService.assertContainsEvent(OnrampAnalyticsEvent.TermsOfServiceCompleted)
    }

    @Test
    fun testCreateCryptoPaymentTokenFailsMissingCryptoCustomer() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        val result = interactor.createCryptoPaymentToken()

        assertThat(result).isInstanceOf(OnrampCreateCryptoPaymentTokenResult.Failed::class.java)
        val failed = result as OnrampCreateCryptoPaymentTokenResult.Failed
        assertUnexpectedError<MissingCryptoCustomerException>(failed.error)
    }

    private fun mockLinkStateWithAccount(
        account: LinkController.LinkAccount = mockLinkAccount()
    ): LinkController.State = LinkController.State(
        internalLinkAccount = account,
        merchantLogoUrl = null,
        selectedPaymentMethodPreview = null,
        createdPaymentMethod = null,
        elementsSessionId = "test-elements-session-id"
    )

    private inline fun <reified T : Throwable> assertUnexpectedError(error: Throwable?): UnexpectedException {
        assertThat(error).isInstanceOf(UnexpectedException::class.java)
        return (error as UnexpectedException).also {
            assertThat(it.underlyingError).isInstanceOf(T::class.java)
        }
    }

    private fun mockLinkStateWithSelectedPaymentPreview(
        account: LinkController.LinkAccount = mockLinkAccount()
    ): LinkController.State = LinkController.State(
        internalLinkAccount = account,
        merchantLogoUrl = null,
        selectedPaymentMethodPreview = mockCardPaymentMethodPreview(),
        createdPaymentMethod = null,
        elementsSessionId = "test-elements-session-id"
    )

    private fun mockCardPaymentMethodPreview(): LinkController.PaymentMethodPreview =
        LinkController.PaymentMethodPreview(
            imageLoader = {
                BitmapDrawable(
                    null,
                    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                )
            },
            label = "Visa",
            sublabel = "•••• 4242",
            type = LinkController.PaymentMethodType.Card,
            cardFunding = null,
        )

    private fun mockLinkAccount(
        consumerSessionClientSecret: String? = "secret_123",
        sessionState: LinkController.SessionState = LinkController.SessionState.LoggedIn,
    ): LinkController.LinkAccount = LinkController.LinkAccount(
        email = "test@email.com",
        redactedPhoneNumber = "***-***-1234",
        sessionState = sessionState,
        consumerSessionClientSecret = consumerSessionClientSecret,
        linkSessionKey = "lsk_123",
    )

    private fun mockLinkAccountWithoutSecret(): LinkController.LinkAccount = LinkController.LinkAccount(
        email = "test@email.com",
        redactedPhoneNumber = "***-***-1234",
        sessionState = LinkController.SessionState.LoggedIn,
        consumerSessionClientSecret = null,
        linkSessionKey = null,
    )

    private fun createConfigurationState(
        cryptoCustomerId: String? = null,
        countryHint: String? = null,
        additionalSdkVersions: List<SDKVersion> = emptyList(),
    ): OnrampConfiguration.State =
        OnrampConfiguration()
            .merchantDisplayName("merchant-display-name")
            .publishableKey("pk_test_12345")
            .appearance(LinkAppearance())
            .cryptoCustomerId(cryptoCustomerId)
            .countryHint(countryHint)
            .additionalSdkVersions(additionalSdkVersions)
            .build()

    private fun createInteractor(
        application: Application = createApplication(),
        cryptoApiRepository: CryptoApiRepository,
        savedStateHandle: SavedStateHandle,
    ): OnrampInteractor {
        return OnrampInteractor(
            application = application,
            linkController = linkController,
            cryptoApiRepository = cryptoApiRepository,
            analyticsServiceFactory = analyticsServiceFactory,
            errorLogger = errorLogger,
            checkoutHandler = OnrampSessionClientSecretProvider { "test_secret" },
            savedStateHandle = savedStateHandle
        )
    }

    private fun createApplication(
        defaultApiErrorUserMessage: String = "Something went wrong. Please try again later.",
        defaultAppAttestationUserMessage: String =
            "This app couldn't be verified due to an attestation error. Please try again later " +
                "or contact the developer if the issue persists.",
        appAttestationUnavailableUserMessage: String =
            "This app couldn't be verified. Contact the app developer for help.",
        walletNotFoundUserMessage: String =
            "This wallet couldn't be found. Please choose or add a wallet and try again.",
        unsupportedNetworkUserMessage: String =
            "This wallet network isn't supported. Please choose a different network.",
        invalidWalletOwnershipSignatureUserMessage: String =
            "We couldn't verify ownership of this wallet. Please try again.",
        walletOwnershipChallengeExpiredUserMessage: String =
            "This wallet verification request expired. Please try again.",
        invalidWalletOwnershipChallengeUserMessage: String =
            "This wallet verification request is invalid. Please try again.",
        samsungPayErrorUserMessage: String =
            "Samsung Pay couldn't be used. Please choose another payment method or try again.",
    ): Application {
        val runtimeApplication = RuntimeEnvironment.getApplication()

        return mock(defaultAnswer = delegatesTo(runtimeApplication)) {
            on { applicationContext } doReturn runtimeApplication
            on { packageName } doReturn runtimeApplication.packageName
            on { getString(R.string.stripe_onramp_platform_pay_account_changed) } doReturn
                "Please select your wallet payment method again."
            on { getString(R.string.stripe_onramp_default_api_error_user_message) } doReturn
                defaultApiErrorUserMessage
            on { getString(R.string.stripe_onramp_app_attestation_default_user_message) } doReturn
                defaultAppAttestationUserMessage
            on { getString(R.string.stripe_onramp_app_attestation_unavailable_user_message) } doReturn
                appAttestationUnavailableUserMessage
            on { getString(R.string.stripe_onramp_invalid_wallet_ownership_signature_user_message) } doReturn
                invalidWalletOwnershipSignatureUserMessage
            on { getString(R.string.stripe_onramp_wallet_ownership_challenge_expired_user_message) } doReturn
                walletOwnershipChallengeExpiredUserMessage
            on { getString(R.string.stripe_onramp_invalid_wallet_ownership_challenge_user_message) } doReturn
                invalidWalletOwnershipChallengeUserMessage
            on { getString(R.string.stripe_onramp_wallet_not_found_user_message) } doReturn
                walletNotFoundUserMessage
            on { getString(R.string.stripe_onramp_unsupported_network_user_message) } doReturn
                unsupportedNetworkUserMessage
            on { getString(R.string.stripe_onramp_samsung_pay_error_user_message) } doReturn
                samsungPayErrorUserMessage
        }
    }

    private fun sdkDebugDescription(developerMessage: String): String {
        val sdkLine = developerMessage.lines().single { it.startsWith("SDK: ") }
        assertThat(sdkLine).startsWith("SDK: stripe-android@")
        return sdkLine.removePrefix("SDK: ")
    }

    private fun assertAppAttestationUnavailableError(
        attestationError: AppAttestationUnavailableException,
        underlyingError: Throwable,
    ) {
        assertThat(attestationError.code).isEqualTo("app_attestation_unavailable")
        assertThat(attestationError.docUrl).isNull()
        assertThat(attestationError.userMessage)
            .isEqualTo("This app couldn't be verified. Contact the app developer for help.")
        assertThat(attestationError.message)
            .isEqualTo("This app couldn't be verified. Contact the app developer for help.")
        assertThat(attestationError.underlyingError).isSameInstanceAs(underlyingError)
        val sdkDebugDescription = sdkDebugDescription(attestationError.developerMessage)
        val developerMessageBody =
            "App attestation unavailable: this app isn't configured to use Stripe Crypto Onramp.\n\n" +
                "This usually means app attestation isn't enabled for this Stripe account, or " +
                "this app isn't registered as a trusted application. Use your Android package " +
                "name and contact Stripe to enable app attestation or register the app for this " +
                "account."
        val expectedDeveloperMessage = buildList {
            add(developerMessageBody)
            add("")
            add("Request Context:")
            add("  operation: configure")
            add("  app_id: ${RuntimeEnvironment.getApplication().packageName}")
            add("  mode: test")
            add("")
            add("Code: app_attestation_unavailable")
            add(
                "Next step: Confirm app attestation is enabled for this Stripe account and that " +
                    "this app's package name is registered as trusted, then call configure again."
            )
            add("SDK: $sdkDebugDescription")
        }.joinToString(separator = "\n")

        assertThat(attestationError.developerMessage)
            .isEqualTo(expectedDeveloperMessage)
    }

    private fun assertAppNotPlayRecognizedAttestationError(
        attestationError: AppAttestationException,
        backendError: APIException,
    ) {
        assertThat(backendError.stripeError?.extraFields?.get("user_message"))
            .isEqualTo("This app couldn't be verified. Install it from Google Play and try again.")
        assertThat(attestationError.userMessage)
            .isEqualTo(
                "This app couldn't be verified due to an attestation error. Please try again later " +
                    "or contact the developer if the issue persists."
            )
        assertThat(attestationError.message)
            .isEqualTo(
                "This app couldn't be verified due to an attestation error. Please try again later " +
                    "or contact the developer if the issue persists."
            )
        assertThat(backendError.stripeError?.extraFields?.get("reason"))
            .isEqualTo("app_not_play_recognized")
        assertThat(backendError.stripeError?.type).isEqualTo("api_error")
        assertThat(attestationError.code).isEqualTo("link_failed_to_attest_request")
        assertThat(attestationError.docUrl).isNull()
        assertThat(attestationError.underlyingError).isSameInstanceAs(backendError)
        val sdkDebugDescription = sdkDebugDescription(attestationError.developerMessage)
        assertThat(attestationError.developerMessage)
            .isEqualTo(
                """
                App attestation failed: this app is not recognized by Google Play.

                Request Context:
                  operation: register_wallet_address
                  app_id: ${RuntimeEnvironment.getApplication().packageName}
                  mode: test
                  reason: app_not_play_recognized
                  request_id: req_123
                  type: api_error

                Code: link_failed_to_attest_request
                Next step: Install the app from a Google Play testing or production track and retry the Onramp flow. Internal, closed, open testing, and production tracks are supported. Debug builds and sideloaded APKs will not pass this check.
                SDK: $sdkDebugDescription
                """.trimIndent()
            )
    }

    @Test
    fun newCheckoutAfterLogoutAndReauthentication() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        stubCheckoutRequiresNextAction()
        interactor.startCheckout("cos_old")
        assertThat(interactor.state.value.checkoutState?.status)
            .isInstanceOf(CheckoutState.Status.RequiresNextAction::class.java)
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        interactor.onLinkControllerState(LinkController.State())
        assertThat(interactor.state.value.cryptoCustomerId).isNull()

        interactor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        interactor.startCheckout("cos_new")

        verify(cryptoApiRepository).getOnrampSession(eq("cos_new"), any())
    }

    @Test
    fun logoutClearsPersistedCheckout() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        stubCheckoutRequiresNextAction()
        interactor.startCheckout("cos_old")
        val status = interactor.state.value.checkoutState?.status as CheckoutState.Status.RequiresNextAction
        assertThat(interactor.markNextActionLaunched(status)).isTrue()
        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isTrue()
        assertThat(savedStateHandle.contains("onramp_launched_next_action")).isTrue()
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())

        interactor.logOut()

        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isFalse()
        assertThat(savedStateHandle.contains("onramp_launched_next_action")).isFalse()
        assertThat(interactor.state.value.checkoutState).isNull()
    }

    @Test
    fun authorizationResponseAfterLogoutDoesNotRestoreCustomer() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        val response = CompletableDeferred<Result<CryptoCustomerResponse>>()
        whenever(cryptoApiRepository.createCryptoCustomer(any())).doSuspendableAnswer { response.await() }
        val authorization = async(start = CoroutineStart.UNDISPATCHED) {
            interactor.handleAuthorizeResult(LinkController.AuthorizeResult.Consented)
        }
        verify(cryptoApiRepository).createCryptoCustomer("secret_123")
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        interactor.onLinkControllerState(LinkController.State())
        assertThat(interactor.state.value.cryptoCustomerId).isNull()

        response.complete(Result.success(CryptoCustomerResponse("crc_old_customer")))
        val result = authorization.await()

        assertThat(interactor.state.value.cryptoCustomerId).isNull()
        assertThat(result).isInstanceOf(OnrampAuthorizeResult.Canceled::class.java)
    }

    @Test
    fun authorizationResponseAfterFailedLogoutStillCompletes() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        val response = CompletableDeferred<Result<CryptoCustomerResponse>>()
        whenever(cryptoApiRepository.createCryptoCustomer(any())).doSuspendableAnswer { response.await() }
        val authorization = async(start = CoroutineStart.UNDISPATCHED) {
            interactor.handleAuthorizeResult(LinkController.AuthorizeResult.Consented)
        }
        verify(cryptoApiRepository).createCryptoCustomer("secret_123")
        val logoutFailure = mock<LinkController.LogOutResult.Failed> {
            on { error } doReturn Exception("Logout failed")
        }
        whenever(linkController.logOut()).thenReturn(logoutFailure)
        assertThat(interactor.logOut()).isInstanceOf(OnrampLogOutResult.Failed::class.java)

        response.complete(Result.success(CryptoCustomerResponse("crc_current")))

        assertThat(authorization.await()).isInstanceOf(OnrampAuthorizeResult.Consented::class.java)
        assertThat(interactor.state.value.cryptoCustomerId).isEqualTo("crc_current")
    }

    @Test
    fun oldAuthorizationCannotReplaceNewCustomerAfterLogoutAndSignIn() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        val response = CompletableDeferred<Result<CryptoCustomerResponse>>()
        whenever(cryptoApiRepository.createCryptoCustomer(any())).doSuspendableAnswer { response.await() }
        val authorization = async(start = CoroutineStart.UNDISPATCHED) {
            interactor.handleAuthorizeResult(LinkController.AuthorizeResult.Consented)
        }
        verify(cryptoApiRepository).createCryptoCustomer("secret_123")
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_new"))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        response.complete(Result.success(CryptoCustomerResponse("crc_old")))

        assertThat(authorization.await()).isInstanceOf(OnrampAuthorizeResult.Canceled::class.java)
        assertThat(interactor.state.value.cryptoCustomerId).isEqualTo("crc_new")
    }

    @Test
    fun failedLogoutPreservesPendingCheckout() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        stubCheckoutRequiresNextAction()
        interactor.startCheckout("cos_old")
        val pending = interactor.state.value.checkoutState
        val logoutFailure = mock<LinkController.LogOutResult.Failed> {
            on { error } doReturn Exception("Logout failed")
        }
        whenever(linkController.logOut()).thenReturn(logoutFailure)

        assertThat(interactor.logOut()).isInstanceOf(OnrampLogOutResult.Failed::class.java)

        assertThat(interactor.state.value.checkoutState).isEqualTo(pending)
        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isTrue()
        whenever(cryptoApiRepository.retrievePaymentIntent(any(), any())).thenReturn(
            Result.success(paymentIntentRequiringCard3ds().copy(status = StripeIntent.Status.Succeeded))
        )
        interactor.continueCheckout()
        val completed = interactor.state.value.checkoutState?.status as CheckoutState.Status.Completed
        assertThat(completed.result).isInstanceOf(OnrampCheckoutResult.Completed::class.java)
    }

    @Test
    fun registrationCustomerResponseAfterLogoutDoesNotRestoreCustomer() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(linkController.registerConsumer(any(), any(), any(), any())).thenReturn(
            LinkController.RegisterConsumerResult.Success
        )
        val response = CompletableDeferred<Result<CryptoCustomerResponse>>()
        whenever(cryptoApiRepository.createCryptoCustomer(any())).doSuspendableAnswer { response.await() }
        val operation = async(start = CoroutineStart.UNDISPATCHED) {
            interactor.registerLinkUser(
                LinkUserInfo(email = "email", phone = "phone", country = "US", fullName = "Test User")
            )
        }
        verify(cryptoApiRepository).createCryptoCustomer("secret_123")
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        interactor.onLinkControllerState(LinkController.State())

        response.complete(Result.success(CryptoCustomerResponse("crc_old")))

        val failed = operation.await() as OnrampRegisterLinkUserResult.Failed
        val error = assertUnexpectedError<IllegalStateException>(failed.error)
        assertThat(error.userMessage).isNotEmpty()
        assertThat(error.underlyingError.message).isEqualTo("The Onramp session ended during the operation")
        assertThat(interactor.state.value.cryptoCustomerId).isNull()
    }

    @Test
    fun registrationLinkResponseAfterLogoutDoesNotCreateCustomerForNewSession() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        val response = CompletableDeferred<LinkController.RegisterConsumerResult>()
        whenever(linkController.registerConsumer(any(), any(), any(), any())).doSuspendableAnswer { response.await() }
        val operation = async(start = CoroutineStart.UNDISPATCHED) {
            interactor.registerLinkUser(
                LinkUserInfo(email = "email", phone = "phone", country = "US", fullName = "Test User")
            )
        }
        verify(linkController).registerConsumer(any(), any(), any(), any())
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_new"))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        response.complete(LinkController.RegisterConsumerResult.Success)

        val failed = operation.await() as OnrampRegisterLinkUserResult.Failed
        val error = assertUnexpectedError<IllegalStateException>(failed.error)
        assertThat(error.userMessage).isNotEmpty()
        assertThat(error.underlyingError.message).isEqualTo("The Onramp session ended during the operation")
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.RegisterLinkUser,
                error = failed.error,
            )
        )
        assertThat(interactor.state.value.cryptoCustomerId).isEqualTo("crc_new")
        verify(cryptoApiRepository, never()).createCryptoCustomer(any())
    }

    @Test
    fun tokenAuthenticationCustomerResponseAfterLogoutDoesNotRestoreCustomer() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        whenever(linkController.authenticateWithToken("auth_token")).thenReturn(
            LinkController.AuthenticateWithTokenResult.Success
        )
        val response = CompletableDeferred<Result<CryptoCustomerResponse>>()
        whenever(cryptoApiRepository.createCryptoCustomer(any())).doSuspendableAnswer { response.await() }
        val operation = async(start = CoroutineStart.UNDISPATCHED) {
            interactor.authenticateUserWithToken("auth_token")
        }
        verify(cryptoApiRepository).createCryptoCustomer("secret_123")
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        interactor.onLinkControllerState(LinkController.State())

        response.complete(Result.success(CryptoCustomerResponse("crc_old")))

        val failed = operation.await() as OnrampTokenAuthenticationResult.Failed
        val error = assertUnexpectedError<IllegalStateException>(failed.error)
        assertThat(error.userMessage).isNotEmpty()
        assertThat(error.underlyingError.message).isEqualTo("The Onramp session ended during the operation")
        assertThat(interactor.state.value.cryptoCustomerId).isNull()
    }

    @Test
    fun tokenAuthenticationLinkResponseAfterLogoutDoesNotCreateCustomerForNewSession() = runTest {
        interactor.onLinkControllerState(mockLinkStateWithAccount())
        val response = CompletableDeferred<LinkController.AuthenticateWithTokenResult>()
        whenever(linkController.authenticateWithToken("auth_token")).doSuspendableAnswer { response.await() }
        val operation = async(start = CoroutineStart.UNDISPATCHED) {
            interactor.authenticateUserWithToken("auth_token")
        }
        verify(linkController).authenticateWithToken("auth_token")
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_new"))
        interactor.onLinkControllerState(mockLinkStateWithAccount())

        response.complete(LinkController.AuthenticateWithTokenResult.Success)

        val failed = operation.await() as OnrampTokenAuthenticationResult.Failed
        val error = assertUnexpectedError<IllegalStateException>(failed.error)
        assertThat(error.userMessage).isNotEmpty()
        assertThat(error.underlyingError.message).isEqualTo("The Onramp session ended during the operation")
        testAnalyticsService.assertContainsEvent(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = OnrampAnalyticsEvent.ErrorOccurred.Operation.AuthenticateUserWithAuthToken,
                error = failed.error,
            )
        )
        assertThat(interactor.state.value.cryptoCustomerId).isEqualTo("crc_new")
        verify(cryptoApiRepository, never()).createCryptoCustomer(any())
    }

    @Test
    fun checkoutNextActionAfterLogoutIsIgnored() = runTest {
        stubCheckoutRequiresNextAction()
        val response = CompletableDeferred<Result<PaymentIntent>>()
        whenever(cryptoApiRepository.retrievePaymentIntent(any(), any())).doSuspendableAnswer { response.await() }
        val checkout = async(start = CoroutineStart.UNDISPATCHED) { interactor.startCheckout("cos_old") }
        verify(cryptoApiRepository).retrievePaymentIntent("pi_test_secret", "pk_platform_123")
        assertThat(interactor.state.value.checkoutState?.status)
            .isInstanceOf(CheckoutState.Status.Processing::class.java)
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()

        interactor.checkoutResults.test {
            response.complete(Result.success(paymentIntentRequiringCard3ds()))
            checkout.await()

            expectNoEvents()
        }
        assertThat(interactor.state.value.checkoutState).isNull()
        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isFalse()
    }

    @Test
    fun checkoutSuccessAfterLogoutDoesNotCompleteNewCheckout() = runTest {
        stubCheckoutRequiresNextAction()
        val response = CompletableDeferred<Result<PaymentIntent>>()
        whenever(cryptoApiRepository.retrievePaymentIntent(any(), any())).doSuspendableAnswer { response.await() }
        val checkout = async(start = CoroutineStart.UNDISPATCHED) { interactor.startCheckout("cos_old") }
        verify(cryptoApiRepository).retrievePaymentIntent("pi_test_secret", "pk_platform_123")
        assertThat(interactor.state.value.checkoutState?.status)
            .isInstanceOf(CheckoutState.Status.Processing::class.java)
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_new"))
        doReturn(Result.success(paymentIntentRequiringCard3ds()))
            .whenever(cryptoApiRepository).retrievePaymentIntent(any(), any())
        whenever(cryptoApiRepository.getPlatformSettings(anyOrNull(), anyOrNull())).thenReturn(
            Result.success(GetPlatformSettingsResponse("pk_new"))
        )
        interactor.startCheckout("cos_new")
        val newCheckout = interactor.state.value.checkoutState
        assertThat(newCheckout?.status).isInstanceOf(CheckoutState.Status.RequiresNextAction::class.java)
        val pendingCheckout = savedStateHandle.get<android.os.Parcelable>("onramp_pending_checkout")
        assertThat(pendingCheckout).isNotNull()

        interactor.checkoutResults.test {
            response.complete(
                Result.success(paymentIntentRequiringCard3ds().copy(status = StripeIntent.Status.Succeeded))
            )
            checkout.await()

            expectNoEvents()
        }
        assertThat(interactor.state.value.checkoutState).isSameInstanceAs(newCheckout)
        assertThat(savedStateHandle.get<android.os.Parcelable>("onramp_pending_checkout"))
            .isSameInstanceAs(pendingCheckout)
    }

    @Test
    fun checkoutFailureAfterLogoutDoesNotCompleteNewCheckout() = runTest {
        stubCheckoutRequiresNextAction()
        val response = CompletableDeferred<Result<PaymentIntent>>()
        whenever(cryptoApiRepository.retrievePaymentIntent(any(), any())).doSuspendableAnswer { response.await() }
        val checkout = async(start = CoroutineStart.UNDISPATCHED) { interactor.startCheckout("cos_old") }
        verify(cryptoApiRepository).retrievePaymentIntent("pi_test_secret", "pk_platform_123")
        assertThat(interactor.state.value.checkoutState?.status)
            .isInstanceOf(CheckoutState.Status.Processing::class.java)
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()
        interactor.configure(createConfigurationState(cryptoCustomerId = "crc_new"))
        doReturn(Result.success(paymentIntentRequiringCard3ds()))
            .whenever(cryptoApiRepository).retrievePaymentIntent(any(), any())
        whenever(cryptoApiRepository.getPlatformSettings(anyOrNull(), anyOrNull())).thenReturn(
            Result.success(GetPlatformSettingsResponse("pk_new"))
        )
        interactor.startCheckout("cos_new")
        val newCheckout = interactor.state.value.checkoutState
        assertThat(newCheckout?.status).isInstanceOf(CheckoutState.Status.RequiresNextAction::class.java)
        val pendingCheckout = savedStateHandle.get<android.os.Parcelable>("onramp_pending_checkout")
        assertThat(pendingCheckout).isNotNull()

        interactor.checkoutResults.test {
            response.complete(Result.failure(Exception("Old checkout failed")))
            checkout.await()

            expectNoEvents()
        }
        assertThat(interactor.state.value.checkoutState).isSameInstanceAs(newCheckout)
        assertThat(savedStateHandle.get<android.os.Parcelable>("onramp_pending_checkout"))
            .isSameInstanceAs(pendingCheckout)
    }

    @Test
    fun platformKeyResponseAfterLogoutDoesNotRestoreCacheOrContinueCheckout() = runTest {
        stubCheckoutRequiresNextAction()
        val response = CompletableDeferred<Result<GetPlatformSettingsResponse>>()
        whenever(cryptoApiRepository.getPlatformSettings(anyOrNull(), anyOrNull()))
            .doSuspendableAnswer { response.await() }
        val checkout = async(start = CoroutineStart.UNDISPATCHED) { interactor.startCheckout("cos_old") }
        verify(cryptoApiRepository).getPlatformSettings(eq("cpt_123"), anyOrNull())
        whenever(linkController.logOut()).thenReturn(mock<LinkController.LogOutResult.Success>())
        interactor.logOut()

        interactor.checkoutResults.test {
            response.complete(Result.success(GetPlatformSettingsResponse("pk_old")))
            checkout.await()

            expectNoEvents()
        }
        assertThat(interactor.state.value.platformKeyCache).isNull()
        assertThat(interactor.state.value.checkoutState).isNull()
        verify(cryptoApiRepository, never()).getOnrampSession(any(), any())
    }

    @Test
    fun checkoutResponseAfterFailedLogoutStillCompletes() = runTest {
        stubCheckoutRequiresNextAction()
        val response = CompletableDeferred<Result<PaymentIntent>>()
        whenever(cryptoApiRepository.retrievePaymentIntent(any(), any())).doSuspendableAnswer { response.await() }
        val checkout = async(start = CoroutineStart.UNDISPATCHED) { interactor.startCheckout("cos_old") }
        verify(cryptoApiRepository).retrievePaymentIntent("pi_test_secret", "pk_platform_123")
        val logoutFailure = mock<LinkController.LogOutResult.Failed> {
            on { error } doReturn Exception("Logout failed")
        }
        whenever(linkController.logOut()).thenReturn(logoutFailure)
        assertThat(interactor.logOut()).isInstanceOf(OnrampLogOutResult.Failed::class.java)

        interactor.checkoutResults.test {
            response.complete(
                Result.success(paymentIntentRequiringCard3ds().copy(status = StripeIntent.Status.Succeeded))
            )
            checkout.await()

            assertThat(awaitItem()).isInstanceOf(OnrampCheckoutResult.Completed::class.java)
        }
        assertThat(savedStateHandle.contains("onramp_pending_checkout")).isFalse()
    }

    private suspend fun stubCheckoutRequiresNextAction() {
        whenever(linkController.configure(any())).thenReturn(Result.success(Unit))
        interactor.configure(createConfigurationState(cryptoCustomerId = "cpt_123"))

        val mockPlatformSettings = mock<GetPlatformSettingsResponse>()
        doReturn("pk_platform_123").whenever(mockPlatformSettings).publishableKey
        whenever(
            cryptoApiRepository.getPlatformSettings(
                cryptoCustomerId = eq("cpt_123"),
                countryHint = anyOrNull()
            )
        ).thenReturn(Result.success(mockPlatformSettings))

        whenever(
            cryptoApiRepository.getOnrampSession(
                sessionId = any(),
                sessionClientSecret = any()
            )
        ).thenReturn(
            Result.success(
                GetOnrampSessionResponse(
                    id = "cos_test_session_id",
                    clientSecret = "test_secret",
                    paymentIntentClientSecret = "pi_test_secret"
                )
            )
        )

        whenever(
            cryptoApiRepository.retrievePaymentIntent(
                clientSecret = "pi_test_secret",
                publishableKey = "pk_platform_123"
            )
        ).thenReturn(
            Result.success(paymentIntentRequiringCard3ds())
        )
    }

    private fun paymentIntentRequiringCard3ds(
        transactionId: String = "txn_123"
    ): PaymentIntent {
        return paymentIntent(
            status = StripeIntent.Status.RequiresAction,
            nextActionData = StripeIntent.NextActionData.SdkData.Use3DS2(
                source = "src_123",
                serverName = "server_name",
                transactionId = transactionId,
                serverEncryption = StripeIntent.NextActionData.SdkData.Use3DS2.DirectoryServerEncryption(
                    directoryServerId = "dir_server_123",
                    dsCertificateData = "cert_data",
                    rootCertsData = listOf("root_cert"),
                    keyId = "key_123"
                ),
                threeDS2IntentId = null,
                publishableKey = "pk_platform_123"
            )
        )
    }
}
