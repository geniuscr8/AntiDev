package ai.antigem.data.ai

import kotlinx.coroutines.CancellationException

/** Outcome of trying one provider in a fallback chain. */
data class ProviderAttempt(
    val providerId: String,
    val model: String,
    val error: String? = null
)

/** Result of running a request through [FallbackRouter]. */
data class RouterResult<T>(
    val value: T,
    val providerId: String,
    val attempts: List<ProviderAttempt>
)

/** Transient failure (e.g. HTTP 429 or 5xx) that may trigger fallback to the next free provider. */
class RetryableProviderException(message: String, val statusCode: Int = 0) : Exception(message)

/** Auth/configuration failure (e.g. HTTP 401/403) that must stop immediately without falling back. */
class NonRetryableProviderException(message: String, val statusCode: Int = 0) : Exception(message)

/** Candidate endpoint in a fallback chain. */
data class FallbackCandidate(
    val providerId: String,
    val displayName: String,
    val model: String,
    val baseUrl: String,
    val needsKey: Boolean = false
)

/**
 * Resilience router with per-provider circuit breakers and optional daily request cap enforcement.
 *
 * - HTTP 429 puts the provider on immediate 60s cooldown.
 * - 3 consecutive transient failures also trigger a 60s cooldown.
 * - [NonRetryableProviderException] (e.g. 401) stops immediately without trying fallbacks.
 */
class FallbackRouter(
    private val usageStore: UsageStore? = null,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val cooldownMillis: Long = DEFAULT_COOLDOWN_MS
) {
    private data class Breaker(var failures: Int = 0, var skipUntil: Long = 0L)

    private val breakers = mutableMapOf<String, Breaker>()

    fun isCoolingDown(providerId: String): Boolean {
        val b = breakers[providerId] ?: return false
        return now() < b.skipUntil
    }

    fun reset(providerId: String? = null) {
        if (providerId == null) breakers.clear() else breakers.remove(providerId)
    }

    suspend fun <T> execute(
        candidates: List<FallbackCandidate>,
        onStatus: ((String) -> Unit)? = null,
        call: suspend (FallbackCandidate) -> T
    ): RouterResult<T> {
        require(candidates.isNotEmpty()) { "At least one provider candidate is required." }
        if (usageStore?.isCapReached() == true) {
            throw NonRetryableProviderException("Daily request cap reached (${usageStore.dailyRequestCap}).")
        }

        val attempts = mutableListOf<ProviderAttempt>()
        var lastError: Exception? = null

        for ((index, candidate) in candidates.withIndex()) {
            if (isCoolingDown(candidate.providerId)) {
                attempts.add(ProviderAttempt(candidate.providerId, candidate.model, "skipped: cooling down"))
                continue
            }
            if (index > 0) {
                onStatus?.invoke("Fallback: trying ${candidate.displayName} (${candidate.model})")
            }

            try {
                val result = call(candidate)
                breakers.remove(candidate.providerId)
                attempts.add(ProviderAttempt(candidate.providerId, candidate.model, null))
                return RouterResult(result, candidate.providerId, attempts)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: NonRetryableProviderException) {
                attempts.add(ProviderAttempt(candidate.providerId, candidate.model, e.message))
                throw e
            } catch (e: RetryableProviderException) {
                recordFailure(candidate.providerId, immediateCooldown = e.statusCode == 429)
                attempts.add(ProviderAttempt(candidate.providerId, candidate.model, e.message))
                lastError = e
            } catch (e: Exception) {
                recordFailure(candidate.providerId, immediateCooldown = false)
                attempts.add(ProviderAttempt(candidate.providerId, candidate.model, e.message))
                lastError = e
            }
        }

        throw lastError ?: IllegalStateException("All providers are currently cooling down.")
    }

    private fun recordFailure(providerId: String, immediateCooldown: Boolean) {
        val b = breakers.getOrPut(providerId) { Breaker() }
        b.failures += 1
        if (immediateCooldown || b.failures >= FAILURE_THRESHOLD) {
            b.skipUntil = now() + cooldownMillis
            b.failures = 0
        }
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 60_000L
        private const val FAILURE_THRESHOLD = 3

        val FREE_DEFAULTS: List<FallbackCandidate> = listOf(
            FallbackCandidate(
                providerId = "kilo",
                displayName = "Kilo Gateway (free)",
                model = "kilo-auto/free",
                baseUrl = "https://ai-gateway.kilo.ai/api/v1",
                needsKey = false
            ),
            FallbackCandidate(
                providerId = "pollinations",
                displayName = "Pollinations (free)",
                model = "openai-fast",
                baseUrl = "https://text.pollinations.ai/openai",
                needsKey = false
            )
        )
    }
}
