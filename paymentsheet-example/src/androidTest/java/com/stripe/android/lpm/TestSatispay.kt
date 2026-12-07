package com.stripe.android.lpm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.paymentsheet.example.playground.settings.CheckoutMode
import com.stripe.android.paymentsheet.example.playground.settings.CheckoutModeSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.test.core.TestParameters
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestSatispay : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "satispay",
    ) { settings ->
        settings[MerchantSettingsDefinition] = Merchant.IT
        settings[CurrencySettingsDefinition] = Currency.EUR
    }

    @Ignore("Disabled: IT test key was deleted after the playground key leak (MOBILESDK-5201)")
    @Test
    fun testSatispay() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
        )
    }

    @Ignore("Disabled: IT test key was deleted after the playground key leak (MOBILESDK-5202)")
    @Test
    fun testSatispayWithSfu() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[CheckoutModeSettingsDefinition] = CheckoutMode.PAYMENT_WITH_SETUP
            },
        )
    }

    @Ignore("Disabled: IT test key was deleted after the playground key leak (MOBILESDK-5203)")
    @Test
    fun testSatispayWithSetupIntent() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters.copyPlaygroundSettings { settings ->
                settings[CheckoutModeSettingsDefinition] = CheckoutMode.SETUP
            },
        )
    }
}
