package com.wyvernsystems.relay

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live-connection parsing and state, against the shapes the Go firelink package sends. */
class LiveTest {
    private val me = KeepUser("u1", "Daren")
    private val wingmate = KeepUser("u2", "Wingmate")

    @Test
    fun parsesEveryMessageType() {
        assertEquals(LiveMessage.Hello(me), KeepJson.parseLive("""{"type":"hello","user":{"id":"u1","displayName":"Daren"}}"""))
        assertEquals(
            LiveMessage.Frequencies(listOf(Frequency("alpha", "Alpha", 1, true))),
            KeepJson.parseLive("""{"type":"frequencies","frequencies":[{"id":"alpha","name":"Alpha","squadronId":"wyvern","members":1,"joined":true}]}"""),
        )
        assertEquals(
            LiveMessage.State("alpha", listOf(me, wingmate), wingmate),
            KeepJson.parseLive(
                """{"type":"state","frequency":"alpha","listeners":[{"id":"u1","displayName":"Daren"},{"id":"u2","displayName":"Wingmate"}],"talker":{"id":"u2","displayName":"Wingmate"}}""",
            ),
        )
        assertEquals(
            LiveMessage.State(null, emptyList(), null),
            KeepJson.parseLive("""{"type":"state","frequency":"","listeners":[],"talker":null}"""),
        )
        assertEquals(LiveMessage.FloorGranted(60), KeepJson.parseLive("""{"type":"floor_granted","maxSeconds":60}"""))
        assertEquals(LiveMessage.FloorDenied(wingmate), KeepJson.parseLive("""{"type":"floor_denied","talker":{"id":"u2","displayName":"Wingmate"}}"""))
        assertEquals(LiveMessage.FloorRevoked("time limit"), KeepJson.parseLive("""{"type":"floor_revoked","reason":"time limit"}"""))
        assertEquals(LiveMessage.Error("frequency not found"), KeepJson.parseLive("""{"type":"error","message":"frequency not found"}"""))
        assertEquals(LiveMessage.Unknown("future"), KeepJson.parseLive("""{"type":"future"}"""))
    }

    @Test
    fun buildsOutgoingMessages() {
        assertEquals("tune", JSONObject(KeepJson.tuneMessage("alpha")).getString("type"))
        assertEquals("alpha", JSONObject(KeepJson.tuneMessage("alpha")).getString("frequency"))
        assertEquals("untune", JSONObject(KeepJson.tuneMessage(null)).getString("type"))
        assertEquals("floor_request", JSONObject(KeepJson.typeMessage("floor_request")).getString("type"))
    }

    @Test
    fun stateFollowsTheFloor() {
        var s = LiveState(link = LinkStatus.CONNECTED)
        s = s.reduce(LiveMessage.State("alpha", listOf(me, wingmate), null), me)
        assertEquals("alpha", s.tuned)
        assertFalse(s.transmitting)

        s = s.reduce(LiveMessage.FloorGranted(60), me)
        assertTrue(s.transmitting)
        // The broadcast naming us as talker keeps us transmitting.
        s = s.reduce(LiveMessage.State("alpha", listOf(me, wingmate), me), me)
        assertTrue(s.transmitting)

        s = s.reduce(LiveMessage.FloorRevoked("time limit"), me)
        assertFalse(s.transmitting)

        // Someone else's talk never marks us as transmitting.
        s = s.reduce(LiveMessage.State("alpha", listOf(me, wingmate), wingmate), me)
        assertFalse(s.transmitting)
        assertEquals(wingmate, s.talker)

        s = s.reduce(LiveMessage.State("alpha", listOf(me, wingmate), null), me)
        assertNull(s.talker)
    }

    @Test
    fun bannerText() {
        assertEquals("Channel clear", talkerLabel(null, me, false))
        assertEquals("Wingmate is talking", talkerLabel(wingmate, me, false))
        assertEquals("You are talking", talkerLabel(me, me, false))
        assertEquals("You are talking", talkerLabel(null, me, true))
    }

    @Test
    fun voiceFrameIsTwentyMilliseconds() {
        assertEquals(640, VoiceFormat.FRAME_BYTES)
    }
}
