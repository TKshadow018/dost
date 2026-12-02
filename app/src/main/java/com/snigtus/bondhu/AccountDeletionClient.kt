package com.snigtus.dost

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal class AccountDeletionClient {
    suspend fun deleteAccount(firebaseIdToken: String) = withContext(Dispatchers.IO) {
        require(firebaseIdToken.isNotBlank()) { "Sign in again before deleting your account." }
        val connection = URL(ACCOUNT_DELETION_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 15_000
            connection.readTimeout = 120_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $firebaseIdToken")
            connection.outputStream.use {
                it.write(JSONObject().put("confirmation", "DELETE").toString().toByteArray())
            }
            val statusCode = connection.responseCode
            val responseStream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val body = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val response = runCatching { JSONObject(body) }.getOrNull()
            if (statusCode !in 200..299) {
                throw IOException(
                    response?.optString("error").orEmpty().ifBlank {
                        if (statusCode == 404) {
                            "Account deletion is temporarily unavailable. Nothing was deleted; please try again later."
                        } else {
                            "Could not delete your account (HTTP $statusCode). Nothing else was changed; please try again."
                        }
                    }
                )
            }
            if (response == null) {
                throw IOException("The account deletion service did not confirm deletion.")
            }
            if (!response.optBoolean("deleted", false)) {
                throw IOException("The account deletion service did not confirm deletion.")
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val ACCOUNT_DELETION_URL =
            "https://bisque-bear-900175.hostingersite.com/api/delete_account.php"
    }
}
