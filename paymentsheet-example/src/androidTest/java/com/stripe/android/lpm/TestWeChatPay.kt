package com.stripe.android.lpm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerType
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.SupportedPaymentMethodsSettingsDefinition
import com.stripe.android.test.core.TestParameters
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestWeChatPay : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "wechat_pay",
        requiresBrowser = false,
    ) { settings ->
        settings[SupportedPaymentMethodsSettingsDefinition] = listOf(
            PaymentMethod.Type.Card,
            PaymentMethod.Type.WeChatPay
        ).joinToString(",")
        settings[MerchantSettingsDefinition] = Merchant.CN
        settings[CurrencySettingsDefinition] = Currency.EUR
        settings[CustomerSettingsDefinition] = CustomerType.GUEST
    }

    @Ignore("Disabled: CN test key was deleted after the playground key leak (MOBILESDK-5200)")
    @Test
    fun testWeChatPay() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
        )
    }
}
