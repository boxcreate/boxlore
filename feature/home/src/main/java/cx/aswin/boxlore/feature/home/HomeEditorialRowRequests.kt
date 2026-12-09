package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.content.ContentIntent
import cx.aswin.boxlore.feature.home.logic.HomeServerRows
import java.time.ZonedDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/** Where Home's server rows read boxlore's content catalog, and the clock they read it by. */
internal class HomeCatalogSource(
    /** The `home_server_rows` switch, fixed for the process. */
    val switchOn: () -> Boolean,
    /** The saved catalog while it is current, read without the network. */
    val cached: suspend () -> ContentCatalogSnapshot?,
    /** Fetches the catalog (with its ETag); null when that fails. */
    val refresh: suspend () -> ContentCatalogSnapshot?,
    val now: () -> ZonedDateTime = ZonedDateTime::now,
)

/**
 * The requests Home's time-of-day rows load for. While the section is off ([on]) or the switch is
 * off these are [base] unchanged. The switch is read only once the section is on, so a listener who
 * turned these rows off never counts in the rollout. With the switch on each request also carries
 * the catalog's Home intents for now ([HomeSectionRequest.serverIntents]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun homeEditorialRowRequests(
    base: Flow<HomeSectionRequest>,
    on: Flow<Boolean>,
    source: HomeCatalogSource,
): Flow<HomeSectionRequest> = on.flatMapLatest { enabled -> if (enabled && source.switchOn()) withServerIntents(base, source) else base }

/**
 * [base] with the catalog's intents. While intents are set, a change of the app's own daypart alone
 * (which only picks the bundled rows a short catalog falls back to) starts no new load.
 */
private fun withServerIntents(base: Flow<HomeSectionRequest>, source: HomeCatalogSource): Flow<HomeSectionRequest> =
    combine(base, homeServerIntents(base.map { it.daypart }.distinctUntilChanged(), source)) { request, intents ->
        request.copy(serverIntents = intents)
    }.distinctUntilChanged { old, new -> old == new || (old.serverIntents != null && old.copy(daypart = new.daypart) == new) }

/**
 * The catalog's Home intents for now, null without a current catalog. Each read uses the saved
 * catalog, so the network is used only when it is missing or has expired: at Home's first load the
 * rows don't wait for it (the fetched catalog applies from its next window change, so loaded rows
 * never swap), and later reads fetch it before answering. A read happens when Home loads, when the
 * app's daypart changes ([dayparts]) and when one of the catalog's windows starts or ends; never
 * per playback tick.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun homeServerIntents(dayparts: Flow<ContentDaypart>, source: HomeCatalogSource): Flow<List<ContentIntent>?> = flow {
    var firstRead = true
    emitAll(
        dayparts.transformLatest { daypart ->
            while (true) {
                var catalog = source.cached()
                if (catalog == null && !firstRead) catalog = source.refresh()
                val now = source.now()
                emit(HomeServerRows.intentsFor(catalog, now.toInstant().toEpochMilli(), now.minuteOfDay(), daypart))
                if (catalog == null && firstRead) catalog = source.refresh()
                firstRead = false
                val later = source.now()
                val minutes = catalog?.minutesUntilDaypartChange(later.minuteOfDay()) ?: break
                delay(minutes * MILLIS_PER_MINUTE - (later.second * MILLIS_PER_SECOND + later.nano / NANOS_PER_MILLI))
            }
        },
    )
}.distinctUntilChanged()

private fun ZonedDateTime.minuteOfDay(): Int = hour * MINUTES_PER_HOUR + minute

private const val MINUTES_PER_HOUR = 60
private const val MILLIS_PER_MINUTE = 60_000L
private const val MILLIS_PER_SECOND = 1_000L
private const val NANOS_PER_MILLI = 1_000_000L
