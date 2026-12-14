package com.stripe.android.crypto.onramp.example.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The Onramp session returned by the backend when creating a session and checking out.
 */
@Serializable
data class OnrampSessionResponse(
    val id: String,
    @SerialName("client_secret")
    val clientSecret: String,
    @SerialName("payment_method")
    val paymentMethod: String? = null,
    @SerialName("source_total_amount")
    val sourceTotalAmount: String? = null,
    val status: String? = null,
    @SerialName("transaction_details")
    val transactionDetails: CheckoutTransactionDetails,
)

@Serializable
data class CheckoutTransactionDetails(
    @SerialName("destination_currency")
    val destinationCurrency: String? = null,
    @SerialName("destination_exchange_amount")
    val destinationExchangeAmount: String? = null,
    @SerialName("destination_network")
    val destinationNetwork: String? = null,
    val fees: CheckoutFees? = null,
    @SerialName("last_error")
    val lastError: String? = null,
    @SerialName("source_currency")
    val sourceCurrency: String? = null,
    @SerialName("source_exchange_amount")
    val sourceExchangeAmount: String? = null,
    @SerialName("wallet_address")
    val walletAddress: String? = null,
)

@Serializable
data class CheckoutFees(
    @SerialName("network_fee_amount")
    val networkFeeAmount: String? = null,
    @SerialName("transaction_fee_amount")
    val transactionFeeAmount: String? = null,
)
