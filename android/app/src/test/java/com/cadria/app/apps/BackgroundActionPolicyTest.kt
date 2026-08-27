package com.cadria.app.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundActionPolicyTest {
    @Test fun `local device actions execute directly in background`() {
        listOf("MEDIA_PAUSE", "VOLUME_SET", "TORCH_ON", "CREATE_REMINDER").forEach {
            assertEquals(BackgroundActionClass.A_BACKGROUND_DIRECT, BackgroundActionPolicy.classify(it, true))
        }
    }
    @Test fun `visual destinations require user interaction only in background`() {
        assertEquals(BackgroundActionClass.C_USER_INTERACTION, BackgroundActionPolicy.classify("MAP_NAVIGATE", true))
        assertEquals(BackgroundActionClass.B_DESTINATION_DIRECT, BackgroundActionPolicy.classify("MAP_NAVIGATE", false))
        assertEquals(BackgroundActionClass.D_UNSUPPORTED, BackgroundActionPolicy.classify("INSTALL_PACKAGE", true))
    }
    @Test fun `only https web destinations and allowlisted apps are accepted`() {
        assertTrue(SafeIntentPolicy.isSafeWebUrl("https://example.com/path"))
        assertFalse(SafeIntentPolicy.isSafeWebUrl("http://example.com"))
        assertFalse(SafeIntentPolicy.isSafeWebUrl("file:///sdcard/private"))
        assertFalse(SafeIntentPolicy.isSafeWebUrl("javascript:alert(1)"))
        assertTrue(SafeIntentPolicy.isAllowedApp("maps"))
        assertFalse(SafeIntentPolicy.isAllowedApp("com.attacker.app"))
    }
}
