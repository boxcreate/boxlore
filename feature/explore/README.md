# `:feature:explore`

## Purpose

Owns the Explore tab (For You and Top browse, genre and mood topics, show and episode search) and the Lore tab (its questions and their history), with their local UI state.

It does not own recommendation engines, ranking models, network clients, preference storage, playback services or other feature screens; those come from core modules through app wiring. Routes belong to `:app`.

## Public API

Used by `:app` navigation:

- `ExploreScreen` / `ExploreViewModel`: the `explore` route. The ViewModel takes the initial `category` and `tab` route arguments.
- `ExploreScreen.searchRequested` / `onSearchRequestHandled`: set by the shell when the Explore tab is tapped again on Explore. Search opens focused (closing an open topic first; an open search keeps its query and mode), and the request is handled once.
- `LearnScreen` / `LearnViewModel`: the Lore deck on the `learn` route. The screen receives the app's shared `PlaybackRepository` and an `onQueueEpisode` callback; it never creates playback objects.
- `LearnHistoryScreen` / `LearnHistoryViewModel`: Lore history on `learn/history`, each question in its own look (`LoreLook`), grouped by day (`LearnHistoryGrouping`) with All, Queued and Skipped filters, and restore, remove and clear all.
- `LearnCuriosityHistoryStore`: Lore history and dismissed IDs, stored through `BoxcastPrefs`. The app creates it per route and passes it to `LearnViewModel`.
- `LearnCuriosityCard`: the curiosity card UI model, mapped from network DTOs and history entries.

## Browse

- Browse pages in visual order For You → Top, keeping tab IDs `1` / `0` (`ExploreTabPagerLogic`). Swipes and tab taps drive the same pager, and each tab keeps its own grid position.
- The first tab is For You unless Appearance **Default tabs** says Top, a genre category is given (always Top), or the route names `tab` (`trending`, `top`, `for_you`). `ExploreDefaultTab.resolveIndex` in `:core:prefs` decides.
- With the **Picked for you** switch off (`DiscoverySections.pickedForYou`), Explore shows Top alone with no switcher and makes no recommendations request; a fetch already running cannot publish.
- For You reads the same recommendations payload as Home: it hydrates from the shared `BoxcastPrefs` cache, refreshes through `PodcastRepository.getHomeRecommendations` with region and content languages, and writes the cache back. A failed request keeps the picks already shown; with none, one refused until the phone passes the quick check shows a notice that starts it (`ExploreQuickCheck`).
- Top shows charts (**Top charts**) or a genre's top shows, each numbered by its place; on tablets the number 1 leads and the rest are ranked rows in two or three columns (`ExploreChartRow`). A chart or chart page that couldn't be read shows **Try again**, and a failed page never ends the chart (`ExploreTopChartPaging`). The genre row (`ExploreGenreSelector`) shows All and the top genres, with **More** opening the rest; the sheet stays open across window changes. Genre tags use the translated genre name and never show the placeholder.
- Mood topics (`ExploreVibeChipRow`, translated titles from `CuratedMoods`; with Home's stored server section, its drawable rows lead, so Home's See all lands on matching chips) open a topic destination loaded with `readCuratedPodcasts` for the listener's region and languages. The heading looks the mood up by collection ID (icon and subtitle); a server row's collection shows its icon only; a topic that couldn't be read shows **Try again** (`ExploreRetry.TOPIC`), or the quick check notice when it was refused for the check. Back, toolbar or predictive, returns to the saved browse position.
- The header collapses as the feed scrolls down and returns on upward scroll, at the top or on a mode change (`ExploreChromeScrollLogic`); the For You / Top switcher stays visible.
- Cards are the shared discovery cards from `:core:designsystem`; list keys go through `LazyListKeyPolicy` so duplicates never collide.

## Search

- **Find a show** searches show titles as you type after a short debounce. Catalog matches arriving later are prepended, and the grid stays pinned to the top (`ProgressiveSearchScrollLogic` in `:core:designsystem`); the matching shows lead with no heading, looser matches follow under **Also found**, and both show as list rows with the show's maker (`ExploreShowResultRow`), in one, two or three columns by window width.
- **Ask anything** searches shows and episodes by meaning. It waits longer before sending, so partial queries are not sent, and shows one complete result set behind a loader: a **Related shows** rail, then episodes.
- The search landing lists **Explore collections** for Find a show and fixed example questions for Ask anything (`ConceptSearchIdleLogic`): four on short windows, six on tall phones and tablets. Empty and no-match states explain what to try; a show search that couldn't be read shows **Try again** instead (`ExploreLoadFailures`). An Ask anything search refused until the phone passes the quick check offers **Start check** (`ExploreRetry.QUICK_CHECK`, through the view model's `quickCheck`); once it passes, every read it held back is read again.
- Search mode and open search state survive resizing across the tablet gates.

## Lore

- `LearnViewModel` loads curiosity pages through `PodcastRepository.getCuratedCuriosity`, skipping dismissed IDs and cards of hidden shows (its `hiddenShowIds` flow, which also takes them out of the shown deck), and shows `LearnUiState.CaughtUp` when a scan finds no unseen card. A scan reads a bounded number of pages (`findFirstUnseenCuriosityDeck`); each Check for new cards reads page 1 past the cache, then carries on where the last one stopped (`CuriosityScanResume`). A failed check keeps the deck and its paging.
- Each question fills the page, its first word large inside a Material shape. That word picks the shape and the page's colours (`LoreLook`), and `spreadRepeats` keeps two alike apart in the deck.
- Swiping up, or the next question's button, moves on; swiping down goes back to the ones passed since the last refresh. Moving on records `LearnHistoryAction.DISMISS`, going back takes it out again, and Add to queue records `QUEUE` without leaving the question. Arrows show the ways a swipe can go; screen readers get the same turns as actions on the question.
- Ranking feedback records each card shown, every queue, and a skip only after the card stayed on screen long enough to be read.
- Tapping a question turns its shape over to a hint of the answer, and swiping turns the page from either side. Where the window already shows the hint beside the shape (`LoreFrame.opens`), or there is none, a tap opens the episode instead; so does the episode's row. Play starts the episode with the `LEARN` entry point, or toggles it when it is already playing; a ring around the shape follows its progress.
- `LoreFitter` measures the question against the shape's outline. It stays inside while it can be read there; otherwise only the first word does, and the rest is set on the page, scrolling if it must, so text never touches an edge or loses words. A hint follows the same rule, clear of its **Back to question** button, and gives up the episode's row before it scrolls.
- Restoring a history entry puts the card back into the deck the next time Lore resumes.

## Internal structure

```text
src/main/java/cx/aswin/boxlore/feature/explore/
  ExploreScreen*.kt, ExploreViewModel.kt  Explore route
  ExploreFeaturedRows.kt                  featured rows on browse and search
  ExploreSearchGridItems.kt               Find a show and Ask anything results
  LearnScreen.kt, LearnViewModel.kt, LearnPagination.kt
  LearnHistory*.kt                        Lore history: screen, rows, day groups, ViewModel
  LearnCuriosityCard.kt, LearnCuriosityHistoryStore.kt
  Lore*.kt      parts Lore shares with its history: header, control feedback, player clearance
  lore/         the Lore page: looks and outlines, text fitting, window layout, turning, drawing the
                shape and its hint side, loading and message pages
  components/   browse headers, cards, genre and tab selectors, search results and
                suggestions, topic results and transition, skeletons, empty states
  logic/        pure decisions: browse, tab pager, header scroll, shared recommendations,
                For You refresh, load failures, the quick check and Top chart paging, search landing examples, Lore deck shuffle
src/main/res/values/strings.xml
```

## Dependencies

- Project: `:core:designsystem`, `:core:catalog`, `:core:playback`, `:core:model`, `:core:network`, `:core:analytics`, `:core:ranking`, `:core:prefs`.
- Libraries: Compose Material 3, Activity Compose (predictive Back), Navigation, lifecycle, Coil, AndroidX Graphics Shapes, kotlinx serialization. Tests add `:core:testing`, JUnit 5, Turbine, coroutines-test, Robolectric and Compose UI test.
- No feature → feature edges. Analytics go through `:core:analytics` (`AnalyticsHelper`), never PostHog directly. See [`ARCHITECTURE.md`](../../ARCHITECTURE.md#dependency-direction).

## Threading / lifecycle

- ViewModels are scoped to their navigation entries; repositories, playback, ranking feedback and prefs are application-scoped instances from app wiring.
- UI runs on the main thread; search, recommendations and Lore pages use suspend APIs. Reading the shared recommendations cache runs on `Dispatchers.IO`. For You refreshes only while the screen is started (`ExploreForYouRefreshPolicy`), keyed on region, content languages, followed shows and the Picked for you setting. The first key, a region or language change and switching it on refresh at once; follow changes alone are throttled; stale picks refresh once on showing or while shown; an unchanged key asks nothing else. A failure, or an answer that only brings back the last good picks, retries with a capped backoff without showing the loading state again. A newer refresh cancels the older one, which never publishes.
- Search queries are debounced in the ViewModel, so only the latest query in each mode is sent.
- Lore motion and colour are read in draw and graphics layers, so swipes don't recompose the page each frame.
- Explore and Lore follow the window shell's pane on tablets and foldables; see [adaptive UI and state](../../ARCHITECTURE.md#adaptive-ui-and-state).

## Persistence & identity

- This module owns no storage files. Through `:core:prefs` it uses `BoxcastPrefs` keys `cached_recommendations` (shared with Home), `learn_curiosity_history` and `dismissed_curiosities`, and DataStore keys `explore_default_tab` and `discovery_picked_for_you`.
- Network DTOs map to feature UI models before entering UI state; episode and show IDs come from core modules.
- Pager tab IDs `0` (Top) and `1` (For You) and the route's `tab` values are stable.
- Compose test tags used by JVM tests: `explore_browse_pager`, `explore_feed_<tab>`, `explore_header_container`, `explore_search_switcher`, `explore_search_loading`, `explore_topic_toolbar`, `explore_topic_back`, `explore_topic_search`, `explore_rank_badge`, `explore_taste_badge`, `lore_deck_header`, `lore_question`, `lore_next`, `lore_source`, `lore_opened`, `lore_back`, `lore_loading`, `lore_arrow_up`, `lore_arrow_down`, `learn_history_row`.
- Page views (`TrackScreenView`): `explore` and `learn`, then `explore_top`, `explore_for_you`, `explore_search_shows`, `explore_search_episodes`, `explore_topic`, `learn_history` and `learn_history_clear_confirmation`. For You impressions and taps are separate events. See [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md).

## Testing notes

Hermetic JVM tests live in `feature/explore/src/test`, logic on plain JVM and screens on Robolectric with offline fixtures. `ExplorePhoneGoldenTest` and `ExploreTabletAuditCaptureTest` are local-only captures; see [`docs/TESTING.md`](../../docs/TESTING.md#screenshots).

| Area | Test classes |
| :--- | :--- |
| Browse tabs, pager and Picked for you | `ExploreTabPagerTest`, `ExploreTabPagerLogicTest`, `ExploreBrowseLogicTest` |
| Shared recommendations, For You refresh | `ExploreSharedRecommendationsLogicTest`, `ExploreForYouRefresherTest` |
| Header scroll | `ExploreChromeScrollLogicTest` |
| Topics | `ExploreTopicResultsTest` |
| Search | `ExploreSearchRequestTest`, `ExploreSearchLandingTest`, `ExploreSearchResultsTest`, `ConceptSearchIdleLogicTest` |
| Tablet grids and resizing | `ExploreGridResizeTest`, `ExploreTabletFeaturedTest` |
| Lore deck and history | `LearnDeckLogicTest`, `LearnDeckTurnTest`, `LearnPaginationTest`, `LearnCuriosityHistoryStoreTest`, `LearnHistoryActionTest` |
| Lore page in every window and text size | `LoreScreenTest`, `LoreFitTest`, `LoreTabletPaneSizeTest` |
| Lore looks and turning | `LoreLookTest`, `LoreTurnTest` |

```bash
./gradlew :feature:explore:testDebugUnitTest
```

## CI relevance

- `unit-tests.yml` runs this module's JVM tests in the features-b shard and includes it in merged coverage; local captures stay out of it.
- `scripts/ci/check-feature-no-posthog.sh` guards direct PostHog use.

## See also

- [`ARCHITECTURE.md`](../../ARCHITECTURE.md)
- [`docs/TESTING.md`](../../docs/TESTING.md)
- [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md)
- [`:app` README](../../app/README.md)
- [`:core:prefs` README](../../core/prefs/README.md)
- [`:core:designsystem` README](../../core/designsystem/README.md)
- [`:feature:home` README](../home/README.md)
