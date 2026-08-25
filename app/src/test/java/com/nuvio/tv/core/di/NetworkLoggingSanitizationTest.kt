package com.nuvio.tv.core.di

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NetworkLoggingSanitizationTest {

    @Test
    fun `debug network log redacts query bearing request URL without exposing token`() {
        val message =
            "--> GET https://addon.example/config/audio/movie/tt123.json?token=addon-token&mode=full"

        val sanitized = sanitizeHttpLogMessage(message)

        assertEquals("--> GET <url-redacted>", sanitized)
        assertFalse(sanitized.contains("addon-token"))
    }

    @Test
    fun `debug network log redacts response URL and preserves diagnostic suffix`() {
        val message = "<-- 200 https://addon.example/audio/movie/tt123.json?token=secret (42ms)"

        assertEquals("<-- 200 <url-redacted> (42ms)", sanitizeHttpLogMessage(message))
    }
}
