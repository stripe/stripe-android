package com.stripe.android.paymentsheet.verticalmode

import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.google.testing.junit.testparameterinjector.TestParameterValuesProvider
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineCardUi
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineVerificationCardScreenshotTest
import com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded.RowStyle.FlatWithCheckmark
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded.RowStyle.FlatWithDisclosure
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded.RowStyle.FlatWithRadio
import com.stripe.android.paymentsheet.PaymentSheet.Appearance.Embedded.RowStyle.FloatingButton
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.ViewActionRecorder
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction
import com.stripe.android.screenshottesting.PaparazziRule
import com.stripe.android.testing.FakeStripeImageLoader
import com.stripe.android.uicore.elements.OTPElementFactory
import com.stripe.android.utils.MockPaymentMethodsFactory
import com.stripe.android.utils.screenshots.PaymentSheetAppearance
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import kotlin.reflect.KClass

@RunWith(TestParameterInjector::class)
internal class PaymentMethodEmbeddedLayoutUIScreenshotTest {
    @get:Rule
    val paparazziRule = PaparazziRule(PaymentSheetAppearance.entries)

    private val paymentMethods: List<DisplayablePaymentMethod> by lazy {
        MockPaymentMethodsFactory.create().map {
            it.asDisplayablePaymentMethod(
                isExpanded = false,
                customerSavedPaymentMethods = emptyList(),
                incentive = null,
                onClick = {},
            )
        }
    }

    private val savedPaymentMethod: DisplayableSavedPaymentMethod = PaymentMethodFixtures.displayableCard()

    @Test
    fun testFloatingButton() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(FloatingButton::class)
            )
        }
    }

    @Test
    fun testFlatWithRadio() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(FlatWithRadio::class)
            )
        }
    }

    @Test
    fun testFlatWithCheckmark() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(FlatWithCheckmark::class)
            )
        }
    }

    @Test
    fun testFlatWithDisclosure() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(FlatWithDisclosure::class)
            )
        }
    }

    @Test
    fun testSeparatorColorAndInsets() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(
                    type = FlatWithCheckmark::class,
                    separatorThicknessDp = 5f,
                    separatorColor = Color.CYAN,
                    startSeparatorInset = 40f,
                    endSeparatorInset = 40f,
                )
            )
        }
    }

    @Test
    fun testBottomSeparatorOnly() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(
                    type = FlatWithCheckmark::class,
                    topSeparatorEnabled = false,
                    bottomSeparatorEnabled = true
                )
            )
        }
    }

    @Test
    fun testTopSeparatorOnly() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(
                    type = FlatWithCheckmark::class,
                    topSeparatorEnabled = true,
                    bottomSeparatorEnabled = false
                )
            )
        }
    }

    @Test
    fun testSavedPaymentMethodOnly() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(
                    type = FlatWithCheckmark::class,
                    topSeparatorEnabled = true,
                    bottomSeparatorEnabled = true,
                    separatorThicknessDp = 5f
                ),
                newPaymentMethods = listOf()
            )
        }
    }

    @Test
    fun testSavedPaymentMethodLoading(
        @TestParameter(valuesProvider = SavedPaymentMethodLoadingTestCaseProvider::class)
        testCase: SavedPaymentMethodLoadingTestCase,
    ) {
        val imageLoader = FakeStripeImageLoader()

        paparazziRule.snapshot {
            PaymentMethodEmbeddedLayoutUI(
                paymentMethods = paymentMethods,
                displayedSavedPaymentMethod = DisplayableSavedPaymentMethod.create(
                    displayName = savedPaymentMethod.displayName,
                    paymentMethod = savedPaymentMethod.paymentMethod,
                    isSelectionPending = true,
                ),
                savedPaymentMethodAction = testCase.savedPaymentMethodAction,
                selection = PaymentMethodVerticalLayoutInteractor.Selection.Saved,
                linkBrand = LinkBrand.Link,
                isEnabled = false,
                onViewMorePaymentMethods = {},
                onSelectSavedPaymentMethod = {},
                onManageOneSavedPaymentMethod = {},
                imageLoader = imageLoader,
                linkInlineCard = null,
                onLinkInlineCardAction = {},
                appearance = testCase.appearance,
            )
        }

        imageLoader.ensureAllEventsConsumed()
    }

    @Test
    fun testSavedPaymentMethodSelectionErrorWithMandate() {
        val interactor = createSavedPaymentMethodSelectionErrorInteractor()

        paparazziRule.snapshot {
            TestSavedPaymentMethodSelectionError(
                interactor = interactor,
                embeddedViewDisplaysMandateText = true,
            )
        }
    }

    @Test
    fun testSavedPaymentMethodSelectionErrorWithoutMandate() {
        val interactor = createSavedPaymentMethodSelectionErrorInteractor()

        paparazziRule.snapshot {
            TestSavedPaymentMethodSelectionError(
                interactor = interactor,
                embeddedViewDisplaysMandateText = false,
            )
        }
    }

    @Test
    fun testNewPaymentMethodsOnly() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUi(
                appearance = getEmbeddedAppearance(
                    type = FlatWithCheckmark::class,
                    topSeparatorEnabled = true,
                    bottomSeparatorEnabled = true,
                    separatorThicknessDp = 5f
                ),
                displayableSavedPaymentMethod = null
            )
        }
    }

    @Test
    fun testNewPaymentMethodsWithSelection() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithNewSelection(
                rowStyle = FlatWithCheckmark.default,
                selection = PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "card",
                    changeDetails = "Visa **** 4242".resolvableString,
                    canBeChanged = true
                )
            )
        }
    }

    @Test
    fun testNewPaymentMethodsWithSelectionAndDisclosure() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithNewSelection(
                rowStyle = FlatWithDisclosure.default,
                selection = PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "card",
                    changeDetails = "Visa **** 4242".resolvableString,
                    canBeChanged = true
                )
            )
        }
    }

    @Test
    fun testNewPaymentMethodsWithSelectionWithoutChangeDetails() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithNewSelection(
                rowStyle = FlatWithCheckmark.default,
                selection = PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "klarna",
                    changeDetails = null,
                    canBeChanged = true
                )
            )
        }
    }

    @Test
    fun testLinkInlineCard(
        @TestParameter(valuesProvider = LinkInlineCardRowStyleProvider::class)
        testCase: LinkInlineCardRowStyleTestCase,
    ) {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithLinkFirst(
                rowStyle = testCase.rowStyle,
                selection = null,
                linkInlineCard = EmbeddedLinkInlineCardUi(
                    state = EmbeddedLinkInlineVerificationCardScreenshotTest.CARD_STATE,
                    otpElement = OTPElementFactory.create(),
                    linkBrand = LinkBrand.Link,
                ),
            )
        }
    }

    @Test
    fun testLinkFirstAfterInlineCardCollapsed() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithLinkFirst(
                rowStyle = FlatWithRadio.default,
                selection = null,
                linkInlineCard = null,
            )
        }
    }

    @Test
    fun testLinkSelectedWithPickedPaymentDetails() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithLinkFirst(
                rowStyle = FlatWithRadio.default,
                selection = PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "link",
                    changeDetails = "Visa •••• 4242".resolvableString,
                    canBeChanged = true,
                ),
                linkInlineCard = null,
            )
        }
    }

    @Test
    fun testWithSavedPaymentMethodsSetHeightAndCanManageAll() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithSetHeight(
                action = PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ALL,
            )
        }
    }

    @Test
    fun testWithSavedPaymentMethodsSetHeightAndCanManageOnlyOne() {
        paparazziRule.snapshot {
            TestPaymentMethodLayoutUiWithSetHeight(
                action = PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ONE,
            )
        }
    }

    @Composable
    private fun TestPaymentMethodLayoutUiWithLinkFirst(
        rowStyle: Embedded.RowStyle,
        selection: PaymentMethodVerticalLayoutInteractor.Selection?,
        linkInlineCard: EmbeddedLinkInlineCardUi?,
    ) {
        val linkFirstPaymentMethods = listOf(linkPaymentMethod) + paymentMethods.take(2)
        PaymentMethodEmbeddedLayoutUI(
            paymentMethods = linkFirstPaymentMethods,
            displayedSavedPaymentMethod = null,
            savedPaymentMethodAction = PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.NONE,
            selection = selection,
            linkBrand = LinkBrand.Link,
            isEnabled = true,
            onViewMorePaymentMethods = {},
            onSelectSavedPaymentMethod = {},
            onManageOneSavedPaymentMethod = {},
            imageLoader = mock(),
            linkInlineCard = linkInlineCard?.let { ui ->
                PaymentMethodVerticalLayoutInteractor.LinkInlineCard.create(
                    ui = ui,
                    displayablePaymentMethods = linkFirstPaymentMethods,
                    displayedSavedPaymentMethod = null,
                )
            },
            onLinkInlineCardAction = {},
            appearance = Embedded(rowStyle),
        )
    }

    private val linkPaymentMethod = DisplayablePaymentMethod(
        code = "link",
        displayName = "Link".resolvableString,
        icons = PaymentMethodIcons(R.drawable.stripe_ic_paymentsheet_link_arrow),
        iconRequiresTinting = false,
        subtitle = "jenny.rosen@example.com".resolvableString,
        isExpanded = false,
        onClick = {},
    )

    @Composable
    private fun TestPaymentMethodLayoutUi(
        appearance: Embedded,
        displayableSavedPaymentMethod: DisplayableSavedPaymentMethod? = savedPaymentMethod,
        newPaymentMethods: List<DisplayablePaymentMethod> = paymentMethods
    ) {
        val scrollState = rememberScrollState()
        PaymentMethodEmbeddedLayoutUI(
            paymentMethods = newPaymentMethods,
            displayedSavedPaymentMethod = displayableSavedPaymentMethod,
            savedPaymentMethodAction =
            PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ALL,
            selection = PaymentMethodVerticalLayoutInteractor.Selection.Saved,
            linkBrand = LinkBrand.Link,
            isEnabled = true,
            onViewMorePaymentMethods = {},
            onSelectSavedPaymentMethod = {},
            onManageOneSavedPaymentMethod = {},
            imageLoader = mock(),
            linkInlineCard = null,
            onLinkInlineCardAction = {},
            appearance = appearance,
            modifier = Modifier.verticalScroll(scrollState),
        )
    }

    @Composable
    private fun TestPaymentMethodLayoutUiWithNewSelection(
        rowStyle: Embedded.RowStyle,
        selection: PaymentMethodVerticalLayoutInteractor.Selection? = null,
        newPaymentMethods: List<DisplayablePaymentMethod> = paymentMethods
    ) {
        val scrollState = rememberScrollState()
        PaymentMethodEmbeddedLayoutUI(
            paymentMethods = newPaymentMethods,
            displayedSavedPaymentMethod = null,
            savedPaymentMethodAction =
            PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ALL,
            selection = selection,
            linkBrand = LinkBrand.Link,
            isEnabled = true,
            onViewMorePaymentMethods = {},
            onSelectSavedPaymentMethod = {},
            onManageOneSavedPaymentMethod = {},
            imageLoader = mock(),
            linkInlineCard = null,
            onLinkInlineCardAction = {},
            appearance = Embedded(rowStyle),
            modifier = Modifier.verticalScroll(scrollState),
        )
    }

    @Composable
    private fun TestSavedPaymentMethodSelectionError(
        interactor: PaymentMethodVerticalLayoutInteractor,
        embeddedViewDisplaysMandateText: Boolean,
    ) {
        Column {
            PaymentMethodEmbeddedLayoutUI(
                interactor = interactor,
                embeddedViewDisplaysMandateText = embeddedViewDisplaysMandateText,
                appearance = getEmbeddedAppearance(FloatingButton::class),
            )
        }
    }

    private fun createSavedPaymentMethodSelectionErrorInteractor(): FakePaymentMethodVerticalLayoutInteractor {
        return FakePaymentMethodVerticalLayoutInteractor(
            initialState = PaymentMethodVerticalLayoutInteractor.State(
                displayablePaymentMethods = paymentMethods,
                isProcessing = false,
                selection = PaymentMethodVerticalLayoutInteractor.Selection.Saved,
                displayedSavedPaymentMethod = DisplayableSavedPaymentMethod.create(
                    displayName = savedPaymentMethod.displayName,
                    paymentMethod = savedPaymentMethod.paymentMethod,
                ),
                savedPaymentMethodSelectionState = SavedPaymentMethodSelectionState.Failed(
                    R.string.stripe_something_went_wrong.resolvableString,
                ),
                availableSavedPaymentMethodAction =
                PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ALL,
                mandate = "Mandate".resolvableString,
                linkBrand = LinkBrand.Link,
                linkInlineCard = null,
            ),
            viewActionRecorder = ViewActionRecorder(),
        )
    }

    @Composable
    private fun TestPaymentMethodLayoutUiWithSetHeight(
        action: PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction,
    ) {
        Box(
            modifier = Modifier.requiredHeight(450.dp)
        ) {
            PaymentMethodEmbeddedLayoutUI(
                paymentMethods = emptyList(),
                displayedSavedPaymentMethod = savedPaymentMethod,
                savedPaymentMethodAction = action,
                selection = null,
                linkBrand = LinkBrand.Link,
                isEnabled = true,
                onViewMorePaymentMethods = {},
                onSelectSavedPaymentMethod = {},
                onManageOneSavedPaymentMethod = {},
                imageLoader = mock(),
                linkInlineCard = null,
                onLinkInlineCardAction = {},
                appearance = getEmbeddedAppearance(FloatingButton::class),
            )
        }
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun <T : Embedded.RowStyle> getEmbeddedAppearance(
        type: KClass<T>,
        separatorThicknessDp: Float? = null,
        separatorColor: Int? = null,
        startSeparatorInset: Float? = null,
        endSeparatorInset: Float? = null,
        topSeparatorEnabled: Boolean? = null,
        bottomSeparatorEnabled: Boolean? = null,
        selectedColor: Int? = null,
        unselectedColor: Int? = null,
        additionalVerticalInsetsDp: Float? = null,
        horizontalInsetsDp: Float? = null,
        checkmarkColor: Int? = null,
        disclosureColor: Int? = null,
        checkmarkInsetDp: Float? = null,
        spacingDp: Float? = null
    ): Embedded {
        val row = when (type) {
            FlatWithRadio::class -> FlatWithRadio.Builder()
                .separatorThicknessDp(separatorThicknessDp ?: FlatWithRadio.default.separatorThicknessDp)
                .startSeparatorInsetDp(startSeparatorInset ?: FlatWithRadio.default.startSeparatorInsetDp)
                .endSeparatorInsetDp(endSeparatorInset ?: FlatWithRadio.default.endSeparatorInsetDp)
                .topSeparatorEnabled(topSeparatorEnabled ?: FlatWithRadio.default.topSeparatorEnabled)
                .bottomSeparatorEnabled(bottomSeparatorEnabled ?: FlatWithRadio.default.bottomSeparatorEnabled)
                .additionalVerticalInsetsDp(
                    additionalVerticalInsetsDp ?: FlatWithRadio.default.additionalVerticalInsetsDp
                )
                .horizontalInsetsDp(horizontalInsetsDp ?: FlatWithRadio.default.horizontalInsetsDp)
                .colorsLight(
                    FlatWithRadio.Colors(
                        separatorColor = separatorColor ?: FlatWithRadio.default.colorsLight.separatorColor,
                        selectedColor = selectedColor ?: FlatWithRadio.default.colorsLight.selectedColor,
                        unselectedColor = unselectedColor ?: FlatWithRadio.default.colorsLight.unselectedColor
                    )
                )
                .colorsDark(FlatWithRadio.default.colorsDark)
                .build()
            FlatWithCheckmark::class -> FlatWithCheckmark.Builder()
                .separatorThicknessDp(separatorThicknessDp ?: FlatWithCheckmark.default.separatorThicknessDp)
                .startSeparatorInsetDp(startSeparatorInset ?: FlatWithCheckmark.default.startSeparatorInsetDp)
                .endSeparatorInsetDp(endSeparatorInset ?: FlatWithCheckmark.default.endSeparatorInsetDp)
                .topSeparatorEnabled(topSeparatorEnabled ?: FlatWithCheckmark.default.topSeparatorEnabled)
                .bottomSeparatorEnabled(
                    bottomSeparatorEnabled ?: FlatWithCheckmark.default.bottomSeparatorEnabled
                )
                .checkmarkInsetDp(checkmarkInsetDp ?: FlatWithCheckmark.default.checkmarkInsetDp)
                .additionalVerticalInsetsDp(
                    additionalVerticalInsetsDp ?: FlatWithCheckmark.default.additionalVerticalInsetsDp
                )
                .horizontalInsetsDp(horizontalInsetsDp ?: FlatWithCheckmark.default.horizontalInsetsDp)
                .colorsLight(
                    FlatWithCheckmark.Colors(
                        separatorColor = separatorColor ?: FlatWithCheckmark.default.colorsLight.separatorColor,
                        checkmarkColor = checkmarkColor ?: FlatWithCheckmark.default.colorsLight.checkmarkColor
                    )
                )
                .colorsDark(FlatWithCheckmark.default.colorsDark)
                .build()
            FlatWithDisclosure::class -> FlatWithDisclosure.Builder()
                .separatorThicknessDp(separatorThicknessDp ?: FlatWithDisclosure.default.separatorThicknessDp)
                .startSeparatorInsetDp(startSeparatorInset ?: FlatWithDisclosure.default.startSeparatorInsetDp)
                .endSeparatorInsetDp(endSeparatorInset ?: FlatWithDisclosure.default.endSeparatorInsetDp)
                .topSeparatorEnabled(topSeparatorEnabled ?: FlatWithDisclosure.default.topSeparatorEnabled)
                .bottomSeparatorEnabled(
                    bottomSeparatorEnabled ?: FlatWithDisclosure.default.bottomSeparatorEnabled
                )
                .additionalVerticalInsetsDp(
                    additionalVerticalInsetsDp ?: FlatWithDisclosure.default.additionalVerticalInsetsDp
                )
                .horizontalInsetsDp(horizontalInsetsDp ?: FlatWithDisclosure.default.horizontalInsetsDp)
                .colorsLight(
                    FlatWithDisclosure.Colors(
                        separatorColor = separatorColor ?: FlatWithDisclosure.default.colorsLight.separatorColor,
                        disclosureColor = disclosureColor ?: FlatWithDisclosure.default.colorsLight.disclosureColor
                    )
                )
                .colorsDark(FlatWithDisclosure.default.colorsDark)
                .build()
            else -> FloatingButton.Builder()
                .spacingDp(spacingDp ?: FloatingButton.default.spacingDp)
                .additionalInsetsDp(additionalVerticalInsetsDp ?: FloatingButton.default.additionalInsetsDp)
                .build()
        }

        return Embedded(row)
    }
}

internal data class LinkInlineCardRowStyleTestCase(
    val name: String,
    val rowStyle: Embedded.RowStyle,
) {
    override fun toString(): String = name
}

internal object LinkInlineCardRowStyleProvider : TestParameterValuesProvider() {
    override fun provideValues(context: Context?): List<LinkInlineCardRowStyleTestCase> = listOf(
        LinkInlineCardRowStyleTestCase(name = "FlatWithRadio", rowStyle = FlatWithRadio.default),
        LinkInlineCardRowStyleTestCase(name = "FloatingButton", rowStyle = FloatingButton.default),
        LinkInlineCardRowStyleTestCase(name = "FlatWithCheckmark", rowStyle = FlatWithCheckmark.default),
        LinkInlineCardRowStyleTestCase(name = "FlatWithDisclosure", rowStyle = FlatWithDisclosure.default),
    )
}

internal data class SavedPaymentMethodLoadingTestCase(
    val name: String,
    val savedPaymentMethodAction: SavedPaymentMethodAction,
    val appearance: Embedded,
) {
    override fun toString(): String = name
}

internal object SavedPaymentMethodLoadingTestCaseProvider : TestParameterValuesProvider() {
    override fun provideValues(context: Context?): List<SavedPaymentMethodLoadingTestCase> = listOf(
        SavedPaymentMethodLoadingTestCase(
            name = "ManageAll_FloatingButton",
            savedPaymentMethodAction = SavedPaymentMethodAction.MANAGE_ALL,
            appearance = Embedded(FloatingButton.default),
        ),
        SavedPaymentMethodLoadingTestCase(
            name = "ManageOne_FlatWithDisclosure",
            savedPaymentMethodAction = SavedPaymentMethodAction.MANAGE_ONE,
            appearance = Embedded(FlatWithDisclosure.default),
        ),
    )
}
