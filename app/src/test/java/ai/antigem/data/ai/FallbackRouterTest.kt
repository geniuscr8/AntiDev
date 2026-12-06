package ai.antigem.data.ai

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackRouterTest {

    private fun candidate(id: String, model: String = "$id-model") = FallbackCandidate(
        providerId = id,
        displayName = "$id (test)",
        model = model,
        baseUrl = "https://$id.example/v1",
        needsKey = false
    )

    @Test
    fun `returns first success without trying later providers`() = runTest {
        val calls = mutableListOf<String>()
        val router = FallbackRouter(now = { 1_000L })

        val result = router.execute(listOf(candidate("a"), candidate("b"))) { c ->
            calls += c.providerId
            "ok"
        }

        assertEquals("ok", result.value)
        assertEquals("a", result.providerId)
        assertEquals(listOf("a"), calls)
        assertEquals(1, result.attempts.size)
        assertEquals("a", result.attempts[0].providerId)
        assertEquals("a-model", result.attempts[0].model)
        assertNull(result.attempts[0].error)
    }

    @Test
    fun `falls back on retryable provider exception`() = runTest {
        val calls = mutableListOf<String>()
        val router = FallbackRouter(now = { 1_000L })

        val result = router.execute(listOf(candidate("a"), candidate("b"))) { c ->
            calls += c.providerId
            if (c.providerId == "a") throw RetryableProviderException("rate limited", 429)
            "second"
        }

        assertEquals("second", result.value)
        assertEquals("b", result.providerId)
        assertEquals(listOf("a", "b"), calls)
        assertEquals(2, result.attempts.size)
        assertEquals("a", result.attempts[0].providerId)
        assertEquals("rate limited", result.attempts[0].error)
        assertEquals("b", result.attempts[1].providerId)
        assertNull(result.attempts[1].error)
    }

    @Test
    fun `stops immediately on non retryable provider exception`() = runTest {
        val calls = mutableListOf<String>()
        val router = FallbackRouter(now = { 1_000L })

        var thrown: NonRetryableProviderException? = null
        try {
            router.execute<String>(listOf(candidate("a"), candidate("b"))) { c ->
                calls += c.providerId
                throw NonRetryableProviderException("unauthorized", 401)
            }
        } catch (e: NonRetryableProviderException) {
            thrown = e
        }

        assertTrue(thrown != null)
        assertEquals("unauthorized", thrown?.message)
        assertEquals(401, thrown?.statusCode)
        assertEquals(listOf("a"), calls)
    }

    @Test
    fun `records every attempt across multiple failures`() = runTest {
        val calls = mutableListOf<String>()
        val router = FallbackRouter(now = { 1_000L })

        val result = router.execute(listOf(candidate("a"), candidate("b"), candidate("c"))) { c ->
            calls += c.providerId
            when (c.providerId) {
                "a" -> throw RetryableProviderException("rate limited", 429)
                "b" -> error("backend blew up")
                else -> "ok"
            }
        }

        assertEquals("ok", result.value)
        assertEquals("c", result.providerId)
        assertEquals(listOf("a", "b", "c"), calls)
        assertEquals(3, result.attempts.size)
        assertEquals(listOf("a", "b", "c"), result.attempts.map { it.providerId })
        assertEquals(listOf("rate limited", "backend blew up", null), result.attempts.map { it.error })
    }

    @Test
    fun `rethrows the last failure when every provider fails`() = runTest {
        val calls = mutableListOf<String>()
        val router = FallbackRouter(now = { 1_000L })

        var thrown: Exception? = null
        try {
            router.execute<String>(listOf(candidate("a"), candidate("b"))) { c ->
                calls += c.providerId
                throw RetryableProviderException("${c.providerId} failed", 503)
            }
        } catch (e: Exception) {
            thrown = e
        }

        assertTrue(thrown is RetryableProviderException)
        assertEquals("b failed", thrown?.message)
        assertEquals(listOf("a", "b"), calls)
    }

    @Test
    fun `free defaults are tagged with their protocol kind`() {
        assertTrue(FallbackRouter.FREE_DEFAULTS.isNotEmpty())
        assertTrue(FallbackRouter.FREE_DEFAULTS.all { it.kind == FallbackRouter.KIND_OPENAI })
        assertEquals(FallbackRouter.FREE_DEFAULTS, FallbackRouter.defaultsFor(FallbackRouter.KIND_OPENAI))

        val anthropic = FallbackRouter.defaultsFor(FallbackRouter.KIND_ANTHROPIC)
        assertTrue(anthropic.isNotEmpty())
        assertTrue(anthropic.all { it.kind == FallbackRouter.KIND_ANTHROPIC })
        // Anthropic callers post to {baseUrl}/messages, so the bases carry the /v1 prefix.
        assertEquals(
            listOf("https://ai-gateway.kilo.ai/api/v1", "https://gen.pollinations.ai/v1"),
            anthropic.map { it.baseUrl }
        )
    }

    @Test
    fun `unknown protocol kind is rejected`() {
        var thrown: IllegalArgumentException? = null
        try {
            FallbackRouter.defaultsFor("bogus")
        } catch (e: IllegalArgumentException) {
            thrown = e
        }
        assertTrue(thrown != null)
    }

    @Test
    fun `mixed protocol candidates are rejected before any call`() = runTest {
        val calls = mutableListOf<String>()
        val router = FallbackRouter(now = { 1_000L })

        var thrown: IllegalArgumentException? = null
        try {
            router.execute(
                listOf(
                    candidate("a").copy(kind = FallbackRouter.KIND_OPENAI),
                    candidate("b").copy(kind = FallbackRouter.KIND_ANTHROPIC)
                )
            ) { c ->
                calls += c.providerId
                "unreachable"
            }
        } catch (e: IllegalArgumentException) {
            thrown = e
        }

        assertTrue(thrown != null)
        assertEquals(emptyList<String>(), calls)
    }
}
