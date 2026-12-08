package com.stripe.android.lpm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.test.core.TestParameters
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestGrabPay : BasePlaygroundTest() {

    private val testParameters = TestParameters.create(
        paymentMethodCode = "grabpay",
    ) { settings ->
        settings[MerchantSettingsDefinition] = Merchant.SG
        settings[CurrencySettingsDefinition] = Currency.SGD
    }

    @Ignore("Disabled: SG test key was deleted after the playground key leak (MOBILESDK-5207)")
    @Test
    fun testGrabPay() {
        testDriver.confirmNewOrGuestComplete(testParameters)
    }
}
