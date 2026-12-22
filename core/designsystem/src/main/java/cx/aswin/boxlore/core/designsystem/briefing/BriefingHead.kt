package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.model.BriefingArtwork
import cx.aswin.boxlore.core.model.text.LocaleFormats
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

/**
 * Where the pieces of a [BriefingHead] stand at [width]. Everything scales with the space the head
 * really gets, between [minScale] and [maxScale], but for the edition's height and the logo's start,
 * which keeps it clear of a Back button that never shrinks.
 */
@Immutable
data class BriefingHeadSpec(
    val width: Dp,
    val archWidth: Dp,
    val archHeight: Dp,
    val archTop: Dp,
    val logoStart: Dp,
    val logoTop: Dp,
    val logoWidth: Dp,
    val badge: Dp,
    /** How far the date reaches over the arch, as a share of the date's own width. */
    val badgeOverArch: Float,
    val editionHeight: Dp,
    val minScale: Float = 0.72f,
    val maxScale: Float = 1f,
) {
    companion object {
        /** The Home card on a phone. */
        val Card = BriefingHeadSpec(352.dp, 160.dp, 158.dp, 0.dp, 7.dp, 14.dp, 146.dp, 70.dp, 0.37f, 36.dp)

        /** The Brief page: Back stands above the logo, so [archTop] is where Back starts. */
        val Page = BriefingHeadSpec(380.dp, 212.dp, 218.dp, 4.dp, 0.dp, 76.dp, 150.dp, 84.dp, 0.62f, 44.dp, maxScale = 1.5f)

        /** The page in a short window, with the logo beside Back. */
        val ShortPage = BriefingHeadSpec(400.dp, 160.dp, 158.dp, 0.dp, 60.dp, 4.dp, 136.dp, 70.dp, 0.8f, 44.dp)
    }
}

/**
 * The Brief's head: the logo, the edition's cover in an arch, and the date on the arch's edge with
 * the edition's name running into it. [edition] draws the name in the block it is given, whose
 * content must stay within the width it receives.
 */
@Composable
fun BriefingHead(
    region: String,
    editionDate: String,
    spec: BriefingHeadSpec,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    edition: @Composable (Modifier, textRoom: Dp) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = (maxWidth / spec.width).coerceIn(spec.minScale, spec.maxScale)
        val arch = spec.archWidth * scale
        val archBottom = spec.archTop + spec.archHeight * scale
        val ring = spec.badge * scale + BADGE_RING * 2
        // On small phones the date moves onto the arch, which leaves the edition's name its room.
        val badgeStart = maxWidth - arch - ring * if (scale < SMALL_HEAD) minOf(spec.badgeOverArch, 0.37f) else spec.badgeOverArch
        // The date hangs a little below the arch; the edition's name shares its middle line.
        val middle = archBottom + BADGE_DROP - ring / 2
        val editionHeight = maxOf(spec.editionHeight, with(LocalDensity.current) { 20.sp.toDp() } + 12.dp)
        Box(Modifier.fillMaxWidth().height(archBottom)) {
            BriefingLogo(Modifier.offset(x = spec.logoStart, y = spec.logoTop * scale).width(spec.logoWidth * scale))
            BriefingArch(region, editionDate, Modifier.align(Alignment.TopEnd).padding(top = spec.archTop).width(arch).height(archBottom - spec.archTop).then(coverModifier))
            edition(
                Modifier.offset(y = middle - editionHeight / 2).width(badgeStart + ring / 2).height(editionHeight),
                badgeStart,
            )
            BriefingDateBadge(editionDate, spec.badge * scale, Modifier.offset(x = badgeStart, y = middle - ring / 2))
        }
    }
}

private const val SMALL_HEAD = 0.95f

/** How far the date's ring reaches below the arch. */
private val BADGE_DROP = 14.dp
internal val BADGE_RING = 6.dp

/** The boxlore brief's logo, white on the edition's colour. */
@Composable
fun BriefingLogo(modifier: Modifier = Modifier) {
    Image(
        painterResource(R.drawable.ic_boxlore_brief_logo),
        stringResource(R.string.briefing_brand_name),
        modifier.aspectRatio(LOGO_RATIO),
        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
    )
}

private const val LOGO_RATIO = 750f / 350f

/** The edition's cover in an arch, cropped around its landmark. */
@Composable
fun BriefingArch(region: String, editionDate: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val top = maxWidth / 2
        Image(
            painterResource(briefingCoverResource(region, editionDate)),
            null,
            Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = ARCH_FOOT, bottomEnd = ARCH_FOOT)),
            alignment = briefingCoverFocus(region),
            contentScale = ContentScale.Crop,
        )
    }
}

private val ARCH_FOOT = 34.dp

/** Where the covers' landmark stands: right of the middle, with the UK's map at the far edge. */
private fun briefingCoverFocus(region: String): Alignment = BiasAbsoluteAlignment(
    when (BriefingArtwork.forRegion(region)) {
        BriefingArtwork.UK -> 0.86f
        BriefingArtwork.USA -> 0.58f
        BriefingArtwork.INDIA, BriefingArtwork.GLOBAL -> 0.52f
    },
    0f,
)

/** The date on a scalloped badge, with a ring of the page's colour that cuts it out of what it stands on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BriefingDateBadge(editionDate: String, size: Dp, modifier: Modifier = Modifier) {
    val locale = currentLocale()
    val date = remember(editionDate, locale) { briefingBadgeDate(editionDate, locale) }
    val spoken = remember(editionDate, locale) { briefingDisplayDate(editionDate, locale) }
    val scheme = MaterialTheme.colorScheme
    val scallop = MaterialShapes.Cookie9Sided.toShape()
    Box(
        modifier.size(size + BADGE_RING * 2).background(scheme.surface, scallop).padding(BADGE_RING).background(scheme.tertiary, scallop)
            .clearAndSetSemantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        if (date == null) return@Box
        // The badge is a picture of the date, so its text keeps the badge's size instead of the text size.
        val (day, month) = with(LocalDensity.current) { (size * 0.4f).toSp() to (size * 0.18f).toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.first, color = scheme.onTertiary, maxLines = 1, style = briefingTextStyle(28, 28).copy(fontSize = day, lineHeight = day))
            Text(date.second, color = scheme.onTertiary, maxLines = 1, style = briefingTextStyle(12, 14).copy(fontSize = month, lineHeight = month * 1.15f))
        }
    }
}

/** The day and short month of a `yyyy-MM-dd` date in [locale] ("30", "Oct"), or null when it is unreadable. */
internal fun briefingBadgeDate(date: String, locale: Locale): Pair<String, String>? = runCatching {
    val day = LocalDate.parse(date)
    day.format(DateTimeFormatter.ofPattern("d", locale)) to day.format(DateTimeFormatter.ofPattern("MMM", locale))
}.getOrNull()

/** The Brief's `yyyy-MM-dd` [date] as a short day and month in [locale] ("Nov 20", "20. Nov."); as sent when unreadable. */
fun briefingDisplayDate(date: String, locale: Locale): String = runCatching {
    val millis = LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    LocaleFormats.date(millis, LocaleFormats.DateStyle.DAY_MONTH, locale, TimeZone.getTimeZone("UTC"))
}.getOrDefault(date)

/**
 * The edition's name on a card ("India edition"), at the start of [modifier]'s block. Where the whole
 * name doesn't fit [textRoom] it is the region alone ("Großbritannien").
 */
@Composable
fun BriefingEditionName(region: String, textRoom: Dp, modifier: Modifier = Modifier) {
    val short = stringResource(briefingRegionLabel(region))
    val full = stringResource(R.string.briefing_region_edition, short)
    val style = briefingTextStyle(15, 20)
    val measurer = rememberTextMeasurer()
    val room = with(LocalDensity.current) { (textRoom - EDITION_NAME_INSET).roundToPx() }
    val name = remember(full, short, style, room, measurer) { if (measurer.measure(full, style, maxLines = 1, softWrap = false).size.width <= room) full else short }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape), contentAlignment = Alignment.CenterStart) {
        Text(name, Modifier.padding(horizontal = EDITION_NAME_INSET).widthIn(max = textRoom - EDITION_NAME_INSET), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
    }
}

private val EDITION_NAME_INSET = 12.dp

/** A round 48dp button; [ringed] cuts it out of the arch it overlaps with a ring of the page's colour. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BriefingRoundButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, ringed: Boolean = false, iconSize: Dp = 24.dp) {
    val scheme = MaterialTheme.colorScheme
    Box(if (ringed) Modifier.background(scheme.surface, CircleShape).padding(BriefingRingWidth) else Modifier) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = modifier.size(BriefingRoundButtonSize),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = scheme.surfaceContainer, contentColor = scheme.onSurface),
            shapes = IconButtonDefaults.shapes(),
        ) { Icon(icon, description, Modifier.size(iconSize)) }
    }
}

val BriefingRoundButtonSize = 48.dp
val BriefingRingWidth = 5.dp
