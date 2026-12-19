package com.stripe.android.link.ui.oauth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Surface
import androidx.compose.ui.Modifier
import com.stripe.android.link.theme.DefaultLinkTheme
import com.stripe.android.link.theme.LinkTheme
import com.stripe.android.model.ConsentUi
import com.stripe.android.screenshottesting.PaparazziRule
import com.stripe.android.screenshottesting.SystemAppearance
import org.junit.Rule
import org.junit.Test

class OAuthConsentScreenScreenShotTest {
    @get:Rule
    val paparazziRule = PaparazziRule(
        SystemAppearance.entries
    )

    @Test
    fun testContent() {
        paparazziRule.snapshot {
            DefaultLinkTheme {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = LinkTheme.colors.surfacePrimary,
                ) {
                    OAuthConsentScreen(
                        merchantLogoUrl = null,
                        userEmail = "jane.diaz@example.com",
                        pane = consentPane(),
                        errorMessage = null,
                        onAllowClick = {},
                        onDenyClick = {},
                    )
                }
            }
        }
    }

    private fun consentPane(): ConsentUi.ConsentPane {
        val scopeIcon = ConsentUi.Icon(
            "https://b.stripecdn.com/connections-statics-srv/assets/SailIcon--lock-primary-3x.png"
        )
        return ConsentUi.ConsentPane(
            title = "Connect Powdur with Link",
            scopesSection = ConsentUi.ConsentPane.ScopesSection(
                header = "Powdur will have access to:",
                scopes = listOf(
                    ConsentUi.ConsentPane.ScopesSection.Scope(
                        icon = scopeIcon,
                        header = "Account",
                        description = "View and manage your name, email, phone, and shipping addresses",
                    ),
                    ConsentUi.ConsentPane.ScopesSection.Scope(
                        icon = scopeIcon,
                        header = "Wallet",
                        description = "View and manage your cards and bank accounts",
                    ),
                    ConsentUi.ConsentPane.ScopesSection.Scope(
                        icon = scopeIcon,
                        header = "Identity",
                        description = "View your identity information (date of birth, address, " +
                            "<a href=''>ID documents</a>)",
                    ),
                ),
            ),
            denyButtonLabel = "Cancel",
            allowButtonLabel = "Continue",
            disclaimer = "Lorem ipsum <a href=''>dolor</a> sit amet, consectetur adipiscing elit. " +
                "Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.",
        )
    }
}
