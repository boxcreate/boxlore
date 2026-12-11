package cx.aswin.boxlore.feature.home.logic

import cx.aswin.boxlore.core.catalog.homesection.HomeSectionAnswer
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.feature.home.HomeSectionSource
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where Home's section answers come from: the stored answer, then the server. */
internal interface HomeSectionPort {
    /** The stored answer for [key] that still holds at [nowMs], or null when a request is due. */
    suspend fun local(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer?

    /** Asks the server for [key]'s section (after the stored answer) and stores what comes back. */
    suspend fun fetch(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer
}

/** What Home's time-of-day section draws right now. */
internal sealed interface HomeSectionDisplay {
    /** Waiting for the first answer: the built-in header over skeleton rows. */
    data object Pending : HomeSectionDisplay

    /** The server's section. */
    data class Server(val answer: HomeSectionAnswer.Section) : HomeSectionDisplay

    /** The built-in section, and why ([HomeSectionSource]). */
    data class BuiltIn(val source: HomeSectionSource) : HomeSectionDisplay
}

/**
 * When Home asks boxlore's server for its time-of-day section, and what it draws meanwhile
 * ([display]). The ViewModel owns it, so rotation, resizing and folding never ask again.
 *
 * Requests happen only on these triggers, and only when the stored answer no longer holds:
 * - **Home load** ([onKey] with the first key; a new ViewModel, so a cold start or process death).
 *   The built-in header draws over skeleton rows while the server is asked. An answer within
 *   [LOAD_WAIT_MS] draws on this load; a later one is stored and drawn at the next Home load, or at
 *   the next change of the app's own time of day while it still holds. Never mid-view, and never
 *   at ON_START alone.
 * - **ON_START** ([onStart]). While a server section still applies (before its `endsAt`) it keeps
 *   drawing while the server is asked again; a new answer swaps header and rows in one emission, a
 *   304 keeps them, a failure draws the built-in section. After `endsAt` it starts over like a Home
 *   load. While the built-in section shows, the answer is only stored.
 * - **A timer** while Home is started, at the held answer's time plus up to [MAX_JITTER_MS]: a
 *   section's or `use_built_in`'s expiry, or the end of a refusal or a failure's backoff. The
 *   current section, server or built-in, keeps drawing until the answer, then header and rows
 *   change in one emission (a failure draws the built-in section).
 * - **The app's own daypart change** ([onDaypartChanged]) while the built-in section shows: a stored
 *   answer that still holds draws; with none, the server is asked as at a Home load (built-in rows
 *   reload then anyway), and a request already on its way draws its answer when it comes. With the
 *   default schedule an answer ends exactly at these edges, so this is when a phone that fell back
 *   to the built-in section takes the server's section again. Nothing happens while a server
 *   section shows: its own times drive it.
 * - **A key change** ([onKey]: time zone, the phone's UTC offset, region, languages). A stored
 *   answer for the new key draws at once; otherwise the current section keeps drawing until the
 *   answer (built-in on failure), or, while the built-in section shows, the answer is stored.
 *
 * A stored answer that holds (a section, `use_built_in`, a refusal or a failure's backoff) draws
 * with no request. Nothing is asked per playback tick or at app start while an answer holds.
 */
@Suppress("TooManyFunctions") // One small handler per trigger.
internal class HomeSectionController(
    private val scope: CoroutineScope,
    private val port: HomeSectionPort,
    private val nowMs: () -> Long,
    private val jitterMs: () -> Long = { Random.nextLong(0L, MAX_JITTER_MS + 1) },
) {
    private val _display = MutableStateFlow<HomeSectionDisplay>(HomeSectionDisplay.Pending)
    val display: StateFlow<HomeSectionDisplay> = _display.asStateFlow()

    private val events = Channel<Event>(Channel.UNLIMITED)
    private var key: HomeSectionKey? = null
    private var started = false
    private var inFlight: Fetch? = null
    private var generation = 0
    private var timer: Job? = null

    /** The latest answer for [key], stored or fetched; the timer asks again when it stops holding. */
    private var held: HomeSectionAnswer? = null

    init {
        scope.launch { for (event in events) handle(event) }
    }

    /** The current key; null while the section is off (or the switch is), which stops everything. */
    fun onKey(key: HomeSectionKey?) {
        events.trySend(Event.Key(key))
    }

    fun onStart() {
        events.trySend(Event.Start)
    }

    fun onStop() {
        events.trySend(Event.Stop)
    }

    /** The app's own time of day changed: while the built-in section shows, the server's section may draw now. */
    fun onDaypartChanged() {
        events.trySend(Event.Daypart)
    }

    private sealed interface Event {
        data class Key(val key: HomeSectionKey?) : Event

        data object Start : Event

        data object Stop : Event

        data object Daypart : Event

        data object Timer : Event

        data class Done(val generation: Int, val answer: HomeSectionAnswer) : Event

        data class Waited(val generation: Int) : Event
    }

    private enum class Trigger { LOAD, START, TIMER, KEY, DAYPART }

    /** How a request's answer is used: drawn if it comes in time, drawn when it comes, or only stored. */
    private enum class Mode { WAIT, KEEP, STORE }

    private class Fetch(val generation: Int, var mode: Mode, val job: Job) {
        var waited = false
    }

    private suspend fun handle(event: Event) {
        when (event) {
            is Event.Key -> onKeyEvent(event.key)
            Event.Start -> {
                started = true
                resolve(Trigger.START)
            }
            Event.Stop -> {
                started = false
                timer?.cancel()
            }
            Event.Daypart -> if (_display.value is HomeSectionDisplay.BuiltIn) resolve(Trigger.DAYPART)
            Event.Timer -> resolve(Trigger.TIMER)
            is Event.Done -> onDone(event)
            is Event.Waited -> onWaited(event.generation)
        }
    }

    private suspend fun onKeyEvent(next: HomeSectionKey?) {
        val previous = key
        key = next
        if (previous != next) held = null
        when {
            next == null -> {
                cancelFetch()
                timer?.cancel()
                _display.value = HomeSectionDisplay.Pending
            }
            previous == null -> resolve(Trigger.LOAD)
            previous != next -> {
                cancelFetch()
                resolve(Trigger.KEY)
            }
        }
    }

    private suspend fun resolve(trigger: Trigger) {
        val key = key ?: return
        val now = nowMs()
        val stored = localOrNull(key, now)
        if (stored != null) {
            held = stored
            // While the built-in section shows, a stored answer draws only at a Home load, a daypart
            // change or the timer, never at ON_START alone.
            if (!(trigger == Trigger.START && _display.value is HomeSectionDisplay.BuiltIn)) {
                cancelFetch()
                show(stored)
            }
            armTimer()
            return
        }
        inFlight?.let { fetch ->
            // A daypart change while the built-in section shows: an answer already on its way draws
            // when it comes, instead of only being stored.
            if (trigger == Trigger.DAYPART && (fetch.mode == Mode.STORE || fetch.waited)) {
                fetch.mode = Mode.KEEP
                fetch.waited = false
            }
            return
        }
        startFetch(key, modeFor(trigger, _display.value, now))
    }

    private fun modeFor(trigger: Trigger, showing: HomeSectionDisplay, now: Long): Mode = when {
        showing is HomeSectionDisplay.Server && trigger == Trigger.START && now >= showing.answer.endsAtMs -> Mode.WAIT
        showing is HomeSectionDisplay.Server -> Mode.KEEP
        trigger == Trigger.LOAD || trigger == Trigger.DAYPART || showing is HomeSectionDisplay.Pending -> Mode.WAIT
        // The built-in section shows and what it held ran out while Home is on screen.
        trigger == Trigger.TIMER -> Mode.KEEP
        else -> Mode.STORE
    }

    private fun startFetch(key: HomeSectionKey, mode: Mode) {
        val id = ++generation
        timer?.cancel()
        if (mode == Mode.WAIT) {
            _display.value = HomeSectionDisplay.Pending
            scope.launch {
                delay(LOAD_WAIT_MS)
                events.send(Event.Waited(id))
            }
        }
        val job =
            scope.launch {
                val now = nowMs()
                val answer =
                    try {
                        port.fetch(key, now)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        // The port logs; a failure it didn't catch is still only a failed request.
                        HomeSectionAnswer.Unavailable(HomeSectionAnswer.ERROR, now)
                    }
                events.send(Event.Done(id, answer))
            }
        inFlight = Fetch(id, mode, job)
    }

    private fun onDone(event: Event.Done) {
        val fetch = inFlight?.takeIf { it.generation == event.generation } ?: return
        inFlight = null
        held = event.answer
        when (fetch.mode) {
            Mode.WAIT -> if (!fetch.waited) show(event.answer)
            Mode.KEEP -> show(event.answer)
            // Stored by the port; drawn at the next Home load or daypart change while it holds.
            Mode.STORE -> Unit
        }
        armTimer()
    }

    private fun onWaited(generation: Int) {
        val fetch = inFlight?.takeIf { it.generation == generation && it.mode == Mode.WAIT } ?: return
        fetch.waited = true
        _display.value = HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_TIMEOUT)
    }

    private fun show(answer: HomeSectionAnswer) {
        _display.value =
            when (answer) {
                is HomeSectionAnswer.Section -> HomeSectionDisplay.Server(answer)
                is HomeSectionAnswer.UseBuiltIn -> HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_USE_BUILT_IN)
                is HomeSectionAnswer.Refused ->
                    HomeSectionDisplay.BuiltIn(
                        if (answer.reason == HomeSectionAnswer.CLOCK_MISMATCH) HomeSectionSource.BUILT_IN_CLOCK_MISMATCH else HomeSectionSource.BUILT_IN_REFUSED,
                    )
                is HomeSectionAnswer.Unavailable ->
                    HomeSectionDisplay.BuiltIn(
                        if (answer.reason == HomeSectionAnswer.BACKOFF) HomeSectionSource.BUILT_IN_BACKOFF else HomeSectionSource.BUILT_IN_ERROR,
                    )
            }
    }

    /**
     * While Home is started and no request is out: ask again when what draws stops holding, the
     * server section's expiry, or, while the built-in section shows, the held answer's time (a
     * section's or `use_built_in`'s expiry, the end of a refusal or a backoff).
     */
    private fun armTimer() {
        timer?.cancel()
        timer = null
        if (!started || inFlight != null) return
        val due =
            when (val showing = _display.value) {
                is HomeSectionDisplay.Server -> showing.answer.expiresAtMs
                is HomeSectionDisplay.BuiltIn -> held?.let(::heldUntilMs) ?: return
                HomeSectionDisplay.Pending -> return
            }
        val wait = (due - nowMs()).coerceAtLeast(MIN_TIMER_MS) + jitterMs()
        timer =
            scope.launch {
                delay(wait)
                events.send(Event.Timer)
            }
    }

    private fun heldUntilMs(answer: HomeSectionAnswer): Long = when (answer) {
        is HomeSectionAnswer.Section -> answer.expiresAtMs
        is HomeSectionAnswer.UseBuiltIn -> answer.expiresAtMs
        is HomeSectionAnswer.Refused -> answer.untilMs
        is HomeSectionAnswer.Unavailable -> answer.retryAtMs
    }

    private fun cancelFetch() {
        inFlight?.job?.cancel()
        inFlight = null
    }

    private suspend fun localOrNull(key: HomeSectionKey, now: Long): HomeSectionAnswer? = try {
        port.local(key, now)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        null
    }

    companion object {
        /** How long a Home load waits for the server before drawing the built-in section. */
        const val LOAD_WAIT_MS = 3_000L

        /** The most a timer waits past an answer's expiry, so phones don't all ask at once. */
        const val MAX_JITTER_MS = 30_000L

        /** A timer never fires sooner than this, even for an answer that expired as it came. */
        const val MIN_TIMER_MS = 60_000L
    }
}
