package com.stripe.android.paymentelement.embedded.sheet

import android.app.ActivityManager
import android.content.Context
import androidx.activity.result.ActivityResultCaller
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutSessionPreview
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetInitialStateFactory
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.manage.ManageLaunchSavedPaymentMethodSelector
import com.stripe.android.paymentsheet.FakeCustomerStateHolder
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.analytics.previouslySentDeepLinkEvent
import com.stripe.android.paymentsheet.ui.PaymentElementTheme
import com.stripe.android.paymentsheet.verticalmode.FakeManageScreenInteractor
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAppTask

@OptIn(CheckoutSessionPreview::class)
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
internal class ReadyEmbeddedSheetPresentationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `dismissal reports once and returns cancellation`() = runScenario {
        presentation.onDismissed()
        presentation.onDismissed()
        presentation.onDestroy()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
        assertThat(EmbeddedActivityResult.fromIntent(shadowOf(activity).resultIntent))
            .isInstanceOf(EmbeddedActivityResult.Cancelled::class.java)
    }

    @Test
    fun `navigator cancellation reports dismissal`() = runScenario(renderContent = true) {
        composeRule.runOnIdle { navigator.performAction(EmbeddedNavigator.Action.Back) }
        composeRule.waitForIdle()
        presentation.onDestroy()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
        assertThat(EmbeddedActivityResult.fromIntent(shadowOf(activity).resultIntent))
            .isInstanceOf(EmbeddedActivityResult.Cancelled::class.java)
    }

    @Test
    fun `selection return and late dismissal do not report dismissal`() = runScenario {
        val result = EmbeddedActivityResult.SelectionReturned(
            selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
            synced = syncedState,
            checkoutSessionResponse = null,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )
        activity.finishWithResult(result)

        presentation.onDestroy()
        presentation.onDismissed()

        eventReporter.dismissCalls.expectNoEvents()
        assertThat(EmbeddedActivityResult.fromIntent(shadowOf(activity).resultIntent)).isEqualTo(result)
    }

    @Test
    fun `embedded form dismissal still reports dismissal`() = runScenario(
        behavior = SheetBehaviorTestFactory.embedded(),
        launchMode = EmbeddedLaunchMode.Form("card"),
    ) {
        presentation.onDismissed()
        presentation.onDestroy()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
        assertThat(EmbeddedActivityResult.fromIntent(shadowOf(activity).resultIntent).launchMode)
            .isEqualTo(EmbeddedLaunchMode.Form("card"))
    }

    @Test
    fun `PaymentSheet dismissal still reports dismissal`() = runScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
        sheetAction = SheetAction.Confirm,
    ) {
        presentation.onDismissed()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
        assertThat(EmbeddedActivityResult.fromIntent(shadowOf(activity).resultIntent))
            .isInstanceOf(EmbeddedActivityResult.Cancelled::class.java)
    }

    @Test
    fun `successful Manage close retains embedded close reporting`() = runScenario(
        behavior = SheetBehaviorTestFactory.embedded(),
        launchMode = EmbeddedLaunchMode.Manage,
        renderContent = true,
    ) {
        composeRule.runOnIdle { navigator.performAction(EmbeddedNavigator.Action.Close(true)) }
        composeRule.waitForIdle()
        presentation.onDestroy()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
        assertThat(EmbeddedActivityResult.fromIntent(shadowOf(activity).resultIntent))
            .isInstanceOf(EmbeddedActivityResult.ManageClosed::class.java)
    }

    @Test
    fun `embedded form continuation retains embedded close reporting`() = runScenario(
        behavior = SheetBehaviorTestFactory.embedded(),
        launchMode = EmbeddedLaunchMode.Form("card"),
    ) {
        activity.finishWithResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
                synced = syncedState,
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.Form("card"),
            )
        )

        presentation.onDestroy()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `PaymentSheet confirmation does not report dismissal`() = runScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
        sheetAction = SheetAction.Confirm,
    ) {
        activity.finishWithResult(
            EmbeddedActivityResult.Confirmed(synced = syncedState, launchMode = EmbeddedLaunchMode.PaymentOptions)
        )

        presentation.onDestroy()
        presentation.onDismissed()

        eventReporter.dismissCalls.expectNoEvents()
    }

    @Test
    fun `back from Manage reports dismissal`() = runScenario(
        behavior = SheetBehaviorTestFactory.embedded(),
        launchMode = EmbeddedLaunchMode.Manage,
        renderContent = true,
    ) {
        composeRule.runOnIdle { navigator.performAction(EmbeddedNavigator.Action.Back) }
        composeRule.waitForIdle()
        presentation.onDestroy()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
        val result = EmbeddedActivityResult.fromIntent(shadowOf(activity).resultIntent)
            as EmbeddedActivityResult.ManageClosed
        assertThat(result.shouldInvokeSelectionCallback).isFalse()
    }

    @Test
    fun `embedded sheets do not repeat their host task owner warning`() = runScenario(
        behavior = SheetBehaviorTestFactory.embedded(),
        launchMode = EmbeddedLaunchMode.Form("card"),
        applicationOwnsTask = false,
    ) {
        eventReporter.cannotProperlyReturnFromLinkAndOtherLPMsCalls.expectNoEvents()
        assertThat(savedStateHandle.previouslySentDeepLinkEvent).isFalse()

        createPresentation().register()

        assertThat(registrar.registerCalls.awaitItem()).isEqualTo(activity to activity)
        eventReporter.cannotProperlyReturnFromLinkAndOtherLPMsCalls.expectNoEvents()
    }

    @Test
    fun `PaymentSheet reports a task owner warning once`() = runScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
        sheetAction = SheetAction.Confirm,
        applicationOwnsTask = false,
    ) {
        assertThat(eventReporter.cannotProperlyReturnFromLinkAndOtherLPMsCalls.awaitItem()).isEqualTo(Unit)
        assertThat(savedStateHandle.previouslySentDeepLinkEvent).isTrue()

        createPresentation().register()

        assertThat(registrar.registerCalls.awaitItem()).isEqualTo(activity to activity)
        eventReporter.cannotProperlyReturnFromLinkAndOtherLPMsCalls.expectNoEvents()
    }

    @Test
    fun `task owner warning is retained across presentations in the same sheet session`() = runScenario(
        applicationOwnsTask = false,
    ) {
        assertThat(eventReporter.cannotProperlyReturnFromLinkAndOtherLPMsCalls.awaitItem()).isEqualTo(Unit)
        assertThat(savedStateHandle.previouslySentDeepLinkEvent).isTrue()

        createPresentation().register()

        assertThat(registrar.registerCalls.awaitItem()).isEqualTo(activity to activity)
        eventReporter.cannotProperlyReturnFromLinkAndOtherLPMsCalls.expectNoEvents()
    }

    @Test
    fun `task owner does not report a deep link warning`() = runScenario {
        eventReporter.cannotProperlyReturnFromLinkAndOtherLPMsCalls.expectNoEvents()
        assertThat(savedStateHandle.previouslySentDeepLinkEvent).isFalse()
    }

    @Suppress("LongMethod")
    private fun runScenario(
        behavior: SheetBehavior = SheetBehaviorTestFactory.flowController(),
        launchMode: EmbeddedLaunchMode = EmbeddedLaunchMode.PaymentOptions,
        sheetAction: SheetAction = SheetAction.Continue,
        applicationOwnsTask: Boolean = true,
        renderContent: Boolean = false,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val initialState = SheetInitialStateFactory.create()
        val args = EmbeddedActivityArgs(
            productUsage = setOf("PaymentSheet.FlowController"),
            paymentElementCallbackIdentifier = "ReadySheetTest",
            statusBarColor = null,
            sheetAction = sheetAction,
            sheetBehavior = behavior,
            launchMode = launchMode,
            source = SheetSource.HostLoading(PaymentSheet.Appearance(), initialState),
        )
        val controller = Robolectric.buildActivity(
            EmbeddedSheetActivity::class.java,
            EmbeddedSheetContract.createIntent(ApplicationProvider.getApplicationContext(), args),
        ).create()
        val activity = controller.get()
        val activityManager = activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val tasks = if (applicationOwnsTask) {
            listOf(
                ShadowAppTask.newInstance().also {
                    shadowOf(it).setTaskInfo(ActivityManager.RecentTaskInfo().apply { persistentId = activity.taskId })
                }
            )
        } else {
            emptyList()
        }
        shadowOf(activityManager).setAppTasks(tasks)
        val savedStateHandle = SavedStateHandle()
        val eventReporter = FakeEventReporter()
        val registrar = FakeRegistrar()
        val stateHolder = FakeSheetActivityStateHolder()
        val customerStateHolder = FakeCustomerStateHolder()
        val selectionHolder = DefaultEmbeddedSelectionHolder(savedStateHandle)
        val linkAccountHolder = LinkAccountHolder(savedStateHandle)
        val metadata = PaymentMethodMetadataFactory.create()
        val interactor = FakeManageScreenInteractor()
        val navigator = EmbeddedNavigator(
            coroutineScope = backgroundScope,
            initialScreen = EmbeddedNavigator.Screen.ManageAll(interactor),
            eventReporter = eventReporter,
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), eventReporter),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )
        assertThat(eventReporter.showManageSavedPaymentMethods.awaitItem()).isEqualTo(Unit)
        val submitter = FakeSheetSubmitter()
        val walletsInteractor = PaymentOptionsWalletsInteractor(
            paymentMethodMetadata = metadata,
            customerStateHolder = customerStateHolder,
            selectionHolder = selectionHolder,
            linkAccountHolder = linkAccountHolder,
            sheetSubmitter = submitter,
            sheetActivityStateHolder = stateHolder,
            sheetAction = sheetAction,
            editing = stateFlowOf(false),
        )
        val dismissalHandler = SheetDismissalHandler(
            launchMode = launchMode,
            customerStateHolder = customerStateHolder,
            linkAccountHolder = linkAccountHolder,
            selectionHolder = selectionHolder,
            savedPaymentMethodSelector = ManageLaunchSavedPaymentMethodSelector(
                taxRegionUpdater = SheetTaxRegionUpdater { _, _, _ -> error("Not used") },
                paymentMethodMetadata = metadata,
                selectionHolder = selectionHolder,
            ),
        )
        fun createPresentation() = ReadyEmbeddedSheetPresentation(
            activity = activity,
            args = args,
            activityResultCaller = activity,
            eventReporter = eventReporter,
            embeddedNavigator = navigator,
            sheetActivityRegistrar = registrar,
            sheetActivityStateHolder = stateHolder,
            dismissalHandler = dismissalHandler,
            walletsInteractor = walletsInteractor,
            savedStateHandle = savedStateHandle,
        )
        val presentation = createPresentation()
        presentation.register()
        assertThat(registrar.registerCalls.awaitItem()).isEqualTo(activity to activity)
        if (renderContent) {
            composeRule.setContent {
                PaymentElementTheme(appearance = PaymentSheet.Appearance()) {
                    presentation.Content()
                }
            }
            composeRule.waitForIdle()
        }
        try {
            Scenario(
                activity = activity,
                presentation = presentation,
                eventReporter = eventReporter,
                navigator = navigator,
                savedStateHandle = savedStateHandle,
                registrar = registrar,
                syncedState = SheetSyncedState(
                    customerState = null,
                    linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                    previousNewSelections = selectionHolder.previousNewSelections,
                ),
                createPresentation = ::createPresentation,
            ).block()
        } finally {
            controller.destroy()
            backgroundScope.cancel()
            interactor.closeCalls.awaitItem()
        }
        registrar.registerCalls.ensureAllEventsConsumed()
        eventReporter.validate()
        stateHolder.validate()
        customerStateHolder.validate()
        interactor.validate()
        submitter.validate()
    }

    private class Scenario(
        val activity: EmbeddedSheetActivity,
        val presentation: ReadyEmbeddedSheetPresentation,
        val eventReporter: FakeEventReporter,
        val navigator: EmbeddedNavigator,
        val savedStateHandle: SavedStateHandle,
        val registrar: FakeRegistrar,
        val syncedState: SheetSyncedState,
        val createPresentation: () -> ReadyEmbeddedSheetPresentation,
    )

    private class FakeRegistrar : SheetActivityRegistrar {
        val registerCalls = Turbine<Pair<ActivityResultCaller, LifecycleOwner>>()

        override fun registerAndBootstrap(activityResultCaller: ActivityResultCaller, lifecycleOwner: LifecycleOwner) {
            registerCalls.add(activityResultCaller to lifecycleOwner)
        }
    }
}
