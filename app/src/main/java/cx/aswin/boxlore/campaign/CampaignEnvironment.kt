package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldOrientation
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldState
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.foldSafeRegions
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Space the page should keep clear at each edge, in dp (CSS px). */
internal data class CampaignInsets(val top: Float, val right: Float, val bottom: Float, val left: Float)

/**
 * What a campaign page may know about how boxlore looks right now: display data only, never anything
 * about the listener. Lengths are dp, which the page reads as CSS px, measured in the web view's own
 * bounds ([page], window dp; the whole window when unknown).
 */
internal data class CampaignEnvironment(
    val versionName: String,
    val dark: Boolean,
    val pure: Boolean,
    /** Material roles by the site's token names (`primary`, `on-surface-variant`…) as `#RRGGBB`. */
    val colors: Map<String, String>,
    val roundness: Float,
    val fontScale: Float,
    val languageTag: String,
    val rtl: Boolean,
    val insets: CampaignInsets,
    val window: BoxloreWindowLayout,
    val page: BoxloreLayoutBounds?,
    val reducedMotion: Boolean,
) {
    fun toJson(): JsonObject =
        buildJsonObject {
            put("schema", SCHEMA)
            putJsonObject("app") { put("versionName", versionName) }
            put("presentation", "fullscreen")
            putJsonObject("theme") {
                put("dark", dark)
                put("look", if (pure) "pure" else "default")
                putJsonObject("colors") { colors.forEach { (role, hex) -> put(role, hex) } }
            }
            putJsonObject("font") {
                put("family", FONT_FAMILY)
                put("roundness", roundness)
                put("scale", fontScale)
            }
            putJsonObject("locale") {
                put("tag", languageTag)
                put("dir", if (rtl) "rtl" else "ltr")
            }
            putJsonObject("insets") {
                put("top", insets.top)
                put("right", insets.right)
                put("bottom", insets.bottom)
                put("left", insets.left)
            }
            putWindow()
            putJsonObject("motion") { put("reduced", reducedMotion) }
        }

    private fun JsonObjectBuilder.putWindow() {
        val bounds = page ?: BoxloreLayoutBounds(0f, 0f, window.widthDp, window.heightDp)
        putJsonObject("window") {
            put("width", bounds.width)
            put("height", bounds.height)
            put("widthClass", window.widthClass.name.lowercase())
            put("tablet", window.usesTabletLayout)
            put("split", window.usesSplitLayout)
        }
        put("posture", posture())
        put("fold", foldJson(bounds))
        put("safeRegions", buildJsonArray { window.foldSafeRegions().mapNotNull { relative(it, bounds) }.forEach { add(rect(it)) } })
    }

    /** `tabletop` (a half-open horizontal hinge), `book` (a half-open vertical one) or `flat`. */
    fun posture(): String {
        val halfOpen = window.folds.filter { it.state == BoxloreFoldState.HalfOpened }
        return when {
            window.tabletopFold != null -> "tabletop"
            halfOpen.any { it.orientation == BoxloreFoldOrientation.Vertical } -> "book"
            else -> "flat"
        }
    }

    private fun foldJson(bounds: BoxloreLayoutBounds): JsonElement {
        val fold = window.folds.firstOrNull() ?: return JsonNull
        return buildJsonObject {
            put("orientation", fold.orientation.name.lowercase())
            put("rect", relative(fold.bounds, bounds)?.let(::rect) ?: JsonNull)
            put("occluding", fold.isOccluding)
        }
    }

    private fun rect(bounds: BoxloreLayoutBounds): JsonObject =
        buildJsonObject {
            put("x", bounds.left)
            put("y", bounds.top)
            put("width", bounds.width)
            put("height", bounds.height)
        }

    companion object {
        const val SCHEMA = 1
        const val FONT_FAMILY = "Google Sans Flex"

        /** [bounds] in [page]'s coordinates, cut to the page; null when it lies outside. */
        fun relative(bounds: BoxloreLayoutBounds, page: BoxloreLayoutBounds): BoxloreLayoutBounds? {
            val left = maxOf(bounds.left, page.left)
            val top = maxOf(bounds.top, page.top)
            val right = minOf(bounds.right, page.right)
            val bottom = minOf(bounds.bottom, page.bottom)
            if (right < left || bottom < top) return null
            return BoxloreLayoutBounds(left - page.left, top - page.top, right - page.left, bottom - page.top)
        }
    }
}
