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

/** OAuth device flow, no client secret in the app */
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
    private data class Answer(
        @SerialName("device_code") val deviceCode: String? = null,
        @SerialName("user_code") val userCode: String? = null,
        @SerialName("verification_uri") val verificationUri: String? = null,
        @SerialName("expires_in") val expiresIn: Int? = null,
        val interval: Int? = null,
        @SerialName("access_token") val accessToken: String? = null,
        val error: String? = null,
        @SerialName("error_description") val description: String? = null,
    )

    /** GitHub answers 200 with an error field for most failures; [reason] is that field */
    class Failure(val reason: String, message: String) : GitHubException(400, message)

    suspend fun start(): Code {
        val answer = ask(DEVICE_CODE, "client_id" to clientId, "scope" to SCOPES)
        answer.error?.let { throw failure(it, answer.description) }
        return Code(
            deviceCode = answer.deviceCode ?: throw failure("bad_answer", null),
            userCode = answer.userCode ?: throw failure("bad_answer", null),
            verificationUri = answer.verificationUri ?: "https://github.com/login/device",
            expiresIn = answer.expiresIn ?: 900,
            interval = answer.interval ?: 5,
        )
    }

    /**
     * until the user confirms the code in the browser, however long that takes while the code is valid.
     * [inFront] returns once the app is on screen: phones cut the network of apps in the background
     */
    suspend fun await(code: Code, inFront: suspend () -> Unit = {}): String {
        var interval = code.interval
        val deadline = System.currentTimeMillis() + code.expiresIn * 1000L
        var misses = 0
        var unheard = false
        while (System.currentTimeMillis() < deadline) {
            delay((if (unheard) interval.coerceAtMost(1) else interval) * 1000L)
            unheard = false
            inFront()
            val answer = try {
                ask(
                    ACCESS_TOKEN,
                    "client_id" to clientId,
                    "device_code" to code.deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                )
            } catch (e: Failure) {
                throw e
            } catch (e: GitHubException) {
                if (++misses > 5) throw e
                continue
            } catch (e: java.io.IOException) {
                // no connection says nothing about the code, it stays valid
                unheard = true
                continue
            }
            misses = 0
            answer.accessToken?.takeIf { it.isNotBlank() }?.let { return it }
            when (answer.error) {
                "authorization_pending", null -> Unit
                "slow_down" -> interval = (answer.interval ?: (interval + 5)).coerceAtLeast(interval + 1)
                else -> throw failure(answer.error, answer.description)
            }
        }
        throw failure("expired_token", null)
    }

    private suspend fun ask(url: String, vararg fields: Pair<String, String>): Answer = withContext(Dispatchers.IO) {
        val form = FormBody.Builder().apply { fields.forEach { add(it.first, it.second) } }.build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Tentako")
            .post(form).build()
        client.newCall(request).execute().use {
            val body = it.body.string()
            val answer = runCatching { json.decodeFromString<Answer>(body) }.getOrNull()
            when {
                answer?.error != null -> answer
                !it.isSuccessful -> throw GitHubException(it.code, "GitHub answered ${it.code}")
                answer == null -> throw failure("bad_answer", null)
                else -> answer
            }
        }
    }

    private fun failure(reason: String, description: String?) = Failure(
        reason,
        when (reason) {
            "device_flow_disabled" -> "Browser sign-in is switched off for this app on GitHub (Device Flow is disabled)."
            "incorrect_client_credentials", "unauthorized_client" -> "GitHub does not know this app's client ID."
            "access_denied" -> "You cancelled the sign-in on GitHub."
            "expired_token" -> "The code expired. Please try again."
            "unsupported_grant_type", "incorrect_device_code" -> "GitHub did not accept the sign-in request. Please try again."
            "bad_answer" -> "GitHub sent an answer the app does not understand."
            else -> "Sign-in failed: ${description ?: reason}"
        },
    )

    companion object {
        const val DEVICE_CODE = "https://github.com/login/device/code"
        const val ACCESS_TOKEN = "https://github.com/login/oauth/access_token"
        private const val SCOPES = "notifications repo read:org user gist workflow security_events project"
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    }
}
