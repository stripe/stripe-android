package com.stripe.android.paymentelement.embedded.sheet

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetInitialStateFactory
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class EmbeddedSheetActivityCoordinatorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `loading to loaded uses initial state from the new intent`() = runScenario {
        val loadingState = (args.source as SheetSource.HostLoading).initialState
        val loadedSource = createReadyState().copy(
            initialState = SheetInitialStateFactory.create(
                selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
                customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(paymentMethods = emptyList()),
                linkAccountInfo = LinkAccountUpdate.Value(
                    account = null,
                    lastUpdateReason = LinkAccountUpdate.Value.UpdateReason.LoggedOut,
                ),
            ),
        )
        assertThat(loadingState.selection).isNull()
        assertThat(loadingState.linkAccountInfo).isNotEqualTo(loadedSource.initialState.linkAccountInfo)

        coordinator.handleNewIntent(createIntent(createArgs(source = loadedSource)))

        assertThat(initialPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
        val call = presentationFactory.createCalls.awaitItem()
        assertThat((call.args.source as SheetSource.Loaded).initialState).isSameInstanceAs(loadedSource.initialState)
        assertThat(readyPresentation.registerCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `construction creates the presentation`() = runScenario {
        assertThat(createCall.activity).isSameInstanceAs(activity)
        assertThat(createCall.args).isEqualTo(args)
        assertThat(createCall.activityResultCaller).isNotSameInstanceAs(activity)
    }

    @Test
    fun `register delegates to presentation`() = runScenario {
        coordinator.register()

        assertThat(initialPresentation.registerCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `canDismiss delegates to presentation`() = runScenario {
        initialPresentation.canDismissResult = false

        assertThat(coordinator.canDismiss()).isFalse()
        assertThat(initialPresentation.canDismissCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `onDismissed delegates to presentation`() = runScenario {
        coordinator.onDismissed()

        assertThat(initialPresentation.onDismissedCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `Content delegates to presentation`() = runScenario {
        composeRule.setContent {
            coordinator.Content()
        }

        composeRule.onNodeWithTag(CONTENT_TEST_TAG).assertExists()
    }

    @Test
    fun `onDestroy delegates to presentation`() = runScenario {
        coordinator.onDestroy()

        assertThat(initialPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `valid loading to ready transition replaces and registers presentation`() = runScenario {
        val readyArgs = createArgs(
            source = createReadyState(),
            callbackIdentifier = "updated_callback_identifier",
        )
        val readyIntent = createIntent(readyArgs)

        coordinator.handleNewIntent(readyIntent)

        assertThat(initialPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
        val createCall = presentationFactory.createCalls.awaitItem()
        assertThat(createCall.activity).isSameInstanceAs(activity)
        assertThat(createCall.args).isEqualTo(readyArgs)
        assertThat(createCall.activityResultCaller).isNotSameInstanceAs(activity)
        assertThat(readyPresentation.registerCalls.awaitItem()).isEqualTo(Unit)
        assertThat(activity.intent).isSameInstanceAs(readyIntent)

        coordinator.onDestroy()
        assertThat(readyPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `valid loading to failed transition replaces and registers failed presentation`() = runScenario {
        val failedArgs = createArgs(
            source = SheetSource.Failed,
        )
        val failedIntent = createIntent(failedArgs)

        coordinator.handleNewIntent(failedIntent)

        assertThat(initialPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
        val createCall = presentationFactory.createCalls.awaitItem()
        assertThat(createCall.activity).isSameInstanceAs(activity)
        assertThat(createCall.args).isEqualTo(failedArgs)
        assertThat(createCall.activityResultCaller).isNotSameInstanceAs(activity)
        assertThat(failedPresentation.registerCalls.awaitItem()).isEqualTo(Unit)
        assertThat(activity.intent).isSameInstanceAs(failedIntent)
        assertThat(coordinator.appearance).isNull()

        coordinator.onDestroy()
        assertThat(failedPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `failed presentation has no appearance`() = runScenario(
        initialArgs = createArgs(
            source = SheetSource.Failed,
        ),
    ) {
        assertThat(coordinator.appearance).isNull()
    }

    @Test
    fun `loading uses configured appearance`() = runScenario(
        initialArgs = createArgs(
            source = SheetSource.HostLoading(
                PaymentSheet.Appearance(
                    colorsLight = PaymentSheet.Colors.Builder.light().surface(0xFF123456.toInt()).build(),
                ),
                initialState = SheetInitialStateFactory.create(),
            ),
        ),
    ) {
        val loadingState = args.source as SheetSource.HostLoading
        assertThat(coordinator.appearance).isSameInstanceAs(loadingState.appearance)
    }

    @Test
    fun `ready transition applies configured appearance`() = runScenario(
        initialArgs = createArgs(
            source = SheetSource.HostLoading(
                appearance = PaymentSheet.Appearance(),
                initialState = SheetInitialStateFactory.create(),
            ),
        ),
    ) {
        val readyState = createReadyState()
        val readyArgs = createArgs(source = readyState)
        coordinator.handleNewIntent(createIntent(readyArgs))

        assertThat(initialPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
        presentationFactory.createCalls.awaitItem()
        assertThat(readyPresentation.registerCalls.awaitItem()).isEqualTo(Unit)
        assertThat(coordinator.appearance).isSameInstanceAs(readyState.configuration.appearance)
    }

    @Test
    fun `intent without args is ignored`() = runScenario {
        assertTransitionIgnored(Intent())
    }

    @Test
    fun `loading intent is ignored`() = runScenario {
        assertTransitionIgnored(
            createIntent(
                createArgs(
                    source = SheetSource.HostLoading(
                        appearance = PaymentSheet.Appearance(),
                        initialState = SheetInitialStateFactory.create(),
                    ),
                )
            )
        )
    }

    @Test
    fun `self loading intent is ignored`() = runScenario {
        assertTransitionIgnored(
            createIntent(
                createArgs(
                    source = SheetSource.SelfLoading(
                        initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                            clientSecret = "pi_test_secret_test",
                        ),
                        configuration = PaymentSheet.Configuration("Merchant"),
                        initializedViaCompose = true,
                    ),
                )
            )
        )
    }

    @Test
    fun `ready manage intent is ignored`() = runScenario {
        assertTransitionIgnored(
            createIntent(
                createArgs(
                    source = createReadyState(),
                    launchMode = EmbeddedLaunchMode.Manage,
                )
            )
        )
    }

    @Test
    fun `ready coordinator ignores later ready intent`() = runScenario(
        initialArgs = createArgs(source = createReadyState()),
    ) {
        assertTransitionIgnored(
            createIntent(createArgs(source = createReadyState()))
        )
    }

    @Test
    fun `self loading source loaded replaces presentation and updates intent`() = runScenario(
        initialArgs = createArgs(source = createSelfLoadingSource()),
    ) {
        val loadedSource = createReadyState()

        coordinator.onSourceLoaded(loadedSource)

        assertThat(initialPresentation.onDestroyCalls.awaitItem()).isEqualTo(Unit)
        val createCall = presentationFactory.createCalls.awaitItem()
        assertThat(createCall.args).isEqualTo(args.copy(source = loadedSource))
        assertThat(createCall.activityResultCaller).isNotSameInstanceAs(activity)
        assertThat(readyPresentation.registerCalls.awaitItem()).isEqualTo(Unit)
        assertThat(EmbeddedActivityArgs.fromIntent(activity.intent)).isEqualTo(args.copy(source = loadedSource))
        assertThat(coordinator.appearance).isSameInstanceAs(loadedSource.configuration.appearance)
    }

    @Test
    fun `pending result after self loading is delivered to the recreated ready presentation`() = runScenario(
        initialArgs = createArgs(source = createSelfLoadingSource()),
    ) {
        coordinator.onSourceLoaded(createReadyState())
        initialPresentation.onDestroyCalls.awaitItem()
        readyPresentation.registerCalls.awaitItem()
        val ready = presentationFactory.createCalls.awaitItem()
        val contract = StartActivityForResult()
        val launcher = ready.activityResultCaller.registerForActivityResult(contract) { }
        launcher.launch(Intent("test"))
        val registryState = Bundle()
        activity.activityResultRegistry.onSaveInstanceState(registryState)
        val requestCode = requireNotNull(registryState.getIntegerArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_RCS"))
            .single()
        launcher.unregister()

        val recreated = Robolectric.buildActivity(EmbeddedSheetActivity::class.java).get()
        recreated.activityResultRegistry.onRestoreInstanceState(registryState)
        recreated.activityResultRegistry.dispatchResult(requestCode, Activity.RESULT_OK, Intent("restored"))
        EmbeddedSheetActivityCoordinator(recreated, coordinator.currentArgs, presentationFactory)
        val results = Turbine<ActivityResult>()
        val restoredCaller = presentationFactory.createCalls.awaitItem().activityResultCaller
        restoredCaller.registerForActivityResult(contract, results::add)
        assertThat(results.awaitItem().data?.action).isEqualTo("restored")
        results.ensureAllEventsConsumed()
    }

    @Test
    fun `host loading coordinator ignores self loaded source`() = runScenario {
        assertSourceLoadedIgnored(createReadyState())
    }

    @Test
    fun `finishing activity ignores self loaded source`() = runScenario(
        initialArgs = createArgs(source = createSelfLoadingSource()),
    ) {
        activity.finish()

        assertSourceLoadedIgnored(createReadyState())
    }

    @Test
    fun `finishing activity ignores ready intent`() = runScenario {
        activity.finish()

        assertTransitionIgnored(
            createIntent(createArgs(source = createReadyState()))
        )
    }

    private fun runScenario(
        initialArgs: EmbeddedActivityArgs = createArgs(
            source = SheetSource.HostLoading(
                appearance = PaymentSheet.Appearance(),
                initialState = SheetInitialStateFactory.create(),
            ),
        ),
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val activity = Robolectric.buildActivity(EmbeddedSheetActivity::class.java).get()
        val initialPresentation = FakeEmbeddedSheetPresentation()
        val readyPresentation = FakeEmbeddedSheetPresentation()
        val failedPresentation = FakeEmbeddedSheetPresentation()
        val presentationFactory = FakeEmbeddedSheetPresentationFactory(
            initialPresentation = initialPresentation,
            readyPresentation = readyPresentation,
            failedPresentation = failedPresentation,
        )
        val coordinator = EmbeddedSheetActivityCoordinator(
            activity = activity,
            initialArgs = initialArgs,
            presentationFactory = presentationFactory,
        )
        val createCall = presentationFactory.createCalls.awaitItem()

        Scenario(
            activity = activity,
            args = initialArgs,
            coordinator = coordinator,
            initialPresentation = initialPresentation,
            readyPresentation = readyPresentation,
            failedPresentation = failedPresentation,
            presentationFactory = presentationFactory,
            createCall = createCall,
        ).block()

        presentationFactory.ensureAllEventsConsumed()
        initialPresentation.ensureAllEventsConsumed()
        readyPresentation.ensureAllEventsConsumed()
        failedPresentation.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val activity: EmbeddedSheetActivity,
        val args: EmbeddedActivityArgs,
        val coordinator: EmbeddedSheetActivityCoordinator,
        val initialPresentation: FakeEmbeddedSheetPresentation,
        val readyPresentation: FakeEmbeddedSheetPresentation,
        val failedPresentation: FakeEmbeddedSheetPresentation,
        val presentationFactory: FakeEmbeddedSheetPresentationFactory,
        val createCall: FakeEmbeddedSheetPresentationFactory.CreateCall,
    ) {
        suspend fun assertTransitionIgnored(intent: Intent) {
            assertIgnored { coordinator.handleNewIntent(intent) }
        }

        suspend fun assertSourceLoadedIgnored(source: SheetSource.Loaded) {
            assertIgnored { coordinator.onSourceLoaded(source) }
        }

        private suspend fun assertIgnored(transition: () -> Unit) {
            val originalIntent = activity.intent

            transition()

            assertThat(activity.intent).isSameInstanceAs(originalIntent)
            presentationFactory.createCalls.expectNoEvents()
            initialPresentation.registerCalls.expectNoEvents()
            initialPresentation.onDestroyCalls.expectNoEvents()
            readyPresentation.registerCalls.expectNoEvents()
            readyPresentation.onDestroyCalls.expectNoEvents()
            failedPresentation.registerCalls.expectNoEvents()
            failedPresentation.onDestroyCalls.expectNoEvents()
        }
    }

    private class FakeEmbeddedSheetPresentationFactory(
        private val initialPresentation: EmbeddedSheetPresentation,
        private val readyPresentation: EmbeddedSheetPresentation,
        private val failedPresentation: EmbeddedSheetPresentation,
    ) : EmbeddedSheetPresentationFactory {
        val createCalls = Turbine<CreateCall>()

        override fun create(
            activity: EmbeddedSheetActivity,
            args: EmbeddedActivityArgs,
            activityResultCaller: ActivityResultCaller,
        ): EmbeddedSheetPresentation {
            createCalls.add(CreateCall(activity, args, activityResultCaller))
            return when (args.source) {
                is SheetSource.HostLoading,
                is SheetSource.SelfLoading -> initialPresentation
                is SheetSource.Loaded -> readyPresentation
                SheetSource.Failed -> failedPresentation
            }
        }

        fun ensureAllEventsConsumed() {
            createCalls.ensureAllEventsConsumed()
        }

        data class CreateCall(
            val activity: EmbeddedSheetActivity,
            val args: EmbeddedActivityArgs,
            val activityResultCaller: ActivityResultCaller,
        )
    }

    private class FakeEmbeddedSheetPresentation : EmbeddedSheetPresentation {
        var canDismissResult = true

        val registerCalls = Turbine<Unit>()
        val canDismissCalls = Turbine<Unit>()
        val onDismissedCalls = Turbine<Unit>()
        val onDestroyCalls = Turbine<Unit>()

        override fun register() {
            registerCalls.add(Unit)
        }

        override fun canDismiss(): Boolean {
            canDismissCalls.add(Unit)
            return canDismissResult
        }

        override fun onDismissed() {
            onDismissedCalls.add(Unit)
        }

        @Composable
        override fun Content() {
            Box(modifier = Modifier.testTag(CONTENT_TEST_TAG))
        }

        override fun onDestroy() {
            onDestroyCalls.add(Unit)
        }

        fun ensureAllEventsConsumed() {
            registerCalls.ensureAllEventsConsumed()
            canDismissCalls.ensureAllEventsConsumed()
            onDismissedCalls.ensureAllEventsConsumed()
            onDestroyCalls.ensureAllEventsConsumed()
        }
    }

    private companion object {
        const val CONTENT_TEST_TAG = "coordinator_content"

        fun createSelfLoadingSource() = SheetSource.SelfLoading(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = "pi_test_secret_test",
            ),
            configuration = PaymentSheet.Configuration("Merchant"),
            initializedViaCompose = true,
        )

        fun createReadyState() = SheetSource.Loaded(
            metadata = PaymentMethodMetadataFactory.create(),
            configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
                .build()
                .asCommonConfiguration(),
            initialState = SheetInitialStateFactory.create(),
        )

        fun createArgs(
            source: SheetSource,
            launchMode: EmbeddedLaunchMode = EmbeddedLaunchMode.PaymentOptions,
            callbackIdentifier: String = "callback_identifier",
        ): EmbeddedActivityArgs {
            return EmbeddedActivityArgs(
                sheetAction = SheetAction.Continue,
                sheetBehavior = SheetBehaviorTestFactory.embedded(),
                productUsage = setOf("EmbeddedPaymentElement"),
                paymentElementCallbackIdentifier = callbackIdentifier,
                statusBarColor = null,
                launchMode = launchMode,
                source = source,
            )
        }

        fun createIntent(args: EmbeddedActivityArgs): Intent {
            return Intent().putExtra(EmbeddedActivityArgs.EXTRA_ARGS, args)
        }
    }
}
