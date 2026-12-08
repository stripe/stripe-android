package com.stripe.android.crypto.onramp.example.model

import android.os.Parcel
import android.os.Parcelable
import com.stripe.android.crypto.onramp.example.network.CustomerWallet
import com.stripe.android.crypto.onramp.example.network.OnrampSessionResponse
import com.stripe.android.crypto.onramp.example.network.SettlementSpeed
import com.stripe.android.crypto.onramp.model.CryptoNetwork
import com.stripe.android.crypto.onramp.model.PaymentMethodDisplayData
import com.stripe.android.paymentsheet.PaymentSheet
import kotlinx.parcelize.Parceler
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.TypeParceler

internal const val KEY_UI_STATE = "onramp_ui_state"

@Parcelize
internal data class OnrampUiState(
    val walletEmail: String?,
    val walletPhone: String?,
    val walletCountry: String?,
    val walletFullName: String?,
    val walletRawPhone: String?,
    val screen: Screen = Screen.Loading,
    val email: String = "",
    val linkAuthIntentId: String? = null,
    // The backend flow token for completing linkAuthIntentId after the user consents.
    val linkAuthFlowToken: String? = null,
    val consentedLinkAuthIntentIds: List<String> = emptyList(),
    @TypeParceler<PaymentMethodDisplayData?, NullPaymentMethodDisplayDataParceler>
    val selectedPaymentData: PaymentMethodDisplayData? = null,
    val cryptoPaymentToken: String? = null,
    val walletAddress: String? = null,
    val network: CryptoNetwork? = null,
    val wallets: List<CustomerWallet> = emptyList(),
    val isWalletsLoading: Boolean = false,
    val walletOwnershipChallengeId: String? = null,
    val walletOwnershipChallengeMessage: String? = null,
    val walletOwnershipChallengeExpiresAt: String? = null,
    val walletOwnershipSignatureInput: String = "",
    val walletOwnershipVerified: Boolean? = null,
    // The backend session, available once the user has authorized with Link.
    val sessionToken: String? = null,
    val cryptoCustomerId: String? = null,
    val linkSsoEnabled: Boolean = false,
    @TypeParceler<OnrampSessionResponse?, NullOnrampSessionResponseParceler>
    val onrampSession: OnrampSessionResponse? = null,
    val loadingMessage: String? = null,
    val settlementSpeed: SettlementSpeed = SettlementSpeed.INSTANT,
    val sourceCurrency: SourceCurrency = SourceCurrency.USD,
    val googlePayIsReady: Boolean = false,
    val samsungPayIsReady: Boolean = false,
    val kycResidence: KycResidence,
    val kycFirstName: String = "",
    val kycLastName: String = "",
    val kycBirthCountry: String = "",
    val kycBirthCity: String = "",
    val kycNationalities: String = "",
    val kycAddress: PaymentSheet.Address = PaymentSheet.Address(country = "US"),
    val identifierInputs: List<IdentifierInputEntry> = listOf(IdentifierInputEntry()),
    val missingIdentifiersSummary: String? = null,
    val submitIdentifiersSummary: String? = null,
) : Parcelable

@Parcelize
internal data class IdentifierInputEntry(
    val type: String = "",
    val value: String = "",
) : Parcelable

internal enum class Screen {
    SeamlessSignIn,
    LoginSignup,
    Loading,
    Registration,
    Authentication,
    AuthenticatedOperations,
}

internal enum class SourceCurrency(
    val value: String,
    val displayName: String,
) {
    USD(value = "usd", displayName = "$ USD"),
    EUR(value = "eur", displayName = "€ EUR"),
    CAD(value = "cad", displayName = "CAD"),
    COP(value = "cop", displayName = "COP"),
    PHP(value = "php", displayName = "PHP"),
}

private object NullPaymentMethodDisplayDataParceler : Parceler<PaymentMethodDisplayData?> {
    override fun create(parcel: Parcel): PaymentMethodDisplayData? = null

    override fun PaymentMethodDisplayData?.write(parcel: Parcel, flags: Int) {
        // No-op: this example only persists the presence of a selected payment method.
    }
}

private object NullOnrampSessionResponseParceler : Parceler<OnrampSessionResponse?> {
    override fun create(parcel: Parcel): OnrampSessionResponse? = null

    override fun OnrampSessionResponse?.write(parcel: Parcel, flags: Int) {
        // No-op: this example only persists the presence of a created session.
    }
}
