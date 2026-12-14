package com.stripe.android.crypto.onramp.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.crypto.onramp.OnrampCoordinator
import com.stripe.android.crypto.onramp.example.ui.OnrampApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class OnrampActivity : ComponentActivity() {

    // Created once Onramp is configured, since the presenter reads the configuration when it's created.
    private var onrampPresenter: OnrampCoordinator.Presenter? = null

    private val viewModel: OnrampViewModel by viewModels {
        OnrampViewModel.Factory()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        FeatureFlags.nativeLinkEnabled.setEnabled(true)

        // When the Activity is recreated, Onramp is already configured, so this creates the
        // presenter during onCreate.
        lifecycleScope.launch {
            viewModel.onrampConfigured.first { it }
            onrampPresenter = viewModel.onrampCoordinator.createPresenter(this@OnrampActivity)
        }

        observeViewModelEvents()

        setContent {
            OnrampApp(
                viewModel = viewModel,
                onAuthenticateUser = ::authenticateUser,
                onCollectPayment = { selection -> onrampPresenter?.collectPaymentMethod(selection) },
                onStartVerification = { onrampPresenter?.verifyIdentity() },
                onShowUserAttestation = { onrampPresenter?.presentUserAttestation() },
                onShowTermsAndConditions = { onrampPresenter?.presentTermsAndConditionsIfNeeded() },
                onShowTermsOfService = { onrampPresenter?.presentTermsOfServiceIfNeeded() },
                onSubmitAddress = { address ->
                    onrampPresenter?.verifyKycInfo(address)
                },
                onVerifyKyc = { onrampPresenter?.verifyKycInfo() },
                onFulfillKycRequirement = { onrampPresenter?.fulfillKycRequirements() },
            )
        }
    }

    private fun observeViewModelEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.checkoutEvent.collect { event ->
                        if (event == null) return@collect

                        onrampPresenter?.performCheckout(onrampSessionId = event.sessionId)
                        viewModel.clearCheckoutEvent()
                    }
                }

                launch {
                    viewModel.authorizeEvent.collect { event ->
                        if (event == null) return@collect

                        onrampPresenter?.authorize(event.linkAuthIntentId)
                        viewModel.clearAuthorizeEvent()
                    }
                }
            }
        }
    }

    private fun authenticateUser() {
        lifecycleScope.launch {
            val linkAuthIntentId = viewModel.createLinkAuthIntent() ?: return@launch
            onrampPresenter?.authorize(linkAuthIntentId)
        }
    }
}
