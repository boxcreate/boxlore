package cx.aswin.boxlore.core.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Settings and remembered steps of Home's tidy-up of unfinished episodes. [markOldEpisodesPlayedStream]
 * is the listener's setting (Settings › Playback, in file backups); the rest is what this device
 * remembers about the card, the list and the one-time question.
 */
interface UnfinishedTidyUpSettings {
    /** Whether started episodes are marked played after 30 days without a listen. Off by default. */
    val markOldEpisodesPlayedStream: Flow<Boolean>

    suspend fun setMarkOldEpisodesPlayed(enabled: Boolean)

    /** Until when (epoch ms) the Home card stays hidden; 0 when it isn't. */
    val cardHiddenUntilStream: Flow<Long>

    suspend fun hideCardUntil(untilMs: Long)

    /** How many rows the listener has swiped in the list; the swipe hint shows until a few. */
    val swipeCountStream: Flow<Int>

    suspend fun countSwipe()

    /** Whether the automatic clean-up question was asked; it is asked once ever. */
    val questionAskedStream: Flow<Boolean>

    /** Records that the automatic clean-up question was asked. True only the first time: it is asked once ever. */
    suspend fun claimQuestion(): Boolean

    /**
     * Records a run of the automatic clean-up at [nowMs] when [isDue] says the last run (0: never)
     * allows one; checked and recorded in one edit, so two Home starts can't both run it.
     */
    suspend fun claimAutoCleanupRun(nowMs: Long, isDue: (lastRunMs: Long) -> Boolean): Boolean

    /**
     * Episodes whose automatic clean-up the listener undid, each with its last play (epoch ms) when
     * put back: the clean-up leaves them alone until they are played again. At most [MAX_KEPT_EPISODES].
     */
    val autoCleanupKeptStream: Flow<Map<String, Long>>

    /** Adds [episodes] (episode ID → last play) to [autoCleanupKeptStream], dropping the oldest past the cap. */
    suspend fun keepFromAutoCleanup(episodes: Map<String, Long>)

    /** Removes [episodeIds] from [autoCleanupKeptStream] (played again, finished or gone). */
    suspend fun forgetKeptFromAutoCleanup(episodeIds: Set<String>)

    companion object {
        /** How many undone episodes the automatic clean-up remembers. */
        const val MAX_KEPT_EPISODES = 200
    }
}

/** [UnfinishedTidyUpSettings] in the `user_preferences` DataStore. */
class UnfinishedTidyUpPreferences internal constructor(private val dataStore: DataStore<Preferences>) : UnfinishedTidyUpSettings {
    private val preferences: Flow<Preferences> =
        dataStore.data.catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }

    override val markOldEpisodesPlayedStream: Flow<Boolean> = preferences.map { it[Keys.MARK_OLD_EPISODES_PLAYED] ?: false }.distinctUntilChanged()

    override suspend fun setMarkOldEpisodesPlayed(enabled: Boolean) {
        dataStore.edit { it[Keys.MARK_OLD_EPISODES_PLAYED] = enabled }
    }

    override val cardHiddenUntilStream: Flow<Long> = preferences.map { it[Keys.CARD_HIDDEN_UNTIL] ?: 0L }.distinctUntilChanged()

    override suspend fun hideCardUntil(untilMs: Long) {
        dataStore.edit { it[Keys.CARD_HIDDEN_UNTIL] = untilMs }
    }

    override val swipeCountStream: Flow<Int> = preferences.map { it[Keys.SWIPE_COUNT] ?: 0 }.distinctUntilChanged()

    override suspend fun countSwipe() {
        dataStore.edit { it[Keys.SWIPE_COUNT] = ((it[Keys.SWIPE_COUNT] ?: 0) + 1).coerceAtMost(MAX_SWIPES_COUNTED) }
    }

    override val questionAskedStream: Flow<Boolean> = preferences.map { it[Keys.QUESTION_ASKED] == true }.distinctUntilChanged()

    override suspend fun claimQuestion(): Boolean {
        var claimed = false
        dataStore.edit { prefs ->
            claimed = prefs[Keys.QUESTION_ASKED] != true
            prefs[Keys.QUESTION_ASKED] = true
        }
        return claimed
    }

    override suspend fun claimAutoCleanupRun(nowMs: Long, isDue: (lastRunMs: Long) -> Boolean): Boolean {
        var claimed = false
        dataStore.edit { prefs ->
            claimed = isDue(prefs[Keys.AUTO_CLEANUP_LAST_RUN] ?: 0L)
            if (claimed) prefs[Keys.AUTO_CLEANUP_LAST_RUN] = nowMs
        }
        return claimed
    }

    override val autoCleanupKeptStream: Flow<Map<String, Long>> =
        preferences.map { decodeKept(it[Keys.AUTO_CLEANUP_KEPT].orEmpty()) }.distinctUntilChanged()

    override suspend fun keepFromAutoCleanup(episodes: Map<String, Long>) {
        if (episodes.isEmpty()) return
        dataStore.edit { prefs ->
            val merged = decodeKept(prefs[Keys.AUTO_CLEANUP_KEPT].orEmpty()) + episodes
            val capped = merged.entries.sortedByDescending { it.value }.take(UnfinishedTidyUpSettings.MAX_KEPT_EPISODES)
            prefs[Keys.AUTO_CLEANUP_KEPT] = capped.mapTo(HashSet()) { "${it.value}$KEPT_SEPARATOR${it.key}" }
        }
    }

    override suspend fun forgetKeptFromAutoCleanup(episodeIds: Set<String>) {
        if (episodeIds.isEmpty()) return
        dataStore.edit { prefs ->
            val kept = decodeKept(prefs[Keys.AUTO_CLEANUP_KEPT].orEmpty())
            if (kept.keys.none { it in episodeIds }) return@edit
            prefs[Keys.AUTO_CLEANUP_KEPT] = (kept - episodeIds).mapTo(HashSet()) { "${it.value}$KEPT_SEPARATOR${it.key}" }
        }
    }

    /** Entries are "lastPlayedAt|episodeId", so an ID may hold any character. */
    private fun decodeKept(entries: Set<String>): Map<String, Long> = entries.mapNotNull { entry ->
        val at = entry.substringBefore(KEPT_SEPARATOR, "").toLongOrNull() ?: return@mapNotNull null
        entry.substringAfter(KEPT_SEPARATOR).takeIf { it.isNotEmpty() }?.let { it to at }
    }.toMap()

    private object Keys {
        val MARK_OLD_EPISODES_PLAYED = booleanPreferencesKey("mark_old_episodes_played")
        val CARD_HIDDEN_UNTIL = longPreferencesKey("unfinished_card_hidden_until")
        val SWIPE_COUNT = intPreferencesKey("unfinished_list_swipe_count")
        val QUESTION_ASKED = booleanPreferencesKey("unfinished_auto_cleanup_asked")
        val AUTO_CLEANUP_LAST_RUN = longPreferencesKey("unfinished_auto_cleanup_last_run")
        val AUTO_CLEANUP_KEPT = stringSetPreferencesKey("unfinished_auto_cleanup_kept")
    }

    private companion object {
        /** Nothing reads past a handful of swipes; the count stops growing there. */
        const val MAX_SWIPES_COUNTED = 100
        const val KEPT_SEPARATOR = '|'
    }
}
