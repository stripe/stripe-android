package com.stripe.android.paymentsheet.verticalmode

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.Turbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.DefaultCardBrandFilter
import com.stripe.android.DefaultCardFundingFilter
import com.stripe.android.R
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkPaymentMethod
import com.stripe.android.link.TestFactory
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.ui.LinkButtonState
import com.stripe.android.link.ui.wallet.paymentOptionLabel
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures.DEFAULT_API_CONFIG
import com.stripe.android.lpmfoundations.paymentmethod.WalletType
import com.stripe.android.model.CardBrand
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineCardState
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineCardUi
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineListOptions
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineVerificationCardScreenshotTest
import com.stripe.android.paymentelement.embedded.linkinline.FakeEmbeddedLinkInlineList
import com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod
import com.stripe.android.paymentsheet.FormHelper
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutions
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.GooglePayButtonType
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.state.WalletsState
import com.stripe.android.paymentsheet.state.error
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor.ViewAction
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.testing.PaymentMethodFactory
import com.stripe.android.ui.core.cbc.CardBrandChoiceEligibility
import com.stripe.android.uicore.elements.FormFieldId
import com.stripe.android.uicore.elements.OTPElementFactory
import com.stripe.android.uicore.forms.FormFieldEntry
import com.stripe.android.uicore.utils.stateFlowOf
import com.stripe.android.utils.FakePaymentMethodMessagePromotionsHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import com.stripe.android.paymentsheet.R as PaymentSheetR
import com.stripe.android.ui.core.R as StripeUiCoreR

@Suppress("LargeClass")
class DefaultPaymentMethodVerticalLayoutInteractorTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private val closeInteractorRule = CleanupTestRule(PaymentMethodVerticalLayoutInteractor::close)

    @get:Rule
    val ruleChain: RuleChain = RuleChain.emptyRuleChain()
        .around(closeInteractorRule)

    @Test
    fun state_updatesWhenProcessingUpdates() = runScenario(
        initialPaymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
    ) {
        interactor.state.test {
            awaitItem().run {
                assertThat(isProcessing).isFalse()
                assertThat(displayedSavedPaymentMethod?.isSelectionPending).isFalse()
            }
            processingSource.value = true
            awaitItem().run {
                assertThat(isProcessing).isTrue()
                assertThat(displayedSavedPaymentMethod?.isSelectionPending).isFalse()
            }
        }
    }

    @Test
    fun state_marksDisplayedSavedPaymentMethodPendingWhenSelectionIsPending() = runScenario(
        initialPaymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
    ) {
        interactor.state.test {
            assertThat(awaitItem().displayedSavedPaymentMethod?.isSelectionPending).isFalse()

            savedPaymentMethodSelectionStateSource.value = SavedPaymentMethodSelectionState.Pending(
                PaymentMethodFixtures.CARD_PAYMENT_METHOD.id,
            )

            // Emits twice: once through displayedSavedPaymentMethod, then from the selection state itself.
            assertThat(awaitItem().displayedSavedPaymentMethod?.isSelectionPending).isTrue()
            assertThat(awaitItem().displayedSavedPaymentMethod?.isSelectionPending).isTrue()

            savedPaymentMethodSelectionStateSource.value = SavedPaymentMethodSelectionState.Idle

            assertThat(awaitItem().displayedSavedPaymentMethod?.isSelectionPending).isFalse()
            assertThat(awaitItem().displayedSavedPaymentMethod?.isSelectionPending).isFalse()
        }
    }

    @Test
    fun state_exposesSelectionErrorOnlyWhileSelectionFailed() = runScenario(
        initialPaymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
    ) {
        val error = PaymentSheetR.string.stripe_something_went_wrong.resolvableString

        interactor.state.test {
            assertThat(awaitItem().savedPaymentMethodSelectionState.error).isNull()

            savedPaymentMethodSelectionStateSource.value = SavedPaymentMethodSelectionState.Failed(error)

            assertThat(awaitItem().savedPaymentMethodSelectionState.error).isEqualTo(error)

            savedPaymentMethodSelectionStateSource.value = SavedPaymentMethodSelectionState.Pending(
                PaymentMethodFixtures.CARD_PAYMENT_METHOD.id,
            )

            // Entering or leaving Pending emits twice: once through displayedSavedPaymentMethod, then
            // from the selection state itself.
            assertThat(awaitItem().displayedSavedPaymentMethod?.isSelectionPending).isTrue()
            assertThat(awaitItem().savedPaymentMethodSelectionState.error).isNull()

            savedPaymentMethodSelectionStateSource.value = SavedPaymentMethodSelectionState.Failed(error)

            assertThat(awaitItem().displayedSavedPaymentMethod?.isSelectionPending).isFalse()
            assertThat(awaitItem().savedPaymentMethodSelectionState.error).isEqualTo(error)

            savedPaymentMethodSelectionStateSource.value = SavedPaymentMethodSelectionState.Idle

            assertThat(awaitItem().savedPaymentMethodSelectionState.error).isNull()
        }
    }

    @Test
    fun state_doesNotMarkMissingDisplayedSavedPaymentMethodPending() = runScenario {
        interactor.state.test {
            assertThat(awaitItem().displayedSavedPaymentMethod).isNull()

            savedPaymentMethodSelectionStateSource.value = SavedPaymentMethodSelectionState.Pending(
                "pm_missing",
            )

            val state = awaitItem()
            assertThat(state.savedPaymentMethodSelectionState)
                .isEqualTo(SavedPaymentMethodSelectionState.Pending("pm_missing"))
            assertThat(state.displayedSavedPaymentMethod).isNull()
            assertThat(interactor.state.value.displayedSavedPaymentMethod).isNull()
        }
    }

    @Test
    fun state_usesLinkAccountBrand() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(linkBrand = LinkBrand.Link),
    ) {
        interactor.state.test {
            assertThat(awaitItem().linkBrand).isEqualTo(LinkBrand.Link)

            linkAccountSource.value = LinkAccountUpdate.Value(
                LinkAccount(TestFactory.CONSUMER_SESSION.copy(linkBrand = LinkBrand.Onelink)),
            )

            assertThat(awaitItem().linkBrand).isEqualTo(LinkBrand.Onelink)
        }
    }

    @Test
    fun state_updatesWhenSelectionUpdates() {
        val paymentMethodTypes = listOf("card", "cashapp")
        runScenario(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = paymentMethodTypes
                )
            ),
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayablePaymentMethods).isNotEmpty()
                    assertThat(selection).isNull()
                }
            }
            selectionSource.value = PaymentSelection.New.GenericPaymentMethod(
                label = "CashApp".resolvableString,
                icons = null,
                paymentMethodCreateParams = PaymentMethodCreateParams.createCashAppPay(),
                customerRequestedSave = PaymentSelection.CustomerRequestedSave.NoRequest,
            )

            interactor.state.test {
                awaitItem().run {
                    assertThat(displayablePaymentMethods).isNotEmpty()
                    assertThat((selection as PaymentMethodVerticalLayoutInteractor.Selection.New).code)
                        .isEqualTo("cashapp")
                }
            }
        }
    }

    @Test
    fun state_returnsCorrectSelectionForSavedPM() = runScenario(
        formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
    ) {
        val savedSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
        )
        selectionSource.value = savedSelection
        mostRecentlySelectedSavedPaymentMethodSource.value = PaymentMethodFixtures.CARD_PAYMENT_METHOD

        interactor.state.test {
            awaitItem().run {
                assertThat(displayablePaymentMethods).isNotEmpty()
                assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.Saved)
            }
        }
    }

    @Test
    fun `state has manage_all saved payment method action when multiple PMs are available, can edit and remove`() {
        runScenario(
            initialPaymentMethods = PaymentMethodFixtures.createCards(3),
        ) {
            canRemove.value = true

            interactor.state.test {
                awaitItem().run {
                    assertThat(availableSavedPaymentMethodAction).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ALL
                    )
                }
            }
        }
    }

    @Test
    fun `state has manage_all action when multiple PMs are available, cannot edit and cannot remove`() {
        runScenario(
            initialPaymentMethods = PaymentMethodFixtures.createCards(3),
        ) {
            canRemove.value = false

            interactor.state.test {
                awaitItem().run {
                    assertThat(availableSavedPaymentMethodAction).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ALL
                    )
                }
            }
        }
    }

    @Test
    fun `state has edit_card_brand saved PM action when one saved PM, can edit, and can remove`() {
        runScenario(
            initialPaymentMethods = listOf(PaymentMethodFixtures.CARD_WITH_NETWORKS_PAYMENT_METHOD),
        ) {
            canRemove.value = true

            interactor.state.test {
                awaitItem().run {
                    assertThat(availableSavedPaymentMethodAction).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ONE
                    )
                }
            }
        }
    }

    @Test
    fun `state has edit card brand saved payment method action when one saved PM, can edit, and cannot remove`() {
        runScenario(
            initialPaymentMethods = listOf(PaymentMethodFixtures.CARD_WITH_NETWORKS_PAYMENT_METHOD),
        ) {
            canRemove.value = false

            interactor.state.test {
                awaitItem().run {
                    assertThat(availableSavedPaymentMethodAction).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ONE
                    )
                }
            }
        }
    }

    @Test
    fun `state has manage one saved payment method action when one saved PM, cannot edit, and can remove`() {
        runScenario(
            initialPaymentMethods = PaymentMethodFactory.cards(1), // Creates a non-modifiable card
        ) {
            canRemove.value = true

            interactor.state.test {
                awaitItem().run {
                    assertThat(availableSavedPaymentMethodAction).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ONE
                    )
                }
            }
        }
    }

    @Test
    fun `state has no saved payment method action when one saved PM, cannot edit, and cannot remove`() {
        runScenario(
            initialPaymentMethods = PaymentMethodFactory.cards(1), // Creates a non-modifiable card
        ) {
            canRemove.value = false

            interactor.state.test {
                awaitItem().run {
                    assertThat(availableSavedPaymentMethodAction).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.NONE
                    )
                }
            }
        }
    }

    @Test
    fun `state has no saved payment method action when multiple saved PMs and cannot remove`() {
        runScenario(
            initialPaymentMethods = PaymentMethodFactory.cards(1),
        ) {
            canRemove.value = false

            interactor.state.test {
                awaitItem().run {
                    assertThat(availableSavedPaymentMethodAction).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.NONE
                    )
                }
            }
        }
    }

    @Test
    fun `Passes promo badge information along to affected payment method`() {
        val incentive = PaymentMethodIncentive(
            identifier = "link_instant_debits",
            displayText = "$5",
        )

        runScenario(incentive = incentive) {
            interactor.state.test {
                val paymentMethods = awaitItem().displayablePaymentMethods
                val instantDebits = paymentMethods.first { it.code == "link" }
                assertThat(instantDebits.promoBadge).isEqualTo("$5")
            }
        }
    }

    @Test
    fun `Does not pass promo badge information along to non-affected payment methods`() {
        val incentive = PaymentMethodIncentive(
            identifier = "a_weird_payment_method",
            displayText = "$5",
        )

        runScenario(incentive = incentive) {
            interactor.state.test {
                val paymentMethods = awaitItem().displayablePaymentMethods
                val instantDebits = paymentMethods.first { it.code == "link" }
                assertThat(instantDebits.promoBadge).isNull()
            }
        }
    }

    @Test
    fun `Passes featured institutions to the bank row only`() {
        val featuredInstitutions = FeaturedInstitutions.preloaded(icons = emptyList())

        runScenario(featuredInstitutions = featuredInstitutions) {
            interactor.state.test {
                val paymentMethods = awaitItem().displayablePaymentMethods
                assertThat(paymentMethods.first { it.code == "link" }.featuredInstitutions)
                    .isSameInstanceAs(featuredInstitutions)
                assertThat(paymentMethods.filter { it.code != "link" }.map { it.featuredInstitutions })
                    .containsNoneIn(listOf(featuredInstitutions))
            }
        }
    }

    @Test
    fun `Incentive promo badge replaces featured institutions on the bank row`() {
        val incentive = PaymentMethodIncentive(
            identifier = "link_instant_debits",
            displayText = "$5",
        )

        runScenario(
            incentive = incentive,
            featuredInstitutions = FeaturedInstitutions.preloaded(icons = emptyList()),
        ) {
            interactor.state.test {
                val instantDebits = awaitItem().displayablePaymentMethods.first { it.code == "link" }
                assertThat(instantDebits.promoBadge).isEqualTo("$5")
                assertThat(instantDebits.featuredInstitutions).isNull()
            }
        }
    }

    @Test
    fun `saved PM selection is removed if only saved pm is removed`() {
        val displayedPM = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        runScenario(
            initialPaymentMethods = listOf(displayedPM),
            initialMostRecentlySelectedSavedPaymentMethod = displayedPM,
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPM)
                }
            }

            mostRecentlySelectedSavedPaymentMethodSource.value = null
            paymentMethodsSource.value = emptyList()

            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNull()
                }
            }
        }
    }

    @Test
    fun `saved PM selection is updated if most recently selected saved pm is removed`() {
        val paymentMethods = PaymentMethodFixtures.createCards(2)
        val displayedPM = paymentMethods[0]
        runScenario(
            initialPaymentMethods = paymentMethods,
            initialMostRecentlySelectedSavedPaymentMethod = displayedPM,
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPM)
                }
            }

            mostRecentlySelectedSavedPaymentMethodSource.value = null
            val updatedPaymentMethods = paymentMethods.minus(displayedPM)
            paymentMethodsSource.value = updatedPaymentMethods

            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(updatedPaymentMethods[0])
                }
            }
        }
    }

    @Test
    fun `removing multiple saved PMs leads to correct displayed saved PM`() {
        val paymentMethods = PaymentMethodFixtures.createCards(5)
        val displayedPM = paymentMethods[2]
        runScenario(
            initialPaymentMethods = paymentMethods,
            initialMostRecentlySelectedSavedPaymentMethod = displayedPM,
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPM)
                }
            }

            var updatedPaymentMethods = paymentMethods.subList(1, 4) // remove first and last PMs
            paymentMethodsSource.value = updatedPaymentMethods

            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPM)
                }
            }

            mostRecentlySelectedSavedPaymentMethodSource.value = null
            updatedPaymentMethods = paymentMethods.minus(displayedPM)
            paymentMethodsSource.value = updatedPaymentMethods

            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(updatedPaymentMethods[0])
                }
            }
        }
    }

    @Test
    fun `state displays most recently selected PM if it exists`() {
        val displayedPM = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        runScenario(
            initialPaymentMethods = PaymentMethodFixtures.createCards(3).plus(displayedPM),
            initialMostRecentlySelectedSavedPaymentMethod = displayedPM,
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPM)
                }
            }
        }
    }

    @Test
    fun `state displays first saved PM if it exists`() {
        val displayedPM = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        runScenario(
            initialPaymentMethods = listOf(displayedPM).plus(PaymentMethodFixtures.createCards(3)),
            initialMostRecentlySelectedSavedPaymentMethod = null,
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPM)
                }
            }
        }
    }

    @Test
    fun `state updates displayed saved PM if it changes`() {
        val displayedPM = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        val paymentMethods = listOf(displayedPM).plus(PaymentMethodFixtures.createCards(3))
        runScenario(
            initialPaymentMethods = paymentMethods,
            initialMostRecentlySelectedSavedPaymentMethod = displayedPM,
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPM)
                }
            }

            val newDisplayedSavedPm = paymentMethods[2]
            mostRecentlySelectedSavedPaymentMethodSource.value = newDisplayedSavedPm

            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(newDisplayedSavedPm)
                }
            }
        }
    }

    @Test
    fun `state has correct displayablePaymentMethods based on saved payment methods for cards`() {
        runScenario(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf("card", "cashapp")
                )
            ),
            formTypeForCode = { FormHelper.FormType.Empty },
            initialPaymentMethods = PaymentMethodFixtures.createCards(1),
        ) {
            interactor.state.test {
                assertThat(awaitItem().displayablePaymentMethods.first().displayName)
                    .isEqualTo(PaymentSheetR.string.stripe_paymentsheet_new_card.resolvableString)
                ensureAllEventsConsumed()

                // The text shouldn't say new card when another saved payment method type exists.
                paymentMethodsSource.value = listOf(PaymentMethodFixtures.US_BANK_ACCOUNT)
                // Updating paymentMethodsSource causes 2 total emissions, we only care about the last one.
                skipItems(1)

                assertThat(awaitItem().displayablePaymentMethods.first().displayName)
                    .isEqualTo(StripeUiCoreR.string.stripe_paymentsheet_payment_method_card.resolvableString)
            }
        }
    }

    @Test
    fun `calling state_displayablePaymentMethods_onClick calls ViewAction_PaymentMethodSelected`() {
        runScenario(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf("card", "cashapp")
                )
            ),
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            val paymentMethod = interactor.state.value.displayablePaymentMethods.first { it.code == "cashapp" }
            paymentMethod.onClick()
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("cashapp")
            onFormFieldValuesChangedTurbine.awaitItem().apply {
                first.run {
                    assertThat(fieldValuePairs).isEmpty()
                    assertThat(userRequestedReuse).isEqualTo(PaymentSelection.CustomerRequestedSave.NoRequest)
                }
                assertThat(second).isEqualTo("cashapp")
            }
        }
    }

    @Test
    fun noSavedPaymentMethods_noDisplayedSavedPaymentMethod() = runScenario(
        initialPaymentMethods = emptyList(),
        initialMostRecentlySelectedSavedPaymentMethod = null,
    ) {
        interactor.state.test {
            awaitItem().run {
                assertThat(displayedSavedPaymentMethod).isNull()
            }
        }
    }

    @Test
    fun stateDoesNotReturnWalletPaymentMethodsWhenInPaymentSheet() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp")
            )
        ),
    ) {
        walletsState.value = WalletsState(
            link = WalletsState.Link(
                state = LinkButtonState.Email("email@email.com"),
                linkBrand = LinkBrand.Link
            ),
            googlePay = WalletsState.GooglePay(
                apiConfiguration = DEFAULT_API_CONFIG,
                buttonType = GooglePayButtonType.Pay,
                allowCreditCards = true,
                billingAddressParameters = null,
                additionalEnabledNetworks = emptyList()
            ),
            buttonsEnabled = true,
            dividerTextResource = 0,
            onGooglePayPressed = {},
            onLinkPressed = {},
            walletsAllowedInHeader = WalletType.entries, // PaymentSheet: wallets in header
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
        )
        interactor.state.test {
            awaitItem().run {
                assertThat(displayablePaymentMethods.map { it.code }).containsNoneOf("link", "google_pay")
            }
        }
        interactor.showsWalletsHeader.test {
            assertThat(awaitItem()).isTrue()
        }
    }

    @Test
    fun stateIncludesWalletPaymentMethodsWhenInFlowController() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp")
            )
        ),
    ) {
        walletsState.value = WalletsState(
            link = WalletsState.Link(
                state = LinkButtonState.Email("email@email.com"),
                linkBrand = LinkBrand.Link
            ),
            googlePay = WalletsState.GooglePay(
                apiConfiguration = DEFAULT_API_CONFIG,
                buttonType = GooglePayButtonType.Pay,
                allowCreditCards = true,
                billingAddressParameters = null,
                additionalEnabledNetworks = emptyList()
            ),
            buttonsEnabled = true,
            dividerTextResource = 0,
            onGooglePayPressed = {},
            onLinkPressed = {},
            walletsAllowedInHeader = listOf(WalletType.Link), // FlowController: Link in header, Google Pay inline
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
        )
        interactor.state.test {
            awaitItem().run {
                // Link is not included because it'd show in the wallet, not in the list.
                assertThat(displayablePaymentMethods.map { it.code })
                    .isEqualTo(listOf("google_pay", "card", "cashapp"))
            }
        }
        interactor.showsWalletsHeader.test {
            assertThat(awaitItem()).isTrue()
        }
    }

    @Test
    fun walletDisplayablePaymentMethodsUpdateWalletSelection() {
        runScenario(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf("card", "cashapp")
                )
            )
        ) {
            walletsState.value = WalletsState(
                link = WalletsState.Link(
                    state = LinkButtonState.Email("email@email.com"),
                    linkBrand = LinkBrand.Link
                ),
                googlePay = WalletsState.GooglePay(
                    apiConfiguration = DEFAULT_API_CONFIG,
                    buttonType = GooglePayButtonType.Pay,
                    allowCreditCards = true,
                    billingAddressParameters = null,
                    additionalEnabledNetworks = emptyList()
                ),
                buttonsEnabled = true,
                dividerTextResource = 0,
                onGooglePayPressed = {},
                onLinkPressed = {},
                walletsAllowedInHeader = emptyList(), // Test expects both wallets inline
                cardFundingFilter = DefaultCardFundingFilter,
                cardBrandFilter = DefaultCardBrandFilter,
            )
            assertThat(selection.value).isNull()

            val displayablePaymentMethods = interactor.state.value.displayablePaymentMethods
            displayablePaymentMethods.first { it.code == "link" }.onClick()
            assertThat(selection.value).isEqualTo(PaymentSelection.Link(brand = LinkBrand.Link))
            assertThat(updateSelectionTurbine.awaitItem()).isFalse()
            displayablePaymentMethods.first { it.code == "google_pay" }.onClick()
            assertThat(selection.value).isEqualTo(PaymentSelection.GooglePay)
            assertThat(updateSelectionTurbine.awaitItem()).isFalse()
        }
    }

    @Test
    fun linkSelection_brandUpdates_whenWalletsStateLinkBrandChanges() {
        runScenario(paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes) {
            walletsState.value = linkAndGooglePayWalletState.copy(
                walletsAllowedInHeader = emptyList()
            )
            interactor.state.value.displayablePaymentMethods.first { it.code == "link" }.onClick()
            assertThat(selection.value).isEqualTo(PaymentSelection.Link(brand = LinkBrand.Link))
            assertThat(updateSelectionTurbine.awaitItem()).isFalse()

            walletsState.value = linkAndGooglePayWalletState.copy(
                link = WalletsState.Link(
                    state = LinkButtonState.Email("email@email.com"),
                    linkBrand = LinkBrand.Onelink,
                ),
                walletsAllowedInHeader = emptyList(),
            )

            assertThat(selection.value).isEqualTo(PaymentSelection.Link(brand = LinkBrand.Onelink))
        }
    }

    @Test
    fun linkSelection_brandNotUpdated_whenWalletsStateBrandUnchanged() {
        runScenario(paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes) {
            walletsState.value = linkAndGooglePayWalletState.copy(
                walletsAllowedInHeader = emptyList()
            )
            interactor.state.value.displayablePaymentMethods.first { it.code == "link" }.onClick()
            assertThat(selection.value).isEqualTo(PaymentSelection.Link(brand = LinkBrand.Link))
            assertThat(updateSelectionTurbine.awaitItem()).isFalse()

            walletsState.value = linkAndGooglePayWalletState.copy(
                walletsAllowedInHeader = emptyList(),
            )

            // Brand unchanged — no new selection event.
            assertThat(selection.value).isEqualTo(PaymentSelection.Link(brand = LinkBrand.Link))
        }
    }

    @Test
    fun nonLinkSelection_notAffected_whenWalletsStateLinkBrandChanges() {
        runScenario(paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes) {
            walletsState.value = linkAndGooglePayWalletState.copy(
                walletsAllowedInHeader = emptyList()
            )
            interactor.state.value.displayablePaymentMethods.first { it.code == "google_pay" }.onClick()
            assertThat(selection.value).isEqualTo(PaymentSelection.GooglePay)
            assertThat(updateSelectionTurbine.awaitItem()).isFalse()

            walletsState.value = linkAndGooglePayWalletState.copy(
                link = WalletsState.Link(
                    state = LinkButtonState.Email("email@email.com"),
                    linkBrand = LinkBrand.Onelink,
                ),
                walletsAllowedInHeader = emptyList(),
            )

            // Google Pay selection is unaffected.
            assertThat(selection.value).isEqualTo(PaymentSelection.GooglePay)
        }
    }

    @Test
    fun walletDisplayablePaymentMethodsLink_delegatesToHandler() {
        val selectionHandler = FakeVerticalPaymentSelectionHandler()
        runScenario(
            verticalPaymentSelectionHandler = selectionHandler,
            paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes
        ) {
            walletsState.value = linkAndGooglePayWalletState.copy(
                walletsAllowedInHeader = emptyList() // Tests Link inline.
            )

            val displayablePaymentMethods = interactor.state.value.displayablePaymentMethods
            displayablePaymentMethods.first { it.code == "link" }.onClick()

            assertThat(selectionHandler.selectCalls.awaitItem()).isEqualTo(
                FakeVerticalPaymentSelectionHandler.SelectCall(
                    selection = PaymentSelection.Link(brand = LinkBrand.Link),
                    isUserInput = false,
                )
            )
            assertThat(selection.value).isNull()
            updateSelectionTurbine.expectNoEvents()
        }
    }

    @Test
    fun walletDisplayablePaymentMethodsGooglePay_delegatesToHandler() {
        val selectionHandler = FakeVerticalPaymentSelectionHandler()
        runScenario(
            verticalPaymentSelectionHandler = selectionHandler,
            paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes
        ) {
            walletsState.value = linkAndGooglePayWalletState.copy(
                walletsAllowedInHeader = emptyList() // Tests Google Pay inline
            )

            val displayablePaymentMethods = interactor.state.value.displayablePaymentMethods
            displayablePaymentMethods.first { it.code == "google_pay" }.onClick()

            assertThat(selectionHandler.selectCalls.awaitItem()).isEqualTo(
                FakeVerticalPaymentSelectionHandler.SelectCall(
                    selection = PaymentSelection.GooglePay,
                    isUserInput = false,
                )
            )
            assertThat(selection.value).isNull()
            updateSelectionTurbine.expectNoEvents()
        }
    }

    @Test
    fun stateDoesNotReturnWalletPaymentMethodsWhenInFlowControllerAndGooglePayIsNotAvailable() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp")
            )
        ),
    ) {
        walletsState.value = WalletsState(
            link = WalletsState.Link(
                state = LinkButtonState.Email("email@email.com"),
                linkBrand = LinkBrand.Link
            ),
            googlePay = null,
            buttonsEnabled = true,
            dividerTextResource = 0,
            onGooglePayPressed = {},
            onLinkPressed = {},
            walletsAllowedInHeader = WalletType.entries,
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
        )
        interactor.state.test {
            awaitItem().run {
                assertThat(displayablePaymentMethods.map { it.code })
                    .isEqualTo(listOf("card", "cashapp"))
            }
        }
        interactor.showsWalletsHeader.test {
            assertThat(awaitItem()).isTrue()
        }
    }

    @Test
    fun stateIncludesGooglePayWhenInFlowControllerAndLinkIsNotAvailable() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp")
            )
        )
    ) {
        // No Link available, Google Pay shows inline
        walletsState.value = WalletsState(
            link = null,
            googlePay = WalletsState.GooglePay(
                apiConfiguration = DEFAULT_API_CONFIG,
                buttonType = GooglePayButtonType.Pay,
                allowCreditCards = true,
                billingAddressParameters = null,
                additionalEnabledNetworks = emptyList()
            ),
            buttonsEnabled = true,
            dividerTextResource = 0,
            onGooglePayPressed = {},
            onLinkPressed = {},
            walletsAllowedInHeader = emptyList(),
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
        )
        interactor.state.test {
            awaitItem().run {
                assertThat(displayablePaymentMethods.map { it.code })
                    .isEqualTo(listOf("google_pay", "card", "cashapp"))
            }
        }
        interactor.showsWalletsHeader.test {
            assertThat(awaitItem()).isFalse()
        }
    }

    @Test
    fun stateDoesReturnsWalletPaymentMethodsWhenInEmbeddedAndGooglePayIsNotAvailable() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp")
            )
        )
    ) {
        walletsState.value = WalletsState(
            link = WalletsState.Link(
                state = LinkButtonState.Email("email@email.com"),
                linkBrand = LinkBrand.Link
            ),
            googlePay = null,
            buttonsEnabled = true,
            dividerTextResource = 0,
            onGooglePayPressed = {},
            onLinkPressed = {},
            walletsAllowedInHeader = emptyList(),
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
        )
        interactor.state.test {
            awaitItem().run {
                assertThat(displayablePaymentMethods.map { it.code })
                    .isEqualTo(listOf("link", "card", "cashapp"))
            }
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_transitionsToFormScreen_whenFieldsAllowUserInteraction() {
        runScenario(
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
        ) {
            interactor.handleViewAction(ViewAction.PaymentMethodSelected("card"))
            assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo("card")
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("card")
            assertThat(reportFormShownTurbine.awaitItem()).isEqualTo("card")
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_transitionsToFormScreen_whenSelectedIsUsBank() {
        runScenario(
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
        ) {
            interactor.handleViewAction(ViewAction.PaymentMethodSelected("us_bank_account"))
            assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo("us_bank_account")
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("us_bank_account")
            assertThat(reportFormShownTurbine.awaitItem()).isEqualTo("us_bank_account")
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_transitionsToFormScreen_whenSelectedIsInstantDebits() {
        runScenario(
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
        ) {
            interactor.handleViewAction(ViewAction.PaymentMethodSelected("link"))
            assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo("link")
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("link")
            assertThat(reportFormShownTurbine.awaitItem()).isEqualTo("link")
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_reportsPromotionDisplayed_whenTransitioningToFormScreen() {
        val promotionsHelper = FakePaymentMethodMessagePromotionsHelper(
            promotions = FakePaymentMethodMessagePromotionsHelper.promotions
        )
        runScenario(
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
            promotionsHelper = promotionsHelper,
        ) {
            interactor.handleViewAction(ViewAction.PaymentMethodSelected("klarna"))
            assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo("klarna")
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("klarna")
            assertThat(reportFormShownTurbine.awaitItem()).isEqualTo("klarna")
            val reported = promotionsHelper.reportPromotionDisplayedCalls.awaitItem()
            assertThat(reported.first).isEqualTo("klarna")
            assertThat(reported.second).isTrue()
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_updatesSelectedLPM() {
        runScenario(
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            interactor.handleViewAction(ViewAction.PaymentMethodSelected("cashapp"))
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("cashapp")
            onFormFieldValuesChangedTurbine.awaitItem().apply {
                first.run {
                    assertThat(fieldValuePairs).isEmpty()
                    assertThat(userRequestedReuse).isEqualTo(PaymentSelection.CustomerRequestedSave.NoRequest)
                }
                assertThat(second).isEqualTo("cashapp")
            }
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_launchesFormWhenDisplaysMandatesInFormScreen() {
        runScenario(
            formTypeForCode = { FormHelper.FormType.MandateOnly("This is a fake mandate".resolvableString) },
            displaysMandatesInFormScreen = true,
        ) {
            interactor.state.test {
                assertThat(awaitItem().mandate).isNull()
                interactor.handleViewAction(ViewAction.PaymentMethodSelected("cashapp"))
                assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo("cashapp")
                assertThat(reportFormShownTurbine.awaitItem()).isEqualTo("cashapp")
                assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("cashapp")
            }
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_doesNotLaunchFormWhenMandateDoesNotExist() {
        runScenario(
            formTypeForCode = { FormHelper.FormType.Empty },
            displaysMandatesInFormScreen = true,
        ) {
            interactor.state.test {
                assertThat(awaitItem().selection).isNull()
                interactor.handleViewAction(ViewAction.PaymentMethodSelected("cashapp"))
                assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("cashapp")
                onFormFieldValuesChangedTurbine.awaitItem().apply {
                    first.run {
                        assertThat(fieldValuePairs).isEmpty()
                        assertThat(userRequestedReuse).isEqualTo(PaymentSelection.CustomerRequestedSave.NoRequest)
                    }
                    assertThat(second).isEqualTo("cashapp")
                }
            }
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_callsOnFormFieldValuesChanged() {
        val paymentMethodTypes = listOf("card", "cashapp")
        val paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = paymentMethodTypes
            )
        )
        runScenario(
            paymentMethodMetadata = paymentMethodMetadata,
            formTypeForCode = { FormHelper.FormType.MandateOnly("Foobar".resolvableString) },
        ) {
            interactor.state.test {
                assertThat(awaitItem().mandate).isNull()
                interactor.handleViewAction(ViewAction.PaymentMethodSelected("cashapp"))
                assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("cashapp")
                onFormFieldValuesChangedTurbine.awaitItem().apply {
                    first.run {
                        assertThat(fieldValuePairs).isEmpty()
                        assertThat(userRequestedReuse).isEqualTo(PaymentSelection.CustomerRequestedSave.NoRequest)
                    }
                    assertThat(second).isEqualTo("cashapp")
                }
            }
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_callsOnFormFieldValuesChanged_withDefaultBillingDetails_whenRequired() {
        val paymentMethodTypes = listOf("card", "cashapp")
        val paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = paymentMethodTypes
            ),
            billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                attachDefaultsToPaymentMethod = true,
            ),
            defaultBillingDetails = PaymentSheet.BillingDetails(
                name = "Jenny Rosen",
                email = "mail@mail.com",
                phone = "+13105551234",
                address = PaymentSheet.Address(
                    line1 = "123 Main Street",
                    line2 = "456",
                    city = "San Francisco",
                    state = "CA",
                    country = "US",
                    postalCode = "94111"
                ),
            ),
        )
        runScenario(
            paymentMethodMetadata = paymentMethodMetadata,
            formTypeForCode = { FormHelper.FormType.MandateOnly("Foobar".resolvableString) },
        ) {
            interactor.state.test {
                assertThat(awaitItem().mandate).isNull()
                interactor.handleViewAction(ViewAction.PaymentMethodSelected("cashapp"))
                assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("cashapp")
                onFormFieldValuesChangedTurbine.awaitItem().apply {
                    first.run {
                        assertThat(fieldValuePairs).isEqualTo(
                            mapOf(
                                FormFieldId.Name to FormFieldEntry("Jenny Rosen", isComplete = true),
                                FormFieldId.Email to FormFieldEntry("mail@mail.com", isComplete = true),
                                FormFieldId.Phone to FormFieldEntry("+13105551234", isComplete = true),
                                FormFieldId.Line1 to FormFieldEntry("123 Main Street", isComplete = true),
                                FormFieldId.Line2 to FormFieldEntry("456", isComplete = true),
                                FormFieldId.City to FormFieldEntry("San Francisco", isComplete = true),
                                FormFieldId.State to FormFieldEntry("CA", isComplete = true),
                                FormFieldId.Country to FormFieldEntry("US", isComplete = true),
                                FormFieldId.PostalCode to FormFieldEntry("94111", isComplete = true),
                            )
                        )
                        assertThat(userRequestedReuse).isEqualTo(PaymentSelection.CustomerRequestedSave.NoRequest)
                    }
                    assertThat(second).isEqualTo("cashapp")
                }
            }
        }
    }

    @Test
    fun handleViewAction_PaymentMethodSelected_sameSavedPaymentMethodIsDisplayed() {
        val savedPaymentMethods = PaymentMethodFixtures.createCards(3)
        val displayedPaymentMethod = savedPaymentMethods[2]
        val paymentMethodTypes = listOf("card", "cashapp")
        runScenario(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = paymentMethodTypes
                )
            ),
            formTypeForCode = { FormHelper.FormType.Empty },
            initialPaymentMethods = savedPaymentMethods,
            initialMostRecentlySelectedSavedPaymentMethod = displayedPaymentMethod,
        ) {
            interactor.handleViewAction(ViewAction.PaymentMethodSelected("cashapp"))
            interactor.state.test {
                awaitItem().run {
                    assertThat(displayedSavedPaymentMethod).isNotNull()
                    assertThat(displayedSavedPaymentMethod!!.paymentMethod).isEqualTo(displayedPaymentMethod)
                    assertThat(onFormFieldValuesChangedTurbine.awaitItem().second).isEqualTo("cashapp")
                    assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("cashapp")
                }
            }
        }
    }

    @Test
    fun handleViewAction_TransitionToManageSavedPaymentMethods_transitionsToManageScreen() {
        runScenario {
            interactor.handleViewAction(ViewAction.TransitionToManageSavedPaymentMethods)
            assertThat(transitionToManageScreenTurbine.awaitItem()).isNotNull()
        }
    }

    @Test
    fun handleViewAction_OnManageOneSavedPaymentMethod_callsOnUpdatePM() {
        runScenario {
            interactor.handleViewAction(
                ViewAction.OnManageOneSavedPaymentMethod(
                    PaymentMethodFixtures.displayableCard()
                )
            )
            assertThat(onUpdatePaymentMethodTurbine.awaitItem()).isNotNull()
        }
    }

    @Test
    fun handleViewAction_OnManageOneSavedPaymentMethod_transitionsToUpdateScreen_whenFeatureEnabled() {
        runScenario {
            val paymentMethod = PaymentMethodFixtures.displayableCard()
            interactor.handleViewAction(ViewAction.OnManageOneSavedPaymentMethod(paymentMethod))
            assertThat(onUpdatePaymentMethodTurbine.awaitItem()).isEqualTo(paymentMethod)
        }
    }

    @Test
    fun handleViewAction_OnUpdatePaymentMethod_transitionsToUpdateScreen() {
        runScenario {
            val paymentMethod = PaymentMethodFixtures.displayableCard()
            interactor.handleViewAction(ViewAction.OnManageOneSavedPaymentMethod(paymentMethod))
            assertThat(onUpdatePaymentMethodTurbine.awaitItem()).isEqualTo(paymentMethod)
        }
    }

    @Test
    fun handleViewAction_SelectSavedPaymentMethod_selectsSavedPm() {
        val savedPaymentMethod = PaymentMethodFixtures.displayableCard()
        runScenario {
            interactor.handleViewAction(ViewAction.SavedPaymentMethodSelected(savedPaymentMethod.paymentMethod))
            assertThat((selection.value as PaymentSelection.Saved).paymentMethod)
                .isEqualTo(savedPaymentMethod.paymentMethod)
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("saved")
            assertThat(updateSelectionTurbine.awaitItem()).isTrue()
        }
    }

    @Test
    fun handleViewAction_SelectSavedPaymentMethod_delegatesToHandler() {
        val savedPaymentMethod = PaymentMethodFixtures.displayableCard()
        val selectionHandler = FakeVerticalPaymentSelectionHandler()
        runScenario(
            verticalPaymentSelectionHandler = selectionHandler,
        ) {
            interactor.handleViewAction(ViewAction.SavedPaymentMethodSelected(savedPaymentMethod.paymentMethod))

            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("saved")
            assertThat(selectionHandler.selectCalls.awaitItem()).isEqualTo(
                FakeVerticalPaymentSelectionHandler.SelectCall(
                    selection = PaymentSelection.Saved(savedPaymentMethod.paymentMethod),
                    isUserInput = true,
                )
            )
            assertThat(selection.value).isNull()
            updateSelectionTurbine.expectNoEvents()
        }
    }

    @Test
    fun verticalModeScreenSelection_isNotUpdatedToNullWhenOnAnotherScreen() {
        val expectedPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = expectedPaymentSelection,
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            selectionSource.value = null

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("link"))
                }
            }
        }
    }

    @Test
    fun close_cancelsCollectors_soLaterSelectionUpdatesAreIgnored() {
        runScenario(
            initialSelection = PaymentSelection.Link(brand = LinkBrand.Link),
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            // The selection collector is live, so a selection change is reflected in state.
            selectionSource.value = PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION
            assertThat(interactor.state.value.selection)
                .isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("cashapp"))

            interactor.close()

            // After close the collector is cancelled, so later selection changes are ignored.
            selectionSource.value = PaymentMethodFixtures.CARD_PAYMENT_SELECTION
            assertThat(interactor.state.value.selection)
                .isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("cashapp"))
        }
    }

    @Test
    fun verticalModeScreenSelection_isUpdatedToNullWhenCurrentScreen() {
        runScenario(
            initialSelection = PaymentSelection.Link(brand = LinkBrand.Link),
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("link"))
                }
                isCurrentScreenSource.value = true
                selectionSource.value = null
                awaitItem().run {
                    assertThat(selection).isNull()
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_isNeverUpdatedToNewPmWithFormFields() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
        ) {
            selectionSource.value = PaymentMethodFixtures.CARD_PAYMENT_SELECTION

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("link"))
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_isUpdatedToNewPmWithFormFields_withCustomShouldUpdateVerticalModeSelection() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
            shouldUpdateVerticalModeSelection = { true }
        ) {
            selectionSource.value = PaymentMethodFixtures.CARD_PAYMENT_SELECTION

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.Selection.New(
                            code = "card",
                            changeDetails = "Visa ···· 4242".resolvableString,
                            canBeChanged = true,
                        )
                    )
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_omitsCardBrand_whenUnknownCardBrand() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
            shouldUpdateVerticalModeSelection = { true }
        ) {
            selectionSource.value = PaymentMethodFixtures.CARD_PAYMENT_SELECTION.copy(brand = CardBrand.Unknown)

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.Selection.New(
                            code = "card",
                            changeDetails = "···· 4242".resolvableString,
                            canBeChanged = true,
                        )
                    )
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_retainsLast4_whenUpdatingTemporarySelection() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
            shouldUpdateVerticalModeSelection = { true }
        ) {
            selectionSource.value = PaymentMethodFixtures.CARD_PAYMENT_SELECTION

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.Selection.New(
                            code = "card",
                            changeDetails = "Visa ···· 4242".resolvableString,
                            canBeChanged = true,
                        )
                    )
                }
                temporarySelectionSource.value = "card"
                ensureAllEventsConsumed()
                temporarySelectionSource.value = null
                ensureAllEventsConsumed()
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_retainsCanBeChanged_whenUpdatingTemporarySelection() {
        runScenario(
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
            shouldUpdateVerticalModeSelection = { true }
        ) {
            selectionSource.value = PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.Selection.New(
                            code = "cashapp",
                            changeDetails = null,
                            canBeChanged = true,
                        )
                    )
                }
                temporarySelectionSource.value = "cashapp"
                ensureAllEventsConsumed()
                temporarySelectionSource.value = null
                ensureAllEventsConsumed()
            }
        }
    }

    @Test
    fun verticalModeSelectionIsInitialedAsUsBankAccount() {
        val verticalModeSelection: PaymentSelection? = PaymentMethodFixtures.US_BANK_PAYMENT_SELECTION
        runScenario(
            initialSelection = verticalModeSelection,
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
        ) {
            interactor.state.test {
                assertThat(verticalModeSelection).isEqualTo(PaymentMethodFixtures.US_BANK_PAYMENT_SELECTION)
                assertThat(awaitItem().selection).isEqualTo(
                    PaymentMethodVerticalLayoutInteractor.Selection.New(
                        code = "us_bank_account",
                        changeDetails = "···· 6789".resolvableString,
                        canBeChanged = true,
                    )
                )
                temporarySelectionSource.value = "us_bank_account"
                ensureAllEventsConsumed()
                temporarySelectionSource.value = null
                ensureAllEventsConsumed()
            }
        }
    }

    @Test
    fun verticalModeSelectionIsNotCleared_whenInitializing() {
        runScenario(
            initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
            formTypeForCode = { FormHelper.FormType.UserInteractionRequired },
        ) {
            interactor.state.test {
                assertThat(selection.value).isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
                assertThat(awaitItem().selection).isEqualTo(
                    PaymentMethodVerticalLayoutInteractor.Selection.New(
                        code = "card",
                        changeDetails = "Visa ···· 4242".resolvableString,
                        canBeChanged = true,
                    )
                )
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_canBeANewPmWithoutFormFields() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            val newSelection = PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION
            selectionSource.value = newSelection

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(
                        PaymentMethodVerticalLayoutInteractor.Selection.New(
                            code = "cashapp",
                            changeDetails = null,
                            canBeChanged = false,
                        )
                    )
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_canBeAnEpm() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            val newSelection = PaymentMethodFixtures.createExternalPaymentMethod(
                PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC
            )
            selectionSource.value = newSelection

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection)
                        .isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("external_paypal"))
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_canBeASavedPm() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.Empty },
            initialPaymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
        ) {
            val newSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
            selectionSource.value = newSelection
            mostRecentlySelectedSavedPaymentMethodSource.value = newSelection.paymentMethod

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.Saved)
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_canBeLink() {
        val initialPaymentSelection = PaymentSelection.GooglePay
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            val newSelection = PaymentSelection.Link(brand = LinkBrand.Link)
            selectionSource.value = newSelection

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("link"))
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_canBeGooglePay() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            val newSelection = PaymentSelection.GooglePay
            selectionSource.value = newSelection

            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("google_pay"))
                }
            }
        }
    }

    @Test
    fun verticalModeScreenSelection_isUpdatedToTemporarySelection() {
        val initialPaymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        runScenario(
            initialSelection = initialPaymentSelection,
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            interactor.state.test {
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("link"))
                }
                temporarySelectionSource.value = "card"
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("card"))
                }
                temporarySelectionSource.value = null
                awaitItem().run {
                    assertThat(selection).isEqualTo(PaymentMethodVerticalLayoutInteractor.Selection.New("link"))
                }
            }
        }
    }

    @Test
    fun whenVerticalModeScreen_becomesCurrentScreen_updateSelectionCalled() {
        val verticalModeSelection = PaymentSelection.GooglePay

        runScenario(
            initialSelection = verticalModeSelection,
            initialIsCurrentScreen = false,
            formTypeForCode = { FormHelper.FormType.Empty },
        ) {
            isCurrentScreenSource.value = true

            assertThat(selection.value).isEqualTo(verticalModeSelection)
        }
    }

    @Test
    fun selectionUpdatesMandate() {
        val paymentMethodTypes = listOf("card", "cashapp")
        val paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = paymentMethodTypes
            )
        )
        runScenario(
            paymentMethodMetadata = paymentMethodMetadata,
            formTypeForCode = { FormHelper.FormType.MandateOnly("Foobar".resolvableString) },
        ) {
            interactor.state.test {
                assertThat(awaitItem().mandate).isNull()
                selectionSource.value = PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION
                assertThat(awaitItem().mandate).isEqualTo("Foobar".resolvableString)
            }
        }
    }

    @Test
    fun temporarySelectionUpdatesMandate() {
        val paymentMethodTypes = listOf("card", "cashapp")
        val paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = paymentMethodTypes
            )
        )
        runScenario(
            paymentMethodMetadata = paymentMethodMetadata,
            formTypeForCode = { code ->
                if (code == "cashapp") {
                    FormHelper.FormType.MandateOnly("Foobar".resolvableString)
                } else {
                    FormHelper.FormType.UserInteractionRequired
                }
            },
        ) {
            interactor.state.test {
                assertThat(awaitItem().mandate).isNull()
                selectionSource.value = PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION
                assertThat(awaitItem().mandate).isEqualTo("Foobar".resolvableString)
                temporarySelectionSource.value = "card"
                assertThat(awaitItem().mandate).isNull()
                temporarySelectionSource.value = null
                assertThat(awaitItem().mandate).isEqualTo("Foobar".resolvableString)
            }
        }
    }

    @Test
    fun `updateMandateText receives updates while open and stops after close`() {
        val paymentMethodTypes = listOf("card", "cashapp")
        val paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = paymentMethodTypes
            )
        )
        val mandateTurbine = Turbine<Pair<ResolvableString?, Boolean>>()
        runScenario(
            paymentMethodMetadata = paymentMethodMetadata,
            formTypeForCode = { FormHelper.FormType.MandateOnly("Foobar".resolvableString) },
            updateMandateText = { mandateText, showAbove ->
                mandateTurbine.add(mandateText to showAbove)
            },
        ) {
            // Initial mandate (no selection) is pushed through the callback.
            assertThat(mandateTurbine.awaitItem()).isEqualTo(null to true)

            // Selecting a payment method with a mandate pushes the updated text.
            selectionSource.value = PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION
            assertThat(mandateTurbine.awaitItem()).isEqualTo("Foobar".resolvableString to true)

            // After close(), the collectors are cancelled along with the interactor's scope, so
            // further mandate changes are no longer pushed. Guards against the previous behavior
            // where these collectors ran on the viewModelScope and outlived the screen.
            interactor.close()
            selectionSource.value = null
            testScope.testScheduler.advanceUntilIdle()
            mandateTurbine.expectNoEvents()
            mandateTurbine.ensureAllEventsConsumed()
        }
    }

    @Test
    fun temporarySelection_doesNotAllowChangeDetails_whenSavedCardIsSelected() = runScenario(
        formTypeForCode = {
            FormHelper.FormType.UserInteractionRequired
        },
        shouldUpdateVerticalModeSelection = { true }
    ) {
        selectionSource.value = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        interactor.state.test {
            assertThat(awaitItem().selection).isEqualTo(
                PaymentMethodVerticalLayoutInteractor.Selection.Saved
            )

            // Mimic user pressing on the new card row button.
            temporarySelectionSource.value = "card"
            assertThat(awaitItem().selection).isEqualTo(
                PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "card",
                    changeDetails = null,
                    canBeChanged = false,
                )
            )

            // Mimic user cancelling form sheet.
            temporarySelectionSource.value = null
            assertThat(awaitItem().selection).isEqualTo(
                PaymentMethodVerticalLayoutInteractor.Selection.Saved
            )
        }
    }

    @Test
    fun savedSelectionUpdatesMandate() {
        val paymentMethodTypes = listOf("card", "sepa_debit")
        val paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = paymentMethodTypes
            )
        )
        runScenario(
            paymentMethodMetadata = paymentMethodMetadata,
        ) {
            interactor.state.test {
                assertThat(awaitItem().mandate).isNull()
                selectionSource.value = PaymentSelection.Saved(PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD)
                assertThat(awaitItem().mandate)
                    .isEqualTo(
                        resolvableString(
                            id = StripeUiCoreR.string.stripe_sepa_mandate,
                            paymentMethodMetadata.merchantName
                        )
                    )
                selectionSource.value = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
                assertThat(awaitItem().mandate).isNull()
            }
        }
    }

    @Test
    fun linkRowButtonShowsEmailSubtitleorReturningConsumer() {
        val walletsState = WalletsState.create(
            isLinkAvailable = true,
            linkEmail = "foo@bar.com",
            isGooglePayReady = true,
            apiConfiguration = DEFAULT_API_CONFIG,
            googlePayButtonType = GooglePayButtonType.Pay,
            buttonsEnabled = true,
            paymentMethodTypes = listOf("card"),
            isSetupIntent = false,
            googlePayLauncherConfig = null,
            onGooglePayPressed = {},
            onLinkPressed = {},
            walletsAllowedInHeader = emptyList(), // Link inline to test row subtitle
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
            linkBrand = LinkBrand.Link,
        )
        runScenario(
            initialWalletsState = walletsState,
        ) {
            interactor.state.test {
                val linkPaymentMethod = awaitItem().displayablePaymentMethods.firstOrNull { it.code == "link" }
                assertThat(linkPaymentMethod?.subtitle).isEqualTo("foo@bar.com".resolvableString)
            }
        }
    }

    @Test
    fun linkRowButtonShowsGenericSubtitleForUnknownConsumer() {
        val walletsState = WalletsState.create(
            isLinkAvailable = true,
            linkEmail = null,
            isGooglePayReady = true,
            apiConfiguration = DEFAULT_API_CONFIG,
            googlePayButtonType = GooglePayButtonType.Pay,
            buttonsEnabled = true,
            paymentMethodTypes = listOf("card"),
            isSetupIntent = false,
            googlePayLauncherConfig = null,
            onGooglePayPressed = {},
            onLinkPressed = {},
            walletsAllowedInHeader = emptyList(), // Link inline to test row subtitle
            cardFundingFilter = DefaultCardFundingFilter,
            cardBrandFilter = DefaultCardBrandFilter,
            linkBrand = LinkBrand.Link,
        )
        runScenario(
            initialWalletsState = walletsState,
        ) {
            interactor.state.test {
                val linkPaymentMethod = awaitItem().displayablePaymentMethods.firstOrNull { it.code == "link" }
                assertThat(linkPaymentMethod?.subtitle)
                    .isEqualTo(R.string.stripe_link_simple_secure_payments.resolvableString)
            }
        }
    }

    @Test
    fun visibilityTracker_doesNotEmitEventOnInit() = runScenario(
        initialPaymentMethods = PaymentMethodFixtures.createCards(1),
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp")
            )
        ),
    ) {
        val fakeLayoutCoordinates = FakeLayoutCoordinatesFixtures.FULLY_VISIBLE_COORDINATES

        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("saved", fakeLayoutCoordinates)
        )

        visibilitySnapshotTurbine.expectNoEvents()
    }

    @Test
    fun visibilityTracker_emitsCorrectlyNoSaved() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card")
            )
        ),
    ) {
        val fakeLayoutCoordinates = FakeLayoutCoordinatesFixtures.FULLY_VISIBLE_COORDINATES

        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )

        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )

        testScope.testScheduler.advanceUntilIdle()

        assertThat(visibilitySnapshotTurbine.awaitItem()).isEqualTo(
            Pair(listOf("card"), emptyList<String>())
        )
    }

    @Test
    fun visibilityTracker_emitsCorrectlyWithSaved() {
        runScenario(
            initialPaymentMethods = PaymentMethodFixtures.createCards(1),
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf("card", "cashapp")
                )
            ),
        ) {
            val visibleCoordinates = FakeLayoutCoordinatesFixtures.FULLY_VISIBLE_COORDINATES

            val hiddenCoordinates = FakeLayoutCoordinatesFixtures.FULLY_HIDDEN_COORDINATES

            interactor.handleViewAction(
                ViewAction.UpdatePaymentMethodVisibility("saved", visibleCoordinates)
            )

            interactor.handleViewAction(
                ViewAction.UpdatePaymentMethodVisibility("saved", visibleCoordinates)
            )

            interactor.handleViewAction(
                ViewAction.UpdatePaymentMethodVisibility("card", visibleCoordinates)
            )

            interactor.handleViewAction(
                ViewAction.UpdatePaymentMethodVisibility("card", visibleCoordinates)
            )

            interactor.handleViewAction(
                ViewAction.UpdatePaymentMethodVisibility("cashapp", hiddenCoordinates)
            )

            interactor.handleViewAction(
                ViewAction.UpdatePaymentMethodVisibility("cashapp", hiddenCoordinates)
            )

            testScope.testScheduler.advanceUntilIdle()

            assertThat(visibilitySnapshotTurbine.awaitItem()).isEqualTo(
                Pair(listOf("saved", "card"), listOf("cashapp"))
            )
        }
    }

    @Test
    fun visibilityTracker_doesNotEmitWhenCancellingPendingTracking() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card")
            )
        ),
    ) {
        val fakeLayoutCoordinates = FakeLayoutCoordinatesFixtures.FULLY_VISIBLE_COORDINATES

        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )
        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )

        interactor.handleViewAction(
            ViewAction.CancelPaymentMethodVisibilityTracking
        )

        testScope.testScheduler.advanceUntilIdle()

        visibilitySnapshotTurbine.expectNoEvents()
    }

    @Test
    fun visibilityTracker_emitsAfterCancellingAndRestartingTracking() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card")
            )
        ),
    ) {
        val fakeLayoutCoordinates = FakeLayoutCoordinatesFixtures.FULLY_VISIBLE_COORDINATES

        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )
        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )
        interactor.handleViewAction(
            ViewAction.CancelPaymentMethodVisibilityTracking
        )

        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )
        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )

        testScope.testScheduler.advanceUntilIdle()

        assertThat(visibilitySnapshotTurbine.awaitItem()).isEqualTo(
            Pair(listOf("card"), emptyList<String>())
        )
    }

    @Test
    fun visibilityTracker_doesNotEmitPendingEventAfterClose() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card")
            )
        ),
    ) {
        val fakeLayoutCoordinates = FakeLayoutCoordinatesFixtures.FULLY_VISIBLE_COORDINATES

        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )
        interactor.handleViewAction(
            ViewAction.UpdatePaymentMethodVisibility("card", fakeLayoutCoordinates)
        )

        interactor.close()
        testScope.testScheduler.advanceUntilIdle()

        visibilitySnapshotTurbine.expectNoEvents()
    }

    @Test
    fun `Passes promotion provider to supported bnpls`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "klarna")
            )
        )
        runScenario(
            promotionsHelper = FakePaymentMethodMessagePromotionsHelper.Factory.create(),
            paymentMethodMetadata = metadata
        ) {
            interactor.state.test {
                val paymentMethods = awaitItem().displayablePaymentMethods
                val promotionProvider = paymentMethods.first { it.code == "klarna" }.promotionProvider
                assertThat(promotionProvider).isNotNull()
                assertThat(promotionProvider?.invoke()).isEqualTo(
                    FakePaymentMethodMessagePromotionsHelper.klarnaPromotion
                )
            }
        }
    }

    @Test
    fun `unselected promotion rows do not look up form types`() {
        val formTypeCalls = Turbine<String>()
        runScenario(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf("card", "ideal", "klarna", "affirm", "afterpay_clearpay")
                )
            ),
            promotionsHelper = FakePaymentMethodMessagePromotionsHelper.Factory.create(),
            formTypeForCode = { code ->
                formTypeCalls.add(code)
                FormHelper.FormType.Empty
            },
        ) {
            assertThat(interactor.state.value.displayablePaymentMethods).hasSize(5)
            interactor.state.test {
                val paymentMethods = awaitItem().displayablePaymentMethods
                assertThat(paymentMethods.map { it.code })
                    .containsExactly("card", "ideal", "klarna", "affirm", "afterpay_clearpay")
                paymentMethodsSource.value = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
                val rebuiltPaymentMethods = expectMostRecentItem().displayablePaymentMethods
                assertThat(rebuiltPaymentMethods.single { it.code == "card" }.displayName)
                    .isEqualTo(PaymentSheetR.string.stripe_paymentsheet_new_card.resolvableString)
                processingSource.value = true
                assertThat(expectMostRecentItem().isProcessing).isTrue()
            }
            formTypeCalls.expectNoEvents()
        }
        formTypeCalls.ensureAllEventsConsumed()
    }

    @Test
    fun `promotion with interactive form stays collapsed`() = runExpansionScenario(
        paymentMethodCode = "klarna",
        formType = FormHelper.FormType.UserInteractionRequired,
        displaysMandatesInFormScreen = false,
        expectedExpansion = false,
    )

    @Test
    fun `promotion with empty form expands`() = runExpansionScenario(
        paymentMethodCode = "affirm",
        formType = FormHelper.FormType.Empty,
        displaysMandatesInFormScreen = false,
        expectedExpansion = true,
    )

    @Test
    fun `mandate-only promotion expands when mandate is inline`() = runExpansionScenario(
        paymentMethodCode = "klarna",
        formType = FormHelper.FormType.MandateOnly("Mandate".resolvableString),
        displaysMandatesInFormScreen = false,
        expectedExpansion = true,
    )

    @Test
    fun `mandate-only promotion stays collapsed when mandate requires form`() = runExpansionScenario(
        paymentMethodCode = "klarna",
        formType = FormHelper.FormType.MandateOnly("Mandate".resolvableString),
        displaysMandatesInFormScreen = true,
        expectedExpansion = false,
    )

    @Test
    fun `method without promotion support stays collapsed`() = runExpansionScenario(
        paymentMethodCode = "card",
        formType = FormHelper.FormType.Empty,
        displaysMandatesInFormScreen = false,
        expectedExpansion = false,
    )

    @Test
    fun `expanded promotion survives form navigation and rebuilding rows`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "affirm")
            )
        ),
        initialIsCurrentScreen = true,
        formTypeForCode = { code ->
            if (code == "card") FormHelper.FormType.UserInteractionRequired else FormHelper.FormType.Empty
        },
    ) {
        interactor.state.test {
            assertThat(awaitItem().displayablePaymentMethods.single { it.code == "affirm" }.isExpanded).isFalse()

            interactor.handleViewAction(ViewAction.PaymentMethodSelected("affirm"))
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("affirm")
            assertThat(onFormFieldValuesChangedTurbine.awaitItem().second).isEqualTo("affirm")
            assertThat(awaitItem().displayablePaymentMethods.single { it.code == "affirm" }.isExpanded).isTrue()

            interactor.handleViewAction(ViewAction.PaymentMethodSelected("card"))
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("card")
            assertThat(reportFormShownTurbine.awaitItem()).isEqualTo("card")
            assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo("card")
            isCurrentScreenSource.value = false
            paymentMethodsSource.value = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
            isCurrentScreenSource.value = true

            val paymentMethods = expectMostRecentItem().displayablePaymentMethods
            assertThat(paymentMethods.single { it.code == "card" }.displayName)
                .isEqualTo(PaymentSheetR.string.stripe_paymentsheet_new_card.resolvableString)
            assertThat(paymentMethods.single { it.code == "affirm" }.isExpanded).isTrue()
        }
    }

    @Test
    fun `expanded promotions survive interactor recreation`() {
        val savedStateHandle = SavedStateHandle()
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "affirm", "klarna")
            )
        )
        runScenario(savedStateHandle = savedStateHandle, paymentMethodMetadata = metadata) {
            interactor.state.test {
                assertThat(awaitItem().displayablePaymentMethods.any { it.isExpanded }).isFalse()
                for (code in listOf("affirm", "klarna")) {
                    interactor.handleViewAction(ViewAction.PaymentMethodSelected(code))
                    assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo(code)
                    assertThat(onFormFieldValuesChangedTurbine.awaitItem().second).isEqualTo(code)
                    assertThat(awaitItem().displayablePaymentMethods.single { it.code == code }.isExpanded).isTrue()
                }
            }
            interactor.close()
        }

        runScenario(
            savedStateHandle = SavedStateHandle(
                savedStateHandle.keys().associateWith { savedStateHandle.get<Any?>(it) }
            ),
            paymentMethodMetadata = metadata,
        ) {
            interactor.state.test {
                val rows = awaitItem().displayablePaymentMethods
                assertThat(rows.filter { it.isExpanded }.map { it.code }).containsExactly("affirm", "klarna")
            }
        }
    }

    @Test
    fun `collapsed promotion stays collapsed after interactor recreation`() {
        val savedStateHandle = SavedStateHandle()
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("klarna")
            )
        )
        var formType: FormHelper.FormType = FormHelper.FormType.Empty
        runScenario(
            savedStateHandle = savedStateHandle,
            paymentMethodMetadata = metadata,
            formTypeForCode = { formType },
        ) {
            interactor.state.test {
                assertThat(awaitItem().displayablePaymentMethods.single().isExpanded).isFalse()
                interactor.handleViewAction(ViewAction.PaymentMethodSelected("klarna"))
                assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("klarna")
                assertThat(onFormFieldValuesChangedTurbine.awaitItem().second).isEqualTo("klarna")
                assertThat(awaitItem().displayablePaymentMethods.single().isExpanded).isTrue()

                formType = FormHelper.FormType.UserInteractionRequired
                interactor.handleViewAction(ViewAction.PaymentMethodSelected("klarna"))
                assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo("klarna")
                assertThat(reportFormShownTurbine.awaitItem()).isEqualTo("klarna")
                assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo("klarna")
                assertThat(awaitItem().displayablePaymentMethods.single().isExpanded).isFalse()
            }
            interactor.close()
        }

        runScenario(
            savedStateHandle = SavedStateHandle(
                savedStateHandle.keys().associateWith { savedStateHandle.get<Any?>(it) }
            ),
            paymentMethodMetadata = metadata,
        ) {
            interactor.state.test {
                assertThat(awaitItem().displayablePaymentMethods.single().isExpanded).isFalse()
            }
        }
    }

    private fun runExpansionScenario(
        paymentMethodCode: String,
        formType: FormHelper.FormType,
        displaysMandatesInFormScreen: Boolean,
        expectedExpansion: Boolean,
    ) {
        val formTypeCalls = Turbine<String>()
        val promotionsHelper = FakePaymentMethodMessagePromotionsHelper()
        runScenario(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf(paymentMethodCode)
                )
            ),
            promotionsHelper = promotionsHelper,
            displaysMandatesInFormScreen = displaysMandatesInFormScreen,
            formTypeForCode = { code ->
                formTypeCalls.add(code)
                formType
            },
        ) {
            val row = interactor.state.value.displayablePaymentMethods.single()
            formTypeCalls.expectNoEvents()
            assertThat(row.isExpanded).isFalse()
            row.onClick()
            assertThat(formTypeCalls.awaitItem()).isEqualTo(paymentMethodCode)
            assertThat(reportPaymentMethodTypeSelectedTurbine.awaitItem()).isEqualTo(paymentMethodCode)
            assertThat(promotionsHelper.reportPromotionDisplayedCalls.awaitItem().first).isEqualTo(paymentMethodCode)
            if (formType == FormHelper.FormType.UserInteractionRequired ||
                (displaysMandatesInFormScreen && formType is FormHelper.FormType.MandateOnly)
            ) {
                assertThat(reportFormShownTurbine.awaitItem()).isEqualTo(paymentMethodCode)
                assertThat(transitionToFormScreenTurbine.awaitItem()).isEqualTo(paymentMethodCode)
            } else {
                assertThat(onFormFieldValuesChangedTurbine.awaitItem().second).isEqualTo(paymentMethodCode)
            }
            assertThat(interactor.state.value.displayablePaymentMethods.single().isExpanded)
                .isEqualTo(expectedExpansion)
            formTypeCalls.expectNoEvents()
        }
        formTypeCalls.ensureAllEventsConsumed()
        promotionsHelper.validate()
        promotionsHelper.reportPromotionDisplayedCalls.ensureAllEventsConsumed()
    }

    @Test
    fun `Link stays after Google Pay without inline Link verification`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
    ) {
        interactor.state.test {
            assertThat(awaitItem().displayablePaymentMethods.map { it.code })
                .containsExactly("google_pay", "link", "card", "cashapp")
                .inOrder()
        }
    }

    @Test
    fun `Link leads the list when inline Link verification places it first`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
        initialLinkInlineListOptions = EmbeddedLinkInlineListOptions(
            placesLinkFirst = true,
            linkPickIsChangeable = false,
        ),
    ) {
        interactor.state.test {
            assertThat(awaitItem().displayablePaymentMethods.map { it.code })
                .containsExactly("link", "google_pay", "card", "cashapp")
                .inOrder()
        }
    }

    @Test
    fun `selected Link pick shows its details and can be changed when the pick is changeable`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
        initialSelection = linkSelectionWithPick,
        initialLinkInlineListOptions = changeableLinkPick,
    ) {
        interactor.state.test {
            assertThat(awaitItem().selection).isEqualTo(
                PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "link",
                    changeDetails = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.paymentOptionLabel,
                    canBeChanged = true,
                )
            )
        }
    }

    @Test
    fun `selected Link pick can't be changed without inline Link verification`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
        initialSelection = linkSelectionWithPick,
    ) {
        interactor.state.test {
            assertThat(awaitItem().selection).isEqualTo(
                PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "link",
                    changeDetails = null,
                    canBeChanged = false,
                )
            )
        }
    }

    @Test
    fun `selected Link without a pick can't be changed`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
        initialSelection = PaymentSelection.Link(brand = LinkBrand.Link),
        initialLinkInlineListOptions = changeableLinkPick,
    ) {
        interactor.state.test {
            assertThat(awaitItem().selection).isEqualTo(
                PaymentMethodVerticalLayoutInteractor.Selection.New(
                    code = "link",
                    changeDetails = null,
                    canBeChanged = false,
                )
            )
        }
    }

    @Test
    fun `Link pick details are kept when the Link email changes`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
        initialSelection = linkSelectionWithPick,
        initialLinkInlineListOptions = changeableLinkPick,
    ) {
        interactor.state.test {
            assertThat(awaitItem().selection.changeDetails())
                .isEqualTo(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.paymentOptionLabel)

            walletsState.value = inlineLinkAndGooglePayWalletState.copy(
                link = WalletsState.Link(
                    state = LinkButtonState.Email("new@email.com"),
                    linkBrand = LinkBrand.Link,
                ),
            )

            val state = awaitItem()
            assertThat(state.displayablePaymentMethods.first { it.code == "link" }.subtitle)
                .isEqualTo("new@email.com".resolvableString)
            assertThat(state.selection.changeDetails())
                .isEqualTo(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.paymentOptionLabel)
        }
    }

    @Test
    fun `card shows in place of the Link row while inline Link verification has a card`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
        initialLinkInlineListOptions = changeableLinkPick,
        initialLinkInlineCard = linkInlineCardUi,
    ) {
        interactor.state.test {
            assertThat(awaitItem().linkInlineCard).isEqualTo(
                PaymentMethodVerticalLayoutInteractor.LinkInlineCard(
                    ui = linkInlineCardUi,
                    index = 0,
                    isFirst = true,
                    isLast = false,
                )
            )
        }
    }

    @Test
    fun `card is removed when inline Link verification hides it`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialWalletsState = inlineLinkAndGooglePayWalletState,
        initialLinkInlineListOptions = changeableLinkPick,
        initialLinkInlineCard = linkInlineCardUi,
    ) {
        interactor.state.test {
            assertThat(awaitItem().linkInlineCard).isNotNull()

            linkInlineList.card.value = null

            assertThat(awaitItem().linkInlineCard).isNull()
        }
    }

    @Test
    fun `card isn't shown without a Link row to replace`() = runScenario(
        paymentMethodMetadata = metadataWithOnlyPaymentMethodTypes,
        initialLinkInlineListOptions = changeableLinkPick,
        initialLinkInlineCard = linkInlineCardUi,
    ) {
        interactor.state.test {
            val state = awaitItem()
            assertThat(state.displayablePaymentMethods.map { it.code }).doesNotContain("link")
            assertThat(state.linkInlineCard).isNull()
        }
    }

    @Test
    fun `tapping the card's code boxes is forwarded to inline Link verification`() = runScenario {
        interactor.handleViewAction(ViewAction.LinkInlineCardAction.CodeTapped)

        linkInlineList.codeTappedCalls.awaitItem()
    }

    @Test
    fun `closing the card is forwarded to inline Link verification`() = runScenario {
        interactor.handleViewAction(ViewAction.LinkInlineCardAction.Close)

        linkInlineList.closeCalls.awaitItem()
    }

    @Test
    fun `switching accounts from the card is forwarded to inline Link verification`() = runScenario {
        interactor.handleViewAction(ViewAction.LinkInlineCardAction.SwitchAccount)

        linkInlineList.switchAccountCalls.awaitItem()
    }

    @Test
    fun `tapping a card action is forwarded to inline Link verification`() = runScenario {
        interactor.handleViewAction(
            ViewAction.LinkInlineCardAction.ActionTapped(EmbeddedLinkInlineCardState.Action.Email)
        )

        assertThat(linkInlineList.actionCalls.awaitItem()).isEqualTo(EmbeddedLinkInlineCardState.Action.Email)
    }

    private val linkInlineCardUi = EmbeddedLinkInlineCardUi(
        state = EmbeddedLinkInlineVerificationCardScreenshotTest.CARD_STATE,
        otpElement = OTPElementFactory.create(),
        linkBrand = LinkBrand.Link,
    )

    private fun PaymentMethodVerticalLayoutInteractor.Selection?.changeDetails(): ResolvableString? {
        return (this as? PaymentMethodVerticalLayoutInteractor.Selection.New)?.changeDetails
    }

    private val linkSelectionWithPick = PaymentSelection.Link(
        brand = LinkBrand.Link,
        selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
            details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
            collectedCvc = null,
            billingPhone = null,
        ),
    )

    private val changeableLinkPick = EmbeddedLinkInlineListOptions(
        placesLinkFirst = true,
        linkPickIsChangeable = true,
    )

    private val inlineLinkAndGooglePayWalletState by lazy {
        linkAndGooglePayWalletState.copy(walletsAllowedInHeader = emptyList())
    }

    private val linkAndGooglePayWalletState = WalletsState(
        link = WalletsState.Link(
            state = LinkButtonState.Email("email@email.com"),
            linkBrand = LinkBrand.Link,
        ),
        googlePay = WalletsState.GooglePay(
            apiConfiguration = DEFAULT_API_CONFIG,
            buttonType = GooglePayButtonType.Pay,
            allowCreditCards = true,
            billingAddressParameters = null,
            additionalEnabledNetworks = emptyList()
        ),
        buttonsEnabled = true,
        dividerTextResource = 0,
        onGooglePayPressed = {},
        onLinkPressed = {},
        walletsAllowedInHeader = WalletType.entries,
        cardFundingFilter = DefaultCardFundingFilter,
        cardBrandFilter = DefaultCardBrandFilter,
    )

    private val metadataWithOnlyPaymentMethodTypes = PaymentMethodMetadataFactory.create(
        stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
            paymentMethodTypes = listOf("card", "cashapp")
        )
    )

    @Suppress("LongMethod")
    private fun runScenario(
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        paymentMethodMetadata: PaymentMethodMetadata = PaymentMethodMetadataFactory.create(
            cbcEligibility = CardBrandChoiceEligibility.create(
                isEligible = true,
                preferredNetworks = emptyList()
            ),
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION_WITH_INSTANT_DEBITS_ONBOARDING,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
            isInstantDebitsOnboardingEnabled = true,
        ),
        initialProcessing: Boolean = false,
        initialSelection: PaymentSelection? = null,
        initialIsCurrentScreen: Boolean = false,
        incentive: PaymentMethodIncentive? = null,
        formTypeForCode: (code: String) -> FormHelper.FormType = { FormHelper.FormType.Empty },
        initialPaymentMethods: List<PaymentMethod> = emptyList(),
        initialMostRecentlySelectedSavedPaymentMethod: PaymentMethod? = null,
        canUpdateCardExpiryAndBillingDetails: Boolean = false,
        canChangeCbc: Boolean = true,
        shouldUpdateVerticalModeSelection: (String?) -> Boolean = { paymentMethodCode ->
            val requiresFormScreen = paymentMethodCode != null &&
                formTypeForCode(paymentMethodCode) == FormHelper.FormType.UserInteractionRequired
            !requiresFormScreen
        },
        verticalPaymentSelectionHandler: VerticalPaymentSelectionHandler? = null,
        initialWalletsState: WalletsState? = null,
        displaysMandatesInFormScreen: Boolean = false,
        updateMandateText: ((mandateText: ResolvableString?, showAbove: Boolean) -> Unit)? = null,
        promotionsHelper: PaymentMethodMessagePromotionsHelper? = null,
        featuredInstitutions: FeaturedInstitutions? = null,
        initialLinkInlineListOptions: EmbeddedLinkInlineListOptions = EmbeddedLinkInlineListOptions.Disabled,
        initialLinkInlineCard: EmbeddedLinkInlineCardUi? = null,
        testBlock: suspend TestParams.() -> Unit
    ) {
        val processing: MutableStateFlow<Boolean> = MutableStateFlow(initialProcessing)
        val savedPaymentMethodSelectionState = MutableStateFlow<SavedPaymentMethodSelectionState>(
            SavedPaymentMethodSelectionState.Idle
        )
        val temporarySelection: MutableStateFlow<PaymentMethodCode?> = MutableStateFlow(null)
        val selection: MutableStateFlow<PaymentSelection?> = MutableStateFlow(initialSelection)
        val paymentMethods: MutableStateFlow<List<PaymentMethod>> = MutableStateFlow(initialPaymentMethods)
        val mostRecentlySelectedSavedPaymentMethod: MutableStateFlow<PaymentMethod?> =
            MutableStateFlow(initialMostRecentlySelectedSavedPaymentMethod)
        val walletsState = MutableStateFlow(initialWalletsState)
        val linkAccount = MutableStateFlow(LinkAccountUpdate.Value(account = null))
        val linkInlineList = FakeEmbeddedLinkInlineList(
            initialListOptions = initialLinkInlineListOptions,
            initialCard = initialLinkInlineCard,
        )
        val canRemove = MutableStateFlow(true)
        val isCurrentScreen: MutableStateFlow<Boolean> = MutableStateFlow(initialIsCurrentScreen)
        val paymentMethodIncentiveInteractor = PaymentMethodIncentiveInteractor(incentive)

        val updateSelectionTurbine = Turbine<Boolean>()
        val transitionToManageScreenTurbine = Turbine<Unit>()
        val transitionToFormScreenTurbine = Turbine<String>()
        val onUpdatePaymentMethodTurbine = Turbine<DisplayableSavedPaymentMethod>()
        val reportPaymentMethodTypeSelectedTurbine = Turbine<PaymentMethodCode>()
        val reportFormShownTurbine = Turbine<PaymentMethodCode>()
        val onFormFieldValuesChangedTurbine = Turbine<Pair<FormFieldValues, String>>()
        val visibilitySnapshotTurbine = Turbine<Pair<List<String>, List<String>>>()
        val defaultVerticalPaymentSelectionHandler = verticalPaymentSelectionHandler
            ?: ImmediateVerticalPaymentSelectionHandler(
                updateSelection = { paymentSelection, isUserInput ->
                    selection.value = paymentSelection
                    updateSelectionTurbine.add(isUserInput)
                },
                completionAction = null,
            )

        val interactor = DefaultPaymentMethodVerticalLayoutInteractor(
            savedStateHandle = savedStateHandle,
            paymentMethodMetadata = paymentMethodMetadata,
            processing = processing,
            savedPaymentMethodSelectionState = savedPaymentMethodSelectionState,
            temporarySelection = temporarySelection,
            selection = selection,
            paymentMethodIncentiveInteractor = paymentMethodIncentiveInteractor,
            formTypeForCode = formTypeForCode,
            onFormFieldValuesChanged = { formValues: FormFieldValues, selectedPaymentMethodCode: String ->
                onFormFieldValuesChangedTurbine.add(Pair(formValues, selectedPaymentMethodCode))
            },
            transitionToManageScreen = {
                transitionToManageScreenTurbine.add(Unit)
            },
            transitionToFormScreen = { selectedPaymentMethodCode ->
                transitionToFormScreenTurbine.add(selectedPaymentMethodCode)
            },
            paymentMethods = paymentMethods,
            mostRecentlySelectedSavedPaymentMethod = mostRecentlySelectedSavedPaymentMethod,
            canRemove = canRemove,
            walletsState = walletsState,
            canUpdateCardExpiryAndBillingDetails = stateFlowOf(canUpdateCardExpiryAndBillingDetails),
            canChangeCbc = stateFlowOf(canChangeCbc),
            updateSelection = { paymentSelection ->
                selection.value = paymentSelection
            },
            verticalPaymentSelectionHandler = defaultVerticalPaymentSelectionHandler,
            isCurrentScreen = isCurrentScreen,
            reportPaymentMethodTypeSelected = { paymentMethodCode ->
                reportPaymentMethodTypeSelectedTurbine.add(paymentMethodCode)
            },
            reportFormShown = { paymentMethodCode ->
                reportFormShownTurbine.add(paymentMethodCode)
            },
            onUpdatePaymentMethod = { paymentMethod ->
                onUpdatePaymentMethodTurbine.add(paymentMethod)
            },
            shouldUpdateVerticalModeSelection = shouldUpdateVerticalModeSelection,
            coroutineScope = TestScope(testDispatcher),
            mainDispatcher = testDispatcher,
            displaysMandatesInFormScreen = displaysMandatesInFormScreen,
            onInitiallyDisplayedPaymentMethodVisibilitySnapshot = { visibleItems, hiddenItems ->
                visibilitySnapshotTurbine.add(
                    Pair(visibleItems, hiddenItems)
                )
            },
            updateMandateText = updateMandateText,
            linkAccount = linkAccount,
            linkInlineList = linkInlineList,
            paymentMethodMessagePromotionsHelper = promotionsHelper,
            featuredInstitutions = featuredInstitutions,
        )
        closeInteractorRule.track(interactor)

        TestParams(
            selection = selection,
            updateSelectionTurbine = updateSelectionTurbine,
            processingSource = processing,
            savedPaymentMethodSelectionStateSource = savedPaymentMethodSelectionState,
            temporarySelectionSource = temporarySelection,
            selectionSource = selection,
            isCurrentScreenSource = isCurrentScreen,
            mostRecentlySelectedSavedPaymentMethodSource = mostRecentlySelectedSavedPaymentMethod,
            paymentMethodsSource = paymentMethods,
            walletsState = walletsState,
            linkAccountSource = linkAccount,
            linkInlineList = linkInlineList,
            interactor = interactor,
            canRemove = canRemove,
            transitionToManageScreenTurbine = transitionToManageScreenTurbine,
            transitionToFormScreenTurbine = transitionToFormScreenTurbine,
            onUpdatePaymentMethodTurbine = onUpdatePaymentMethodTurbine,
            reportPaymentMethodTypeSelectedTurbine = reportPaymentMethodTypeSelectedTurbine,
            reportFormShownTurbine = reportFormShownTurbine,
            onFormFieldValuesChangedTurbine = onFormFieldValuesChangedTurbine,
            visibilitySnapshotTurbine = visibilitySnapshotTurbine,
            verticalPaymentSelectionHandler = defaultVerticalPaymentSelectionHandler,
        ).apply {
            TestScope(testDispatcher).runTest {
                testBlock()
            }
            ensureAllEventsConsumed()
        }
    }

    private class TestParams(
        val selection: MutableStateFlow<PaymentSelection?>,
        val updateSelectionTurbine: ReceiveTurbine<Boolean>,
        val processingSource: MutableStateFlow<Boolean>,
        val savedPaymentMethodSelectionStateSource: MutableStateFlow<SavedPaymentMethodSelectionState>,
        val temporarySelectionSource: MutableStateFlow<PaymentMethodCode?>,
        val selectionSource: MutableStateFlow<PaymentSelection?>,
        val isCurrentScreenSource: MutableStateFlow<Boolean>,
        val mostRecentlySelectedSavedPaymentMethodSource: MutableStateFlow<PaymentMethod?>,
        val paymentMethodsSource: MutableStateFlow<List<PaymentMethod>>,
        val walletsState: MutableStateFlow<WalletsState?>,
        val linkAccountSource: MutableStateFlow<LinkAccountUpdate.Value>,
        val linkInlineList: FakeEmbeddedLinkInlineList,
        val canRemove: MutableStateFlow<Boolean>,
        val interactor: PaymentMethodVerticalLayoutInteractor,
        val transitionToManageScreenTurbine: ReceiveTurbine<Unit>,
        val transitionToFormScreenTurbine: ReceiveTurbine<String>,
        val onUpdatePaymentMethodTurbine: ReceiveTurbine<DisplayableSavedPaymentMethod>,
        val reportPaymentMethodTypeSelectedTurbine: ReceiveTurbine<PaymentMethodCode>,
        val reportFormShownTurbine: ReceiveTurbine<PaymentMethodCode>,
        val onFormFieldValuesChangedTurbine: ReceiveTurbine<Pair<FormFieldValues, String>>,
        val visibilitySnapshotTurbine: ReceiveTurbine<Pair<List<String>, List<String>>>,
        val verticalPaymentSelectionHandler: VerticalPaymentSelectionHandler,
    ) {
        fun ensureAllEventsConsumed() {
            (verticalPaymentSelectionHandler as? FakeVerticalPaymentSelectionHandler)
                ?.ensureAllEventsConsumed()
            updateSelectionTurbine.ensureAllEventsConsumed()
            transitionToManageScreenTurbine.ensureAllEventsConsumed()
            transitionToFormScreenTurbine.ensureAllEventsConsumed()
            onUpdatePaymentMethodTurbine.ensureAllEventsConsumed()
            reportPaymentMethodTypeSelectedTurbine.ensureAllEventsConsumed()
            reportFormShownTurbine.ensureAllEventsConsumed()
            onFormFieldValuesChangedTurbine.ensureAllEventsConsumed()
            visibilitySnapshotTurbine.ensureAllEventsConsumed()
            linkInlineList.ensureAllEventsConsumed()
        }
    }
}

internal class FakeVerticalPaymentSelectionHandler : VerticalPaymentSelectionHandler {
    val selectCalls = Turbine<SelectCall>()
    val selectionCompleteCalls = Turbine<Unit>()

    override fun select(selection: PaymentSelection, isUserInput: Boolean) {
        selectCalls.add(SelectCall(selection, isUserInput))
    }

    override fun onSelectionComplete() {
        selectionCompleteCalls.add(Unit)
    }

    fun ensureAllEventsConsumed() {
        selectCalls.ensureAllEventsConsumed()
        selectionCompleteCalls.ensureAllEventsConsumed()
    }

    data class SelectCall(
        val selection: PaymentSelection,
        val isUserInput: Boolean,
    )
}
