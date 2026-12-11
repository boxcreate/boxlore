package cx.aswin.boxlore.core.network

import cx.aswin.boxlore.core.network.session.ApiErrorCodes
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Response

/** What boxlore's server last said about this build's age ([AppUpdateSignal]). */
sealed interface AppUpdateAsk {
    /** Nothing asked: the server said nothing, or nothing it could be read as. */
    data object None : AppUpdateAsk

    /** A newer version is ready; [until] is the day the server named for updating, when it named one. */
    data class Soft(val until: LocalDate?) : AppUpdateAsk

    /** This version no longer works with the server. */
    data object Required : AppUpdateAsk
}

/**
 * The latest update ask the server sent in this process, fed by [NetworkModule]'s API clients from
 * every response that came over the network:
 * - an [HEADER] of `soft` or `required`, optionally `;until=YYYY-MM-DD`, sets it;
 * - a 426 whose body says [ApiErrorCodes.APP_UPDATE_REQUIRED] sets [AppUpdateAsk.Required];
 * - a successful answer without the header clears it, so a lifted rule stops asking.
 *
 * It fails open: cached answers, answers made on the device, error answers without the header and
 * anything unreadable leave it as it was, and it starts at [AppUpdateAsk.None] in every process.
 * Reading a response never throws and never holds the request up.
 */
class AppUpdateSignal {
    private val latest = MutableStateFlow<AppUpdateAsk>(AppUpdateAsk.None)
    val ask: StateFlow<AppUpdateAsk> = latest.asStateFlow()

    /** Takes what [response] says, if it says anything readable. */
    fun observe(response: Response) {
        askOf(response)?.let { latest.value = it }
    }

    companion object {
        /** The response header carrying the ask. Never rename; its values `soft`, `required` and `until` neither. */
        const val HEADER = "X-App-Update"

        /** The status the server answers with once this version no longer works with it. */
        const val HTTP_UPGRADE_REQUIRED = 426

        private const val MAX_HEADER_LENGTH = 128
        private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

        /**
         * The ask in an [HEADER] value, or null for a missing, unknown or garbled one. Case and spaces
         * are ignored, unknown parameters too, and a malformed `until` reads as no date.
         */
        fun parse(value: String?): AppUpdateAsk? {
            if (value.isNullOrBlank() || value.length > MAX_HEADER_LENGTH) return null
            val parts = value.split(';').map { it.trim() }
            val until = parts.drop(1).firstNotNullOfOrNull { part ->
                val (key, day) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@firstNotNullOfOrNull null
                if (!key.trim().equals("until", ignoreCase = true)) return@firstNotNullOfOrNull null
                day.trim().takeIf(DAY::matches)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            }
            return when (parts.first().lowercase()) {
                "soft" -> AppUpdateAsk.Soft(until)
                "required" -> AppUpdateAsk.Required
                else -> null
            }
        }

        /** What [response] says, or null when it says nothing this signal should take ([AppUpdateSignal]). */
        internal fun askOf(response: Response): AppUpdateAsk? = runCatching {
            // Only the server's answer now: a cached or on-device answer replays nothing.
            val network = response.networkResponse ?: return@runCatching null
            val header = network.header(HEADER)
            parse(header)?.let { return@runCatching it }
            when {
                ApiErrorCodes.asksForUpdate(response) -> AppUpdateAsk.Required
                header == null && network.code in 200..399 -> AppUpdateAsk.None
                else -> null
            }
        }.getOrNull()
    }
}
