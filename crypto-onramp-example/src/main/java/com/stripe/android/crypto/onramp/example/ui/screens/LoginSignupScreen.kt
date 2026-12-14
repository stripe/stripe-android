package com.stripe.android.crypto.onramp.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.stripe.android.crypto.onramp.example.LOGIN_CONTINUE_BUTTON_TAG
import com.stripe.android.crypto.onramp.example.LOGIN_EMAIL_TAG
import com.stripe.android.crypto.onramp.example.PREAUTH_GOOGLE_PAY_BUTTON_TAG
import com.stripe.android.crypto.onramp.example.PREAUTH_SELECTED_PAYMENT_TAG
import com.stripe.android.crypto.onramp.example.ui.components.GooglePayButton
import com.stripe.android.crypto.onramp.example.ui.components.SamsungPayButton

@Composable
internal fun LoginSignupScreen(
    onContinue: (String) -> Unit,
    onCollectGooglePay: () -> Unit,
    onCollectSamsungPay: () -> Unit,
    googlePayIsReady: Boolean,
    samsungPayIsReady: Boolean,
    selectedPaymentLabel: String?,
    walletEmail: String?,
) {
    var email by remember(walletEmail) { mutableStateOf(walletEmail.orEmpty()) }
    val focusManager = LocalFocusManager.current

    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email Address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Go
            ),
            keyboardActions = KeyboardActions(onGo = { onContinue(email) }),
            modifier = Modifier
                .testTag(LOGIN_EMAIL_TAG)
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .onPreviewKeyEvent {
                    if (it.key != Key.Tab) {
                        return@onPreviewKeyEvent false
                    }

                    focusManager.moveFocus(FocusDirection.Next)
                    true
                }
        )

        Button(
            onClick = { onContinue(email) },
            enabled = email.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(LOGIN_CONTINUE_BUTTON_TAG)
        ) {
            Text("Continue")
        }

        PreAuthPlatformPaySection(
            onCollectGooglePay = onCollectGooglePay,
            onCollectSamsungPay = onCollectSamsungPay,
            googlePayIsReady = googlePayIsReady,
            samsungPayIsReady = samsungPayIsReady,
            selectedPaymentLabel = selectedPaymentLabel,
        )
    }
}

@Composable
private fun PreAuthPlatformPaySection(
    onCollectGooglePay: () -> Unit,
    onCollectSamsungPay: () -> Unit,
    googlePayIsReady: Boolean,
    samsungPayIsReady: Boolean,
    selectedPaymentLabel: String?,
) {
    Divider(modifier = Modifier.padding(vertical = 24.dp))
    Text(text = "Platform Pay", style = MaterialTheme.typography.h6)
    Text(
        text = selectedPaymentLabel?.let { "$it selected. Continue with your email to sign in to Link." }
            ?: "Select a wallet payment method before signing in to Link.",
        modifier = Modifier
            .testTag(PREAUTH_SELECTED_PAYMENT_TAG)
            .padding(vertical = 16.dp),
    )
    GooglePayButton(
        onClick = onCollectGooglePay,
        enabled = googlePayIsReady,
        modifier = Modifier.testTag(PREAUTH_GOOGLE_PAY_BUTTON_TAG),
    )
    if (samsungPayIsReady) {
        SamsungPayButton(
            onClick = onCollectSamsungPay,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
