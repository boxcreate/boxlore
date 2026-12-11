package cx.aswin.boxlore.feature.home

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The app's own wording for the header title keys Home's section answer sends: the four
 * time-of-day greetings, translated in every app language. An explicit table, never a lookup by
 * resource name, so release builds that shrink resources keep every string it names. A header key
 * that isn't here (a campaign's) shows the answer's English fallback until an app release adds its
 * key, its translations and an entry here.
 */
internal object HomeHeaderStrings {
    val byKey: Map<String, Int> =
        mapOf(
            "home_greeting_morning_title" to R.string.home_greeting_morning_title,
            "home_greeting_afternoon_title" to R.string.home_greeting_afternoon_title,
            "home_greeting_evening_title" to R.string.home_greeting_evening_title,
            "home_greeting_late_night_title" to R.string.home_greeting_late_night_title,
        )

    @StringRes
    fun forKey(titleKey: String?): Int? = titleKey?.let(byKey::get)
}

/**
 * Outlines boxlore's server sends for icons: SVG path data on a 24x24 box, drawn and tinted like
 * the app's built-in icons. Parsed with Compose's own path parser (no WebView, no download). Only
 * the server's normalized form is accepted: absolute move, line, cubic and quadratic commands and
 * close, every point inside the box (with a 1-unit margin), at most [MAX_PATH_LENGTH] characters.
 * Anything else is null, and the icon's built-in name draws instead.
 */
internal object HomeOutlineIcons {
    const val MAX_PATH_LENGTH = 4096
    private const val VIEWPORT = 24f
    private const val MIN_COORDINATE = -1f
    private const val MAX_COORDINATE = 25f

    fun parse(path: String?): ImageVector? {
        if (path.isNullOrBlank() || path.length > MAX_PATH_LENGTH) return null
        val nodes = runCatching { addPathNodes(path) }.getOrNull() ?: return null
        if (nodes.none { it !is PathNode.MoveTo && it !is PathNode.Close } || !nodes.all(::isInsideBox)) return null
        return runCatching {
            ImageVector
                .Builder(defaultWidth = VIEWPORT.dp, defaultHeight = VIEWPORT.dp, viewportWidth = VIEWPORT, viewportHeight = VIEWPORT)
                .addPath(pathData = nodes, pathFillType = PathFillType.NonZero, fill = SolidColor(Color.Black))
                .build()
        }.getOrNull()
    }

    /** An absolute node of the normalized form with every point in the box. */
    private fun isInsideBox(node: PathNode): Boolean {
        val points =
            when (node) {
                is PathNode.MoveTo -> listOf(node.x, node.y)
                is PathNode.LineTo -> listOf(node.x, node.y)
                is PathNode.CurveTo -> listOf(node.x1, node.y1, node.x2, node.y2, node.x3, node.y3)
                is PathNode.QuadTo -> listOf(node.x1, node.y1, node.x2, node.y2)
                PathNode.Close -> emptyList()
                else -> return false
            }
        return points.all { it in MIN_COORDINATE..MAX_COORDINATE }
    }
}
