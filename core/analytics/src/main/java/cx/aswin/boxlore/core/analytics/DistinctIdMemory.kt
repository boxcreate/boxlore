package cx.aswin.boxlore.core.analytics

import android.content.Context
import com.posthog.PostHog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * This install's PostHog distinct id for code outside this module, which never reads PostHog
 * itself. `AnalyticsHelper.getDistinctId` is empty until PostHog finishes setting up, so the last
 * id is kept in this module's preferences ([remember]) and refreshed once PostHog is set up and
 * after `AnalyticsHelper.resetIdentity`. It is only read on the phone.
 */
object DistinctIdMemory {
    /** Where the id is kept. */
    internal interface Store {
        fun load(): String?

        fun save(id: String)
    }

    @Volatile
    private var store: Store? = null

    /** Test hook: PostHog's current id; read only once setup has finished. */
    @Volatile
    internal var postHogId: () -> String? = { PostHog.distinctId() }

    /** Keeps the id in this module's preferences, saving PostHog's once setup finishes. `:app` calls it once at startup. */
    fun remember(context: Context) = install(AnalyticsLocalState.distinctIdStore(context))

    internal fun install(store: Store) {
        this.store = store
        PostHogStartup.runWhenReady(::refresh)
    }

    /** PostHog's id once it is set up, else the last one kept; null when this install never had one. */
    fun known(): String? {
        if (PostHogStartup.isReady) {
            postHogId()?.takeIf(String::isNotBlank)?.let { return it }
        }
        return store?.load()?.takeIf(String::isNotBlank)
    }

    /** [known], waiting up to [timeoutMs] for PostHog to finish setting up when no id is known yet. */
    suspend fun await(timeoutMs: Long): String? {
        known()?.let { return it }
        if (PostHogStartup.hasFailed) return null
        val ready = CompletableDeferred<Unit>()
        PostHogStartup.runWhenReady { ready.complete(Unit) }
        withTimeoutOrNull(timeoutMs) { ready.await() } ?: return known()
        // Queued calls replay before PostHog counts as ready; the [install] refresh replays first.
        return known() ?: postHogId()?.takeIf(String::isNotBlank)
    }

    /** Saves PostHog's current id. Runs only once setup has finished (queued calls replay before PostHog counts as ready). */
    internal fun refresh() {
        val id = postHogId()?.takeIf(String::isNotBlank) ?: return
        val current = store ?: return
        if (current.load() != id) current.save(id)
    }

    /** `AnalyticsHelper.resetIdentity`'s PostHog step: a new id, kept at once. */
    internal fun resetPostHog() {
        PostHog.reset()
        refresh()
    }

    /** Test hook: no store, PostHog's id. */
    internal fun resetForTest() {
        store = null
        postHogId = { PostHog.distinctId() }
    }
}
