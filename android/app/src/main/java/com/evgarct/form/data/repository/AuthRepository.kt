package com.evgarct.form.data.repository

import com.evgarct.form.core.network.ApiClient
import com.evgarct.form.core.network.SessionExpiredException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed class AuthResult {
    object Success : AuthResult()
    data class Error(val message: String) : AuthResult()
}

class AuthRepository(private val apiClient: ApiClient) {

    private fun authHeaders(): Map<String, String> = mapOf("Origin" to apiClient.origin)

    suspend fun requestOtp(email: String): Result<Unit> = runCatching {
        val cleanEmail = email.trim()
        if (!isValidEmail(cleanEmail)) {
            throw IllegalArgumentException("Invalid email address")
        }
        val payload = buildJsonObject {
            put("email", cleanEmail)
            put("type", "sign-in")
        }.toString()

        apiClient.postJson("api/auth/email-otp/send-verification-otp", payload, authHeaders())
    }

    suspend fun verifyOtp(email: String, otp: String): Result<Unit> = runCatching {
        val cleanEmail = email.trim()
        val cleanOtp = otp.trim()
        if (cleanOtp.length < 4) {
            throw IllegalArgumentException("Code too short")
        }
        val payload = buildJsonObject {
            put("email", cleanEmail)
            put("otp", cleanOtp)
        }.toString()

        apiClient.postJson("api/auth/sign-in/email-otp", payload, authHeaders())
        val hasSession = hasSession()
        if (!hasSession) {
            throw IllegalStateException("Session not established after verification")
        }
    }

    suspend fun hasSession(): Boolean {
        return try {
            val response = apiClient.get("api/auth/get-session")
            val trimmed = response.trim()
            trimmed.isNotBlank() && trimmed != "null" && trimmed != "{}"
        } catch (e: SessionExpiredException) {
            false
        } catch (e: Exception) {
            false
        }
    }

    suspend fun signOut(): Result<Unit> = runCatching {
        try {
            apiClient.postJson("api/auth/sign-out", "{}", authHeaders())
        } finally {
            apiClient.cookieJar.clear()
        }
    }

    companion object {
        fun isValidEmail(email: String): Boolean {
            val trimmed = email.trim()
            val at = trimmed.indexOf('@')
            if (at <= 0) return false
            val domain = trimmed.substring(at + 1)
            return domain.contains('.') && !domain.startsWith('.') && !domain.endsWith('.') && !trimmed.any(Char::isWhitespace)
        }
    }
}
