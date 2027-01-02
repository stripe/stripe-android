package com.stripe.android.link

import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.PaymentConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.payments.paymentlauncher.PaymentLauncherContract
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.utils.FakeActivityResultRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFailsWith

@ExperimentalCoroutinesApi
@RunWith(RobolectricTestRunner::class)
internal class LinkControllerCoordinatorTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(dispatcher)

    private val linkActivityContract: NativeLinkActivityContract = mock()

    private val presentPaymentMethodsResultFlow = MutableSharedFlow<LinkController.PresentPaymentMethodsResult>()
    private val authenticationResultFlow = MutableSharedFlow<LinkController.AuthenticationResult>()
    private val authorizeResultFlow = MutableSharedFlow<LinkController.AuthorizeResult>()
    private val presentResultFlow = MutableSharedFlow<LinkController.PresentResult>()
    private val confirmSetupIntentResultFlow = MutableSharedFlow<LinkController.ConfirmSetupIntentResult>()

    private val viewModel: LinkControllerInteractor = mock {
        on { presentPaymentMethodsResultFlow } doReturn presentPaymentMethodsResultFlow
        on { authenticationResultFlow } doReturn authenticationResultFlow
        on { authorizeResultFlow } doReturn authorizeResultFlow
        on { presentResultFlow } doReturn presentResultFlow
        on { confirmSetupIntentResultFlow } doReturn confirmSetupIntentResultFlow
    }

    private val presentPaymentMethodsResults = mutableListOf<LinkController.PresentPaymentMethodsResult>()
    private val authenticationResults = mutableListOf<LinkController.AuthenticationResult>()
    private val authorizeResults = mutableListOf<LinkController.AuthorizeResult>()
    private val presentResults = mutableListOf<LinkController.PresentResult>()
    private val confirmSetupIntentResults = mutableListOf<LinkController.ConfirmSetupIntentResult>()

    private val lifecycleOwner = TestLifecycleOwner(initialState = Lifecycle.State.INITIALIZED)

    @After
    fun tearDown() {
        PaymentConfiguration.clearInstance()
    }

    private fun createCoordinator(
        activityResult: LinkActivityResult? = null,
        registry: ActivityResultRegistry = FakeActivityResultRegistry(activityResult),
    ): LinkControllerCoordinator {
        val activityResultRegistryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }

        return LinkControllerCoordinator(
            activity = mock(),
            interactor = viewModel,
            lifecycleOwner = lifecycleOwner,
            activityResultRegistryOwner = activityResultRegistryOwner,
            linkActivityContract = linkActivityContract,
            selectedPaymentMethodCallback = { presentPaymentMethodsResults.add(it) },
            authenticationCallback = { authenticationResults.add(it) },
            authorizeCallback = { authorizeResults.add(it) },
            presentCallback = { presentResults.add(it) },
            confirmSetupIntentCallback = { confirmSetupIntentResults.add(it) },
        )
    }

    @Test
    fun `constructor() throws when lifecycle is not INITIALIZED`() = runTest {
        assertFailsWith<IllegalStateException> {
            lifecycleOwner.setCurrentState(Lifecycle.State.DESTROYED)
            createCoordinator()
        }
    }

    @Test
    fun `constructor() succeeds when lifecycle is INITIALIZED`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.INITIALIZED)
        val coordinator = createCoordinator()
        assertThat(coordinator.linkActivityResultLauncher).isNotNull()
    }

    @Test
    fun `when started, flows are collected and callbacks invoked`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.STARTED)
        createCoordinator()

        val presentResult = LinkController.PresentPaymentMethodsResult.Success
        presentPaymentMethodsResultFlow.emit(presentResult)

        val authResult = LinkController.AuthenticationResult.Success
        authenticationResultFlow.emit(authResult)

        val authorizeResult = LinkController.AuthorizeResult.Denied
        authorizeResultFlow.emit(authorizeResult)

        assertThat(presentPaymentMethodsResults).containsExactly(presentResult)
        assertThat(authenticationResults).containsExactly(authResult)
        assertThat(authorizeResults).containsExactly(authorizeResult)
    }

    @Test
    fun `when not started, flows are not collected`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.CREATED)
        createCoordinator()

        presentPaymentMethodsResultFlow.emit(
            LinkController.PresentPaymentMethodsResult.Success
        )
        authenticationResultFlow.emit(LinkController.AuthenticationResult.Success)
        authorizeResultFlow.emit(LinkController.AuthorizeResult.Denied)

        assertThat(presentPaymentMethodsResults).isEmpty()
        assertThat(authenticationResults).isEmpty()
        assertThat(authorizeResults).isEmpty()
    }

    @Test
    fun `when started, multiple emissions are handled correctly`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.STARTED)
        createCoordinator()

        val result1 = LinkController.PresentPaymentMethodsResult.Success
        val result2 = LinkController.PresentPaymentMethodsResult.Canceled
        val result3 = LinkController.PresentPaymentMethodsResult.Failed(Exception("Error"))

        presentPaymentMethodsResultFlow.emit(result1)
        presentPaymentMethodsResultFlow.emit(result2)
        presentPaymentMethodsResultFlow.emit(result3)

        assertThat(presentPaymentMethodsResults).containsExactly(result1, result2, result3)
    }

    @Test
    fun `on activity result, result is passed to viewModel`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.CREATED)
        val testResult = LinkActivityResult.Completed(
            linkAccountUpdate = LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT),
            selectedPayment = null,
            shippingAddress = null,
        )
        val coordinator = createCoordinator(
            activityResult = testResult
        )
        coordinator.linkActivityResultLauncher.launch(
            LinkActivityContract.Args(
                configuration = TestFactory.LINK_CONFIGURATION,
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
                linkExpressMode = LinkExpressMode.DISABLED,
                linkAccountInfo = LinkAccountUpdate.Value(null),
                launchMode = LinkLaunchMode.PaymentMethodSelection(null),
                statusBarColor = null,
            )
        )
        verify(viewModel).onLinkActivityResult(
            testResult,
        )
    }

    @Test
    fun `flow collection starts when lifecycle transitions to STARTED`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.CREATED)
        createCoordinator()

        presentPaymentMethodsResultFlow.emit(
            LinkController.PresentPaymentMethodsResult.Success
        )
        assertThat(presentPaymentMethodsResults).isEmpty()

        lifecycleOwner.setCurrentState(Lifecycle.State.STARTED)
        presentPaymentMethodsResultFlow.emit(LinkController.PresentPaymentMethodsResult.Canceled)
        assertThat(presentPaymentMethodsResults).containsExactly(LinkController.PresentPaymentMethodsResult.Canceled)
    }

    @Test
    fun `presentResultFlow emissions are forwarded to presentCallback`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.STARTED)
        createCoordinator()

        val result = LinkController.PresentResult.Canceled()
        presentResultFlow.emit(result)

        assertThat(presentResults).containsExactly(result)
    }

    @Test
    fun `presentResultFlow completed result is forwarded to presentCallback`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.STARTED)
        createCoordinator()

        val paymentMethod: PaymentMethod = mock()
        val result = LinkController.PresentResult.Completed(paymentMethod)
        presentResultFlow.emit(result)

        assertThat(presentResults).containsExactly(result)
    }

    @Test
    fun `confirmSetupIntent() emits Failed when no payment method is available`() = runTest {
        lifecycleOwner.setCurrentState(Lifecycle.State.STARTED)
        val coordinator = createCoordinator()

        coordinator.confirmSetupIntent("seti_test_secret")

        val captor = argumentCaptor<LinkController.ConfirmSetupIntentResult>()
        verify(viewModel).emitConfirmSetupIntentResult(captor.capture())
        assertThat(captor.firstValue).isInstanceOf(LinkController.ConfirmSetupIntentResult.Failed::class.java)
    }

    @Test
    fun `confirmSetupIntent() uses the controller API configuration instead of PaymentConfiguration`() = runTest {
        PaymentConfiguration.init(
            context = ApplicationProvider.getApplicationContext(),
            publishableKey = "pk_test_installed",
            stripeAccountId = "acct_installed",
        )

        testConfirmSetupIntentUsesControllerApiConfiguration()
    }

    @Test
    fun `confirmSetupIntent() works when PaymentConfiguration was never initialized`() = runTest {
        testConfirmSetupIntentUsesControllerApiConfiguration()
    }

    private suspend fun testConfirmSetupIntentUsesControllerApiConfiguration() {
        val apiConfiguration = ApiConfiguration.State(
            publishableKey = "pk_test_controller",
            stripeAccountId = "acct_controller",
        )
        whenever(viewModel.lastCreatedPaymentMethod).thenReturn(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        whenever(viewModel.paymentMethodMetadata).thenReturn(
            PaymentMethodMetadataFactory.create(apiConfiguration = apiConfiguration)
        )
        lifecycleOwner.setCurrentState(Lifecycle.State.STARTED)
        val registry = RecordingActivityResultRegistry()
        val coordinator = createCoordinator(registry = registry)

        coordinator.confirmSetupIntent("seti_123_secret_123")

        val args = registry.launchCalls.awaitItem() as PaymentLauncherContract.Args.IntentConfirmationArgs
        assertThat(args.apiConfiguration).isEqualTo(apiConfiguration)
        registry.launchCalls.ensureAllEventsConsumed()
    }

    private class RecordingActivityResultRegistry : ActivityResultRegistry() {
        val launchCalls = Turbine<Any?>()

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            launchCalls.add(input)
        }
    }
}
