package com.snigtus.dost

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CallIceServersTest {
    @Test
    fun acceptsCloudflareStunAndTurnServers() {
        val response = JSONObject()
            .put(
                "ice_servers",
                JSONArray()
                    .put(JSONObject().put("urls", JSONArray().put("stun:stun.cloudflare.com:3478")))
                    .put(
                        JSONObject()
                            .put(
                                "urls",
                                JSONArray()
                                    .put("turn:turn.cloudflare.com:3478?transport=udp")
                                    .put("turns:turn.cloudflare.com:5349?transport=tcp")
                            )
                            .put("username", "cloudflare-user")
                            .put("credential", "cloudflare-credential")
                            .put("apiToken", "must-not-be-copied")
                    )
            )
            .put("expires_in", 3600)

        val servers = CallIceServers.parse(response)

        assertEquals(2, servers.size)
        assertEquals(listOf("stun:stun.cloudflare.com:3478"), servers[0].urls)
        assertEquals("", servers[0].username)
        assertEquals("", servers[0].credential)
        assertEquals(
            listOf(
                "turn:turn.cloudflare.com:3478?transport=udp",
                "turns:turn.cloudflare.com:5349?transport=tcp"
            ),
            servers[1].urls
        )
        assertEquals("cloudflare-user", servers[1].username)
        assertEquals("cloudflare-credential", servers[1].credential)
    }

    @Test
    fun acceptsStunOnlyFallback() {
        val response = JSONObject().put(
            "ice_servers",
            JSONArray().put(
                JSONObject().put(
                    "urls",
                    JSONArray()
                        .put("stun:stun.cloudflare.com:3478")
                        .put("stun:stun.cloudflare.com:443")
                )
            )
        )

        val servers = CallIceServers.parse(response)

        assertEquals(1, servers.size)
        assertEquals(
            listOf("stun:stun.cloudflare.com:3478", "stun:stun.cloudflare.com:443"),
            servers[0].urls
        )
        assertTrue(servers[0].username.isBlank())
        assertTrue(servers[0].credential.isBlank())
    }

    @Test(expected = IOException::class)
    fun rejectsUnsupportedSchemes() {
        CallIceServers.parse(
            JSONObject().put(
                "ice_servers",
                JSONArray().put(JSONObject().put("urls", JSONArray().put("https://attacker.example/")))
            )
        )
    }

    @Test(expected = IOException::class)
    fun rejectsTurnServersWithoutCredentials() {
        CallIceServers.parse(
            JSONObject().put(
                "ice_servers",
                JSONArray().put(
                    JSONObject().put("urls", JSONArray().put("turn:turn.cloudflare.com:3478?transport=udp"))
                )
            )
        )
    }
}
