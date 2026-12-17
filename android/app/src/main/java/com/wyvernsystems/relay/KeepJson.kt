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

    /** The server's {"error": "..."} message, or null if the body isn't one. */
    fun parseError(json: String): String? =
        runCatching { JSONObject(json).optString("error").ifBlank { null } }.getOrNull()
}
