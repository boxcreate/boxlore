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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.model.text.LocaleFormats
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Where the pieces of a [BriefingHead] stand on a picture [width] wide. Everything scales with the
 * space the head really gets, up to [maxScale].
 */
@Immutable
data class BriefingHeadSpec(
    val width: Dp,
    val height: Dp,
    /** The corner cut out of the picture, which holds the logo. */
    val notch: DpSize,
    val logoWidth: Dp,
    /** The logo's place in the cut-out corner. */
    val logo: DpOffset,
    val badge: Dp,
    /** The space around the date in the picture's corner, which follows the badge's curve. */
    val badgeInset: Dp,
    /** The picture runs off the screen's top and sides. */
    val bleeds: Boolean = false,
    /** A tall picture crops around its map; the others keep the cover's right side, where the maps are. */
    val tall: Boolean = false,
    val maxScale: Float = 1.25f,
) {
    companion object {
        /** The Home card on a phone. */
        val Card = BriefingHeadSpec(364.dp, 214.dp, DpSize(178.dp, 90.dp), 154.dp, DpOffset(12.dp, 12.dp), 68.dp, 8.dp)

        /** The Home card on a tablet, where the picture stands beside the text and is as tall as the card. */
        val WideCard = BriefingHeadSpec(320.dp, 364.dp, DpSize(184.dp, 92.dp), 158.dp, DpOffset(12.dp, 12.dp), 80.dp, 10.dp, tall = true, maxScale = 1f)

        /** The Brief page on a phone, from the top of the screen. */
        val Page = BriefingHeadSpec(412.dp, 268.dp, DpSize(186.dp, 98.dp), 160.dp, DpOffset(20.dp, 12.dp), 80.dp, 11.dp, bleeds = true)

        /** The page's picture framed in a wider pane. */
        val FramedPage = BriefingHeadSpec(440.dp, 300.dp, DpSize(190.dp, 98.dp), 164.dp, DpOffset(12.dp, 12.dp), 80.dp, 10.dp, maxScale = 1f)

        /** The page in a short window. */
        val ShortPage = BriefingHeadSpec(330.dp, 170.dp, DpSize(146.dp, 74.dp), 122.dp, DpOffset(12.dp, 9.dp), 58.dp, 8.dp, maxScale = 1f)
    }
}

/**
 * The Brief's head: the edition's cover, with a corner cut out for the logo and the date inside the
 * corner across from it. The covers are painted with their empty side on the left and the region's map
 * on the right, so the pieces keep their sides in right-to-left layouts too. A fixed height is filled;
 * otherwise the picture takes the height its [spec] gives, below [topInset] of picture under the status bar.
 */
@Composable
fun BriefingHead(
    region: String,
    editionDate: String,
    spec: BriefingHeadSpec,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    coverDescription: String? = null,
    topInset: Dp = 0.dp,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val scale = (maxWidth / spec.width).coerceIn(MIN_SCALE, spec.maxScale)
            val notch = spec.notch * scale
            val badge = spec.badge * scale
            val inset = spec.badgeInset * scale
            val height = if (constraints.hasFixedHeight) maxHeight else topInset + spec.height * scale
            Box(Modifier.fillMaxWidth().height(height)) {
                Image(
                    painterResource(briefingCoverResource(region, editionDate)),
                    coverDescription,
                    Modifier.fillMaxSize().clip(BriefingCoverShape(notch, badge / 2 + BADGE_RING + inset, spec.bleeds)).then(coverModifier),
                    alignment = briefingCoverAlignment(if (spec.tall) briefingCoverMap(region, editionDate) else 1f),
                    contentScale = ContentScale.Crop,
                )
                BriefingLogo(Modifier.offset(x = spec.logo.x * scale, y = height - notch.height + spec.logo.y * scale).width(spec.logoWidth * scale))
                BriefingDateBadge(editionDate, badge, Modifier.align(Alignment.BottomEnd).padding(end = inset, bottom = inset))
            }
        }
    }
}

private const val MIN_SCALE = 0.68f
private val BADGE_RING = 6.dp

/**
 * The cover's outline: a rounded picture whose bottom right corner has the radius [foot], and whose
 * bottom left corner, [notch], is cut out with rounded joints. A picture that [bleeds] has square
 * corners at the screen's top and at the cut's outer end.
 */
@Immutable
internal data class BriefingCoverShape(val notch: DpSize, val foot: Dp, val bleeds: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val top = if (bleeds) 0f else COVER_CORNER.toPx()
        val foot = foot.toPx()
        val cutRight = notch.width.toPx()
        val cutTop = size.height - notch.height.toPx()
        val joint = minOf(COVER_JOINT.toPx(), notch.height.toPx() / 2, cutTop / 2)
        Outline.Generic(
            Path().apply {
                moveTo(0f, top)
                corner(top, top, top, 180f)
                corner(size.width - top, top, top, 270f)
                corner(size.width - foot, size.height - foot, foot, 0f)
                corner(cutRight + joint, size.height - joint, joint, 90f)
                // The inner joint turns the other way.
                corner(cutRight - joint, cutTop + joint, joint, 0f, sweep = -90f)
                if (bleeds) lineTo(0f, cutTop) else corner(joint, cutTop - joint, joint, 90f)
                close()
            },
        )
    }

    /** A line to a quarter circle around ([x], [y]), and the quarter itself; without a [radius], a line to the corner. */
    private fun Path.corner(x: Float, y: Float, radius: Float, start: Float, sweep: Float = 90f) {
        if (radius <= 0f) lineTo(x, y) else arcTo(Rect(Offset(x, y), radius), start, sweep, forceMoveTo = false)
    }
}

private val COVER_CORNER = 32.dp
private val COVER_JOINT = 26.dp

/** Crops a cover around the place [x] across it, as far as the picture reaches, and a little above its middle. */
internal fun briefingCoverAlignment(x: Float): Alignment = Alignment { size, space, _ ->
    fun start(picture: Int, room: Int, centre: Float) = (room / 2f - centre * picture).roundToInt().coerceIn(minOf(room - picture, 0), 0)
    IntOffset(start(size.width, space.width, x), start(size.height, space.height, COVER_MIDDLE))
}

private const val COVER_MIDDLE = 0.45f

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

/** A round 48dp button; [ringed] cuts it out of the picture it stands on with a ring of the page's colour. */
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
