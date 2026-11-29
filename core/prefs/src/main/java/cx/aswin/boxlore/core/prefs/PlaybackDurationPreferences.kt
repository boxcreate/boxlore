package cx.aswin.boxlore.core.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The app's playback lengths: Skip beginning and ending, the skip back and forward steps, and Rewind
 * on resume, each kept within [PlaybackSkipBounds]. Shares the repository's one DataStore.
 */
internal class PlaybackDurationPreferences(private val store: DataStore<Preferences>) {
    val skipBeginningMs: Flow<Long> = stream(Keys.SKIP_BEGINNING_MS, PlaybackSkipBounds.DEFAULT_SKIP_BEGINNING_MS, PlaybackSkipBounds::sanitizeTrim)
    val skipEndingMs: Flow<Long> = stream(Keys.SKIP_ENDING_MS, PlaybackSkipBounds.DEFAULT_SKIP_ENDING_MS, PlaybackSkipBounds::sanitizeTrim)
    val seekBackwardMs: Flow<Long> = stream(Keys.SEEK_BACKWARD_MS, PlaybackSkipBounds.DEFAULT_SEEK_BACKWARD_MS, PlaybackSkipBounds::sanitizeSeekBackward)
    val seekForwardMs: Flow<Long> = stream(Keys.SEEK_FORWARD_MS, PlaybackSkipBounds.DEFAULT_SEEK_FORWARD_MS, PlaybackSkipBounds::sanitizeSeekForward)

    /** The most a resume steps back, in 5-second steps; 0 is off. 30 seconds by default. */
    val rewindOnResumeMs: Flow<Long> = stream(Keys.REWIND_ON_RESUME_MS, PlaybackSkipBounds.DEFAULT_REWIND_ON_RESUME_MS, PlaybackSkipBounds::sanitizeRewindOnResume)

    suspend fun setSkipBeginningMs(valueMs: Long) = set(Keys.SKIP_BEGINNING_MS, PlaybackSkipBounds.sanitizeTrim(valueMs))
    suspend fun setSkipEndingMs(valueMs: Long) = set(Keys.SKIP_ENDING_MS, PlaybackSkipBounds.sanitizeTrim(valueMs))
    suspend fun setSeekBackwardMs(valueMs: Long) = set(Keys.SEEK_BACKWARD_MS, PlaybackSkipBounds.sanitizeSeekBackward(valueMs))
    suspend fun setSeekForwardMs(valueMs: Long) = set(Keys.SEEK_FORWARD_MS, PlaybackSkipBounds.sanitizeSeekForward(valueMs))
    suspend fun setRewindOnResumeMs(valueMs: Long) = set(Keys.REWIND_ON_RESUME_MS, PlaybackSkipBounds.sanitizeRewindOnResume(valueMs))

    private fun stream(key: Preferences.Key<Long>, defaultValue: Long, sanitize: (Long) -> Long): Flow<Long> = store.data
        .map { preferences -> sanitize(preferences[key] ?: defaultValue) }
        .catch { exception ->
            if (exception is IOException) emit(defaultValue) else throw exception
        }.distinctUntilChanged()

    private suspend fun set(key: Preferences.Key<Long>, valueMs: Long) {
        store.edit { preferences -> preferences[key] = valueMs }
    }
}
