package com.stripe.android.paymentsheet.model

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.VectorDrawable
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.core.images.image
import com.stripe.android.isInstanceOf
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.R
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.FakeStripeImageLoader
import com.stripe.android.uicore.image.StripeImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
internal class PaymentSelectionIconLoaderTest {

    private val workingUrl = "working url"
    private val brokenUrl = "broken url"
    private val darkUrl = "dark url"
    private val simpleBitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
    private val darkBitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
    private val testDispatcher = StandardTestDispatcher()
    private val errorReporter = FakeErrorReporter()

    @Test
    fun loadPaymentOptionWithIconUrl_usesIconFromUrl() = runScenario(
        icons = PaymentMethodIcons(
            light = workingUrl,
            placeholder = R.drawable.stripe_ic_paymentsheet_link_ref,
        ),
        expectedUrls = listOf(workingUrl),
    ) { drawable ->
        assertThat(drawable.current).isInstanceOf<BitmapDrawable>()
        assertThat((drawable.current as BitmapDrawable).bitmap).isEqualTo(simpleBitmap)
    }

    @Test
    fun loadPaymentOptionWithIconUrl_failsToLoad_usesIconFromRes() = runScenario(
        icons = PaymentMethodIcons(
            light = brokenUrl,
            placeholder = R.drawable.stripe_ic_paymentsheet_link_ref,
        ),
        expectedUrls = listOf(brokenUrl),
    ) { drawable ->
        assertThat(drawable.current).isInstanceOf<VectorDrawable>()
    }

    @Test
    fun loadPaymentOptionWithIconUrl_failsToLoad_missingIconRes_usesEmptyDrawable() = runScenario(
        icons = PaymentMethodIcons(brokenUrl),
        expectedUrls = listOf(brokenUrl),
    ) { drawable ->
        assertThat(drawable.current).isInstanceOf<ShapeDrawable>()
        assertThat(drawable.current).isEqualTo(PaymentSelection.IconLoader.emptyDrawable)
    }

    @Test
    fun failedDarkUrlWithoutPlaceholderDoesNotUseLightDrawable() = runScenario(
        icons = PaymentMethodIcons(
            light = R.drawable.stripe_ic_paymentsheet_card_unknown_day.image,
            dark = brokenUrl.image,
        ),
        useDarkThemeIcon = true,
        expectedUrls = listOf(brokenUrl),
    ) { drawable ->
        assertThat(drawable).isSameInstanceAs(PaymentSelection.IconLoader.emptyDrawable)
    }

    @Test
    fun failedDarkUrlUsesLightPlaceholderWhenNoNightPlaceholderIsSet() = runScenario(
        icons = PaymentMethodIcons(
            light = workingUrl,
            dark = brokenUrl,
            placeholder = R.drawable.stripe_ic_paymentsheet_card_unknown_day,
        ),
        useDarkThemeIcon = true,
        expectedUrls = listOf(brokenUrl),
    ) { drawable ->
        assertThat(shadowOf(drawable.current).createdFromResId)
            .isEqualTo(R.drawable.stripe_ic_paymentsheet_card_unknown_day)
    }

    @Test
    fun missingDrawableReportsResourceFailureAndUsesExplicitPlaceholder() = runScenario(
        icons = PaymentMethodIcons(light = -1, placeholder = R.drawable.stripe_ic_paymentsheet_link_ref),
    ) { drawable ->
        val report = errorReporter.awaitCall()
        assertThat(report.errorEvent)
            .isEqualTo(ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_ICON_RESOURCE_LOAD_FAILURE)
        assertThat(report.stripeException?.cause).isInstanceOf<Resources.NotFoundException>()
        assertThat(shadowOf(drawable.current).createdFromResId).isEqualTo(R.drawable.stripe_ic_paymentsheet_link_ref)
    }

    @Test
    fun cancelledUrlLoadPropagatesWithoutTryingPlaceholder() = runTest(testDispatcher) {
        val fake = FakeStripeImageLoader()
        val cancellation = CancellationException("Cancelled during image load")
        val imageLoader = object : StripeImageLoader by fake {
            override suspend fun load(url: String): Result<Bitmap?> {
                fake.load(url)
                throw cancellation
            }
        }
        val loader = createIconLoader(imageLoader)
        val icons = PaymentMethodIcons(light = brokenUrl.image, placeholder = workingUrl.image)

        val thrown = assertFailsWith<CancellationException> { loader.load(icons, useDarkThemeIcon = false, scale = 1) }

        assertThat(thrown).isSameInstanceAs(cancellation)
        assertThat(fake.awaitLoadCall().url).isEqualTo(brokenUrl)
        fake.ensureAllEventsConsumed()
        errorReporter.ensureAllEventsConsumed()
    }

    @Test
    fun loadPaymentOptionWithoutIconUrl_usesIconFromRes() = runScenario(
        icons = PaymentMethodIcons(R.drawable.stripe_ic_paymentsheet_link_ref),
    ) { drawable ->
        assertThat(drawable.current).isInstanceOf<VectorDrawable>()
    }

    @Test
    fun loadPaymentOptionWithoutIconUrl_missingIconRes_usesEmptyDrawable() = runScenario(
        icons = null,
    ) { drawable ->
        assertThat(drawable.current).isInstanceOf<ShapeDrawable>()
        assertThat(drawable.current).isEqualTo(PaymentSelection.IconLoader.emptyDrawable)
    }

    @Test
    fun loadPaymentOptionWithIconUrl_explicitDark_usesDarkIconFromUrl() = runScenario(
        icons = PaymentMethodIcons(
            light = workingUrl,
            dark = darkUrl,
            placeholder = R.drawable.stripe_ic_paymentsheet_card_unknown_day,
            placeholderNight = R.drawable.stripe_ic_paymentsheet_card_unknown_night,
        ),
        useDarkThemeIcon = true,
        expectedUrls = listOf(darkUrl),
    ) { drawable ->
        assertThat(drawable.current).isInstanceOf<BitmapDrawable>()
        assertThat((drawable.current as BitmapDrawable).bitmap).isEqualTo(darkBitmap)
    }

    @Test
    fun loadPaymentOptionWithIconUrl_explicitLight_usesLightIconFromUrl() = runScenario(
        icons = PaymentMethodIcons(
            light = workingUrl,
            dark = darkUrl,
            placeholder = R.drawable.stripe_ic_paymentsheet_card_unknown_day,
            placeholderNight = R.drawable.stripe_ic_paymentsheet_card_unknown_night,
        ),
        expectedUrls = listOf(workingUrl),
    ) { drawable ->
        assertThat(drawable.current).isInstanceOf<BitmapDrawable>()
        assertThat((drawable.current as BitmapDrawable).bitmap).isEqualTo(simpleBitmap)
    }

    @Test
    fun loadPaymentOptionWithoutIconUrl_explicitDark_usesNightResource() = runScenario(
        icons = PaymentMethodIcons(
            light = R.drawable.stripe_ic_paymentsheet_card_unknown_day,
            dark = R.drawable.stripe_ic_paymentsheet_card_unknown_night,
        ),
        useDarkThemeIcon = true,
    ) { drawable ->
        assertThat(shadowOf(drawable.current).createdFromResId)
            .isEqualTo(R.drawable.stripe_ic_paymentsheet_card_unknown_night)
    }

    @Test
    fun loadPaymentOptionWithoutIconUrl_explicitLight_usesDayResource() = runScenario(
        icons = PaymentMethodIcons(
            light = R.drawable.stripe_ic_paymentsheet_card_unknown_day,
            dark = R.drawable.stripe_ic_paymentsheet_card_unknown_night,
        ),
    ) { drawable ->
        assertThat(shadowOf(drawable.current).createdFromResId)
            .isEqualTo(R.drawable.stripe_ic_paymentsheet_card_unknown_day)
    }

    @Test
    fun darkUrlFallsBackToDarkUrlPlaceholder() = runScenario(
        icons = PaymentMethodIcons(
            light = workingUrl.image,
            dark = brokenUrl.image,
            placeholder = workingUrl.image,
            placeholderNight = darkUrl.image,
        ),
        useDarkThemeIcon = true,
        expectedUrls = listOf(brokenUrl, darkUrl),
    ) { drawable ->
        assertThat((drawable as BitmapDrawable).bitmap).isEqualTo(darkBitmap)
    }

    @Test
    fun loadsScaledIconAtRequestedScale() = runScenario(
        icons = PaymentMethodIcons(
            light = ScaledImage(
                first = ScaledImage.Item(UrlImage(brokenUrl), scale = 1),
                additional = listOf(ScaledImage.Item(UrlImage(workingUrl), scale = 3)),
            ),
        ),
        scale = 3,
        expectedUrls = listOf(workingUrl),
    ) { drawable ->
        assertThat((drawable as BitmapDrawable).bitmap).isEqualTo(simpleBitmap)
    }

    @Test
    fun failedIconLoadsScaledPlaceholderAtRequestedScale() = runScenario(
        icons = PaymentMethodIcons(
            light = brokenUrl.image,
            placeholder = ScaledImage(
                first = ScaledImage.Item(UrlImage(darkUrl), scale = 4),
                additional = listOf(ScaledImage.Item(UrlImage(workingUrl), scale = 2)),
            ),
        ),
        scale = 2,
        expectedUrls = listOf(brokenUrl, workingUrl),
    ) { drawable ->
        assertThat((drawable as BitmapDrawable).bitmap).isEqualTo(simpleBitmap)
    }

    private fun runScenario(
        icons: PaymentMethodIcons?,
        useDarkThemeIcon: Boolean = false,
        scale: Int = 1,
        expectedUrls: List<String> = emptyList(),
        block: suspend (Drawable) -> Unit,
    ) = runTest(testDispatcher) {
        val imageLoader = FakeStripeImageLoader(
            loadResultByUrl = mapOf(
                workingUrl to Result.success(simpleBitmap),
                darkUrl to Result.success(darkBitmap),
                brokenUrl to Result.failure(Throwable()),
            ),
        )
        val iconLoader = createIconLoader(imageLoader)
        block(iconLoader.load(icons, useDarkThemeIcon, scale))
        expectedUrls.forEach { assertThat(imageLoader.awaitLoadCall().url).isEqualTo(it) }
        imageLoader.ensureAllEventsConsumed()
        errorReporter.ensureAllEventsConsumed()
    }

    private fun createIconLoader(imageLoader: StripeImageLoader) = PaymentSelection.IconLoader(
        resources = ApplicationProvider.getApplicationContext<Context>().resources,
        imageLoader = imageLoader,
        errorReporter = errorReporter,
    )
}
