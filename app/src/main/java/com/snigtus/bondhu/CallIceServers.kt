package com.snigtus.dost

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** ICE servers returned by the Hostinger call endpoints for People and Circle calls. */
internal data class CallIceServer(
    val urls: List<String>,
    val username: String = "",
    val credential: String = ""
)

internal typealias PeopleIceServer = CallIceServer

/**
 * Shared parser for `ice_servers` payloads from `people_call_ice_servers.php`
 * and `call_ice_servers.php`. Both People and Circle call paths should use this.
 */
internal object CallIceServers {
    fun parse(response: JSONObject): List<CallIceServer> {
        val servers = response.optJSONArray("ice_servers")
            ?: throw IOException("The call service returned no ICE server configuration.")
        return (0 until servers.length()).map { index ->
            val server = servers.optJSONObject(index)
                ?: throw IOException("The call service returned an invalid ICE server.")
            val urls = urlsOf(server)
            val username = server.optString("username")
            val credential = server.optString("credential")
            val hasTurnUrl = urls.any { it.startsWith("turn:") || it.startsWith("turns:") }
            val hasUnsupportedUrl = urls.any { url ->
                !url.startsWith("stun:") && !url.startsWith("stuns:")
                    && !url.startsWith("turn:") && !url.startsWith("turns:")
            }
            if (urls.isEmpty() || hasUnsupportedUrl
                || (hasTurnUrl && (username.isBlank() || credential.isBlank()))
            ) {
                throw IOException("The call service returned invalid TURN credentials.")
            }
            CallIceServer(urls, username, credential)
        }.ifEmpty {
            throw IOException("The call service returned no ICE servers.")
        }
    }

    private fun urlsOf(server: JSONObject): List<String> {
        val array = server.optJSONArray("urls")
        if (array != null) return array.asStrings()
        return server.optString("urls").takeIf(String::isNotBlank)?.let(::listOf).orEmpty()
    }

    private fun JSONArray.asStrings(): List<String> {
        return (0 until length()).mapNotNull { index -> optString(index).takeIf(String::isNotBlank) }
    }
}
