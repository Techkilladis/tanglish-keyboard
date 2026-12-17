package org.futo.inputmethod.updates

import org.futo.inputmethod.latin.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class FlavorUpdateConfigTest {
    @Test
    fun nonPlaystoreBuildsEnableUpdateCheckingAndNetwork() {
        val expectedEnabled = !BuildConfig.IS_PLAYSTORE_BUILD
        assertEquals(expectedEnabled, BuildConfig.UPDATE_CHECKING)
        assertEquals(expectedEnabled, BuildConfig.UPDATE_CHECKING_NETWORK)
    }
}
