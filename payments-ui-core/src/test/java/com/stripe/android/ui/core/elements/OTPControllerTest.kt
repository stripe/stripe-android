package com.stripe.android.ui.core.elements

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.uicore.elements.OTPController
import com.stripe.android.utils.TestUtils.idleLooper
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OTPControllerTest {
    private val otpConfig = OTPController()

    @Test
    fun `verify only numbers are allowed`() = runTest {
        otpConfig.fieldValue.test {
            // Entering letters doesn't emit any value after the first, empty one
            otpConfig.onValueChanged(0, "a")
            idleLooper()
            assertThat(awaitItem()).isEmpty()

            otpConfig.onValueChanged(1, "b")
            idleLooper()

            otpConfig.onValueChanged(2, "c")
            idleLooper()

            // Entering a number emits new value
            otpConfig.onValueChanged(3, "5")
            idleLooper()
            assertThat(awaitItem()).isEqualTo("5")
        }
    }

    @Test
    fun `verify entering multiple characters uses them all`() = runTest {
        otpConfig.fieldValue.test {
            assertThat(awaitItem()).isEmpty()
            otpConfig.onValueChanged(0, "123456")
            idleLooper()

            skipItems(5)

            assertThat(awaitItem()).isEqualTo("123456")
        }
    }

    @Test
    fun `multiple digits in last field only use remaining field`() {
        otpConfig.onValueChanged(0, "12345")

        assertThat(otpConfig.onValueChanged(5, "67")).isEqualTo(1)
        assertThat(otpConfig.fieldValue.value).isEqualTo("123456")
    }

    @Test
    fun `paste longer than otp is truncated from starting field`() {
        otpConfig.onValueChanged(0, "123456")

        assertThat(otpConfig.onValueChanged(3, "9876543")).isEqualTo(3)
        assertThat(otpConfig.fieldValue.value).isEqualTo("123987")
    }

    @Test
    fun `paste exactly filling remaining fields uses every digit`() {
        otpConfig.onValueChanged(0, "123456")

        assertThat(otpConfig.onValueChanged(4, "98")).isEqualTo(2)
        assertThat(otpConfig.fieldValue.value).isEqualTo("123498")
    }

    @Test
    fun `full filtered otp replaces all fields regardless of starting field`() {
        otpConfig.onValueChanged(0, "123456")

        assertThat(otpConfig.onValueChanged(5, "a9 8-7 6 5 4")).isEqualTo(6)
        assertThat(otpConfig.fieldValue.value).isEqualTo("987654")
    }
}
