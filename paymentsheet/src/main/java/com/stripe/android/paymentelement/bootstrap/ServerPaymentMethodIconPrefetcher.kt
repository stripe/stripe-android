package com.stripe.android.paymentelement.bootstrap

import android.content.Context
import com.stripe.android.core.images.IdentifierImage
import com.stripe.android.core.images.Image
import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.core.injection.IOContext
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.lpmfoundations.paymentmethod.ResolvedPaymentMethod
import com.stripe.android.uicore.image.StripeImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlin.math.ceil

/** Starts downloading the icons of server-driven payment methods, so their rows don't show a placeholder first. */
internal class ServerPaymentMethodIconPrefetcher(
    private val imageLoader: StripeImageLoader,
    private val coroutineScope: CoroutineScope,
    private val context: Context,
    private val workContext: CoroutineContext,
) : Bootstrappable {

    @OptIn(DelicateCoroutinesApi::class)
    @Inject
    constructor(
        imageLoader: StripeImageLoader,
        context: Context,
        @IOContext workContext: CoroutineContext,
    ) : this(
        imageLoader = imageLoader,
        coroutineScope = GlobalScope,
        context = context,
        workContext = workContext,
    )

    override fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata) {
        val scale = ceil(context.resources.displayMetrics.density).toInt()
        val urls = PaymentMethodsResolver.create(paymentMethodMetadata).supportedMethods
            .filterIsInstance<ResolvedPaymentMethod.ServerDriven>()
            .flatMap { method ->
                listOfNotNull(method.spec.icons.light, method.spec.icons.dark)
            }
            .mapNotNull { image ->
                image.url(scale)
            }
            .distinct()

        for (url in urls) {
            coroutineScope.launch(workContext) {
                imageLoader.load(url)
            }
        }
    }

    private fun Image.url(scale: Int): String? {
        return when (this) {
            is UrlImage -> {
                url
            }
            is ScaledImage -> {
                withScale(scale).url
            }
            is IdentifierImage -> {
                null
            }
        }
    }
}
