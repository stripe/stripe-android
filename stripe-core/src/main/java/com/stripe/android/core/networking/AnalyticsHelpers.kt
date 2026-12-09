package com.stripe.android.core.networking

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit.SECONDS

internal fun currentTimeInSeconds(): Double {
    return System.currentTimeMillis().milliseconds.toDouble(SECONDS)
}
