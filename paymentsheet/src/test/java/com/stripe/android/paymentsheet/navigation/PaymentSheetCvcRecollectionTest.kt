package com.stripe.android.paymentsheet.navigation

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.paymentsheet.FakeCvcRecollectionInteractor
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.paymentdatacollection.cvcrecollection.CvcCompletionState
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.ui.SheetTitle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.mock

internal class PaymentSheetCvcRecollectionTest {
    @Test
    fun `buy button returns correct state`() = runTest {
        PaymentSheetScreen.CvcRecollection(mock())
            .buyButtonState.test {
                assertThat(awaitItem())
                    .isEqualTo(
                        BuyButtonState(
                            visible = true,
                            buyButtonOverride = BuyButtonState.BuyButtonOverride(
                                label = resolvableString(R.string.stripe_paymentsheet_confirm),
                                icon = PrimaryButtonIcon.None
                            )
                        )
                    )
            }
    }

    @Test
    fun `top bar returns correct state`() = runTest {
        val interactor = FakeCvcRecollectionInteractor()
        PaymentSheetScreen.CvcRecollection(interactor)
            .topBarState().test {
                val itemOne = awaitItem()
                assertThat(itemOne?.isEditing).isTrue()

                interactor.updateCompletionState(CvcCompletionState.Completed("555"))

                val itemTwo = awaitItem()
                assertThat(itemTwo?.isEditing).isFalse()
            }
    }

    @Test
    fun `title returns confirm your cvc`() = runTest {
        PaymentSheetScreen.CvcRecollection(FakeCvcRecollectionInteractor())
            .title(isCompleteFlow = true, isWalletEnabled = false).test {
                assertThat(awaitItem())
                    .isEqualTo(SheetTitle.Text(R.string.stripe_paymentsheet_confirm_your_cvc.resolvableString))
            }
    }
}
