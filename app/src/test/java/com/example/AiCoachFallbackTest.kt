package com.example

import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.remote.AiAttemptOutcome
import com.example.data.remote.AiFailureKind
import com.example.data.remote.AiTextAttempt
import com.example.data.remote.MAX_AI_TEXT_ATTEMPTS
import com.example.data.remote.aiFailureKindForHttpCode
import com.example.data.remote.buildAiTextAttempts
import com.example.data.remote.isRetryableAiHttpCode
import com.example.data.remote.studentFacingAiFailureMessage
import com.example.data.remote.tryAiTextAttempts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Deterministic checks for the live-AI fallback plan/runner. No real network is used:
 * `tryAiTextAttempts` takes a fake call lambda.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiCoachFallbackTest {

    @Test
    fun `primary failure falls back to saved alternate credential`() = runBlocking {
        val config = AiProviderConfig(
            provider = AiProvider.GROQ,
            apiKey = "groq-primary",
            modelName = "llama-3.3-70b-versatile",
            openrouterApiKey = "openrouter-alt"
        )
        val attempts = buildAiTextAttempts(config)
        assertEquals(listOf("groq-primary", "openrouter-alt"), attempts.map { it.apiKey })
        assertEquals(AiProvider.OPENROUTER, attempts[1].provider)
        assertEquals("openrouter/free", attempts[1].model)
        assertEquals("https://openrouter.ai/api/v1/", attempts[1].baseUrl)

        val used = mutableListOf<String>()
        val result = tryAiTextAttempts(attempts) { attempt ->
            used += attempt.apiKey
            if (attempt.apiKey == "groq-primary") {
                AiAttemptOutcome.Failure(AiFailureKind.RATE_LIMITED, retryable = true, detail = "HTTP 429")
            } else {
                AiAttemptOutcome.Success("Study Physics first.")
            }
        }
        assertEquals("Study Physics first.", result.getOrNull())
        assertEquals(listOf("groq-primary", "openrouter-alt"), used)
    }

    @Test
    fun `no fallback is attempted when primary succeeds`() = runBlocking {
        val config = AiProviderConfig(
            provider = AiProvider.GEMINI_1,
            apiKey = "gemini-primary",
            modelName = "gemini-3.5-flash-lite",
            geminiVisionApiKey = "gemini-vision-alt",
            openrouterApiKey = "openrouter-alt"
        )
        val attempts = buildAiTextAttempts(config)
        assertTrue(attempts.size > 1)

        val used = mutableListOf<AiTextAttempt>()
        val result = tryAiTextAttempts(attempts) { attempt ->
            used += attempt
            AiAttemptOutcome.Success("ok from primary")
        }
        assertEquals("ok from primary", result.getOrNull())
        assertEquals(1, used.size)
        assertEquals("gemini-primary", used.single().apiKey)
        assertEquals("gemini-3.5-flash-lite", used.single().model)
        assertEquals(AiProvider.GEMINI_1, used.single().provider)
    }

    @Test
    fun `gemini overload tries lighter text model only and excludes vision key from text attempts`() = runBlocking {
        val config = AiProviderConfig(
            provider = AiProvider.GEMINI_1,
            apiKey = "gemini-primary",
            modelName = "gemini-3.6-flash",
            geminiVisionApiKey = "gemini-vision-alt"
        )
        val attempts = buildAiTextAttempts(config)
        // Text requests must only use the text key/model: the vision key is reserved
        // for actual image/diagram requests so vision quota is never wasted on text.
        assertEquals(
            listOf("gemini-primary", "gemini-primary"),
            attempts.map { it.apiKey }
        )
        assertEquals(
            listOf("gemini-3.6-flash", "gemma-3-27b-it"),
            attempts.map { it.model }
        )
        assertFalse(attempts[0].sameProviderModelFallback)
        assertTrue(attempts[1].sameProviderModelFallback)

        val used = mutableListOf<String>()
        val result = tryAiTextAttempts(attempts) { attempt ->
            used += "${attempt.model}|${attempt.apiKey}"
            when (attempt.model) {
                "gemini-3.6-flash" -> AiAttemptOutcome.Failure(AiFailureKind.SERVER, retryable = true, detail = "HTTP 503")
                else -> AiAttemptOutcome.Success("lighter-model reply")
            }
        }
        assertEquals("lighter-model reply", result.getOrNull())
        assertEquals(
            listOf(
                "gemini-3.6-flash|gemini-primary",
                "gemma-3-27b-it|gemini-primary"
            ),
            used
        )
    }

    @Test
    fun `same-provider model retry is skipped for non-retryable errors`() = runBlocking {
        val config = AiProviderConfig(
            provider = AiProvider.OPENROUTER,
            apiKey = "or-primary",
            modelName = "google/gemma-4-31b-it:free",
            openrouterApiKey = "or-alt"
        )
        val attempts = buildAiTextAttempts(config)
        assertEquals(
            listOf("google/gemma-4-31b-it:free", "openrouter/free", "openrouter/free"),
            attempts.map { it.model }
        )
        assertEquals(listOf("or-primary", "or-primary", "or-alt"), attempts.map { it.apiKey })
        assertTrue(attempts[1].sameProviderModelFallback)

        val used = mutableListOf<String>()
        val result = tryAiTextAttempts(attempts) { attempt ->
            used += "${attempt.model}|${attempt.apiKey}"
            if (attempt.apiKey == "or-primary") {
                AiAttemptOutcome.Failure(AiFailureKind.AUTH, retryable = false, detail = "HTTP 401")
            } else {
                AiAttemptOutcome.Success("alternate key answer")
            }
        }
        assertEquals("alternate key answer", result.getOrNull())
        // The same-key openrouter/free retry was skipped after the 401; the alternate key ran.
        assertEquals(
            listOf("google/gemma-4-31b-it:free|or-primary", "openrouter/free|or-alt"),
            used
        )
    }

    @Test
    fun `test connection plan uses only the selected config`() {
        val config = AiProviderConfig(
            provider = AiProvider.GROQ,
            apiKey = "groq-primary",
            modelName = "llama-3.3-70b-versatile",
            openrouterApiKey = "openrouter-alt",
            geminiVisionApiKey = "gemini-vision-alt"
        )
        val attempts = buildAiTextAttempts(config, allowFallbacks = false)
        assertEquals(1, attempts.size)
        assertEquals("groq-primary", attempts.single().apiKey)
        assertEquals("llama-3.3-70b-versatile", attempts.single().model)
        assertEquals(AiProvider.GROQ, attempts.single().provider)
    }

    @Test
    fun `candidate list is capped and deduplicated`() {
        val config = AiProviderConfig(
            provider = AiProvider.GEMINI_1,
            apiKey = "same-key",
            modelName = "gemini-3.5-flash-lite",
            geminiVisionApiKey = "same-key",
            openrouterApiKey = "or-key"
        )
        val attempts = buildAiTextAttempts(config)
        // primary + gemma retry + OpenRouter fallback; duplicate vision candidate dropped.
        assertEquals(3, attempts.size)
        assertTrue(attempts.size <= MAX_AI_TEXT_ATTEMPTS)
        assertEquals(
            attempts.size,
            attempts.distinctBy { Triple(it.apiKey, it.model.lowercase(), it.baseUrl) }.size
        )
    }

    @Test
    fun `all candidates failing returns a plain student-facing failure message`() = runBlocking {
        val config = AiProviderConfig(
            provider = AiProvider.GROQ,
            apiKey = "groq-primary",
            openrouterApiKey = "openrouter-alt"
        )
        val attempts = buildAiTextAttempts(config)
        val result = tryAiTextAttempts(attempts) { attempt ->
            AiAttemptOutcome.Failure(
                AiFailureKind.SERVER,
                retryable = true,
                detail = "HTTP 503 from ${attempt.provider.displayName}"
            )
        }
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertEquals(studentFacingAiFailureMessage(AiFailureKind.SERVER), message)
        assertTrue(message.contains("unavailable", ignoreCase = true))
        // No raw HTTP codes, provider names, base URLs or error bodies leak to students.
        assertFalse(message.contains("http", ignoreCase = true))
        assertFalse(message.contains("503"))
        assertFalse(message.contains("openrouter", ignoreCase = true))
        assertFalse(message.contains("groq", ignoreCase = true))
        assertFalse(message.contains("://"))
    }

    @Test
    fun `exception text and base url never reach the final failure message`() = runBlocking {
        val config = AiProviderConfig(
            provider = AiProvider.CUSTOM_OPENAI,
            apiKey = "custom-key",
            customBaseUrl = "https://secret-provider.example/v1"
        )
        val attempts = buildAiTextAttempts(config)
        assertEquals(1, attempts.size)
        val result = tryAiTextAttempts<String>(attempts) { attempt ->
            throw java.io.IOException(
                "Unable to reach ${attempt.provider.displayName} (${attempt.baseUrl}): raw error body"
            )
        }
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertEquals(studentFacingAiFailureMessage(AiFailureKind.NETWORK), message)
        assertTrue(message.contains("internet", ignoreCase = true))
        assertFalse(message.contains("secret-provider"))
        assertFalse(message.contains("http", ignoreCase = true))
        assertFalse(message.contains("raw error body"))
    }

    @Test
    fun `http codes map to plain failure categories`() {
        assertEquals(AiFailureKind.AUTH, aiFailureKindForHttpCode(401))
        assertEquals(AiFailureKind.AUTH, aiFailureKindForHttpCode(403))
        assertEquals(AiFailureKind.RATE_LIMITED, aiFailureKindForHttpCode(408))
        assertEquals(AiFailureKind.RATE_LIMITED, aiFailureKindForHttpCode(429))
        assertEquals(AiFailureKind.SERVER, aiFailureKindForHttpCode(500))
        assertEquals(AiFailureKind.SERVER, aiFailureKindForHttpCode(503))
        assertEquals(AiFailureKind.REQUEST, aiFailureKindForHttpCode(400))
        assertEquals(AiFailureKind.REQUEST, aiFailureKindForHttpCode(404))
        assertEquals(AiFailureKind.UNKNOWN, aiFailureKindForHttpCode(302))
    }

    @Test
    fun `student facing failure messages are plain language for every kind`() {
        AiFailureKind.entries.forEach { kind ->
            val message = studentFacingAiFailureMessage(kind)
            assertTrue(message.isNotBlank())
            assertFalse(message.contains("http", ignoreCase = true))
            assertFalse(message.contains("://"))
            assertFalse(message.contains("openrouter", ignoreCase = true))
            assertFalse(message.contains("gemini", ignoreCase = true))
            assertFalse(message.contains("groq", ignoreCase = true))
            assertFalse(message.contains("key=", ignoreCase = true))
        }
        assertTrue(studentFacingAiFailureMessage(AiFailureKind.AUTH).contains("Settings"))
        assertTrue(studentFacingAiFailureMessage(AiFailureKind.NETWORK).contains("internet"))
        assertTrue(studentFacingAiFailureMessage(AiFailureKind.NETWORK).contains("I am offline", ignoreCase = true))
        assertTrue(studentFacingAiFailureMessage(AiFailureKind.RATE_LIMITED).contains("reached its limit", ignoreCase = true))
    }

    @Test
    fun `retryable http codes cover overload and quota only`() {
        assertTrue(isRetryableAiHttpCode(429))
        assertTrue(isRetryableAiHttpCode(500))
        assertTrue(isRetryableAiHttpCode(503))
        assertFalse(isRetryableAiHttpCode(400))
        assertFalse(isRetryableAiHttpCode(401))
        assertFalse(isRetryableAiHttpCode(403))
        assertFalse(isRetryableAiHttpCode(404))
    }
}
