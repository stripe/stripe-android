@file:OptIn(ExperimentalTestApi::class)

package com.stripe.paymentelementtestpages

import androidx.annotation.RestrictTo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.stripe.android.paymentsheet.ui.FORM_ELEMENT_TEST_TAG
import com.stripe.android.paymentsheet.ui.GOOGLE_PAY_BUTTON_TEST_TAG
import com.stripe.android.paymentsheet.ui.PRIMARY_BUTTON_TEST_TAG
import com.stripe.android.paymentsheet.ui.SAVED_PAYMENT_METHOD_CARD_TEST_TAG
import com.stripe.android.paymentsheet.ui.SAVED_PAYMENT_OPTION_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_ERROR_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_LOADING_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_MANDATE_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_PRIMARY_BUTTON_DISABLED_OVERLAY_TEST_TAG
import com.stripe.android.paymentsheet.ui.SHEET_PRIMARY_BUTTON_TEST_TAG
import com.stripe.android.paymentsheet.ui.TEST_TAG_LIST
import com.stripe.android.paymentsheet.ui.TEST_TAG_MODIFY_BADGE
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_HEADER_PROMO_BADGE
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_HEADER_TITLE
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_NEW_PAYMENT_METHOD_ROW_BUTTON
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_PAYMENT_METHOD_VERTICAL_LAYOUT
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_SAVED_PAYMENT_METHOD_ROW_BUTTON
import com.stripe.android.testing.waitUntilWithIdle
import com.stripe.android.ui.core.elements.MANDATE_TEST_TAG
import com.stripe.android.ui.core.elements.SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG
import com.stripe.android.ui.core.elements.SET_AS_DEFAULT_PAYMENT_METHOD_TEST_TAG
import com.stripe.android.uicore.elements.DROPDOWN_MENU_CLICKABLE_TEST_TAG

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@SuppressWarnings("TooManyFunctions", "LargeClass")
class SheetPage(
    private val composeTestRule: ComposeTestRule,
) {
    val primaryButton: SemanticsNodeInteraction = composeTestRule.onNode(primaryButtonMatcher)
    val disabledPrimaryButtonOverlay: SemanticsNodeInteraction =
        composeTestRule.onNodeWithTag(SHEET_PRIMARY_BUTTON_DISABLED_OVERLAY_TEST_TAG)
    val error: SemanticsNodeInteraction = composeTestRule.onNodeWithTag(SHEET_ERROR_TEST_TAG)
    val mandate: SemanticsNodeInteraction = composeTestRule.onNodeWithTag(SHEET_MANDATE_TEST_TAG)

    val loading: SemanticsNodeInteraction = composeTestRule.onNodeWithTag(SHEET_LOADING_TEST_TAG)

    // The header has no container tag; expose its wallet buttons using their existing tags.
    val walletsHeader = composeTestRule.onAllNodes(
        hasTestTag(GOOGLE_PAY_BUTTON_TEST_TAG).or(hasTestTag("LinkButtonTestTag"))
    )

    val cardNumberText: SemanticsNodeInteraction = composeTestRule.onNode(hasText("Card number"))

    fun isVisible(): Boolean {
        return composeTestRule.onAllNodes(primaryButtonMatcher)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .isNotEmpty()
    }

    fun waitForCardForm() {
        waitForText("Card number")
    }

    fun fillOutCardDetails(fillOutZipCode: Boolean = true) {
        fillOutCardDetailsWithCardNumber("4242424242424242", fillOutZipCode)
    }

    fun fillOutCardDetailsWithCardNumber(cardNumber: String, fillOutZipCode: Boolean = true) {
        waitForCardForm()

        replaceText("Card number", cardNumber)
        fillExpirationDate("12/34")
        replaceText("CVC", "123")

        if (fillOutZipCode) {
            replaceText("ZIP Code", "12345")
        }
    }

    fun fillOutBillingCollectionDetails(
        name: String = "John Doe",
        email: String = "email@email.com",
        phone: String = "1234567890",
        addressLineOne: String = "123 Apple Street",
        city: String = "South San Francisco",
        zipCode: String = "12345"
    ) {
        waitForText("Full name")
        replaceText("Full name", name)

        waitForText("Email")
        replaceText("Email", email)

        waitForText("Phone number")
        replaceText("Phone number", phone)

        waitForText("Address line 1")
        replaceText("Address line 1", addressLineOne)

        waitForText("City")
        replaceText("City", city)

        waitForText("State")
        clickViewWithText("State")

        waitForText("California")
        clickViewWithText("California")

        waitForText("ZIP Code")
        replaceText("ZIP Code", zipCode)
    }

    fun clearCard() {
        waitForText("4242 4242 4242 4242")

        replaceText("4242 4242 4242 4242", "")
    }

    fun fillCard() {
        waitForText("Card number")
        replaceText("Card number", "4242424242424242")
    }

    fun fillOutLink() {
        waitForText("Save my info for faster checkout with Link")
        clickViewWithText("Save my info for faster checkout with Link")
    }

    fun fillOutFieldWithLabel(label: String, text: String) {
        waitForText(label)
        replaceText(label, text)
    }

    fun clickAndFillField(label: String, text: String) {
        waitForText(label)
        composeTestRule.onNode(hasText(label))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasText(label))
            .performTextReplacement(text)
    }

    fun clickSavedCard(last4: String) {
        val savedCardTagMatcher = hasTestTag(SAVED_PAYMENT_OPTION_TEST_TAG)
            .and(hasText(last4, substring = true))
        composeTestRule.waitUntilExactlyOneExists(savedCardTagMatcher)
        composeTestRule.onNode(savedCardTagMatcher).performClick()
    }

    fun clickSavedCardEditBadge(last4: String) {
        val badgeTagMatcher = hasTestTag(TEST_TAG_MODIFY_BADGE)
            .and(hasAnyAncestor(hasText(last4, substring = true)))
        composeTestRule.waitUntilExactlyOneExists(badgeTagMatcher)
        composeTestRule.onNode(badgeTagMatcher).performClick()
    }

    fun clickEditButton() {
        waitForText("EDIT")
        composeTestRule
            .onNodeWithText("EDIT")
            .performClick()
    }

    fun clickDoneButton() {
        waitForText("DONE")
        composeTestRule
            .onNodeWithText("DONE")
            .performClick()
    }

    fun clickOnSaveForFutureUsage() {
        waitForTag(SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG)
        clickViewWithTag(SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG)
    }

    fun clickOnLinkCheckbox() {
        waitForText("Save my info for faster checkout with Link")
        clickViewWithText("Save my info for faster checkout with Link")
    }

    fun fillOutLinkEmail(optionalLabel: Boolean = false) {
        val label = if (optionalLabel) "Email (optional)" else "Email"

        waitForText(label)
        replaceText(label, "email@email.com")
    }

    fun selectPhoneNumberCountry(country: String) {
        waitForText("Phone number")
        composeTestRule.onNode(hasTestTag("DropDown:tiny")).performClick()
        composeTestRule.onNode(hasText(country, substring = true)).performClick()
    }

    fun fillOutLinkPhone(phoneNumber: String = "+12113526421") {
        waitForText("Phone number", true)
        replaceText("Phone number", phoneNumber, true)
    }

    fun fillOutLinkName() {
        waitForText("Full name")
        replaceText("Full name", "John Doe")
    }

    fun fillOutCardDetailsWithCardBrandChoice(fillOutZipCode: Boolean = true) {
        waitForText("Card number")

        replaceText("Card number", "4000002500001001")
        fillExpirationDate("12/34")
        replaceText("CVC", "123")

        clickDropdownMenu()
        waitForText("Select card brand (optional)")
        clickViewWithText("Cartes Bancaires")

        if (fillOutZipCode) {
            replaceText("ZIP Code", "12345")
        }
    }

    fun fillOutCardDetailsWithCardBrandChoiceSelector(fillOutZipCode: Boolean = true) {
        waitForText("Card number")

        replaceText("Card number", "4000002500001001")
        fillExpirationDate("12/34")
        replaceText("CVC", "123")

        clickViewWithContentDescription("Cartes Bancaires")

        if (fillOutZipCode) {
            replaceText("ZIP Code", "12345")
        }
    }

    fun clickPrimaryButton() {
        clickPrimaryButtonWithoutWaitingForDismissal()

        composeTestRule.waitUntilWithIdle("sheet primary button to disappear") {
            composeTestRule
                .onAllNodes(primaryButtonMatcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isEmpty()
        }

        composeTestRule.waitForIdle()
    }

    fun clickPrimaryButtonWithoutWaitingForDismissal() {
        waitUntilPrimaryButtonIsEnabled()

        primaryButton
            .performScrollTo()
            .performClick()
    }

    fun assertPrimaryButton(expectedStateDescription: String, canPay: Boolean) {
        primaryButton
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasText(expectedStateDescription))

        if (canPay) {
            primaryButton.assertIsEnabled()
        } else {
            primaryButton.assertIsNotEnabled()
        }
    }

    fun assertErrorMessageShown() {
        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodesWithTag(SHEET_ERROR_TEST_TAG)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }

        composeTestRule.onNodeWithTag(SHEET_ERROR_TEST_TAG).assertIsDisplayed()
    }

    fun fillCvcRecollection(cvc: String) {
        waitForText("Confirm your CVC")
        composeTestRule
            .onNodeWithText("CVC")
            .performTextInput(cvc)
    }

    fun clickViewWithText(text: String) {
        composeTestRule.onNode(hasText(text))
            .performScrollTo()
            .performClick()
    }

    fun clickViewWithTag(testTag: String) {
        composeTestRule.onNode(hasTestTag(testTag))
            .performScrollTo()
            .performClick()
    }

    fun clickViewWithContentDescription(description: String) {
        composeTestRule.onNode(hasContentDescription(description))
            .performScrollTo()
            .performClick()
    }

    fun waitForTag(testTag: String) {
        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodes(hasTestTag(testTag))
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    fun waitForText(text: String, substring: Boolean = false) {
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodes(hasText(text, substring = substring))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    fun waitForContentDescription(description: String) {
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule
                .onAllNodes(hasContentDescription(description))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    fun assertNoText(text: String, substring: Boolean = false) {
        composeTestRule
            .onAllNodes(hasText(text, substring = substring))
            .fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
    }

    fun addPaymentMethod() {
        waitForText("+ Add")

        composeTestRule.onNode(hasTestTag("${SAVED_PAYMENT_METHOD_CARD_TEST_TAG}_+ Add"))
            .performClick()
    }

    fun replaceText(label: String, text: String, isLabelSubstring: Boolean = false) {
        composeTestRule.onNode(hasText(label, substring = isLabelSubstring))
            .performScrollTo()
            .performTextReplacement(text)
    }

    fun fillExpirationDate(text: String) {
        composeTestRule.onNode(hasContentDescription(value = "Expiration date", substring = true))
            .performTextReplacement(text)
    }

    private fun clickDropdownMenu() {
        composeTestRule.onNode(hasTestTag(DROPDOWN_MENU_CLICKABLE_TEST_TAG))
            .performScrollTo()
            .performClick()
    }

    fun checkSaveForFuture() {
        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodes(hasTestTag(SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG).and(isEnabled()))
                .fetchSemanticsNodes(
                    atLeastOneRootRequired = false
                ).isNotEmpty()
        }
        composeTestRule.onNode(hasTestTag(SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
    }

    fun checkSetAsDefaultCheckbox() {
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(
                hasTestTag(SET_AS_DEFAULT_PAYMENT_METHOD_TEST_TAG).and(isEnabled())
            ).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        composeTestRule.onNode(hasTestTag(SET_AS_DEFAULT_PAYMENT_METHOD_TEST_TAG))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
    }

    fun assertNoSetAsDefaultCheckbox() {
        composeTestRule.onAllNodesWithTag(
            SET_AS_DEFAULT_PAYMENT_METHOD_TEST_TAG
        ).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
    }

    fun assertSetAsDefaultCheckboxNotChecked() {
        val testTag = SET_AS_DEFAULT_PAYMENT_METHOD_TEST_TAG
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(
                hasTestTag(testTag).and(isToggleable()).and(isOff())
            ).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    fun assertSetAsDefaultCheckboxChecked() {
        val testTag = SET_AS_DEFAULT_PAYMENT_METHOD_TEST_TAG
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(
                hasTestTag(testTag).and(isToggleable()).and(isOn())
            ).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    fun assertNoSaveForFutureCheckbox() {
        composeTestRule.onNodeWithTag(SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG)
            .assertDoesNotExist()
    }

    fun assertSaveForFutureCheckboxNotChecked() {
        val testTag = SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(
                hasTestTag(testTag).and(isToggleable()).and(isOff())
            ).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    fun assertSaveForFutureUseCheckboxChecked() {
        val testTag = SAVE_FOR_FUTURE_CHECKBOX_TEST_TAG
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(
                hasTestTag(testTag).and(isToggleable()).and(isOn())
            ).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    fun waitUntilVisible() {
        composeTestRule.waitUntilWithIdle {
            isVisible()
        }
    }

    fun waitUntilMissing() {
        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodes(primaryButtonMatcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isEmpty()
        }
    }

    fun clickOnLpm(code: String, forVerticalMode: Boolean = false) {
        composeTestRule.waitForIdle()
        waitUntilVisible()

        if (forVerticalMode) {
            composeTestRule.waitUntilWithIdle {
                composeTestRule
                    .onAllNodes(hasTestTag(TEST_TAG_PAYMENT_METHOD_VERTICAL_LAYOUT))
                    .fetchSemanticsNodes(atLeastOneRootRequired = false)
                    .isNotEmpty()
            }

            composeTestRule.onNode(hasTestTag("${TEST_TAG_NEW_PAYMENT_METHOD_ROW_BUTTON}_$code"))
                .performScrollTo()
                .performClick()
        } else {
            composeTestRule.waitUntilExactlyOneExists(
                hasTestTag(FORM_ELEMENT_TEST_TAG)
            )

            val paymentMethodMatcher = hasTestTag(TEST_TAG_LIST + code)

            composeTestRule.onNodeWithTag(TEST_TAG_LIST, true)
                .performScrollToNode(paymentMethodMatcher)
            composeTestRule.waitForIdle()
            composeTestRule
                .onNode(paymentMethodMatcher)
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
        }

        composeTestRule.waitForIdle()
    }

    fun assertLayout(isVerticalMode: Boolean) {
        val testTagForLayout = if (isVerticalMode) {
            TEST_TAG_PAYMENT_METHOD_VERTICAL_LAYOUT
        } else {
            TEST_TAG_LIST
        }

        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(
                hasTestTag(testTagForLayout)
            )
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag(testTagForLayout).assertExists()
    }

    fun assertIsOnFormPage() {
        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodes(hasTestTag(FORM_ELEMENT_TEST_TAG))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    fun assertLpmSelected(code: String) {
        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodes(hasTestTag("${TEST_TAG_NEW_PAYMENT_METHOD_ROW_BUTTON}_$code").and(isSelected()))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    fun fillOutKonbini(fullName: String, email: String, phone: String) {
        replaceText("Full name", fullName)
        replaceText("Email", email)
        replaceText("Phone (optional)", phone)
    }

    fun assertGooglePayIsDisplayed() {
        composeTestRule.onNode(hasTestTag(GOOGLE_PAY_BUTTON_TEST_TAG)).assertIsDisplayed()
    }

    fun assertHasMandate(mandateText: String, substring: Boolean = false) {
        composeTestRule
            .onNode(hasText(mandateText, substring = substring))
            .assertExists()
    }

    fun assertMandateIsMissing() {
        waitUntilVisible()
        assertIsOnFormPage()

        composeTestRule.onNodeWithTag(MANDATE_TEST_TAG)
            .assertDoesNotExist()

        composeTestRule.onNodeWithTag(SHEET_MANDATE_TEST_TAG)
            .assertDoesNotExist()
    }

    fun assertSavedSelection(paymentMethodId: String) {
        waitUntilVisible()

        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(
                hasTestTag("${TEST_TAG_SAVED_PAYMENT_METHOD_ROW_BUTTON}_$paymentMethodId")
                    .and(isSelected())
            ).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    fun assertTitle(title: String) {
        waitUntilVisible()
        composeTestRule.onNodeWithTag(TEST_TAG_HEADER_TITLE).assertTextEquals(title)
    }

    fun clickDisabledPrimaryButton() {
        waitUntilVisible()

        composeTestRule.waitUntilWithIdle(
            conditionDescription = "sheet primary button to become disabled",
        ) {
            composeTestRule.onAllNodes(
                primaryButtonMatcher.and(isNotEnabled())
            ).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }

        disabledPrimaryButtonOverlay
            .performScrollTo()
            .performTouchInput { click() }

        composeTestRule.waitForIdle()
    }

    fun assertCardNumberError(errorMessage: String) {
        composeTestRule.waitUntilWithIdle(
            conditionDescription = "card number field to show error '$errorMessage'",
        ) {
            composeTestRule.onAllNodes(
                hasText("Card number").and(
                    SemanticsMatcher.expectValue(SemanticsProperties.Error, errorMessage)
                )
            ).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    fun assertPrimaryButtonIsEnabled() {
        waitUntilPrimaryButtonIsEnabled()
        primaryButton.assertIsEnabled()
    }

    fun assertErrorIsShown(message: String) {
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(hasTestTag(SHEET_ERROR_TEST_TAG).and(hasText(message)))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        composeTestRule.onNode(hasTestTag(SHEET_ERROR_TEST_TAG).and(hasText(message)))
            .performScrollTo()
            .assertIsDisplayed()
    }

    fun assertMandateIsShown() {
        waitUntilVisible()

        composeTestRule.onNodeWithTag(SHEET_MANDATE_TEST_TAG)
            .assertExists()
    }

    fun assertHeaderPromoBadgeIsDisplayed(text: String) {
        waitUntilVisible()

        val matcher = hasTestTag(TEST_TAG_HEADER_PROMO_BADGE).and(
            hasAnyDescendant(hasText(text, substring = true))
        )
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(matcher, useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }

        composeTestRule.onNode(matcher, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    fun waitUntilHeaderPromoBadgeIsMissing() {
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodesWithTag(TEST_TAG_HEADER_PROMO_BADGE)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isEmpty()
        }

        composeTestRule.onNodeWithTag(TEST_TAG_HEADER_PROMO_BADGE)
            .assertDoesNotExist()
    }

    private fun waitUntilPrimaryButtonIsEnabled() {
        composeTestRule.waitUntilWithIdle {
            composeTestRule.onAllNodes(primaryButtonMatcher.and(isEnabled()))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    companion object {
        // Prefer the button itself when the shared tag is on its containing Box.
        val primaryButtonMatcher: SemanticsMatcher = hasTestTag(PRIMARY_BUTTON_TEST_TAG)
            .or(
                hasTestTag(SHEET_PRIMARY_BUTTON_TEST_TAG)
                    .and(hasAnyDescendant(hasTestTag(PRIMARY_BUTTON_TEST_TAG)).not())
            )
    }
}
