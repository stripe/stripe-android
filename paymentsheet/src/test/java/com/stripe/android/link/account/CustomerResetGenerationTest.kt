package com.stripe.android.link.account

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.paymentsheet.PaymentSheet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CustomerResetGenerationTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `current is stable until advanced`() {
        val generation = CustomerResetGeneration(application)

        assertThat(generation.current()).isEqualTo(generation.current())
    }

    @Test
    fun `advance changes the current marker`() {
        val generation = CustomerResetGeneration(application)
        val initial = generation.current()

        generation.advance()

        assertThat(generation.current()).isNotEqualTo(initial)
    }

    @Test
    fun `marker is shared across instances`() {
        val initial = CustomerResetGeneration(application).current()

        CustomerResetGeneration(application).advance()

        assertThat(CustomerResetGeneration(application).current()).isNotEqualTo(initial)
    }

    @Test
    fun `resetCustomer advances the marker and still clears the Link store`() {
        val linkStore = DefaultLinkStore(application)
        linkStore.markLinkAsUsed()
        val initial = CustomerResetGeneration(application).current()

        PaymentSheet.resetCustomer(application)

        assertThat(CustomerResetGeneration(application).current()).isNotEqualTo(initial)
        assertThat(linkStore.hasUsedLink()).isFalse()
    }
}
