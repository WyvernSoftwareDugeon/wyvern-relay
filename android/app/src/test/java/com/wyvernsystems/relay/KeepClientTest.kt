package com.wyvernsystems.relay

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeepClientTest {

    @Test
    fun blankUrlIsNotConfigured() = runBlocking {
        assertEquals(KeepStatus.NOT_CONFIGURED, KeepClient(baseUrl = "").checkHealth())
    }

    @Test
    fun unreachableServerIsOffline() = runBlocking {
        // Port 9 on loopback has nothing listening, so the connection is refused.
        assertEquals(KeepStatus.OFFLINE, KeepClient(baseUrl = "http://127.0.0.1:9").checkHealth())
    }

    @Test
    fun labelsAreReadable() {
        assertEquals("Keep: online", statusLabel(KeepStatus.ONLINE))
        assertEquals("Keep: offline", statusLabel(KeepStatus.OFFLINE))
    }

    @Test
    fun displayNameRulesMatchBackend() {
        assertEquals("Daren", cleanDisplayName("  Daren "))
        assertNull(cleanDisplayName("   "))
        assertNull(cleanDisplayName("x".repeat(MAX_DISPLAY_NAME + 1)))
        assertEquals("é".repeat(MAX_DISPLAY_NAME), cleanDisplayName("é".repeat(MAX_DISPLAY_NAME)))
    }
}
