package com.stripe.android.paymentsheet

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.images.Image
import com.stripe.android.core.images.image
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.ui.NewPaymentMethodTabLayoutUI
import com.stripe.android.paymentsheet.ui.TEST_TAG_ICON_FROM_RES
import com.stripe.android.testing.FakeStripeImageLoader
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.ui.core.R
import com.stripe.android.uicore.IconStyle
import com.stripe.android.uicore.LocalIconStyle
import com.stripe.android.uicore.image.TEST_TAG_IMAGE_FROM_URL
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test

@RunWith(RobolectricTestRunner::class)
class PaymentMethodsUITest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    private val workingUrl = "working-url"
    private val brokenUrl = "broken-url"
    private val simpleBitmap = Bitmap.createBitmap(
        10,
        10,
        Bitmap.Config.ARGB_8888
    )

    @Test
    fun whenIconUrlIsPresent_iconUrlIsUsed() = runTest {
        testIcons(
            icon = workingUrl.image,
            placeholder = R.drawable.stripe_ic_paymentsheet_pm_affirm.image,
            expectedTestTag = TEST_TAG_IMAGE_FROM_URL
        )
    }

    @Test
    fun whenIconUrlIsMissing_iconFromResIsUsed() = runTest {
        testIcons(
            icon = R.drawable.stripe_ic_paymentsheet_pm_affirm.image,
            expectedTestTag = TEST_TAG_ICON_FROM_RES
        )
    }

    @Test
    fun whenIconUrlIsPresent_failsToLoad_fallsBackToIconFromRes() = runTest {
        testIcons(
            icon = brokenUrl.image,
            placeholder = R.drawable.stripe_ic_paymentsheet_pm_affirm.image,
            expectedTestTag = TEST_TAG_ICON_FROM_RES
        )
    }

    @Test
    fun whenIconUrlFailsToLoad_urlPlaceholderIsShown() = runTest {
        testIcons(
            icon = brokenUrl.image,
            placeholder = workingUrl.image,
            expectedTestTag = TEST_TAG_IMAGE_FROM_URL,
        )
    }

    @Test
    fun outlinedUrlIsUsedInsteadOfFilledDrawable() = runTest {
        testIcons(
            icon = R.drawable.stripe_ic_paymentsheet_pm_affirm.image,
            outlinedIcon = workingUrl.image,
            iconStyle = IconStyle.Outlined,
            expectedTestTag = TEST_TAG_IMAGE_FROM_URL,
        )
    }

    @Test
    fun outlinedDrawableIsUsedInsteadOfFilledUrl() = runTest {
        testIcons(
            icon = workingUrl.image,
            outlinedIcon = R.drawable.stripe_ic_paymentsheet_pm_bank_outlined.image,
            iconStyle = IconStyle.Outlined,
            expectedTestTag = TEST_TAG_ICON_FROM_RES,
        )
    }

    @Test
    fun failedOutlinedUrlWithoutPlaceholderDoesNotShowFilledDrawable() = runTest {
        val loader = showTab(
            icon = R.drawable.stripe_ic_paymentsheet_pm_affirm.image,
            placeholder = null,
            outlinedIcon = brokenUrl.image,
            iconStyle = IconStyle.Outlined,
        )

        composeTestRule.waitForIdle()
        assertThat(loader.awaitLoadCall().url).isEqualTo(brokenUrl)
        composeTestRule.onNodeWithTag(TEST_TAG_ICON_FROM_RES, useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TEST_TAG_IMAGE_FROM_URL, useUnmergedTree = true).assertDoesNotExist()
        loader.ensureAllEventsConsumed()
    }

    private fun testIcons(
        icon: Image,
        placeholder: Image? = null,
        expectedTestTag: String,
        outlinedIcon: Image? = null,
        iconStyle: IconStyle = IconStyle.Filled,
    ) {
        showTab(icon, placeholder, outlinedIcon, iconStyle)
        composeTestRule.onNodeWithTag(expectedTestTag, useUnmergedTree = true).assertExists()
    }

    private fun showTab(
        icon: Image,
        placeholder: Image?,
        outlinedIcon: Image?,
        iconStyle: IconStyle,
    ): FakeStripeImageLoader {
        val imageLoader = FakeStripeImageLoader(
            loadResultByUrl = mapOf(
                workingUrl to Result.success(simpleBitmap),
                brokenUrl to Result.failure(Throwable()),
            ),
        )

        val paymentMethods = listOf(
            SupportedPaymentMethod(
                code = "example_pm",
                displayName = R.string.stripe_paymentsheet_payment_method_affirm.resolvableString,
                icons = PaymentMethodIcons(light = icon, placeholder = placeholder),
                outlinedIcon = outlinedIcon,
                iconRequiresTinting = false,
            )
        )
        composeTestRule.setContent {
            CompositionLocalProvider(LocalIconStyle provides iconStyle) {
                NewPaymentMethodTabLayoutUI(
                    paymentMethods = paymentMethods,
                    selectedIndex = 0,
                    isEnabled = true,
                    incentive = null,
                    onItemSelectedListener = {},
                    imageLoader = imageLoader,
                )
            }
        }

        return imageLoader
    }
}
