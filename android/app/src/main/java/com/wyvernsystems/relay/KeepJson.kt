package com.wyvernsystems.relay

import org.json.JSONObject

/** A signed-in user, as The Keep describes it. */
data class KeepUser(val id: String, val displayName: String)

/** Result of a dev sign-in: the bearer token and who it belongs to. */
data class KeepSession(val token: String, val user: KeepUser)

/** A talk channel as seen by the signed-in user. */
data class Frequency(
    val id: String,
    val name: String,
    val members: Int,
    val joined: Boolean,
)

/** Messages The Keep sends over the live connection. */
sealed interface LiveMessage {
    data class Hello(val user: KeepUser) : LiveMessage
    data class Frequencies(val list: List<Frequency>) : LiveMessage
    data class State(val frequency: String?, val listeners: List<KeepUser>, val talker: KeepUser?) : LiveMessage
    data class FloorGranted(val maxSeconds: Int) : LiveMessage
    data class FloorDenied(val talker: KeepUser?) : LiveMessage
    data class FloorRevoked(val reason: String) : LiveMessage
    data class Error(val message: String) : LiveMessage
    data class Unknown(val type: String) : LiveMessage
}

/** Pure JSON parsing for The Keep's responses, kept apart so it can be unit tested. */
object KeepJson {

    fun signInBody(displayName: String): String =
        JSONObject().put("displayName", displayName).toString()

    fun parseSession(json: String): KeepSession {
        val o = JSONObject(json)
        val u = o.getJSONObject("user")
        return KeepSession(
            token = o.getString("token"),
            user = KeepUser(u.getString("id"), u.getString("displayName")),
        )
    }

    fun parseFrequency(o: JSONObject): Frequency = Frequency(
        id = o.getString("id"),
        name = o.getString("name"),
        members = o.optInt("members", 0),
        joined = o.optBoolean("joined", false),
    )

    fun parseFrequency(json: String): Frequency = parseFrequency(JSONObject(json))

    fun parseFrequencies(json: String): List<Frequency> {
        val arr = JSONObject(json).getJSONArray("frequencies")
        return List(arr.length()) { parseFrequency(arr.getJSONObject(it)) }
    }

    private fun parseUser(o: JSONObject): KeepUser =
        KeepUser(o.getString("id"), o.optString("displayName", ""))

    /** A text message on the live connection. See the backend's firelink package. */
    fun parseLive(json: String): LiveMessage {
        val o = JSONObject(json)
        return when (o.optString("type")) {
            "hello" -> LiveMessage.Hello(parseUser(o.getJSONObject("user")))
            "frequencies" -> LiveMessage.Frequencies(parseFrequencies(json))
            "state" -> {
                val arr = o.optJSONArray("listeners")
                LiveMessage.State(
                    frequency = o.optString("frequency").ifBlank { null },
                    listeners = if (arr == null) emptyList() else List(arr.length()) { parseUser(arr.getJSONObject(it)) },
                    talker = o.optJSONObject("talker")?.let(::parseUser),
                )
            }
            "floor_granted" -> LiveMessage.FloorGranted(o.optInt("maxSeconds", 0))
            "floor_denied" -> LiveMessage.FloorDenied(o.optJSONObject("talker")?.let(::parseUser))
            "floor_revoked" -> LiveMessage.FloorRevoked(o.optString("reason"))
            "error" -> LiveMessage.Error(o.optString("message"))
            else -> LiveMessage.Unknown(o.optString("type"))
        }
    }

    fun tuneMessage(frequencyId: String?): String =
        if (frequencyId == null) JSONObject().put("type", "untune").toString()
        else JSONObject().put("type", "tune").put("frequency", frequencyId).toString()

    fun typeMessage(type: String): String = JSONObject().put("type", type).toString()

    /** The server's {"error": "..."} message, or null if the body isn't one. */
    fun parseError(json: String): String? =
        runCatching { JSONObject(json).optString("error").ifBlank { null } }.getOrNull()
}
