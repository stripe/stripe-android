package com.stripe.android.payments.bankaccount.navigation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.RestrictTo
import androidx.annotation.VisibleForTesting
import androidx.core.os.bundleOf
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.utils.getParcelableResultExtra
import com.stripe.android.financialconnections.FinancialConnectionsPreCollectedConsent
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.payments.bankaccount.CollectBankAccountConfiguration
import com.stripe.android.payments.bankaccount.ui.CollectBankAccountActivity
import com.stripe.android.payments.financialconnections.FinancialConnectionsAvailability
import kotlinx.parcelize.Parcelize

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class CollectBankAccountContract :
    ActivityResultContract<CollectBankAccountContract.Args, CollectBankAccountResultInternal>() {

    override fun createIntent(
        context: Context,
        input: Args
    ): Intent {
        return Intent(context, CollectBankAccountActivity::class.java).putExtra(EXTRA_ARGS, input)
    }

    override fun parseResult(
        resultCode: Int,
        intent: Intent?
    ): CollectBankAccountResultInternal {
        val result =
            intent?.getParcelableResultExtra(EXTRA_RESULT, Result::class.java)?.collectBankAccountResult
        return result ?: CollectBankAccountResultInternal.Failed(
            IllegalArgumentException("Failed to retrieve a CollectBankAccountResult.")
        )
    }

    /**
     * @param attachToIntent enable this to attach the link account session to the given intent
     * @param clientSecret the client secret of the StripeIntent, null when running in the deferred
     * intent flow.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    sealed class Args(
        open val apiConfiguration: ApiConfiguration.State,
        open val clientSecret: String?,
        open val configuration: CollectBankAccountConfiguration,
        open val attachToIntent: Boolean,
        open val financialConnectionsAvailability: FinancialConnectionsAvailability?,
        open val hostedSurface: String?,
        open val themeMode: ThemeMode,
        open val preCollectedConsent: FinancialConnectionsPreCollectedConsent?
    ) : Parcelable {
        fun toBundle() = bundleOf(EXTRA_ARGS to this)

        val product: String?
            get() = when (configuration) {
                is CollectBankAccountConfiguration.InstantDebits -> "instant_debits"
                is CollectBankAccountConfiguration.USBankAccountInternal,
                is CollectBankAccountConfiguration.USBankAccount -> null
            }

        @Parcelize
        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        data class ForPaymentIntent(
            override val apiConfiguration: ApiConfiguration.State,
            override val clientSecret: String,
            override val configuration: CollectBankAccountConfiguration,
            override val attachToIntent: Boolean,
            override val financialConnectionsAvailability: FinancialConnectionsAvailability?,
            override val hostedSurface: String?,
            override val themeMode: ThemeMode,
            override val preCollectedConsent: FinancialConnectionsPreCollectedConsent?
        ) : Args(
            apiConfiguration = apiConfiguration,
            hostedSurface = hostedSurface,
            themeMode = themeMode,
            clientSecret = clientSecret,
            configuration = configuration,
            financialConnectionsAvailability = financialConnectionsAvailability,
            attachToIntent = attachToIntent,
            preCollectedConsent = preCollectedConsent
        )

        @Parcelize
        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        data class ForSetupIntent(
            override val apiConfiguration: ApiConfiguration.State,
            override val clientSecret: String,
            override val configuration: CollectBankAccountConfiguration,
            override val attachToIntent: Boolean,
            override val financialConnectionsAvailability: FinancialConnectionsAvailability?,
            override val hostedSurface: String?,
            override val themeMode: ThemeMode,
            override val preCollectedConsent: FinancialConnectionsPreCollectedConsent?
        ) : Args(
            apiConfiguration = apiConfiguration,
            hostedSurface = hostedSurface,
            themeMode = themeMode,
            clientSecret = clientSecret,
            configuration = configuration,
            financialConnectionsAvailability = financialConnectionsAvailability,
            attachToIntent = attachToIntent,
            preCollectedConsent = preCollectedConsent
        )

        @Parcelize
        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        data class ForDeferredPaymentIntent(
            override val apiConfiguration: ApiConfiguration.State,
            override val configuration: CollectBankAccountConfiguration,
            override val financialConnectionsAvailability: FinancialConnectionsAvailability?,
            override val hostedSurface: String?,
            override val themeMode: ThemeMode,
            val elementsSessionId: String,
            val customerId: String?,
            val onBehalfOf: String?,
            val amount: Int?,
            val currency: String?,
        ) : Args(
            apiConfiguration = apiConfiguration,
            hostedSurface = hostedSurface,
            themeMode = themeMode,
            clientSecret = null,
            configuration = configuration,
            financialConnectionsAvailability = financialConnectionsAvailability,
            attachToIntent = false,
            preCollectedConsent = null
        )

        @Parcelize
        @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
        data class ForDeferredSetupIntent(
            override val apiConfiguration: ApiConfiguration.State,
            override val configuration: CollectBankAccountConfiguration,
            override val hostedSurface: String?,
            override val themeMode: ThemeMode,
            override val financialConnectionsAvailability: FinancialConnectionsAvailability?,
            val elementsSessionId: String,
            val customerId: String?,
            val onBehalfOf: String?,
        ) : Args(
            apiConfiguration = apiConfiguration,
            hostedSurface = hostedSurface,
            themeMode = themeMode,
            clientSecret = null,
            configuration = configuration,
            financialConnectionsAvailability = financialConnectionsAvailability,
            attachToIntent = false,
            preCollectedConsent = null
        )

        companion object {
            fun fromIntent(intent: Intent): Args? {
                return intent.getParcelableExtra(EXTRA_ARGS)
            }
        }
    }

    @Parcelize
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    data class Result(
        val collectBankAccountResult: CollectBankAccountResultInternal
    ) : Parcelable {
        fun toBundle(): Bundle {
            return bundleOf(EXTRA_RESULT to this)
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal companion object {
        @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
        const val EXTRA_ARGS =
            "com.stripe.android.payments.bankaccount.navigation.CollectBankAccountContract.extra_args"
        private const val EXTRA_RESULT =
            "com.stripe.android.payments.bankaccount.navigation.CollectBankAccountContract.extra_result"
    }
}
