package com.stripe.android.lpm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.example.playground.settings.ApiBetasSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.SupportedPaymentMethodsSettingsDefinition
import com.stripe.android.test.core.TestParameters
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestVipps : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "vipps",
    ) { settings ->
        settings[MerchantSettingsDefinition] = Merchant.FR
        settings[CurrencySettingsDefinition] = Currency.NOK
        settings[ApiBetasSettingsDefinition] = setOf("vipps_preview=v1")
        settings[SupportedPaymentMethodsSettingsDefinition] = listOf(
            PaymentMethod.Type.Card,
            PaymentMethod.Type.Vipps,
        ).joinToString(",")
    }

    @Test
    fun testVipps() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
        )
    }
}
