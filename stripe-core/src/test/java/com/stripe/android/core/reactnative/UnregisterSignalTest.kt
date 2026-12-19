package com.stripe.android.core.reactnative

import com.google.common.truth.Truth.assertThat
import org.junit.Test

@OptIn(ReactNativeSdkInternal::class)
class UnregisterSignalTest {
    @Test
    fun `unregister invokes all listeners only once`() {
        val signal = UnregisterSignal()
        val calls = mutableListOf<String>()
        signal.addListener { calls.add("first") }
        signal.addListener { calls.add("second") }

        signal.unregister()

        assertThat(calls).containsExactly("first", "second").inOrder()

        signal.unregister()

        assertThat(calls).containsExactly("first", "second").inOrder()
    }

    @Test
    fun `unregister can be called from a listener without invoking listeners again`() {
        val signal = UnregisterSignal()
        val calls = mutableListOf<String>()
        signal.addListener {
            calls.add("first")
            signal.unregister()
        }
        signal.addListener { calls.add("second") }

        signal.unregister()

        assertThat(calls).containsExactly("first", "second").inOrder()
    }
}
