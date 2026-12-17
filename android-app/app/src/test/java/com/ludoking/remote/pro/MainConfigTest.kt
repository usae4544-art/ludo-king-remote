package com.ludoking.remote.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MainConfigTest {
    @Test
    fun buildConfigMatchesExpectedPackage() {
        assertEquals("com.ludoking.remote.pro", BuildConfig.APPLICATION_ID)
        assertTrue(BuildConfig.VERSION_CODE >= 200)
    }
}
