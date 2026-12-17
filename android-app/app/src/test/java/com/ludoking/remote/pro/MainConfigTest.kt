package com.ludoking.remote.pro

import com.ludoking.remote.pro.network.UpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MainConfigTest {
    @Test
    fun buildConfigMatchesExpectedPackage() {
        assertEquals("com.ludoking.remote.pro", BuildConfig.APPLICATION_ID)
        assertTrue(BuildConfig.VERSION_CODE >= 400)
    }

    @Test
    fun semverComparisonWorksForUpdateTags() {
        assertTrue(UpdateManager.compareSemver("v3.1.0", "3.0.0") > 0)
        assertTrue(UpdateManager.compareSemver("v3.0.1", "3.0.0") > 0)
        assertEquals(0, UpdateManager.compareSemver("v3.0.0", "3.0.0"))
        assertTrue(UpdateManager.compareSemver("v2.0.0", "3.0.0") < 0)
    }
}
