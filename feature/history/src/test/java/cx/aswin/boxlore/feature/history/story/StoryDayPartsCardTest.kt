package cx.aswin.boxlore.feature.history.story

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.feature.history.insights.DayPart
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A part of the day names its total only when its show isn't all of it ("15 h of your 15 hours"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w500dp-h1000dp-mdpi")
class StoryDayPartsCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the part's total shows only when the show is some of it`() {
        val hour = 60 * StoryFixtures.MINUTE
        val evening = PartLead(DayPart.EVENING, StoryShow("vc", "The Vergecast", null, 10 * hour), totalMs = 21 * hour)
        val night = PartLead(DayPart.NIGHT, StoryShow("sh", "Sherlock Holmes Short Stories", null, 15 * hour), totalMs = 15 * hour + StoryFixtures.MINUTE)
        val insight = StoryInsight.DayParts(1f, evening, night)
        val story = MonthStory(StoryFixtures.december, 36 * hour, listenedDays = 9, episodes = 30, shows = 2, previousMonthMs = null, insights = listOf(insight))
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.size(400.dp, 890.dp)) {
                    StoryDayPartsCard(story, insight, rememberStoryPalette(), rememberStoryClock(key = 0, paused = false, stopAtMillis = StoryMotion.CARD_MS))
                }
            }
        }
        compose.onAllNodesWithText("of your 21 hours", substring = true).assertCountEquals(1)
        compose.onAllNodesWithText("of your 15 hours", substring = true).assertCountEquals(0)
    }
}
