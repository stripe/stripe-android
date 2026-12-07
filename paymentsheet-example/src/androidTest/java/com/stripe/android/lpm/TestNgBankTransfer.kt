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
internal class TestNgBankTransfer : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "ng_bank_transfer",
    ) { settings ->
        settings[MerchantSettingsDefinition] = Merchant.NG
        settings[CurrencySettingsDefinition] = Currency.NGN
        settings[AmountSettingsDefinition] = "1000000"
        settings[SupportedPaymentMethodsSettingsDefinition] = listOf(
            PaymentMethod.Type.Card,
            PaymentMethod.Type.NgBankTransfer
        ).joinToString(",")
    }

    @Ignore("Disabled: NG test key was deleted after the playground key leak (MOBILESDK-5210)")
    @Test
    fun testNgBankTransfer() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
        )
    }
}
