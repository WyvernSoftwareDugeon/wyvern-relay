package com.wyvernsystems.relay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.json.JSONObject
import org.junit.Test

/** Checks parsing against the exact shapes The Keep's Go handlers return. */
class KeepJsonTest {

    @Test
    fun signInBodyEscapesName() {
        val body = KeepJson.signInBody("Ann \"Ace\" O'Neil")
        assertEquals("Ann \"Ace\" O'Neil", JSONObject(body).getString("displayName"))
    }

    @Test
    fun parsesSession() {
        val s = KeepJson.parseSession(
            """{"token":"abc123","user":{"id":"u1","displayName":"Daren"}}"""
        )
        assertEquals(KeepSession("abc123", KeepUser("u1", "Daren")), s)
    }

    @Test
    fun parsesFrequencyList() {
        val list = KeepJson.parseFrequencies(
            """{"frequencies":[
                {"id":"alpha","name":"Alpha","squadronId":"wyvern","members":2,"joined":true},
                {"id":"bravo","name":"Bravo","squadronId":"wyvern","members":0,"joined":false}
            ]}"""
        )
        assertEquals(
            listOf(Frequency("alpha", "Alpha", 2, true), Frequency("bravo", "Bravo", 0, false)),
            list,
        )
    }

    @Test
    fun parsesSingleFrequency() {
        val f = KeepJson.parseFrequency("""{"id":"command","name":"Command","members":1,"joined":true}""")
        assertEquals(Frequency("command", "Command", 1, true), f)
    }

    @Test
    fun parsesErrorMessage() {
        assertEquals("sign in required", KeepJson.parseError("""{"error":"sign in required"}"""))
        assertNull(KeepJson.parseError("not json"))
        assertNull(KeepJson.parseError("{}"))
    }
}
