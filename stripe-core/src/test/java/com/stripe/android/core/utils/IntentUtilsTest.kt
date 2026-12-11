package com.stripe.android.core.utils

import android.content.Intent
import android.os.Bundle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.AppInfo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class IntentUtilsTest {
    @Test
    fun `getParcelableResultExtra reads an extra when the incoming loader cannot load SDK classes`() {
        val expected = AppInfo.create("TestApp")
        val intent = parcel(Intent().putExtra(KEY, expected)).apply {
            setExtrasClassLoader(object : ClassLoader(null) {})
        }

        assertThat(intent.getParcelableResultExtra(KEY, AppInfo::class.java)).isEqualTo(expected)
    }

    @Test
    fun `getParcelableResultExtra returns null when the extra is missing`() {
        assertThat(Intent().getParcelableResultExtra(KEY, AppInfo::class.java)).isNull()
    }

    @Test
    fun `getParcelableResultExtra returns null when the extra has another type`() {
        val intent = parcel(Intent().putExtra(KEY, Bundle()))

        assertThat(intent.getParcelableResultExtra(KEY, AppInfo::class.java)).isNull()
    }

    private fun parcel(intent: Intent): Intent {
        return ParcelUtils.copy(intent, Intent.CREATOR)
    }

    private companion object {
        const val KEY = "extra_result"
    }
}
