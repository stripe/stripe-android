package com.stripe.android.financialconnections.repository

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.model.GenericScreenPane
import com.stripe.android.financialconnections.model.InstantMicrodepositTestScreens
import com.stripe.android.financialconnections.model.TextUpdate
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class InstantMicrodepositContentRepositoryTest {

    private val sendingScreen = InstantMicrodepositTestScreens.sending
    private val amountsScreen = InstantMicrodepositTestScreens.amountsVerification
    private val deferredScreen = InstantMicrodepositTestScreens.deferredVerification
    private val sendingFailureScreen = InstantMicrodepositTestScreens.sendingFailure

    @Test
    fun `merge - stores the instant microdeposit content`() {
        val repository = InstantMicrodepositContentRepository(SavedStateHandle())

        repository.merge(
            TextUpdate(
                manualEntrySendingMicrodepositPane = GenericScreenPane(sendingScreen),
                manualEntryAmountsVerificationPane = GenericScreenPane(amountsScreen),
                manualEntryFailedPane = GenericScreenPane(deferredScreen),
            )
        )

        val state = repository.get()
        assertThat(state.sendingPane).isEqualTo(sendingScreen)
        assertThat(state.amountsVerificationPane).isEqualTo(amountsScreen)
        assertThat(state.failedPane).isEqualTo(deferredScreen)
    }

    @Test
    fun `merge - keeps content that is missing from the update`() {
        val repository = InstantMicrodepositContentRepository(SavedStateHandle())
        repository.merge(
            TextUpdate(
                manualEntryAmountsVerificationPane = GenericScreenPane(amountsScreen),
                manualEntryFailedPane = GenericScreenPane(deferredScreen),
            )
        )

        repository.merge(TextUpdate(manualEntryFailedPane = GenericScreenPane(sendingFailureScreen)))

        val state = repository.get()
        assertThat(state.amountsVerificationPane).isEqualTo(amountsScreen)
        assertThat(state.failedPane).isEqualTo(sendingFailureScreen)
    }

    @Test
    fun `state survives being restored from the saved state handle`() {
        val savedStateHandle = SavedStateHandle()
        InstantMicrodepositContentRepository(savedStateHandle).apply {
            merge(TextUpdate(manualEntryAmountsVerificationPane = GenericScreenPane(amountsScreen)))
            incrementHavingTroubleClicks()
            markVerified()
        }

        val state = InstantMicrodepositContentRepository(savedStateHandle).get()

        assertThat(state.amountsVerificationPane).isEqualTo(amountsScreen)
        assertThat(state.havingTroubleClicks).isEqualTo(1)
        assertThat(state.verified).isTrue()
    }

    @Test
    fun `clear - resets the state`() {
        val repository = InstantMicrodepositContentRepository(SavedStateHandle())
        repository.merge(TextUpdate(manualEntrySendingMicrodepositPane = GenericScreenPane(sendingScreen)))
        repository.markVerified()

        repository.clear()

        assertThat(repository.get()).isEqualTo(InstantMicrodepositContentRepository.State.EMPTY)
    }

    @Test
    fun `clear - keeps existing state collectors updated`() = runTest {
        val repository = InstantMicrodepositContentRepository(SavedStateHandle())
        repository.merge(TextUpdate(manualEntrySendingMicrodepositPane = GenericScreenPane(sendingScreen)))

        repository.state.test {
            assertThat(awaitItem().sendingPane).isEqualTo(sendingScreen)

            repository.clear()
            assertThat(awaitItem()).isEqualTo(InstantMicrodepositContentRepository.State.EMPTY)

            repository.incrementHavingTroubleClicks()
            assertThat(awaitItem().havingTroubleClicks).isEqualTo(1)
        }
    }
}
