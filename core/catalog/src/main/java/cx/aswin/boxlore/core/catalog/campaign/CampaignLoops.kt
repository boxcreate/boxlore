package cx.aswin.boxlore.core.catalog.campaign

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * How often a campaign's animation plays: `loops` in the payload, 1 to [MAX] or `"forever"`. A counted
 * play ends on the still; [FOREVER] plays whenever its element is in front of the listener.
 */
object CampaignLoops {
    /** `"forever"`: also the value Lottie's `iterations` reads as endless. */
    const val FOREVER = Int.MAX_VALUE
    const val MAX = 20
    private const val WIRE_FOREVER = "forever"

    fun isEndless(loops: Int): Boolean = loops == FOREVER

    /** `loops` in [source]; 1 when absent, and an [IllegalArgumentException] for anything out of range. */
    internal fun read(source: JsonObject): Int {
        if ((source.present("loops") as? JsonPrimitive)?.takeIf { it.isString }?.content == WIRE_FOREVER) return FOREVER
        val loops = source.optInt("loops") ?: 1
        require(loops in 1..MAX) { "loops out of range" }
        return loops
    }
}
