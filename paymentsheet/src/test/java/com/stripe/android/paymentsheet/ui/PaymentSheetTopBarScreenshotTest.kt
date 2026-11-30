package com.stripe.android.paymentsheet.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.FormHeaderInformation
import com.stripe.android.screenshottesting.FontSize
import com.stripe.android.screenshottesting.PaparazziRule
import com.stripe.android.screenshottesting.SystemAppearance
import com.stripe.android.utils.screenshots.PaymentSheetAppearance
import org.junit.Rule
import org.junit.Test
import com.stripe.android.ui.core.R as StripeUiCoreR

class PaymentSheetTopBarScreenshotTest {

    @get:Rule
    val paparazzi = PaparazziRule(
        SystemAppearance.entries,
        FontSize.entries,
        PaymentSheetAppearance.entries,
        boxModifier = Modifier.padding(0.dp).fillMaxWidth(),
    )

    @Test
    fun testLoading() {
        snapshot(canNavigateBack = false)
    }

    @Test
    fun testPaymentMethodsScreen() {
        snapshot(canNavigateBack = false, showEditMenu = true)
    }

    @Test
    fun testPaymentMethodsScreenEditing() {
        snapshot(canNavigateBack = false, showEditMenu = true, isEditing = true)
    }

    @Test
    fun testAddPaymentMethodScreen() {
        snapshot(canNavigateBack = true)
    }

    @Test
    fun testCloseWithTitle() {
        snapshot(title = SheetTitle.Text("Add payment info".resolvableString), canNavigateBack = false)
    }

    @Test
    fun testBackWithTitleAndEditMenu() {
        snapshot(title = SheetTitle.Text("Manage cards".resolvableString), canNavigateBack = true, showEditMenu = true)
    }

    @Test
    fun testLongTitleWithEditMenu() {
        snapshot(
            title = SheetTitle.Text("Select your payment method from the options below".resolvableString),
            canNavigateBack = false,
            showEditMenu = true,
            isEditing = true,
        )
    }

    @Test
    fun testFormTitleWithIcon() {
        snapshot(canNavigateBack = true, title = SheetTitle.PaymentMethod(formHeaderInformation()))
    }

    @Test
    fun testFormTitleWithoutIcon() {
        snapshot(
            canNavigateBack = false,
            title = SheetTitle.PaymentMethod(
                formHeaderInformation().copy(
                    displayName = "Add a card".resolvableString,
                    shouldShowIcon = false,
                )
            ),
        )
    }

    @Test
    fun testDisabledFormTitle() {
        snapshot(canNavigateBack = true, title = SheetTitle.PaymentMethod(formHeaderInformation()), isEnabled = false)
    }

    @Test
    fun testInstantDebitsFormTitleWithPromoBadge() {
        snapshot(canNavigateBack = true, title = SheetTitle.PaymentMethod(instantDebitsFormHeaderInformation()))
    }

    private fun snapshot(
        canNavigateBack: Boolean,
        title: SheetTitle? = null,
        showEditMenu: Boolean = false,
        isEditing: Boolean = false,
        isEnabled: Boolean = true,
    ) {
        paparazzi.snapshot {
            PaymentSheetTopBar(
                state = PaymentSheetTopBarState(
                    showEditMenu = showEditMenu,
                    isEditing = isEditing,
                    onEditIconPressed = {},
                ),
                title = title,
                canNavigateBack = canNavigateBack,
                isEnabled = isEnabled,
                onNavigationIconPressed = {},
            )
        }
    }

    private fun formHeaderInformation() = FormHeaderInformation(
        displayName = "Cash App Pay".resolvableString,
        shouldShowIcon = true,
        iconResource = StripeUiCoreR.drawable.stripe_ic_paymentsheet_pm_cash_app_pay,
        iconResourceNight = null,
        lightThemeIconUrl = null,
        darkThemeIconUrl = null,
        iconRequiresTinting = false,
        promoBadge = null,
    )

    private fun instantDebitsFormHeaderInformation() = FormHeaderInformation(
        displayName = StripeUiCoreR.string.stripe_paymentsheet_payment_method_instant_debits.resolvableString,
        shouldShowIcon = true,
        iconResource = StripeUiCoreR.drawable.stripe_ic_paymentsheet_pm_bank,
        iconResourceNight = null,
        lightThemeIconUrl = null,
        darkThemeIconUrl = null,
        iconRequiresTinting = true,
        promoBadge = "$5",
        outlinedIconResource = StripeUiCoreR.drawable.stripe_ic_paymentsheet_pm_bank_outlined,
    )
}
