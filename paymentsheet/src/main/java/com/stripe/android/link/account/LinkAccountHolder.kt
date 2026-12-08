package com.stripe.android.link.account

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.model.LinkAccount
import kotlinx.coroutines.flow.StateFlow
import kotlinx.parcelize.Parcelize

internal class LinkAccountHolder(
    private val savedStateHandle: SavedStateHandle
) {
    val linkAccountInfo: StateFlow<LinkAccountUpdate.Value> = savedStateHandle
        .getStateFlow(LINK_ACCOUNT_HOLDER_STATE, LinkAccountUpdate.Value(null, null))

    /**
     * The customer scope that the held Link state belongs to. It is saved with the account, so restored state keeps
     * its tag. `null` means the holder was never bound, and callers that bind must treat a held account as untagged.
     */
    val scope: LinkAccountScope?
        get() = savedStateHandle[LINK_ACCOUNT_HOLDER_SCOPE]

    /**
     * The account most recently written by this process while the holder was bound. This value is not saved, so
     * restored accounts are never recorded here.
     */
    @Volatile
    private var accountWrittenWhileBound: LinkAccount? = null

    fun set(info: LinkAccountUpdate.Value) {
        savedStateHandle[LINK_ACCOUNT_HOLDER_STATE] = info
        accountWrittenWhileBound = info.account.takeIf { scope != null }
    }

    /**
     * Discards the held Link account and binds the holder to [scope].
     *
     * @return the discarded account if this process wrote it while bound, so a remote logout can safely target it.
     * Returns `null` for untagged, restored, or empty state.
     */
    fun rebind(scope: LinkAccountScope): LinkAccount? {
        val heldAccount = linkAccountInfo.value.account
        val trustedAccount = accountWrittenWhileBound?.takeIf { this.scope != null && it == heldAccount }

        accountWrittenWhileBound = null
        savedStateHandle[LINK_ACCOUNT_HOLDER_SCOPE] = scope
        savedStateHandle[LINK_ACCOUNT_HOLDER_STATE] = LinkAccountUpdate.Value(account = null, lastUpdateReason = null)

        return trustedAccount
    }

    companion object {
        private const val LINK_ACCOUNT_HOLDER_STATE = "LINK_ACCOUNT_HOLDER_STATE"
        private const val LINK_ACCOUNT_HOLDER_SCOPE = "LINK_ACCOUNT_HOLDER_SCOPE"
    }
}

/**
 * Identifies whose Link state a [LinkAccountHolder] holds.
 *
 * @param resetGeneration the [CustomerResetGeneration] marker that was current when the scope was created.
 * @param customerId the stable identifier of the configured customer, or `null` for guests. A `null` identity never
 * matches another identity, including another `null`.
 */
@Parcelize
internal data class LinkAccountScope(
    val resetGeneration: String,
    val customerId: String?,
) : Parcelable {
    fun isSameCustomer(resetGeneration: String, customerId: String?): Boolean {
        return customerId != null && this.customerId == customerId && this.resetGeneration == resetGeneration
    }
}
