package com.stripe.android.paymentsheet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.stripe.android.core.images.IdentifierImage
import com.stripe.android.core.images.Image
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.paymentsheet.R
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.uicore.image.TEST_TAG_IMAGE_FROM_URL
import com.stripe.android.utils.FakeStripeImageLoader
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestParameterInjector
import org.robolectric.annotation.GraphicsMode
import androidx.compose.foundation.Image as ComposeImage

@RunWith(RobolectricTestParameterInjector::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class PaymentMethodIconTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `displays the image`(@TestParameter type: ImageType) {
        val image = type.image()
        assertDisplaysImage(expected = image, icon = image, placeholder = null)
    }

    @Test
    fun `displays the placeholder when the icon fails to load`(@TestParameter type: ImageType) {
        val placeholder = type.image()
        assertDisplaysImage(expected = placeholder, icon = UrlImage("missing"), placeholder = placeholder)
    }

    @Test
    fun `tints the icon when it requires tinting`(@TestParameter type: ImageType) {
        val image = type.image()
        assertDisplaysImage(
            expected = image,
            icon = image,
            placeholder = null,
            iconRequiresTinting = true,
            placeholderRequiresTinting = false,
            expectedIsTinted = true,
        )
    }

    @Test
    fun `tints a remote placeholder when the placeholder requires tinting`() {
        val placeholder = ImageType.Url.image()
        assertDisplaysImage(
            expected = placeholder,
            icon = UrlImage("missing"),
            placeholder = placeholder,
            iconRequiresTinting = false,
            placeholderRequiresTinting = true,
            expectedIsTinted = true,
        )
    }

    @Test
    fun `tints the placeholder when only the placeholder requires tinting`() {
        val placeholder = ImageType.Identifier.image()
        assertDisplaysImage(
            expected = placeholder,
            icon = UrlImage("missing"),
            placeholder = placeholder,
            iconRequiresTinting = false,
            placeholderRequiresTinting = true,
            expectedIsTinted = true,
        )
    }

    @Test
    fun `leaves the placeholder untinted when only the icon requires tinting`() {
        val placeholder = ImageType.Identifier.image()
        assertDisplaysImage(
            expected = placeholder,
            icon = UrlImage("missing"),
            placeholder = placeholder,
            iconRequiresTinting = true,
            placeholderRequiresTinting = false,
            expectedIsTinted = false,
        )
    }

    private fun assertDisplaysImage(
        expected: Image,
        icon: Image,
        placeholder: Image?,
        iconRequiresTinting: Boolean = false,
        placeholderRequiresTinting: Boolean = false,
        expectedIsTinted: Boolean = false,
    ) {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.MAGENTA)
        }
        val loader = FakeStripeImageLoader(images = mapOf("available" to bitmap))
        val size = Modifier.size(24.dp)
        composeRule.setContent {
            Row {
                PaymentMethodIcon(
                    icon = icon,
                    placeholder = placeholder,
                    imageLoader = loader,
                    iconRequiresTinting = iconRequiresTinting,
                    placeholderRequiresTinting = placeholderRequiresTinting,
                    modifier = size,
                    contentAlignment = Alignment.Center,
                )
                ComposeImage(
                    painter = if (expected is IdentifierImage) {
                        painterResource(expected.id)
                    } else {
                        BitmapPainter(bitmap.asImageBitmap())
                    },
                    contentDescription = null,
                    colorFilter = if (expectedIsTinted) ColorFilter.tint(Color.Black) else null,
                    modifier = size.testTag("expected"),
                )
            }
        }
        val tag = if (expected is IdentifierImage) TEST_TAG_ICON_FROM_RES else TEST_TAG_IMAGE_FROM_URL
        val actual = composeRule.onNodeWithTag(tag).assertIsDisplayed().captureToImage().asAndroidBitmap()
        val reference = composeRule.onNodeWithTag("expected").captureToImage().asAndroidBitmap()
        assertThat(actual.sameAs(reference)).isTrue()
    }

    enum class ImageType {
        Scaled, Url, Identifier;

        fun image(): Image = when (this) {
            Scaled -> ScaledImage(first = ScaledImage.Item(UrlImage("available"), scale = 1), additional = emptyList())
            Url -> UrlImage("available")
            Identifier -> IdentifierImage(R.drawable.stripe_ic_paymentsheet_card_unknown_day)
        }
    }
}
