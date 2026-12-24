package dev.spotube.jellyfin

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.spotube.plugin_interfaces.host_apis.HttpClientAPI
import org.spotube.plugin_interfaces.host_apis.HttpMethod
import org.spotube.plugin_interfaces.host_apis.PersistedStorageAPI
import kotlin.random.Random

internal const val PLUGIN_VERSION = "1.0.0"

internal val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/** Who is signed in, and where. The password is never kept. */
@Serializable
data class Session(
    val server: String,
    val token: String,
    val userId: String,
    val userName: String,
)

class JellyfinException(message: String) : Exception(message)

/** Tidies what someone typed into a server address. */
fun serverAddress(typed: String): String {
    val trimmed = typed.trim().trimEnd('/')
    require(trimmed.isNotEmpty()) { "Enter your server's address" }
    return if ("://" in trimmed) trimmed else "http://$trimmed"
}

/** Percent-encodes a value for a query string. */
fun encode(value: String): String = buildString {
    value.encodeToByteArray().forEach { byte ->
        val c = byte.toInt().toChar()
        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.~") append(c)
        else append('%').append((byte.toInt() and 0xff).toString(16).uppercase().padStart(2, '0'))
    }
}

fun query(vararg parameters: Pair<String, Any?>): String {
    val given = parameters.filter { it.second != null }
    if (given.isEmpty()) return ""
    return given.joinToString("&", "?") { (name, value) -> "$name=${encode(value.toString())}" }
}

class JellyfinClient(
    private val http: HttpClientAPI,
    private val storage: PersistedStorageAPI,
    private val deviceName: String,
) {
    /** Read every time, so that signing in is seen by every running copy of the plugin. */
    suspend fun session(): Session? = storage.getString(SESSION_KEY)?.let {
        runCatching { json.decodeFromString<Session>(it) }.getOrNull()
    }

    suspend fun require(): Session = session() ?: throw JellyfinException("Sign in to your Jellyfin server first")

    private suspend fun deviceId(): String = storage.getString(DEVICE_KEY) ?: Random.nextBytes(16)
        .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        .also { storage.putString(DEVICE_KEY, it) }

    private suspend fun headers(token: String?): Map<String, String> {
        val device = deviceName.filter { it.code in 32..126 && it != '"' }.ifBlank { "Spotube" }
        var value = "MediaBrowser Client=\"Spotube\", Device=\"$device\", DeviceId=\"${deviceId()}\", Version=\"$PLUGIN_VERSION\""
        if (token != null) value += ", Token=\"$token\""
        return mapOf("Authorization" to value, "Accept" to "application/json", "Content-Type" to "application/json")
    }

    private suspend fun send(method: HttpMethod, url: String, token: String?, body: JsonObject?): String {
        val response = http.request(method, url, headers(token), body?.toString())
        when (response.statusCode) {
            in 200..299 -> return response.body.orEmpty()
            401 -> throw JellyfinException(
                if (token == null) "Wrong user name or password"
                else "Your Jellyfin sign-in has expired. Sign out and in again."
            )
            else -> throw JellyfinException("Jellyfin answered ${response.statusCode}")
        }
    }

    suspend fun signIn(address: String, userName: String, password: String): Session {
        val server = serverAddress(address)
        val body = buildJsonObject {
            put("Username", userName.trim())
            put("Pw", password)
        }
        val answer = send(HttpMethod.Post, "$server/Users/AuthenticateByName", null, body)
        val result = runCatching { json.decodeFromString<AuthResult>(answer) }.getOrNull()
            ?: throw JellyfinException("That address doesn't answer like a Jellyfin server")
        val session = Session(server, result.AccessToken, result.User.Id, result.User.Name)
        storage.putString(SESSION_KEY, json.encodeToString(Session.serializer(), session))
        return session
    }

    suspend fun signOut() {
        val session = session() ?: return
        // Best effort: the server may be out of reach, and signing out here must still work.
        runCatching { send(HttpMethod.Post, "${session.server}/Sessions/Logout", session.token, null) }
        storage.remove(SESSION_KEY)
    }

    suspend fun get(path: String): String = require().let { send(HttpMethod.Get, it.server + path, it.token, null) }

    suspend fun post(path: String, body: JsonObject? = null): String =
        require().let { send(HttpMethod.Post, it.server + path, it.token, body) }

    suspend fun delete(path: String): String = require().let { send(HttpMethod.Delete, it.server + path, it.token, null) }

    private companion object {
        const val SESSION_KEY = "session"
        const val DEVICE_KEY = "device_id"
    }
}
