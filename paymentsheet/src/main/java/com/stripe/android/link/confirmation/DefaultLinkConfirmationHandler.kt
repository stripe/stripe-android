package com.stripe.android.link.confirmation

import com.stripe.android.common.exception.stripeErrorMessage
import com.stripe.android.core.Logger
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.LinkPaymentDetails
import com.stripe.android.link.LinkTotalUpdater
import com.stripe.android.link.account.LinkAccountManager
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.toAddress
import com.stripe.android.link.utils.LinkAttachedBillingDetails
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodSaveConsentBehavior
import com.stripe.android.model.Address
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ConfirmPaymentIntentParams
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethod.Type.USBankAccount
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodOptionsParams
import com.stripe.android.model.SetupIntent
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.paymentelement.confirmation.intent.CheckoutSessionResponseKey
import com.stripe.android.paymentelement.confirmation.link.LinkPassthroughConfirmationOption
import com.stripe.android.payments.core.injection.STATUS_BAR_COLOR
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.paymentdatacollection.ach.asAddressModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named
import kotlin.coroutines.CoroutineContext

internal class DefaultLinkConfirmationHandler @Inject constructor(
    private val configuration: LinkConfiguration,
    private val paymentMethodMetadata: PaymentMethodMetadata,
    private val statusBarColor: Int?,
    private val logger: Logger,
    private val confirmationHandler: ConfirmationHandler,
    private val linkTotalUpdater: LinkTotalUpdater,
    private val bootstrappable: Bootstrappable,
    private val linkAccountManager: LinkAccountManager,
    private val logoutScope: CoroutineScope,
) : LinkConfirmationHandler {

    init {
        bootstrappable.bootstrap(paymentMethodMetadata)
    }

    override suspend fun confirm(
        paymentDetails: ConsumerPaymentDetails.PaymentDetails,
        linkAccount: LinkAccount,
        cvc: String?,
        billingPhone: String?,
    ): Result {
        return confirm(
            linkAccount = linkAccount,
            billingAddress = paymentDetails.billingAddress?.toAddress(),
        ) { paymentMethodMetadata ->
            newConfirmationArgs(
                paymentDetails = paymentDetails,
                linkAccount = linkAccount,
                cvc = cvc,
                billingPhone = billingPhone,
                paymentMethodMetadata = paymentMethodMetadata,
            )
        }
    }

    override suspend fun confirm(
        paymentDetails: LinkPaymentDetails,
        linkAccount: LinkAccount,
        cvc: String?,
        billingPhone: String?
    ): Result {
        return confirm(
            linkAccount = linkAccount,
            billingAddress = paymentDetails.billingAddress,
        ) { paymentMethodMetadata ->
            confirmationArgs(
                paymentDetails = paymentDetails,
                linkAccount = linkAccount,
                cvc = cvc,
                billingPhone = billingPhone,
                paymentMethodMetadata = paymentMethodMetadata,
            )
        }
    }

    private suspend fun confirm(
        linkAccount: LinkAccount,
        billingAddress: Address?,
        createArgs: (PaymentMethodMetadata) -> ConfirmationHandler.Args
    ): Result {
        // Make sure the total reflects the billing address we're about to pay with. If it changed,
        // stop so the customer can review the new total before paying.
        val totalChanged = linkTotalUpdater.sync(billingAddress = billingAddress, showsProgress = false)
            .getOrElse { error ->
                logger.error(
                    msg = "DefaultLinkConfirmationHandler: Failed to update the total",
                    t = error
                )
                return Result.Failed(error.stripeErrorMessage())
            }
        if (totalChanged) {
            return Result.Failed(R.string.stripe_link_total_updated_for_billing_address.resolvableString)
        }

        val result = runCatching {
            val args = createArgs(linkTotalUpdater.applyTo(paymentMethodMetadata))
            confirmationHandler.start(args)
            val result = confirmationHandler.awaitResult()
            transformResult(result)
        }.getOrElse { error ->
            logger.error(
                msg = "DefaultLinkConfirmationHandler: Failed to confirm payment",
                t = error
            )
            Result.Failed(R.string.stripe_something_went_wrong.resolvableString)
        }

        if (result is Result.Succeeded && !configuration.useAttestationEndpointsForLink) {
            logoutScope.launch {
                // The account manager reports logout failures; they must not affect payment completion.
                runCatching { linkAccountManager.logOut(linkAccount) }
            }
        }
        return result
    }

    private fun transformResult(result: ConfirmationHandler.Result?): Result {
        return when (result) {
            is ConfirmationHandler.Result.Canceled -> Result.Canceled
            is ConfirmationHandler.Result.Failed -> {
                logger.error(
                    msg = "DefaultLinkConfirmationHandler: Failed to confirm payment",
                    t = result.cause
                )
                Result.Failed(result.message)
            }
            is ConfirmationHandler.Result.Succeeded -> Result.Succeeded(
                intent = result.intent,
                checkoutSessionResponse = result.metadata[CheckoutSessionResponseKey],
            )
            null -> {
                logger.error("DefaultLinkConfirmationHandler: Payment confirmation returned null")
                Result.Failed(R.string.stripe_something_went_wrong.resolvableString)
            }
        }
    }

    private fun confirmationArgs(
        paymentDetails: LinkPaymentDetails,
        linkAccount: LinkAccount,
        cvc: String?,
        billingPhone: String?,
        paymentMethodMetadata: PaymentMethodMetadata,
    ): ConfirmationHandler.Args {
        return when (paymentDetails) {
            is LinkPaymentDetails.New -> {
                newConfirmationArgs(
                    paymentDetails = paymentDetails.paymentDetails,
                    linkAccount = linkAccount,
                    cvc = cvc,
                    billingPhone = billingPhone,
                    paymentMethodMetadata = paymentMethodMetadata,
                )
            }
            is LinkPaymentDetails.Passthrough -> {
                savedConfirmationArgs(
                    paymentMethod = paymentDetails.paymentMethod,
                    cvc = cvc,
                    paymentMethodMetadata = paymentMethodMetadata,
                    newPMTransformedForConfirmation = paymentDetails.createdFromNewPaymentMethod,
                )
            }
            is LinkPaymentDetails.Saved -> {
                savedConfirmationArgs(
                    paymentMethod = paymentDetails.paymentMethod,
                    cvc = cvc,
                    paymentMethodMetadata = paymentMethodMetadata,
                    newPMTransformedForConfirmation = false,
                )
            }
        }
    }

    private fun newConfirmationArgs(
        paymentDetails: ConsumerPaymentDetails.PaymentDetails,
        linkAccount: LinkAccount,
        cvc: String?,
        billingPhone: String?,
        paymentMethodMetadata: PaymentMethodMetadata,
    ): ConfirmationHandler.Args {
        val paymentMethodType = if (configuration.passthroughModeEnabled) {
            computeExpectedPaymentMethodType(configuration, paymentDetails)
        } else {
            PaymentMethod.Type.Link.code
        }

        val allowRedisplay = allowRedisplay(paymentMethodType = paymentMethodType)
        val attachedBillingDetails = LinkAttachedBillingDetails.create(paymentDetails, configuration)

        val confirmationOption = if (configuration.passthroughModeEnabled) {
            LinkPassthroughConfirmationOption(
                paymentDetailsId = paymentDetails.id,
                expectedPaymentMethodType = paymentMethodType,
                cvc = cvc,
                billingPhone = billingPhone ?: attachedBillingDetails?.phone,
                billingName = attachedBillingDetails?.name,
                billingAddress = attachedBillingDetails?.address?.asAddressModel(),
                allowRedisplay = allowRedisplay,
            )
        } else {
            PaymentMethodConfirmationOption.New(
                createParams = createPaymentMethodCreateParams(
                    selectedPaymentDetails = paymentDetails,
                    consumerSessionClientSecret = linkAccount.clientSecret,
                    cvc = cvc,
                    billingPhone = billingPhone,
                    attachedBillingDetails = attachedBillingDetails,
                    allowRedisplay = allowRedisplay,
                    clientAttributionMetadata = configuration.clientAttributionMetadata,
                ),
                extraParams = null,
                optionsParams = null,
                shouldSave = false,
            )
        }

        return ConfirmationHandler.Args(
            confirmationOption = confirmationOption,
            paymentMethodMetadata = paymentMethodMetadata,
            statusBarColor = statusBarColor,
        )
    }

    private fun allowRedisplay(paymentMethodType: String?): PaymentMethod.AllowRedisplay? {
        val isSettingUp = when (val intent = configuration.stripeIntent) {
            is PaymentIntent -> paymentMethodType != null && intent.isSetupFutureUsageSet(paymentMethodType)
            is SetupIntent -> true
        }

        return if (isSettingUp || configuration.forceSetupFutureUseBehaviorAndNewMandate) {
            configuration.saveConsentBehavior.overrideAllowRedisplay ?: PaymentMethod.AllowRedisplay.LIMITED
        } else {
            PaymentMethod.AllowRedisplay.UNSPECIFIED
        }
    }

    private fun savedConfirmationArgs(
        paymentMethod: PaymentMethod,
        cvc: String?,
        paymentMethodMetadata: PaymentMethodMetadata,
        newPMTransformedForConfirmation: Boolean
    ): ConfirmationHandler.Args {
        return ConfirmationHandler.Args(
            confirmationOption = PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = paymentMethod,
                optionsParams = PaymentMethodOptionsParams.Card(
                    setupFutureUsage = ConfirmPaymentIntentParams.SetupFutureUsage.OffSession,
                    cvc = cvc?.takeIf {
                        configuration.passthroughModeEnabled.not()
                    }
                ),
                newPMTransformedForConfirmation = newPMTransformedForConfirmation
            ),
            paymentMethodMetadata = paymentMethodMetadata,
            statusBarColor = statusBarColor,
        )
    }

    class Factory @Inject constructor(
        private val configuration: LinkConfiguration,
        private val paymentMethodMetadata: PaymentMethodMetadata,
        @Named(STATUS_BAR_COLOR) private val statusBarColor: Int?,
        private val logger: Logger,
        private val linkTotalUpdater: LinkTotalUpdater,
        private val bootstrappable: Bootstrappable,
        private val linkAccountManager: LinkAccountManager,
        @IOContext private val workContext: CoroutineContext,
    ) : LinkConfirmationHandler.Factory {
        override fun create(confirmationHandler: ConfirmationHandler): LinkConfirmationHandler {
            return DefaultLinkConfirmationHandler(
                confirmationHandler = confirmationHandler,
                linkTotalUpdater = linkTotalUpdater,
                logger = logger,
                configuration = configuration,
                paymentMethodMetadata = paymentMethodMetadata,
                statusBarColor = statusBarColor,
                bootstrappable = bootstrappable,
                linkAccountManager = linkAccountManager,
                logoutScope = CoroutineScope(workContext + SupervisorJob()),
            )
        }
    }
}

internal fun createPaymentMethodCreateParams(
    selectedPaymentDetails: ConsumerPaymentDetails.PaymentDetails,
    consumerSessionClientSecret: String,
    cvc: String?,
    billingPhone: String?,
    attachedBillingDetails: LinkAttachedBillingDetails?,
    clientAttributionMetadata: ClientAttributionMetadata,
    allowRedisplay: PaymentMethod.AllowRedisplay? = null,
): PaymentMethodCreateParams {
    val billingDetails = PaymentMethod.BillingDetails(
        address = attachedBillingDetails?.address?.asAddressModel()
            ?: selectedPaymentDetails.billingAddress?.toAddress(),
        email = selectedPaymentDetails.billingEmailAddress,
        name = attachedBillingDetails?.name ?: selectedPaymentDetails.billingAddress?.name,
        phone = billingPhone ?: attachedBillingDetails?.phone,
    )

    return PaymentMethodCreateParams.createLink(
        paymentDetailsId = selectedPaymentDetails.id,
        consumerSessionClientSecret = consumerSessionClientSecret,
        billingDetails = billingDetails.takeIf { it != PaymentMethod.BillingDetails() },
        extraParams = cvc?.let { mapOf("card" to mapOf("cvc" to cvc)) },
        allowRedisplay = allowRedisplay,
        clientAttributionMetadata = clientAttributionMetadata,
        originalPaymentMethodCode = selectedPaymentDetails.type
    )
}

internal fun computeExpectedPaymentMethodType(
    configuration: LinkConfiguration,
    paymentDetails: ConsumerPaymentDetails.PaymentDetails
): String? {
    return when (paymentDetails) {
        is ConsumerPaymentDetails.BankAccount -> computeBankAccountExpectedPaymentMethodType(configuration)
        is ConsumerPaymentDetails.Card,
        is ConsumerPaymentDetails.Passthrough -> ConsumerPaymentDetails.Card.TYPE
        is ConsumerPaymentDetails.Generic -> null
    }
}

private fun computeBankAccountExpectedPaymentMethodType(configuration: LinkConfiguration): String {
    val canAcceptACH = USBankAccount.code in configuration.stripeIntent.paymentMethodTypes
    val isLinkCardBrand = configuration.linkMode == LinkMode.LinkCardBrand

    return if (isLinkCardBrand && !canAcceptACH) {
        ConsumerPaymentDetails.Card.TYPE
    } else {
        ConsumerPaymentDetails.BankAccount.TYPE
    }
}

private val PaymentMethodSaveConsentBehavior.overrideAllowRedisplay: PaymentMethod.AllowRedisplay?
    get() = when (this) {
        is PaymentMethodSaveConsentBehavior.Disabled -> overrideAllowRedisplay
        is PaymentMethodSaveConsentBehavior.Enabled, PaymentMethodSaveConsentBehavior.Legacy -> null
    }

private val LinkPaymentDetails.billingAddress: Address?
    get() = when (this) {
        is LinkPaymentDetails.New -> paymentDetails.billingAddress?.toAddress()
        is LinkPaymentDetails.Passthrough -> paymentMethod.billingDetails?.address
        is LinkPaymentDetails.Saved -> paymentMethod.billingDetails?.address
    }
