package com.stripe.android.common.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.uicore.elements.SimpleTextFieldConfig
import com.stripe.android.uicore.elements.SimpleTextFieldController
import com.stripe.android.uicore.elements.TextField
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class BottomSheetScaffoldTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `focusing the last text field reveals the content below it`() = runScenario {
        focus(LAST_FIELD_TEST_TAG)

        composeRule.onNodeWithTag(PRIMARY_BUTTON_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(LAST_FIELD_TEST_TAG).assertIsDisplayed()
        assertThat(scrollState.value).isEqualTo(scrollState.maxValue)
    }

    @Test
    fun `focusing a text field that is not the last one does not reveal the content below the form`() = runScenario {
        focus(FIRST_FIELD_TEST_TAG)

        composeRule.onNodeWithTag(PRIMARY_BUTTON_TEST_TAG).assertIsNotDisplayed()
        assertThat(scrollState.value).isEqualTo(0)
    }

    @Test
    fun `revealing the content below the last text field keeps the text field visible`() = runScenario(
        // More content below the last field than fits in the viewport along with the field.
        spaceBelowLastField = VIEWPORT_HEIGHT,
    ) {
        focus(LAST_FIELD_TEST_TAG)

        composeRule.onNodeWithTag(LAST_FIELD_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(PRIMARY_BUTTON_TEST_TAG).assertIsNotDisplayed()
        assertThat(scrollState.value).isLessThan(scrollState.maxValue)
    }

    private fun runScenario(
        spaceBelowLastField: Dp = 0.dp,
        block: TestScenario.() -> Unit,
    ) {
        val scrollState = ScrollState(initial = 0)

        composeRule.setContent {
            BottomSheetScaffold(
                topBar = {},
                content = {
                    TestTextField(testTag = FIRST_FIELD_TEST_TAG, imeAction = ImeAction.Next)
                    Spacer(Modifier.height(VIEWPORT_HEIGHT))
                    TestTextField(testTag = LAST_FIELD_TEST_TAG, imeAction = ImeAction.Done)
                    Spacer(Modifier.height(spaceBelowLastField))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag(PRIMARY_BUTTON_TEST_TAG)
                    )
                },
                modifier = Modifier.height(VIEWPORT_HEIGHT),
                scrollState = scrollState,
            )
        }

        block(TestScenario(scrollState))
    }

    private fun focus(testTag: String) {
        composeRule.onNodeWithTag(testTag).performScrollTo()
        // Bringing the field into view must not have revealed the content below it already.
        composeRule.onNodeWithTag(PRIMARY_BUTTON_TEST_TAG).assertIsNotDisplayed()
        composeRule.onNodeWithTag(testTag).performClick()
        composeRule.waitForIdle()
    }

    private data class TestScenario(val scrollState: ScrollState)

    private companion object {
        const val FIRST_FIELD_TEST_TAG = "first_field"
        const val LAST_FIELD_TEST_TAG = "last_field"
        const val PRIMARY_BUTTON_TEST_TAG = "primary_button"

        val VIEWPORT_HEIGHT = 300.dp
    }
}

@Composable
private fun TestTextField(testTag: String, imeAction: ImeAction) {
    TextField(
        textFieldController = remember {
            SimpleTextFieldController(SimpleTextFieldConfig(label = testTag.resolvableString))
        },
        enabled = true,
        imeAction = imeAction,
        modifier = Modifier.testTag(testTag),
    )
}
