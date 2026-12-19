package com.stripe.android.stripecardscan.cardscan

import android.content.Context
import app.cash.turbine.Turbine
import com.stripe.android.mlcore.base.InterpreterInitializer

internal class FakeInterpreterInitializer : InterpreterInitializer {
    val initializations = Turbine<() -> Unit>()

    override fun initialize(context: Context, onSuccess: () -> Unit, onFailure: (Exception) -> Unit) {
        initializations.add(onSuccess)
    }
}
