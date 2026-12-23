package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.history.R

/** What a show was to the listener: its cover, the number that says so, and the month behind that number. */
@Composable
internal fun BoxScope.StoryRoleCard(story: MonthStory, insight: StoryInsight.ShowIs, colors: StoryColors, clock: StoryClock) {
    val stat = insight.stat()
    StoryTop(stringResource(insight.eyebrow()), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, 0)
    StoryArt(insight.month.show, COVER, 46f, Modifier.zIndex(StoryLayers.BACK).at(20f, ROLE_TOP).storyPop(clock, 700))
    StoryNumber(stat.number, insight.role.shape(), StorySpot(206f, ROLE_TOP - 4f, 172f, 172f), colors, Modifier.storyPop(clock, 1_300))
    StoryFitText(stat.label, StoryRoom(144f, 44f, 17f, 12f), StoryType.of(17f, weight = GoogleSansWeight.semiBold), colors.text, Modifier.zIndex(StoryLayers.FRONT).at(240f, ROLE_TOP + 170f).storyRise(clock, 1_700))
    RolePicture(story, insight, StorySpot(20f, 470f, 360f, 236f), colors, clock)
}

private const val ROLE_TOP = 234f
private const val COVER = 212f
private const val PICTURE_MS = 2_200

@Composable
private fun BoxScope.RolePicture(story: MonthStory, insight: StoryInsight.ShowIs, spot: StorySpot, colors: StoryColors, clock: StoryClock) {
    val month = insight.month
    when (insight.role) {
        ShowRole.HABIT, ShowRole.FOUND, ShowRole.CAME_BACK -> StoryMonthDays(story.month, month.days, spot, colors, clock, PICTURE_MS)
        ShowRole.TO_THE_END, ShowRole.DIP_IN -> StoryEpisodes(month.episodes, spot, colors, clock, PICTURE_MS)
        // The episodes the number counts are full.
        ShowRole.ARCHIVE -> StoryEpisodes(month.fresh.map { if (it) 0f else 1f }, spot, colors, clock, PICTURE_MS)
        ShowRole.DAY_ONE -> StoryEpisodes(month.fresh.map { if (it) 1f else 0f }, spot, colors, clock, PICTURE_MS)
        ShowRole.CLOCK -> StoryDayShares(month.parts, month.otherParts, stringResource(R.string.history_story_legend_show) to stringResource(R.string.history_story_legend_others), spot, colors, clock, PICTURE_MS)
    }
}

/** Each role's number has its own shape. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShowRole.shape(): Shape = when (this) {
    ShowRole.HABIT -> MaterialShapes.Cookie9Sided
    ShowRole.ARCHIVE -> MaterialShapes.Cookie6Sided
    ShowRole.DAY_ONE -> MaterialShapes.Sunny
    ShowRole.CLOCK -> MaterialShapes.Cookie12Sided
    ShowRole.TO_THE_END -> MaterialShapes.Cookie7Sided
    ShowRole.DIP_IN -> MaterialShapes.Cookie4Sided
    ShowRole.FOUND -> MaterialShapes.Clover8Leaf
    ShowRole.CAME_BACK -> MaterialShapes.Cookie9Sided
}.toShape()
