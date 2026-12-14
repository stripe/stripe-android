package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.compose.ui.text.AnnotatedString
import com.google.common.truth.Truth.assertThat
import org.junit.Test

internal class MicrodepositAmountConfigTest {

    private val config = MicrodepositAmountConfig()

    @Test
    fun `filter - keeps the first two digits`() {
        assertThat(config.filter("$0.3x25")).isEqualTo("03")
    }

    @Test
    fun `state - is only valid with two digits`() {
        assertThat(config.determineState("").isValid()).isFalse()
        assertThat(config.determineState("3").isValid()).isFalse()
        assertThat(config.determineState("32").isValid()).isTrue()
        assertThat(config.determineState("32").isFull()).isTrue()
    }

    @Test
    fun `state - never shows a validation message`() {
        assertThat(config.determineState("3").shouldShowValidationMessage(hasFocus = false, isValidating = true))
            .isFalse()
        assertThat(config.determineState("3").getValidationMessage()).isNull()
    }

    @Test
    fun `visual transformation - displays the cents as a dollar amount`() {
        val transformed = CentsAmountVisualTransformation.filter(AnnotatedString("32"))

        assertThat(transformed.text.text).isEqualTo("$0.32")
        assertThat(transformed.offsetMapping.originalToTransformed(2)).isEqualTo(5)
        assertThat(transformed.offsetMapping.transformedToOriginal(5)).isEqualTo(2)
        assertThat(transformed.offsetMapping.transformedToOriginal(0)).isEqualTo(0)
    }

    @Test
    fun `visual transformation - keeps an empty value empty so the placeholder shows`() {
        assertThat(CentsAmountVisualTransformation.filter(AnnotatedString("")).text.text).isEmpty()
    }
}
