package com.stripe.android.uicore.elements

import android.os.Build
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import com.google.common.truth.Truth.assertThat
import com.stripe.android.testing.createComposeCleanupRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q])
class OTPElementUITest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @Test
    fun `single digit advances focus`() {
        val element = testElement()

        composeTestRule.setContent {
            OTPElementUI(
                enabled = true,
                element = element,
            )
        }

        otpNode(0).requestFocus()
        otpNode(0).performTextInput("1")

        otpNode(1).assertIsFocused()
    }

    @Test
    fun `pasting full otp jumps focus to last box`() {
        val element = testElement()

        composeTestRule.setContent {
            OTPElementUI(
                enabled = true,
                element = element,
            )
        }

        otpNode(0).requestFocus()
        otpNode(0).performTextReplacement("123456")

        otpNode(5).assertIsFocused()
    }

    @Test
    fun `overflowing paste fills remaining boxes and completes otp`() {
        val element = testElement()
        element.controller.onValueChanged(0, "1234")

        composeTestRule.setContent {
            OTPElementUI(enabled = true, element = element)
        }

        assertThat(element.getFormFieldValueFlow().value.single().second.isComplete).isFalse()
        otpNode(4).requestFocus()
        otpNode(4).performTextInput("a5-6 7")

        otpNode(5).assertIsFocused()
        assertThat(element.controller.fieldValues.map { it.value })
            .containsExactly("1", "2", "3", "4", "5", "6").inOrder()
        assertThat(element.getFormFieldValueFlow().value.single().second.isComplete).isTrue()
    }

    @Test
    fun `multiple digits appended to filled last box replace its value`() {
        val element = testElement()
        element.controller.onValueChanged(0, "123456")

        composeTestRule.setContent {
            OTPElementUI(enabled = true, element = element)
        }

        otpNode(5).requestFocus()
        otpNode(5).performTextInputSelection(TextRange(1))
        otpNode(5).performTextInput("78")

        otpNode(5).assertIsFocused()
        assertThat(element.controller.fieldValue.value).isEqualTo("123457")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `backspace on empty box retreats focus`() {
        val element = testElement()

        composeTestRule.setContent {
            OTPElementUI(
                enabled = true,
                element = element,
            )
        }

        otpNode(0).requestFocus()
        otpNode(0).performTextInput("1")

        otpNode(1).assertIsFocused()
        otpNode(1).performKeyInput {
            pressKey(Key.Backspace)
        }

        otpNode(0).assertIsFocused()
    }

    private fun otpNode(index: Int): SemanticsNodeInteraction {
        return composeTestRule.onNodeWithTag("OTP-$index")
    }

    private fun testElement(): OTPElement {
        return OTPElement(
            identifier = FormFieldId.Generic("otp"),
            controller = OTPController(),
        )
    }
}

private fun SemanticsNodeInteraction.requestFocus() {
    performSemanticsAction(SemanticsActions.RequestFocus)
}
