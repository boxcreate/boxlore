package cx.aswin.boxlore.feature.home

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.playback.UnfinishedEpisode
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpAction
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpUndo
import cx.aswin.boxlore.core.testing.PhoneGoldenConfiguration
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import cx.aswin.boxlore.feature.home.components.UnfinishedCardUi
import cx.aswin.boxlore.feature.home.components.UnfinishedEpisodesCard
import cx.aswin.boxlore.feature.home.components.UnfinishedEpisodesSheet
import cx.aswin.boxlore.feature.home.components.UnfinishedListActions
import cx.aswin.boxlore.feature.home.components.UnfinishedQuestionSheet
import cx.aswin.boxlore.feature.home.components.homeMixModuleColor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Review captures of Home's tidy-up for `-PtabletCaptures=audit` (never phone goldens): the card as
 * it sits at the foot of Daily Mix, the list of unfinished episodes with the swipe hint and with a
 * row's Undo, and the one-time automatic clean-up question. Outside audit runs the matrix is empty,
 * so CI runs nothing here. `-PauditSizes` picks the sizes.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnfinishedTidyUpAuditCaptureTest(private val configuration: PhoneGoldenConfiguration) {
    @get:Rule val fixture = PhoneGoldenRule(configuration)

    private val titles = listOf(
        "The Fall of Constantinople, Part 2: The Last Emperor",
        "Why we sleep less than our grandparents",
        "A Thanksgiving Dinner for \$100? Yes, It's Possible",
        "Inside the hunt for the world's rarest mushrooms",
        "Ep. 214 — What the deep sea taught us about time",
        "The quiet genius of public libraries",
        "Interview: building a city from scratch",
    )
    private val episodes = titles.mapIndexed { index, title ->
        UnfinishedEpisode(
            episodeId = "ep-$index",
            podcastId = "show-$index",
            title = title,
            podcastName = if (index % 2 == 0) "The Rest Is History" else "Curious Minds Weekly",
            imageUrl = PhoneGoldenRule.ARTWORK_URL,
            podcastImageUrl = null,
            progressMs = 1_200_000L,
            durationMs = 3_600_000L + index * 300_000L,
            lastPlayedAt = System.currentTimeMillis() - (9L + index * 6L) * DAY_MS,
        )
    }
    private val totalLeftMs = episodes.sumOf { (it.durationMs - it.progressMs).coerceAtLeast(0L) }

    @Test
    fun card() {
        fixture.prepare()
        fixture.setContent {
            Themed {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    // As on Home: the Daily Mix panel's 16dp margin, then the card's own 16dp inset.
                    Column(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(homeMixModuleColor()).padding(vertical = 16.dp)) {
                        UnfinishedEpisodesCard(UnfinishedCardUi(episodes, totalLeftMs, onReview = {}, onMarkAll = {}, onHide = {}), Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
        fixture.capture("home-unfinished-card")
    }

    @Test
    fun list() = list("home-unfinished-list", ui(showSwipeHint = true))

    @Test
    fun listWithUndo() = list(
        "home-unfinished-list-undo",
        ui(showSwipeHint = false).copy(listSnack = TidyUpSnack(1L, TidyUpMessage.ARCHIVED_ONE, 1, UnfinishedTidyUpUndo(UnfinishedTidyUpAction.NOT_FOR_ME, episodes.take(1)))),
    )

    @Test
    fun question() {
        fixture.prepare()
        fixture.setContent {
            Themed {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    UnfinishedQuestionSheet(onAnswer = {})
                }
            }
        }
        fixture.capture("home-unfinished-question", allWindows = true)
    }

    private fun ui(showSwipeHint: Boolean) = UnfinishedTidyUpUi(episodes = episodes, totalRemainingMs = totalLeftMs, listOpen = true, showSwipeHint = showSwipeHint)

    private fun list(name: String, ui: UnfinishedTidyUpUi) {
        fixture.prepare()
        fixture.setContent {
            Themed {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    UnfinishedEpisodesSheet(
                        ui = ui,
                        listState = rememberLazyListState(),
                        snackbarHostState = remember { SnackbarHostState() },
                        actions = UnfinishedListActions(onClose = {}, onAct = { _, _, _ -> }, onMarkAll = {}, onStartAllOver = {}, onUndo = {}, onSnackDone = {}),
                    )
                }
            }
        }
        fixture.capture(name, allWindows = true)
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) = BoxLoreTheme(darkTheme = configuration.dark, dynamicColor = false, content = content)

    companion object {
        private const val DAY_MS = 24L * 60L * 60L * 1_000L

        /** A small phone, a common phone with larger text and in German, and a tablet window. */
        private val SIZES = listOf(
            PhoneGoldenConfiguration(320, 640, false),
            PhoneGoldenConfiguration(360, 800, false),
            PhoneGoldenConfiguration(360, 800, false, fontScale = 1.3f),
            PhoneGoldenConfiguration(360, 800, false, locale = "de"),
            PhoneGoldenConfiguration(412, 915, false),
            PhoneGoldenConfiguration(1_000, 780, false),
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun configurations(): List<Array<Any>> =
            if (System.getProperty("boxlore.tabletCaptures") == "audit") PhoneGoldenConfiguration.auditMatrix(extra = SIZES) else emptyList()
    }
}
