package com.stripe.android.financialconnections.repository

import FinancialConnectionsGenericInfoScreen
import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.financialconnections.di.ActivityRetainedScope
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.model.TextUpdate
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository.State
import kotlinx.coroutines.flow.StateFlow
import kotlinx.parcelize.Parcelize
import javax.inject.Inject

/**
 * Holds the server-driven content and client state for the instant (RTP) microdeposit verification flow,
 * shared between the sending, amounts verification, troubleshooting drawer and failed panes.
 */
@ActivityRetainedScope
internal class InstantMicrodepositContentRepository @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
) {

    val state: StateFlow<State>
        get() = savedStateHandle.getStateFlow(KEY, State.EMPTY)

    fun get(): State = savedStateHandle[KEY] ?: State.EMPTY

    /**
     * Starts a new instant microdeposit flow from [entryPane], discarding the state of any previous one.
     */
    fun start(entryPane: Pane, text: TextUpdate?) {
        savedStateHandle[KEY] = State.EMPTY.copy(entryPane = entryPane)
        merge(text)
    }

    /**
     * Shallow-merges the instant microdeposit content present in [text] into the current state.
     * Content not present in [text] is kept as is.
     */
    fun merge(text: TextUpdate?) {
        if (text == null) return
        update {
            copy(
                sendingPane = text.manualEntrySendingMicrodepositPane?.screen ?: sendingPane,
                amountsVerificationPane = text.manualEntryAmountsVerificationPane?.screen ?: amountsVerificationPane,
                failedPane = text.manualEntryFailedPane?.screen ?: failedPane,
            )
        }
    }

    fun incrementHavingTroubleClicks() {
        update { copy(havingTroubleClicks = havingTroubleClicks + 1) }
    }

    fun markVerified() {
        update { copy(verified = true) }
    }

    fun clear() {
        // Assign, rather than remove the key: removing it disconnects the flows already returned by [state].
        savedStateHandle[KEY] = State.EMPTY
    }

    private fun update(block: State.() -> State) {
        savedStateHandle[KEY] = get().block()
    }

    @Parcelize
    data class State(
        val sendingPane: FinancialConnectionsGenericInfoScreen?,
        val amountsVerificationPane: FinancialConnectionsGenericInfoScreen?,
        val failedPane: FinancialConnectionsGenericInfoScreen?,
        val havingTroubleClicks: Int,
        /**
         * Whether the bank account was successfully verified with instant microdeposits in this session.
         */
        val verified: Boolean,
        /**
         * The pane that started the flow, i.e. the pane right before the sending pane in the back stack.
         */
        val entryPane: Pane?,
    ) : Parcelable {
        companion object {
            val EMPTY = State(
                sendingPane = null,
                amountsVerificationPane = null,
                failedPane = null,
                havingTroubleClicks = 0,
                verified = false,
                entryPane = null,
            )
        }
    }

    private companion object {
        const val KEY = "InstantMicrodepositContentRepository_State"
    }
}
