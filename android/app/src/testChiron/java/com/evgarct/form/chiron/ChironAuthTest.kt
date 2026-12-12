package com.evgarct.form.chiron

import com.evgarct.form.R
import com.evgarct.form.core.network.ApiException
import com.evgarct.form.data.repository.AuthRepository
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ChironAuthTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun parseSessionProfileExtractsUserAndFallbacks() {
        assertEquals(
            "u1" to "Evgenii",
            parseSessionProfile(
                """{"session":{"id":"s1"},"user":{"id":"u1","name":"Evgenii","email":"ev@example.com"}}""",
                json,
            ),
        )
        assertEquals(
            "u2" to "ev",
            parseSessionProfile(
                """{"session":{"id":"s2"},"user":{"id":"u2","name":"  ","email":"ev@example.com"}}""",
                json,
            ),
        )
        assertEquals(
            "u3" to "u3",
            parseSessionProfile("""{"user":{"id":"u3"}}""", json),
        )
        assertNull(parseSessionProfile("null", json))
        assertNull(parseSessionProfile("{}", json))
        assertNull(parseSessionProfile("", json))
        assertNull(parseSessionProfile("not-json", json))
    }

    @Test
    fun emailValidationRejectsMalformedInput() {
        assertTrue(AuthRepository.isValidEmail("user@example.com"))
        assertTrue(AuthRepository.isValidEmail(" user+tag@sub.example.dev "))
        assertFalse(AuthRepository.isValidEmail(""))
        assertFalse(AuthRepository.isValidEmail("user@"))
        assertFalse(AuthRepository.isValidEmail("@example.com"))
        assertFalse(AuthRepository.isValidEmail("user@localhost"))
        assertFalse(AuthRepository.isValidEmail("user@example."))
        assertFalse(AuthRepository.isValidEmail("user name@example.com"))
    }

    @Test
    fun errorMappingDistinguishesValidationRejectionAndOutage() {
        assertEquals(R.string.auth_error_email, mapRequestOtpError(IllegalArgumentException("bad")))
        assertEquals(
            R.string.auth_error_email,
            mapRequestOtpError(ApiException(400, """{"code":"INVALID_EMAIL"}""")),
        )
        assertEquals(
            R.string.auth_error_unavailable,
            mapRequestOtpError(ApiException(403, """{"code":"INVALID_ORIGIN"}""")),
        )
        assertEquals(R.string.auth_error_code, mapVerifyOtpError(IllegalArgumentException("short")))
        assertEquals(
            R.string.auth_error_rejected,
            mapVerifyOtpError(ApiException(400, """{"code":"INVALID_OTP"}""")),
        )
        assertEquals(
            R.string.auth_error_unavailable,
            mapVerifyOtpError(ApiException(503, "down")),
        )
    }
}
