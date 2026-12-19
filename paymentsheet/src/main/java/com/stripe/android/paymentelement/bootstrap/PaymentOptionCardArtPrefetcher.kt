package com.stripe.android.paymentelement.bootstrap

import com.stripe.android.core.injection.IOContext
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.paymentsheet.PaymentOptionCardArtProvider
import com.stripe.android.uicore.image.StripeImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/** Starts downloading the card art of saved cards, so a payment option's icon doesn't show the brand icon first. */
internal class PaymentOptionCardArtPrefetcher @Inject constructor(
    private val imageLoader: StripeImageLoader,
    @PaymentOptionCardArtPrefetchScope private val coroutineScope: CoroutineScope,
    private val paymentOptionCardArtProvider: PaymentOptionCardArtProvider,
    @IOContext private val workContext: CoroutineContext,
) : Bootstrappable {

    override fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata) {
        for (cardArt in paymentMethodMetadata.cardArts) {
            val url = paymentOptionCardArtProvider(cardArt) ?: continue
            coroutineScope.launch(workContext) {
                imageLoader.load(url)
            }
        }
    }
}
