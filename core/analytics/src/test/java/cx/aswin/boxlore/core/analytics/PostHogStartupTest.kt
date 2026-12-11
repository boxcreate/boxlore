package cx.aswin.boxlore.core.analytics

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * PostHog setup moved off the main thread (startup ANR). Calls made before it finishes must be
 * kept and replayed in order, not dropped.
 */
class PostHogStartupTest {
    @BeforeEach
    fun setUp() {
        PostHogStartup.resetForTest()
        DistinctIdMemory.resetForTest()
    }

    @AfterEach
    fun tearDown() {
        PostHogStartup.resetForTest()
        DistinctIdMemory.resetForTest()
    }

    @Test
    fun `calls before setup replay in order once ready`() {
        val calls = mutableListOf<String>()
        PostHogStartup.runWhenReady { calls += "register" }
        PostHogStartup.runWhenReady { calls += "capture" }
        assertTrue(calls.isEmpty())
        assertFalse(PostHogStartup.isReady)

        PostHogStartup.markReady()

        assertEquals(listOf("register", "capture"), calls)
        assertTrue(PostHogStartup.isReady)
    }

    @Test
    fun `calls after setup run immediately`() {
        PostHogStartup.markReady()
        val calls = mutableListOf<String>()
        PostHogStartup.runWhenReady { calls += "capture" }
        assertEquals(listOf("capture"), calls)
    }

    @Test
    fun `queue is bounded if setup never finishes`() {
        var replayed = 0
        repeat(PostHogStartup.MAX_PENDING + 25) { PostHogStartup.runWhenReady { replayed++ } }
        PostHogStartup.markReady()
        assertEquals(PostHogStartup.MAX_PENDING, replayed)
    }

    @Test
    fun `distinct id is blank before setup so callers use their fallback`() {
        assertEquals("", AnalyticsHelper.getDistinctId())
    }

    @Test
    fun `the last distinct id is known before setup, saved once ready and replaced by a reset`() = runBlocking {
        val store = MemoryStore()
        var live: String? = "first-id"
        DistinctIdMemory.postHogId = { live }
        DistinctIdMemory.install(store)
        assertNull(DistinctIdMemory.known(), "Never set up: no id")
        assertNull(DistinctIdMemory.await(timeoutMs = 10), "Waiting gives up when setup doesn't finish")

        PostHogStartup.markReady()
        assertEquals("first-id", store.id)
        assertEquals("first-id", DistinctIdMemory.known())

        // A later launch: PostHog not set up yet, so the kept id answers, and waiting returns it at once.
        PostHogStartup.resetForTest()
        live = null
        assertEquals("first-id", DistinctIdMemory.known())
        assertEquals("first-id", DistinctIdMemory.await(timeoutMs = 10))

        PostHogStartup.markReady()
        live = "after-reset"
        val restore = AnalyticsHelper.installRecordingSink(mutableListOf())
        try {
            AnalyticsHelper.resetIdentity()
        } finally {
            restore()
        }
        assertEquals("after-reset", store.id, "A reset keeps the new id at once")
        assertEquals("after-reset", DistinctIdMemory.known())
    }

    @Test
    fun `waiting for a distinct id returns once setup finishes`() = runBlocking {
        val store = MemoryStore()
        DistinctIdMemory.postHogId = { "fresh-id" }
        DistinctIdMemory.install(store)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { DistinctIdMemory.await(timeoutMs = 5_000) }
        assertFalse(waiting.isCompleted, "No id yet: it waits for setup")
        PostHogStartup.markReady()
        assertEquals("fresh-id", waiting.await())
        assertEquals("fresh-id", store.id)
    }

    @Test
    fun `failed setup gives no distinct id without waiting`() = runBlocking {
        DistinctIdMemory.install(MemoryStore())
        PostHogStartup.finishSetup(setup = { error("setup failed") }, onFailure = {})
        assertNull(DistinctIdMemory.await(timeoutMs = 60_000))
    }

    private class MemoryStore : DistinctIdMemory.Store {
        var id: String? = null

        override fun load() = id

        override fun save(id: String) {
            this.id = id
        }
    }

    @Test
    fun `successful setup replays queued calls and marks ready`() {
        val calls = mutableListOf<String>()
        PostHogStartup.runWhenReady { calls += "register" }
        PostHogStartup.finishSetup(setup = { calls += "setup" }, onFailure = {})
        assertEquals(listOf("setup", "register"), calls)
        assertTrue(PostHogStartup.isReady)
        assertFalse(PostHogStartup.hasFailed)
    }

    @Test
    fun `failed setup never counts as ready, drops the queue and ignores later calls`() {
        val calls = mutableListOf<String>()
        var failure: Throwable? = null
        PostHogStartup.runWhenReady { calls += "queued" }
        // An Error, not just an Exception: a missing class at setup must not leave calls waiting forever.
        PostHogStartup.finishSetup(setup = { throw LinkageError("no PostHog") }, onFailure = { failure = it })
        assertFalse(PostHogStartup.isReady)
        assertTrue(PostHogStartup.hasFailed)
        assertTrue(failure is LinkageError)
        PostHogStartup.runWhenReady { calls += "later" }
        assertTrue(calls.isEmpty(), "Got $calls")
    }

    @Test
    fun `a set-once capture reports sent only once PostHog has taken it`() {
        var sent = false
        AnalyticsEmit.personSetOnce(mapOf("install_channel" to "not_play")) { sent = true }
        assertFalse(sent)

        PostHogStartup.markReady()

        assertTrue(sent)
    }

    @Test
    fun `a set-once capture never reports sent when the queue drops it or setup fails`() {
        var sent = 0
        AnalyticsEmit.personSetOnce(mapOf("install_channel" to "not_play")) { sent++ }
        repeat(PostHogStartup.MAX_PENDING) { PostHogStartup.runWhenReady {} }
        PostHogStartup.markReady()
        assertEquals(0, sent)

        PostHogStartup.resetForTest()
        AnalyticsEmit.personSetOnce(mapOf("install_channel" to "not_play")) { sent++ }
        PostHogStartup.finishSetup(setup = { error("setup failed") }, onFailure = {})
        assertEquals(0, sent)
    }
}
