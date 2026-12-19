package com.stripe.android.paymentelement.embedded.form

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.paymentelement.embedded.sheet.SheetActivityStateHolder
import com.stripe.android.paymentsheet.ui.ErrorMessage
import com.stripe.android.paymentsheet.ui.PrimaryButton
import com.stripe.android.paymentsheet.ui.SHEET_ERROR_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_MANDATE_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_PRIMARY_BUTTON_DISABLED_OVERLAY_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_PRIMARY_BUTTON_TEST_TAG
import com.stripe.android.paymentsheet.utils.DismissKeyboardOnProcessing
import com.stripe.android.paymentsheet.utils.PaymentSheetContentPadding
import com.stripe.android.paymentsheet.verticalmode.VerticalModeFormInteractor
import com.stripe.android.paymentsheet.verticalmode.VerticalModeFormUI
import com.stripe.android.ui.core.elements.Mandate
import com.stripe.android.uicore.getOuterFormInsets
import com.stripe.android.uicore.strings.resolve
import com.stripe.android.uicore.stripeFormInsets
import com.stripe.android.uicore.utils.collectAsState

@Composable
internal fun FormScreenContent(
    interactor: VerticalModeFormInteractor,
    showsWalletsHeader: Boolean,
    onClick: () -> Unit,
    onProcessingCompleted: () -> Unit,
    state: SheetActivityStateHolder.State,
    onPrimaryButtonDisabledClick: () -> Unit,
) {
    val interactorState by interactor.state.collectAsState()

    DismissKeyboardOnProcessing(interactorState.isProcessing)

    VerticalModeFormUI(interactor = interactor, showsWalletHeader = showsWalletsHeader)
    USBankAccountMandate(state)
    FormActivityError(state)
    Spacer(Modifier.height(40.dp))
    FormActivityPrimaryButton(
        isFormScreen = true,
        state = state,
        onClick = onClick,
        onDisabledClick = onPrimaryButtonDisabledClick,
        onProcessingCompleted = onProcessingCompleted,
    )
    PaymentSheetContentPadding()
}

@Composable
internal fun USBankAccountMandate(
    state: SheetActivityStateHolder.State
) {
    SheetMandate(state.mandateText)
}

@Composable
internal fun SheetMandate(
    mandateText: ResolvableString?
) {
    mandateText?.let {
        Mandate(
            mandateText = it.resolve(),
            modifier = Modifier
                .padding(vertical = 8.dp)
                .padding(MaterialTheme.stripeFormInsets.getOuterFormInsets())
                .testTag(SHEET_MANDATE_TEST_TAG)
        )
    }
}

@Composable
internal fun FormActivityError(
    state: SheetActivityStateHolder.State
) {
    state.error?.let {
        ErrorMessage(
            error = it.resolve(),
            modifier = Modifier
                .padding(vertical = 8.dp)
                .padding(MaterialTheme.stripeFormInsets.getOuterFormInsets())
                .testTag(SHEET_ERROR_TEST_TAG)
        )
    }
}

@Composable
internal fun FormActivityPrimaryButton(
    isFormScreen: Boolean,
    state: SheetActivityStateHolder.State,
    onDisabledClick: () -> Unit,
    onClick: () -> Unit,
    onProcessingCompleted: () -> Unit,
) {
    Box(
        modifier = Modifier.padding(MaterialTheme.stripeFormInsets.getOuterFormInsets())
    ) {
        PrimaryButton(
            modifier = Modifier
                .testTag(SHEET_PRIMARY_BUTTON_TEST_TAG)
                .semantics {
                    if (!state.isEnabled) {
                        disabled()
                    }
                },
            label = state.primaryButtonLabel.resolve(),
            icon = state.primaryButtonIcon,
            enabled = state.isEnabled,
            onClick = onClick,
            onProcessingCompleted = onProcessingCompleted,
            processingState = state.processingState
        )
        if (isFormScreen && state.canClickWhileDisabled && !state.isEnabled && !state.isProcessing) {
            Box(
                modifier = Modifier
                    .testTag(SHEET_PRIMARY_BUTTON_DISABLED_OVERLAY_TEST_TAG)
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures { onDisabledClick() }
                    }
            )
        }
    }
}
