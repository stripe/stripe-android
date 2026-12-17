package com.stripe.android.link.ui.nofundingsources

import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.theme.DefaultLinkTheme
import com.stripe.android.model.LinkBrand
import com.stripe.android.paymentsheet.R
import com.stripe.android.screenshottesting.FontSize
import com.stripe.android.screenshottesting.PaparazziRule
import com.stripe.android.screenshottesting.SystemAppearance
import org.junit.Rule
import org.junit.Test

internal class NoFundingSourcesScreenScreenshotTest {
    @get:Rule
    val paparazziRule = PaparazziRule(
        SystemAppearance.entries,
        FontSize.entries,
    )

    @Test
    fun testDefault() {
        snapshot(payAnotherWayLabel = R.string.stripe_wallet_pay_another_way.resolvableString)
    }

    @Test
    fun testCannotContinueWithoutLink() {
        snapshot(payAnotherWayLabel = null)
    }

    private fun snapshot(payAnotherWayLabel: ResolvableString?) {
        paparazziRule.snapshot {
            DefaultLinkTheme {
                NoFundingSourcesScreen(
                    state = NoFundingSourcesViewState(
                        linkBrand = LinkBrand.Link,
                        payAnotherWayLabel = payAnotherWayLabel,
                    ),
                    onPayAnotherWayClicked = {},
                    onLogInToAnotherAccountClicked = {},
                )
            }
        }
    }
}
