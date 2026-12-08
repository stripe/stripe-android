package com.stripe.android.lpm

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.BasePlaygroundTest
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.MerchantSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.Currency
import com.stripe.android.paymentsheet.example.playground.settings.CurrencySettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.CustomerType
import com.stripe.android.paymentsheet.example.playground.settings.DefaultBillingAddress
import com.stripe.android.paymentsheet.example.playground.settings.DefaultBillingAddressSettingsDefinition
import com.stripe.android.paymentsheet.example.playground.settings.DelayedPaymentMethodsSettingsDefinition
import com.stripe.android.test.core.AuthorizeAction
import com.stripe.android.test.core.TestParameters
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class TestOxxo : BasePlaygroundTest() {
    private val testParameters = TestParameters.create(
        paymentMethodCode = "oxxo",
        authorizationAction = AuthorizeAction.DisplayQrCode
    ) { settings ->
        settings[CustomerSettingsDefinition] = CustomerType.GUEST
        settings[MerchantSettingsDefinition] = Merchant.MX
        settings[CurrencySettingsDefinition] = Currency.MXN
        settings[DelayedPaymentMethodsSettingsDefinition] = true
        settings[DefaultBillingAddressSettingsDefinition] = DefaultBillingAddress.Off
    }

    @Ignore("Disabled: MX test key was deleted after the playground key leak (MOBILESDK-5205)")
    @Test
    fun testOxxo() {
        testDriver.confirmNewOrGuestComplete(
            testParameters = testParameters,
            populateCustomLpmFields = {
                populateEmail()
                populateName()
            }
        )
    }
}
