package io.github.professorengineergit.tentako.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** OAuth device flow: sign in through the browser, no client secret in the app. */
class DeviceFlow(private val clientId: String, private val client: OkHttpClient = OkHttpClient()) {
    @Serializable
    data class Code(
        @SerialName("device_code") val deviceCode: String,
        @SerialName("user_code") val userCode: String,
        @SerialName("verification_uri") val verificationUri: String,
        @SerialName("expires_in") val expiresIn: Int,
        val interval: Int = 5,
    )

    @Serializable
    private data class Token(@SerialName("access_token") val accessToken: String? = null, val error: String? = null)

    suspend fun start(): Code = json.decodeFromString(
        post("https://github.com/login/device/code", "client_id" to clientId, "scope" to SCOPES),
    )

    /** Waits until the user has confirmed the code in the browser. */
    suspend fun await(code: Code): String {
        var interval = code.interval
        var waited = 0
        while (waited < code.expiresIn) {
            delay(interval * 1000L)
            waited += interval
            val token = json.decodeFromString<Token>(
                post(
                    "https://github.com/login/oauth/access_token",
                    "client_id" to clientId,
                    "device_code" to code.deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                ),
            )
            token.accessToken?.let { return it }
            when (token.error) {
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                else -> throw GitHubException(400, "Sign-in failed: ${token.error}")
            }
        }
        throw GitHubException(408, "The code expired. Please try again.")
    }

    private suspend fun post(url: String, vararg fields: Pair<String, String>): String = withContext(Dispatchers.IO) {
        val form = FormBody.Builder().apply { fields.forEach { add(it.first, it.second) } }.build()
        val request = Request.Builder().url(url).header("Accept", "application/json").post(form).build()
        client.newCall(request).execute().use {
            if (!it.isSuccessful) throw GitHubException(it.code, "GitHub answered ${it.code}")
            it.body.string()
        }
    }

    private companion object {
        const val SCOPES = "notifications repo read:org user gist workflow security_events project"
        val json = Json { ignoreUnknownKeys = true }
    }
}
