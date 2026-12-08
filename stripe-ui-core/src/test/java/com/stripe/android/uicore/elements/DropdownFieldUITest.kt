package com.stripe.android.uicore.elements

import android.util.SparseArray
import android.view.View
import android.view.ViewStructure
import android.view.autofill.AutofillValue
import android.widget.EditText
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.google.common.truth.Truth.assertThat
import com.stripe.android.testing.createComposeCleanupRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class DropdownFieldUITest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @Test
    fun `country code autofill updates selection and canonical value`() {
        val controller = countryController(setOf("AT", "IT"), Locale.US)

        runScenario(controller) {
            assertCountryAutofill()
            autofill("IT")

            assertThat(controller.rawFieldValue.value).isEqualTo("IT")
            composeTestRule.onNodeWithText("Italy").assertIsDisplayed()
        }
    }

    @Test
    fun `undecorated country name autofill updates selection and canonical value`() {
        val controller = countryController(setOf("AT", "IT"), Locale.US)

        runScenario(controller) {
            assertCountryAutofill()
            autofill("Italy")

            assertThat(controller.rawFieldValue.value).isEqualTo("IT")
            composeTestRule.onNodeWithText("Italy").assertIsDisplayed()
        }
    }

    @Test
    fun `localized country name autofill uses the configured locale`() {
        val controller = countryController(setOf("AT", "IT"), Locale.FRANCE)

        runScenario(controller) {
            assertCountryAutofill()
            autofill("Italie")

            assertThat(controller.rawFieldValue.value).isEqualTo("IT")
            composeTestRule.onNodeWithText("Italie").assertIsDisplayed()
        }
    }

    @Test
    fun `country autofill preserves the allowed country list`() {
        val controller = countryController(setOf("AT", "US"), Locale.US)

        runScenario(controller) {
            assertCountryAutofill()
            autofill("Italy")

            assertThat(controller.rawFieldValue.value).isEqualTo("US")
            composeTestRule.onNodeWithText("United States").assertIsDisplayed()
        }
    }

    @Test
    fun `country selector without an autofill type does not register autofill`() {
        val controller = DropdownFieldController(
            CountryConfig(
                onlyShowCountryCodes = setOf("AT", "IT"),
                locale = Locale.US,
                autofillType = null,
            ),
            initialValue = "AT",
        )

        runScenario(controller) {
            assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentType))
            assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnFillData))
        }
    }

    @Test
    fun `phone number keeps its national hint without registering address country`() {
        val controller = PhoneNumberController.createPhoneNumberController(
            initiallySelectedCountryCode = "US",
        )

        composeTestRule.setContent {
            PhoneNumberElementUI(enabled = true, controller = controller)
        }

        composeTestRule.onNodeWithTag("DropDown:tiny").assertIsDisplayed()
        composeTestRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentType, ContentType.AddressCountry),
            useUnmergedTree = true,
        ).assertCountEquals(0)
        composeTestRule.onNodeWithTag(PHONE_NUMBER_TEXT_FIELD_TAG)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentType, ContentType.PhoneNumberNational))
    }

    @Test
    fun `Android can autofill the state picker as an enabled text field`() {
        val controller = DropdownFieldController(AdministrativeAreaConfig(AdministrativeAreaConfig.Country.US()))
        val field = mock<ViewStructure>()
        val root = mock<ViewStructure> { on { newChild(0) } doReturn field }
        lateinit var view: View
        composeTestRule.setContent {
            view = LocalView.current
            DropDown(controller = controller, enabled = true)
        }

        composeTestRule.runOnIdle {
            view.onProvideAutofillVirtualStructure(root, 0)
            verify(root).addChildCount(1)
            verify(field).setAutofillHints(arrayOf("addressRegion"))
            verify(field).setAutofillType(View.AUTOFILL_TYPE_TEXT)
            verify(field).setClassName(EditText::class.java.name)
            verify(field, never()).setEnabled(false)
            val virtualId = argumentCaptor<Int>()
            verify(field).setAutofillId(any(), virtualId.capture())

            val values = SparseArray<AutofillValue>()
            values.put(virtualId.firstValue, AutofillValue.forText("OH"))
            view.autofill(values)
        }

        composeTestRule.onNodeWithText("Ohio").assertIsDisplayed()
        assertThat(controller.rawFieldValue.value).isEqualTo("OH")
    }

    @Test
    fun `tapping the autofillable state field still opens the picker`() {
        val controller = DropdownFieldController(AdministrativeAreaConfig(AdministrativeAreaConfig.Country.US()))

        runScenario(controller) {
            composeTestRule.onNodeWithText("State").performClick()
            composeTestRule.onNodeWithText("Alaska").performClick()

            assertThat(controller.rawFieldValue.value).isEqualTo("AK")
        }
    }

    @Test
    fun `disabled state picker does not offer region autofill`() {
        val controller = DropdownFieldController(AdministrativeAreaConfig(AdministrativeAreaConfig.Country.US()))

        runScenario(controller, enabled = false) {
            composeTestRule.onAllNodes(
                SemanticsMatcher.expectValue(SemanticsProperties.ContentType, ContentType.AddressRegion),
                useUnmergedTree = true,
            ).assertCountEquals(0)
        }
    }

    private fun countryController(countryCodes: Set<String>, locale: Locale): DropdownFieldController {
        val controller = DropdownFieldController(
            CountryConfig(
                onlyShowCountryCodes = countryCodes,
                locale = locale,
                autofillType = ContentType.AddressCountry,
            ),
            initialValue = "AT",
        )
        assertThat(controller.rawFieldValue.value).isEqualTo("AT")
        return controller
    }

    private fun runScenario(
        controller: DropdownFieldController,
        enabled: Boolean = true,
        block: SemanticsNodeInteraction.() -> Unit,
    ) {
        composeTestRule.setContent {
            DropDown(
                controller = controller,
                enabled = enabled,
            )
        }

        composeTestRule.onNodeWithTag("DropDown:normal").block()
    }

    private fun SemanticsNodeInteraction.assertCountryAutofill() {
        assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentType, ContentType.AddressCountry))
        assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDataType, ContentDataType.Text))
    }

    private fun SemanticsNodeInteraction.autofill(value: String) {
        performSemanticsAction(SemanticsActions.OnFillData) { action ->
            assertThat(action(requireNotNull(FillableData.createFromText(value)))).isTrue()
        }
    }
}
