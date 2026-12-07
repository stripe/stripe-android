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
internal class TestBillie : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "billie",
    ) { settings ->
        settings[MerchantSettingsDefinition] = Merchant.DE
        settings[CurrencySettingsDefinition] = Currency.EUR
    }

    @Ignore("Disabled: DE test key was deleted after the playground key leak (MOBILESDK-5198)")
    @Test
    fun testBillie() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
        )
    }
}
