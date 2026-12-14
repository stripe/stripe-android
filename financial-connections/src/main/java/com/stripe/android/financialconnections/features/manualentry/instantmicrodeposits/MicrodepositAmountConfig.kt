package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.financialconnections.R
import com.stripe.android.uicore.elements.FieldValidationMessage
import com.stripe.android.uicore.elements.SimpleTextFieldController
import com.stripe.android.uicore.elements.TextFieldConfig
import com.stripe.android.uicore.elements.TextFieldIcon
import com.stripe.android.uicore.elements.TextFieldState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Text field configuration for the amount of a microdeposit.
 *
 * Microdeposits are always under a dollar, so the user only types the two cents digits, which are displayed
 * as `$0.XX`. Incorrect amounts are reported by the backend, so the field never shows its own validation
 * message.
 */
internal class MicrodepositAmountConfig : TextFieldConfig {
    override val capitalization: KeyboardCapitalization = KeyboardCapitalization.None
    override val debugLabel: String = "microdeposit_amount"
    override val label: ResolvableString = resolvableString(R.string.stripe_manualentry_microdeposit_amount_label)
    override val keyboard: KeyboardType = KeyboardType.NumberPassword
    override val visualTransformation: VisualTransformation = CentsAmountVisualTransformation
    override val trailingIcon: StateFlow<TextFieldIcon?> = MutableStateFlow(null)
    override val loading: StateFlow<Boolean> = MutableStateFlow(false)
    override val placeHolder: String = AMOUNT_PLACEHOLDER
    override val optional: Boolean = false

    override fun determineState(input: String): TextFieldState = object : TextFieldState {
        override fun shouldShowValidationMessage(hasFocus: Boolean, isValidating: Boolean): Boolean = false
        override fun isValid(): Boolean = input.length == AMOUNT_DIGITS
        override fun getValidationMessage(): FieldValidationMessage? = null
        override fun isFull(): Boolean = input.length >= AMOUNT_DIGITS
        override fun isBlank(): Boolean = input.isEmpty()
    }

    override fun filter(userTyped: String): String {
        return userTyped.filter { it.isDigit() }.take(AMOUNT_DIGITS)
    }

    override fun convertToRaw(displayName: String): String = displayName

    override fun convertFromRaw(rawValue: String): String = filter(rawValue)

    companion object {
        /**
         * Number of digits the user needs to enter for each amount: the cents of a $0.XX microdeposit.
         */
        const val AMOUNT_DIGITS = 2

        private const val AMOUNT_PLACEHOLDER = "$0.00"

        fun createController(initialValue: String?) = SimpleTextFieldController(
            textFieldConfig = MicrodepositAmountConfig(),
            initialValue = initialValue,
        )
    }
}

/**
 * Displays the cents the user typed as a `$0.XX` amount.
 */
internal object CentsAmountVisualTransformation : VisualTransformation {
    private const val PREFIX = "$0."

    override fun filter(text: AnnotatedString): TransformedText {
        if (text.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val originalLength = text.length
        return TransformedText(
            text = AnnotatedString(PREFIX + text.text),
            offsetMapping = object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = offset + PREFIX.length
                override fun transformedToOriginal(offset: Int): Int {
                    return (offset - PREFIX.length).coerceIn(0, originalLength)
                }
            },
        )
    }
}
