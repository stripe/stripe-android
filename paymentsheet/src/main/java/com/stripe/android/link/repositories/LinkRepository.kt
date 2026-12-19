package com.stripe.android.link.repositories

import com.stripe.android.core.ApiConfiguration
import com.stripe.android.link.LinkPaymentDetails
import com.stripe.android.link.LinkPaymentMethod
import com.stripe.android.model.Address
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.model.ConsumerPaymentDetailsUpdateParams
import com.stripe.android.model.ConsumerSession
import com.stripe.android.model.ConsumerSessionLookup
import com.stripe.android.model.ConsumerSessionRefresh
import com.stripe.android.model.ConsumerSessionSignup
import com.stripe.android.model.ConsumerShippingAddresses
import com.stripe.android.model.ConsumerSignUpConsentAction
import com.stripe.android.model.EmailSource
import com.stripe.android.model.IncentiveEligibilitySession
import com.stripe.android.model.LinkAccountSession
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.SharePaymentDetails
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.VerificationType

/**
 * Interface for a repository that interacts with Link services.
 */
@SuppressWarnings("TooManyFunctions")
internal interface LinkRepository {

    /**
     * Check if the email already has a link account.
     *
     * @param customerId Optional customer ID to associate with the lookup. When provided, enables
     *                   retrieval of displayable payment details.
     */
    suspend fun lookupConsumer(
        email: String?,
        linkAuthIntentId: String?,
        sessionId: String,
        customerId: String?,
        supportedVerificationTypes: List<String>?,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSessionLookup>

    /**
     * Performs a lookup of a consumer session without triggering any
     * back end logging events. This is currently only being used by the
     * Link global holdback to look up consumers in the event Link is disabled.
     */
    suspend fun lookupConsumerWithoutBackendLoggingForExposure(
        email: String,
        sessionId: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSessionLookup>

    /**
     * Performs a consumer lookup with mobile attestation verification.
     *
     * @param customerId Optional customer ID to associate with the lookup. When provided, enables
     *                   retrieval of displayable payment details.
     */
    suspend fun mobileLookupConsumer(
        email: String?,
        emailSource: EmailSource?,
        linkAuthIntentId: String?,
        verificationToken: String,
        appId: String,
        sessionId: String,
        customerId: String?,
        supportedVerificationTypes: List<String>?,
        linkAuthTokenClientSecret: String?,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSessionLookup>

    /**
     * Refresh the mobile consumer session.
     */
    suspend fun refreshConsumer(
        appId: String,
        consumerSessionClientSecret: String,
        supportedVerificationTypes: List<String>?,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSessionRefresh>

    /**
     * Sign up for a new Link account.
     */
    suspend fun consumerSignUp(
        email: String,
        phone: String?,
        country: String?,
        countryInferringMethod: String,
        name: String?,
        consentAction: ConsumerSignUpConsentAction,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSessionSignup>

    suspend fun mobileSignUp(
        name: String?,
        email: String,
        phoneNumber: String?,
        country: String?,
        countryInferringMethod: String,
        consentAction: ConsumerSignUpConsentAction,
        amount: Long?,
        currency: String?,
        incentiveEligibilitySession: IncentiveEligibilitySession?,
        verificationToken: String,
        appId: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSessionSignup>

    /**
     * Create a new card payment method in the consumer account.
     */
    suspend fun createCardPaymentDetails(
        paymentMethodCreateParams: PaymentMethodCreateParams,
        userEmail: String,
        stripeIntent: StripeIntent,
        consumerSessionClientSecret: String,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): Result<LinkPaymentDetails.New>

    suspend fun createPaymentDetailsFromPaymentMethod(
        paymentMethod: PaymentMethod,
        userEmail: String,
        stripeIntent: StripeIntent,
        consumerSessionClientSecret: String,
        clientAttributionMetadata: ClientAttributionMetadata,
        customerEphemeralKey: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<LinkPaymentDetails.Saved>

    suspend fun createBankAccountPaymentDetails(
        bankAccountId: String,
        userEmail: String,
        consumerSessionClientSecret: String,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerPaymentDetails.PaymentDetails>

    suspend fun shareCardPaymentDetails(
        paymentMethodCreateParams: PaymentMethodCreateParams,
        id: String,
        consumerSessionClientSecret: String,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): Result<LinkPaymentDetails.Passthrough>

    suspend fun sharePaymentDetails(
        consumerSessionClientSecret: String,
        paymentDetailsId: String,
        expectedPaymentMethodType: String?,
        billingPhone: String?,
        billingName: String?,
        billingAddress: Address?,
        cvc: String?,
        allowRedisplay: String?,
        apiKey: String?,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): Result<SharePaymentDetails>

    suspend fun createPaymentMethod(
        consumerSessionClientSecret: String,
        paymentMethod: LinkPaymentMethod,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): Result<PaymentMethod>

    suspend fun logOut(
        consumerSessionClientSecret: String,
        consumerAccountPublishableKey: String?,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSession>

    /**
     * Start a verification of the given [type].
     *
     * @param accountPhoneNumber The E.164 phone number confirmed by the user, required by some
     * accounts before an email OTP can be sent.
     * @param emailAddress The email used to look up the consumer, which prevents email redaction.
     */
    suspend fun startVerification(
        consumerSessionClientSecret: String,
        type: VerificationType,
        accountPhoneNumber: String?,
        emailAddress: String?,
        isResendSmsCode: Boolean,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSession>

    /**
     * Confirm a verification code of the given [type].
     */
    suspend fun confirmVerification(
        verificationCode: String,
        consumerSessionClientSecret: String,
        type: VerificationType,
        consentGranted: Boolean?,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSession>

    /**
     * Update consent status for the signed in consumer.
     */
    suspend fun postConsentUpdate(
        consumerSessionClientSecret: String,
        consentGranted: Boolean,
        apiConfiguration: ApiConfiguration.State,
    ): Result<Unit>

    /**
     * Fetch all saved payment methods for the signed in consumer.
     */
    suspend fun listPaymentDetails(
        paymentMethodTypes: Set<String>,
        consumerSessionClientSecret: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerPaymentDetails>

    /**
     * Fetch all shipping addresses for the signed in consumer.
     */
    suspend fun listShippingAddresses(
        consumerSessionClientSecret: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerShippingAddresses>

    /**
     * Delete the payment method from the consumer account.
     */
    suspend fun deletePaymentDetails(
        paymentDetailsId: String,
        consumerSessionClientSecret: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<Unit>

    /**
     * Update an existing payment method in the consumer account.
     */
    suspend fun updatePaymentDetails(
        updateParams: ConsumerPaymentDetailsUpdateParams,
        consumerSessionClientSecret: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerPaymentDetails>

    suspend fun createLinkAccountSession(
        consumerSessionClientSecret: String,
        intentToken: String?,
        linkMode: LinkMode?,
        apiConfiguration: ApiConfiguration.State,
    ): Result<LinkAccountSession>

    /**
     * Update the phone number for the signed in consumer.
     */
    suspend fun updatePhoneNumber(
        consumerSessionClientSecret: String,
        phoneNumber: String,
        apiConfiguration: ApiConfiguration.State,
    ): Result<ConsumerSession>
}
