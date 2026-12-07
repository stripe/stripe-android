package com.stripe.android.lpm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.example.playground.settings.AutomaticPaymentMethodsSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.SupportedPaymentMethodsSettingsDefinition
import com.stripe.android.test.core.TestParameters
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestFpx : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "fpx",
    ) { settings ->
        settings[MerchantSettingsDefinition] = Merchant.MY
        settings[CurrencySettingsDefinition] = Currency.MYR
        settings[AutomaticPaymentMethodsSettingsDefinition] = true
        settings[SupportedPaymentMethodsSettingsDefinition] = listOf(
            PaymentMethod.Type.Card,
            PaymentMethod.Type.Fpx
        ).joinToString(",")
    }

    @Ignore("Disabled: MY test key was deleted after the playground key leak (MOBILESDK-5213)")
    @Test
    fun testFpx() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
        )
    }
}
