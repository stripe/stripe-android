package com.stripe.android.lpm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.example.playground.settings.AmountSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.SupportedPaymentMethodsSettingsDefinition
import com.stripe.android.test.core.TestParameters
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestNgWallet : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "ng_wallet",
    ) { settings ->
        settings[MerchantSettingsDefinition] = Merchant.NG_WALLET
        settings[CurrencySettingsDefinition] = Currency.NGN
        settings[AmountSettingsDefinition] = "1000000"
        settings[SupportedPaymentMethodsSettingsDefinition] = listOf(
            PaymentMethod.Type.Card,
            PaymentMethod.Type.NgWallet
        ).joinToString(",")
    }

    @Ignore("Disabled: NG_WALLET test key was deleted after the playground key leak (MOBILESDK-5211)")
    @Test
    fun testNgWallet() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
        )
    }
}
