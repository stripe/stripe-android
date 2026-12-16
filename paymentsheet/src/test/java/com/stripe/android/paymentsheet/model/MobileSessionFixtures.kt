package com.stripe.android.paymentsheet.model

internal object MobileSessionFixtures {
    fun session(
        vararg entries: MobileSession.PaymentMethodEntry,
        linkEnabled: Boolean = false,
        logMessages: List<String>? = null,
    ): MobileSession.Session {
        return MobileSession.Session(
            paymentMethodAvailability = MobileSession.PaymentMethodAvailability(
                paymentMethods = entries.toList(),
                linkEnabled = linkEnabled,
            ),
            logMessages = logMessages,
        )
    }

    /** An entry the server lists without describing, which the SDK shows with its own payment method. */
    fun paymentMethodEntry(type: String): MobileSession.PaymentMethodEntry {
        return MobileSession.PaymentMethodEntry(type = type, display = null)
    }

    /** An entry the server describes, which the SDK shows as a server-driven payment method. */
    fun describedPaymentMethodEntry(
        type: String = "demo_pay",
        label: String = "Demo Pay",
        subtitle: String? = null,
        light: List<MobileSession.IconFile> = listOf(MobileSession.IconFile("https://example.com/icon.png", 1)),
        dark: List<MobileSession.IconFile>? = null,
        rendering: MobileSession.IconRendering = MobileSession.IconRendering.ORIGINAL,
    ): MobileSession.PaymentMethodEntry {
        return MobileSession.PaymentMethodEntry(
            type = type,
            display = MobileSession.PaymentMethodDisplay(
                label = label,
                subtitle = subtitle,
                icon = MobileSession.PaymentMethodIcon(
                    light = light,
                    dark = dark,
                    rendering = rendering,
                ),
            ),
        )
    }
}
