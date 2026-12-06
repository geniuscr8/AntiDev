package ai.antigem.data.ai

import android.content.Context
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsageStoreTest {

    // Mirrors UsageStore.PREFS (private); cleared before every test.
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun store(date: String = "2026-12-06") = UsageStore(context) { date }

    @Before
    fun setUp() {
        context.getSharedPreferences("antigem_usage_store", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `record accumulates requests chars and providers`() {
        val store = store()
        store.record("claude", promptChars = 100, replyChars = 40)
        store.record("claude", promptChars = 50, replyChars = 10)
        store.record("codex", promptChars = 8, replyChars = 0)

        val today = store.today()
        assertEquals("2026-12-06", today.date)
        assertEquals(3, today.requests)
        assertEquals(158, today.promptChars)
        assertEquals(50, today.replyChars)
        assertEquals(52, today.estimatedTokens)
        assertEquals(mapOf("claude" to 2, "codex" to 1), today.byProvider)
    }

    @Test
    fun `blank provider and negative chars are normalised`() {
        val store = store()
        store.record("", promptChars = -5, replyChars = -1)

        val today = store.today()
        assertEquals(1, today.requests)
        assertEquals(0, today.promptChars)
        assertEquals(0, today.replyChars)
        assertEquals(mapOf("unknown" to 1), today.byProvider)
    }

    @Test
    fun `daily cap is reached only at the configured limit`() {
        val store = store()
        assertEquals(0, store.dailyRequestCap)
        store.record("claude", 1, 0)
        assertFalse(store.isCapReached())

        store.dailyRequestCap = 2
        assertFalse(store.isCapReached())
        store.record("claude", 1, 0)
        assertTrue(store.isCapReached())
    }

    @Test
    fun `resetToday clears only today`() {
        val today = store("2026-12-06")
        val yesterday = store("2026-12-05")
        today.record("claude", 10, 0)
        yesterday.record("claude", 10, 0)

        today.resetToday()

        assertEquals(0, today.today().requests)
        assertEquals(1, yesterday.today().requests)
    }

    private fun december(day: Int) = "2026-12-" + day.toString().padStart(2, '0')

    @Test
    fun `history is pruned to fourteen days`() {
        for (day in 1..15) {
            store(december(day)).record("claude", 1, 0)
        }

        val history = store(december(15)).history()
        assertEquals(14, history.size)
        assertEquals((2..15).map { december(it) }, history.map { it.date })
    }

    @Test
    fun `fallback router blocks execute when the daily cap is reached`() = runTest {
        val store = store()
        store.dailyRequestCap = 1
        store.record("claude", 1, 0)
        val router = FallbackRouter(store)

        assertTrue(router.isCapReached())

        val calls = mutableListOf<String>()
        var thrown: NonRetryableProviderException? = null
        try {
            router.execute(FallbackRouter.defaultsFor(FallbackRouter.KIND_OPENAI)) { c ->
                calls += c.providerId
                "unreachable"
            }
        } catch (e: NonRetryableProviderException) {
            thrown = e
        }

        assertTrue(thrown != null)
        assertEquals(emptyList<String>(), calls)
    }
}
