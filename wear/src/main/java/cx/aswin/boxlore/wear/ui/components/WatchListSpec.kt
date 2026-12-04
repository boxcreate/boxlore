package cx.aswin.boxlore.wear.ui.components

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.lazy.ResponsiveTransformationSpec
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec

/**
 * How far into the screen, from the top and from the bottom, rows start shrinking toward the round
 * edge. Material's defaults leave a row resting near the bottom of a small watch at full width, so
 * its rounded ends run into the curve; these start the shrink earlier.
 */
internal object WatchListShape {
    const val SMALL_MIN_TRANSITION = 0.55f
    const val SMALL_MAX_TRANSITION = 0.75f
    const val LARGE_MIN_TRANSITION = 0.5f
    const val LARGE_MAX_TRANSITION = 0.7f
}

/** The row transformation every watch list uses. */
@Composable
internal fun rememberWatchTransformationSpec(): TransformationSpec =
    rememberTransformationSpec(
        ResponsiveTransformationSpec.smallScreen(
            minTransitionAreaHeightFraction = WatchListShape.SMALL_MIN_TRANSITION,
            maxTransitionAreaHeightFraction = WatchListShape.SMALL_MAX_TRANSITION,
        ),
        ResponsiveTransformationSpec.largeScreen(
            minTransitionAreaHeightFraction = WatchListShape.LARGE_MIN_TRANSITION,
            maxTransitionAreaHeightFraction = WatchListShape.LARGE_MAX_TRANSITION,
        ),
    )
