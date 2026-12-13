package cx.aswin.boxlore.core.catalog.servercards

import cx.aswin.boxlore.core.model.ContentRegions
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardPlace
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import retrofit2.Response

/**
 * What the phone knows about itself for cards, read when they are picked.
 *
 * @property region the content region, as the listener set it.
 * @property languageTag the app's language tag; null is English.
 * @property canOpen whether the app's router opens a button's link; a refused link drops its button.
 */
class ServerCardEnvironment(
    val versionCode: Int,
    val region: Flow<String>,
    val languageTag: () -> String?,
    val canOpen: (String) -> Boolean,
)

/**
 * boxlore's server cards: the last good document ([ServerCardsClient]), the ids the listener hid and
 * the views already reported today ([ServerCardMemory]), and the cards each place shows now
 * ([cards]). Nothing personal is sent: the phone picks by its own clock, build, region and language.
 *
 * [refresh] reads the stored copy and asks the server only when the copy has expired (its
 * `validUntil`) and no backoff holds. Hiding a card takes effect at once and is written in [scope].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerCardsRepository internal constructor(
    private val client: ServerCardsClient,
    private val memory: ServerCardMemory,
    private val environment: ServerCardEnvironment,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Production: the copy and the memory live under [noBackupDir]; [call] is `GET /v2/cards` with an optional validator. */
    constructor(
        noBackupDir: File,
        call: (etag: String?) -> Response<ResponseBody>,
        environment: ServerCardEnvironment,
        scope: CoroutineScope,
    ) : this(
        client = ServerCardsClient(ServerCardsStore(File(noBackupDir, ServerCardsStore.FILE_NAME)), call),
        memory = ServerCardMemory(File(noBackupDir, ServerCardMemory.FILE_NAME)),
        environment = environment,
        scope = scope,
    )

    private val lock = Mutex()

    /** Memory writes take their own lock, so a hidden card is saved even while a request is out. */
    private val writeLock = Mutex()
    private val document = MutableStateFlow<List<ServerCardSpec>?>(null)
    private val remembered = MutableStateFlow<ServerCardMemoryState?>(null)

    /** The hidden ids alone, so a view being remembered never picks the cards again. */
    private val hidden = remembered.filterNotNull().map { it.dismissed.toSet() }.distinctUntilChanged()

    /** Bumped when something [cards] reads without a flow changes (the app language). */
    private val generation = MutableStateFlow(0)

    /**
     * The cards each place shows now: empty until the stored copy is read ([refresh]). It changes when
     * the document, a hidden id, the region or the language does, and on its own when a card starts
     * or ends.
     */
    val cards: Flow<Map<ServerCardPlace, List<ServerCard>>> =
        combine(document, hidden, environment.region, generation) { specs, dismissed, region, _ -> Triple(specs.orEmpty(), dismissed, region) }
            .transformLatest { (specs, dismissed, region) ->
                while (true) {
                    val context = ServerCardContext(clock(), environment.versionCode, ContentRegions.canonicalize(region), environment.languageTag())
                    val selection = ServerCardFilter.select(specs, context, dismissed, environment.canOpen)
                    emit(selection.byPlace)
                    val wait = selection.nextChangeAtMs?.let { it - context.nowMs } ?: break
                    delay(wait.coerceAtLeast(1L))
                }
            }
            .distinctUntilChanged()
            .flowOn(io)

    /** Reads the stored copy and, when [network] is allowed and a request is due, asks the server. */
    suspend fun refresh(network: Boolean = true) = withContext(io) {
        lock.withLock {
            loadMemory()
            if (document.value == null) document.value = client.lastGood()?.cards.orEmpty()
            if (network && client.isDue(clock())) client.fetch(clock())?.let { document.value = it.cards }
        }
    }

    /** Picks the cards again with what [ServerCardEnvironment] reads now: after the app language changes, say. */
    fun reselect() = generation.update { it + 1 }

    /** Hides card [id] everywhere, for good. */
    fun dismiss(id: String) = remember { it.copy(dismissed = it.dismissed - id + id) }

    /** Shows card [id] again (Undo). */
    fun restore(id: String) = remember { it.copy(dismissed = it.dismissed - id) }

    /**
     * Whether a view of [card] at [place] should be reported: true once per card id, rev and place
     * per local day, and the claim is remembered.
     */
    fun claimView(card: ServerCard, place: ServerCardPlace): Boolean {
        val day = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate().toString()
        val key = ServerCardMemory.viewKey(card.id, card.rev, place.wire)
        var claimed = false
        remember { state ->
            val today = if (state.viewedDay == day) state.viewed else emptySet()
            claimed = key !in today
            state.copy(viewedDay = day, viewed = today + key)
        }
        return claimed
    }

    private fun loadMemory() {
        if (remembered.value == null) remembered.compareAndSet(null, memory.read())
    }

    /**
     * Applies [change] to the memory at once and writes it in [scope]. The memory is read first if
     * nothing has read it yet, so a change never writes over what the file already holds. Each write
     * stores the memory as it is then, so writes that run out of order still end on the latest.
     */
    private fun remember(change: (ServerCardMemoryState) -> ServerCardMemoryState) {
        loadMemory()
        val before = remembered.value
        remembered.update { current -> change(current ?: ServerCardMemoryState()) }
        if (remembered.value == before) return
        scope.launch(io) { writeLock.withLock { remembered.value?.let(memory::write) } }
    }
}
