package com.stripe.android.paymentsheet.navigation

import app.cash.turbine.Turbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.paymentsheet.ui.SheetTitle
import com.stripe.android.paymentsheet.verticalmode.VerticalModeFormInteractor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.mock

internal class PaymentSheetScreenVerticalModeFormTest {
    @Test
    fun `form header follows interactor state`() = runTest {
        val initialHeader = requireNotNull(
            PaymentMethodUIResolver(PaymentMethodMetadataFactory.create()).formHeaderInformationForCode(
                "card", customerHasSavedPaymentMethods = false
            )
        )
        val interactor = RecordingFormInteractor(
            MutableStateFlow(
                VerticalModeFormInteractor.State(
                    selectedPaymentMethodCode = "card",
                    isProcessing = false,
                    isValidating = false,
                    usBankAccountFormArguments = mock(),
                    formArguments = mock(),
                    formElements = emptyList(),
                    headerInformation = initialHeader,
                )
            )
        )
        val screen = PaymentSheetScreen.VerticalModeForm(interactor)
        screen.title(isCompleteFlow = true, isWalletEnabled = true).test {
            assertThat(awaitItem()).isNull()
        }
        val updatedHeader = initialHeader.copy(displayName = "Updated title".resolvableString, promoBadge = "$5")

        screen.title(isCompleteFlow = true, isWalletEnabled = false).test {
            assertThat(awaitItem()).isEqualTo(SheetTitle.PaymentMethod(initialHeader))
            interactor.state.value = interactor.state.value.copy(headerInformation = updatedHeader)
            assertThat(awaitItem()).isEqualTo(SheetTitle.PaymentMethod(updatedHeader))
            interactor.state.value = interactor.state.value.copy(headerInformation = null)
            assertThat(awaitItem()).isNull()
        }
        interactor.closeCalls.ensureAllEventsConsumed()
    }

    @Test
    fun `screen close delegates to interactor close`() = runTest {
        val interactor = RecordingFormInteractor()
        PaymentSheetScreen.VerticalModeForm(interactor).close()
        assertThat(interactor.closeCalls.awaitItem()).isEqualTo(Unit)
        interactor.closeCalls.ensureAllEventsConsumed()
    }

    private class RecordingFormInteractor(
        override val state: MutableStateFlow<VerticalModeFormInteractor.State> = MutableStateFlow(mock()),
    ) : VerticalModeFormInteractor {
        val closeCalls = Turbine<Unit>()

        override fun handleViewAction(viewAction: VerticalModeFormInteractor.ViewAction) {
            throw AssertionError("Not implemented")
        }

        override fun close() {
            closeCalls.add(Unit)
        }
    }
}
