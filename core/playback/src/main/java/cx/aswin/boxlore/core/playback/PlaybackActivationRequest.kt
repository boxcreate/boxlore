package cx.aswin.boxlore.core.playback

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** One-shot positions chosen by a transport request, including an intentional zero start. */
internal object PlaybackActivationRequest {
    /**
     * [resumesSavedProgress]: the position is where the listener left off (saved progress), not one
     * they picked, so rewind on resume applies ([ResumeRewindPolicy]).
     */
    data class Position(val positionMs: Long, val applyIntroTrim: Boolean, val resumesSavedProgress: Boolean = false)

    private data class Request(val episodeId: String, val position: Position)

    private val pending = AtomicReference<Request?>()
    private val sessionGeneration = AtomicLong()
    val generation: Long get() = sessionGeneration.get()

    fun set(episodeId: String, positionMs: Long, applyIntroTrim: Boolean = false, resumesSavedProgress: Boolean = false) {
        pending.set(Request(episodeId, Position(positionMs.coerceAtLeast(0L), applyIntroTrim, resumesSavedProgress)))
        sessionGeneration.incrementAndGet()
    }

    fun consume(episodeId: String?): Position? {
        while (true) {
            val request = pending.get() ?: return null
            // Any activation consumes the request; a different item invalidates its position.
            if (pending.compareAndSet(request, null)) {
                return request.position.takeIf { request.episodeId == episodeId }
            }
        }
    }

    fun clear() {
        pending.set(null)
        sessionGeneration.incrementAndGet()
    }
}
