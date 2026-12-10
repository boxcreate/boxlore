package cx.aswin.boxlore.ui.announcement

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.graphics.shapes.RoundedPolygon
import cx.aswin.boxlore.R
import cx.aswin.boxlore.updates.ReleaseNotesBlock
import cx.aswin.boxlore.updates.releaseNotesBlocks
import cx.aswin.boxlore.updates.releaseNotesInline
import java.util.Locale

/** The colour role a message type draws its header, shapes and label in. */
internal enum class AnnouncementRole { PRIMARY, SECONDARY, TERTIARY, ERROR }

/**
 * What kind of message the sheet shows. Each type has its own colour role, shape and icon; a
 * question has Echo in its header instead of a shape. [styleKey] is the value of the optional FCM
 * `style` key that picks the type ([NEW] can only come from the category, and [POLL] only from a
 * poll message).
 */
internal enum class AnnouncementKind(val styleKey: String?, val role: AnnouncementRole) {
    QUESTION("question", AnnouncementRole.PRIMARY),
    TIP("tip", AnnouncementRole.TERTIARY),
    IMPORTANT("important", AnnouncementRole.ERROR),
    UPDATE("update", AnnouncementRole.PRIMARY),
    NEW(null, AnnouncementRole.PRIMARY),
    GENERAL("general", AnnouncementRole.PRIMARY),
    POLL(null, AnnouncementRole.SECONDARY),
}

/** The `style` values a push may send; anything else is ignored, so the category decides. */
internal fun announcementStyleKey(raw: String?): String? {
    val key = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
    return key.takeIf { candidate -> AnnouncementKind.entries.any { it.styleKey == candidate } }
}

/** The sender's `style` wins; without one, the category words decide, as they always have. */
internal fun announcementKind(style: String?, category: String): AnnouncementKind {
    val key = announcementStyleKey(style)
    AnnouncementKind.entries.firstOrNull { key != null && it.styleKey == key }?.let { return it }
    return when (resolveAnnouncementLayout(category)) {
        AnnouncementLayout.WhatsNew -> AnnouncementKind.UPDATE
        AnnouncementLayout.NewFeature -> AnnouncementKind.NEW
        AnnouncementLayout.Tip -> AnnouncementKind.TIP
        AnnouncementLayout.Important -> AnnouncementKind.IMPORTANT
        AnnouncementLayout.General -> AnnouncementKind.GENERAL
    }
}

/**
 * The label on the header's edge, from the category as sent. A label sent all in capitals (the
 * known words such as WHAT'S NEW and TIP, and the default ANNOUNCEMENT) reads in sentence case, with
 * boxlore kept lowercase; a label with any lowercase letter stays exactly as sent. A blank category
 * shows no label.
 */
internal fun announcementLabel(category: String): String? {
    val sent = category.trim().takeIf { it.isNotEmpty() } ?: return null
    if (sent.any(Char::isLowerCase) || sent.none(Char::isLetter)) return sent
    val lower = sent.lowercase(Locale.ROOT)
    if (lower.startsWith(BOXLORE)) return lower
    return lower.replaceFirstChar { it.titlecase(Locale.ROOT) }
}

private const val BOXLORE = "boxlore"

/**
 * The words on the button that closes a message beside its actions: "Got it" for tips and
 * important notes the listener reads and moves on from, which ends them; "Not now" for questions,
 * updates and news they may come back to, which sets them aside until a later session while they
 * have shows left. A message with no actions always closes with "Got it".
 */
@StringRes
internal fun announcementDismissLabel(kind: AnnouncementKind, hasActions: Boolean): Int = when {
    !hasActions -> R.string.announcement_got_it
    kind == AnnouncementKind.TIP || kind == AnnouncementKind.IMPORTANT -> R.string.announcement_got_it
    else -> R.string.announcement_dismiss
}

/** The four colours of one role: the header's container and the solid accent of its shape and label. */
internal data class AnnouncementColors(val container: Color, val onContainer: Color, val accent: Color, val onAccent: Color)

/**
 * The colours of [role] in [scheme]. The scheme already carries the announcement's `tone`, which
 * recolours the primary roles, so primary-coloured types follow it as before.
 */
internal fun announcementRoleColors(scheme: ColorScheme, role: AnnouncementRole): AnnouncementColors = when (role) {
    AnnouncementRole.PRIMARY -> AnnouncementColors(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary, scheme.onPrimary)
    AnnouncementRole.SECONDARY -> AnnouncementColors(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary, scheme.onSecondary)
    AnnouncementRole.TERTIARY -> AnnouncementColors(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary, scheme.onTertiary)
    AnnouncementRole.ERROR -> AnnouncementColors(scheme.errorContainer, scheme.onErrorContainer, scheme.error, scheme.onError)
}

/** Each type's Material 3 Expressive shape: the hero that holds its icon and the faint ones behind it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun announcementShape(kind: AnnouncementKind): RoundedPolygon = when (kind) {
    AnnouncementKind.QUESTION -> MaterialShapes.Cookie9Sided
    AnnouncementKind.TIP -> MaterialShapes.Sunny
    AnnouncementKind.IMPORTANT -> MaterialShapes.SoftBurst
    AnnouncementKind.UPDATE -> MaterialShapes.Cookie12Sided
    AnnouncementKind.NEW -> MaterialShapes.Clover4Leaf
    AnnouncementKind.GENERAL -> MaterialShapes.Cookie6Sided
    AnnouncementKind.POLL -> MaterialShapes.Clover8Leaf
}

/** Each type's icon, in its hero shape and its label. */
internal fun announcementIcon(kind: AnnouncementKind): ImageVector = when (kind) {
    AnnouncementKind.QUESTION -> Icons.Rounded.ChatBubble
    AnnouncementKind.TIP -> Icons.Rounded.Lightbulb
    AnnouncementKind.IMPORTANT -> Icons.Rounded.Warning
    AnnouncementKind.UPDATE -> Icons.Rounded.NewReleases
    AnnouncementKind.NEW -> Icons.Rounded.Star
    AnnouncementKind.GENERAL -> Icons.Rounded.Campaign
    AnnouncementKind.POLL -> Icons.Rounded.BarChart
}

/** One numbered line of a steps panel. */
internal data class AnnouncementStep(val number: String, val text: String)

/** A run of the body: text drawn as paragraphs, or list lines gathered into one steps panel. */
internal sealed interface AnnouncementBodySection {
    data class Text(val blocks: List<ReleaseNotesBlock>) : AnnouncementBodySection

    data class Steps(val steps: List<AnnouncementStep>) : AnnouncementBodySection
}

/**
 * Splits the body (the same Markdown subset the app already draws) into text and steps. Each run of
 * numbered or bulleted lines becomes one steps panel: numbered lines keep their number, bullets are
 * counted from 1 within the run.
 */
internal fun announcementBodySections(body: String): List<AnnouncementBodySection> {
    val sections = mutableListOf<AnnouncementBodySection>()
    val text = mutableListOf<ReleaseNotesBlock>()
    val steps = mutableListOf<AnnouncementStep>()
    fun flushText() {
        if (text.isNotEmpty()) sections += AnnouncementBodySection.Text(text.toList())
        text.clear()
    }
    fun flushSteps() {
        if (steps.isNotEmpty()) sections += AnnouncementBodySection.Steps(steps.toList())
        steps.clear()
    }
    releaseNotesBlocks(body, stripPrLinks = false).forEach { block ->
        val marker = block.marker
        if (marker == null) {
            flushSteps()
            text += block
        } else {
            flushText()
            val number = marker.removeSuffix(".").takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: (steps.size + 1).toString()
            steps += AnnouncementStep(number, block.text)
        }
    }
    flushText()
    flushSteps()
    return sections
}

/** Body text longer than this many characters runs past about three centred lines on a phone. */
internal const val ANNOUNCEMENT_CENTRED_BODY_CHARS = 120

/**
 * Whether the body's paragraphs read start-aligned: more than one paragraph, or more text than fits
 * in about three centred lines. Steps never count; they have their own panel.
 */
internal fun announcementBodyIsLong(body: String): Boolean {
    val paragraphs = announcementBodySections(body).filterIsInstance<AnnouncementBodySection.Text>().flatMap { it.blocks }
    if (paragraphs.size > 1) return true
    val characters = paragraphs.sumOf { releaseNotesInline(it.text, SpanStyle()).length }
    return characters > ANNOUNCEMENT_CENTRED_BODY_CHARS
}
