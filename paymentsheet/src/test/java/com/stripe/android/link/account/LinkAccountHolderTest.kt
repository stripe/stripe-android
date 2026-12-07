package com.stripe.android.link.account

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.TestFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkAccountHolderTest {

    @Test
    fun `rebind discards the held account and returns it when written while bound`() {
        val holder = LinkAccountHolder(SavedStateHandle())
        holder.rebind(FIRST_SCOPE)
        holder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))

        val discardedAccount = holder.rebind(SECOND_SCOPE)

        assertThat(discardedAccount).isEqualTo(TestFactory.LINK_ACCOUNT)
        assertThat(holder.linkAccountInfo.value).isEqualTo(LinkAccountUpdate.Value(null, null))
        assertThat(holder.scope).isEqualTo(SECOND_SCOPE)
    }

    @Test
    fun `rebind never returns an untagged account`() {
        val holder = LinkAccountHolder(SavedStateHandle())
        holder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))

        val discardedAccount = holder.rebind(FIRST_SCOPE)

        assertThat(discardedAccount).isNull()
        assertThat(holder.linkAccountInfo.value.account).isNull()
    }

    @Test
    fun `rebind never returns a restored account`() {
        val savedStateHandle = SavedStateHandle()
        LinkAccountHolder(savedStateHandle).apply {
            rebind(FIRST_SCOPE)
            set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))
        }
        val restoredHolder = LinkAccountHolder(
            SavedStateHandle(savedStateHandle.keys().associateWith { savedStateHandle.get<Any?>(it) })
        )
        assertThat(restoredHolder.scope).isEqualTo(FIRST_SCOPE)
        assertThat(restoredHolder.linkAccountInfo.value.account).isEqualTo(TestFactory.LINK_ACCOUNT)

        val discardedAccount = restoredHolder.rebind(SECOND_SCOPE)

        assertThat(discardedAccount).isNull()
        assertThat(restoredHolder.linkAccountInfo.value.account).isNull()
    }

    @Test
    fun `rebind doesn't return an account that was logged out`() {
        val holder = LinkAccountHolder(SavedStateHandle())
        holder.rebind(FIRST_SCOPE)
        holder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))
        holder.set(LinkAccountUpdate.Value(null, LinkAccountUpdate.Value.UpdateReason.LoggedOut))

        assertThat(holder.rebind(SECOND_SCOPE)).isNull()
    }

    @Test
    fun `set keeps working for holders that are never bound`() {
        val holder = LinkAccountHolder(SavedStateHandle())

        holder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))

        assertThat(holder.scope).isNull()
        assertThat(holder.linkAccountInfo.value.account).isEqualTo(TestFactory.LINK_ACCOUNT)
    }

    @Test
    fun `a missing customer identity never matches`() {
        val guestScope = LinkAccountScope(resetGeneration = GENERATION, customerId = null)

        assertThat(guestScope.isSameCustomer(resetGeneration = GENERATION, customerId = null)).isFalse()
    }

    @Test
    fun `isSameCustomer requires the same customer and reset generation`() {
        assertThat(FIRST_SCOPE.isSameCustomer(resetGeneration = GENERATION, customerId = CUSTOMER_ID)).isTrue()
        assertThat(FIRST_SCOPE.isSameCustomer(resetGeneration = GENERATION, customerId = "cus_other")).isFalse()
        assertThat(FIRST_SCOPE.isSameCustomer(resetGeneration = "other", customerId = CUSTOMER_ID)).isFalse()
    }

    private companion object {
        const val GENERATION = "generation"
        const val CUSTOMER_ID = "cus_123"

        val FIRST_SCOPE = LinkAccountScope(resetGeneration = GENERATION, customerId = CUSTOMER_ID)
        val SECOND_SCOPE = LinkAccountScope(resetGeneration = "next_generation", customerId = CUSTOMER_ID)
    }
}
