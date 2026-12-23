# `:feature:history`

## Purpose

Owns Listening history on the app's `library/history` route: an Insights tab (where it opens), a Timeline tab, and the monthly story with Echo. It reads the whole history and the timed listening per day through `ListeningHistoryPort` (`:core:domain`); it does not own history storage, sync, playback or listening analytics, which stay in `:core:playback`, `:core:database` and `:core:catalog`.

## Public API

- `HistoryScreen(viewModel, onBack, onEpisodeClick, onExploreClick, onPlayEpisode, onOpenShow)`: the screen with its Insights | Timeline switcher and the story dialog.
- `HistoryViewModel(port, zoneId, now, storySeen, markStorySeen)`. The app wires the port to `PlaybackRepository` and the story's seen month to `UserPreferencesRepository.seenListeningStoryStream` / `setSeenListeningStory`.
- `HistoryTab` (`INSIGHTS`, `TIMELINE`), `TimelineUiState`, `InsightsUiState` (with its `StoryShelf`) and `StoryUiState`.
- `story.StoryPlayer` / `story.StoryDialog`: the monthly story, built from a `story.MonthStory`.
- `timeline.JumpToDayContent`, `JumpToDayHandle` and `JumpToDayState`: public so review captures can draw the Jump to a day sheet's content.

## Timeline

- `HistoryTimelineLogic` builds months of days or shows from the whole history and the listening per day, with search and filters.
- Rows play from their cover or open the episode; their menu opens the show or removes the row with Undo.
- Jump to a day is a calendar of listened days. A day goes to its own place in the Timeline, else the nearest later one.
- Scroll requests (`TimelineScrollTarget`: a day, or the In progress filter) go through `followTimelineScrolls`; a newer request replaces one still waiting.

## Insights

- `InsightsLogic` turns the selected period's listening into the tab's cards: when in the day you listen (the header), total time and streak, genres against the period before, top shows, this month's days, records, shows you finish and what you left part way. A card the listening can't tell is left out.
- The header's curve (`InsightsClock`) reads the hours of the period's plays (`ListeningHistoryPort.listeningByHour`). When those hold under 80% of the listening, it uses each day's parts of the day and names no exact hour.
- Genres (`InsightsGenres`) and finishes come from the monthly story's own patterns, and the cards take the story's palette, headlines and shapes.
- With fewer than five timed days, Insights shows what the episode history alone can say (`InsightsEarly`).

## Monthly story

- A story works for any month with something played. It tells what each show was to the listener (`StoryShowRoles`: the one they never skipped, their night show, the one they are catching up on) and what the month says about them (`StoryFacts` and `StoryTimeFacts`, with the patterns in `StoryPatterns` and `StoryChangePattern` that are only there when they are clear). Every fact is worked out and scored by how far it is from what is usual; `StoryTypical` holds what is usual for most listeners, measured over all of them.
- From the first of a month, the month before has a story, and so does every month before it. `StoryLogic.months` lists them and `StoryLogic.build` makes one. `StoryPicks` keeps up to three cards about shows, each another show in another role, and three or four about the listener, on topics no other card has, and falls back to the most played show, so no month is left without a card. The strongest (`MonthStory.lead`) also makes the entry card's teaser and the share card; a show or episode left behind comes last and leads only when it is all there is.
- `StoryListening` splits the listening into months. It counts episodes played for at least a minute, without boxlore's own briefs. A month from before listening was timed comes from the episode history instead, which keeps only the last play of each episode, so one played again later belongs to the later month. Its story counts episodes, says nothing about hours, times of day or finishing (`MonthStory.timed`), and leaves out episodes that were only marked as played. In a timed month an episode counts as finished only when at least half of it was heard, and nothing is said about finishing when the history misses more than one in ten of the episodes (those the listener marked as played themselves). The binge's clock times come from that day's single plays (`ListeningHistoryPort.playsOnDay`); without them its card shows only the episodes.
- Headlines, teasers and share lines come from `StoryText`, `StoryRoleText` and `StoryFactText`; show and episode names have any length, so `StoryFitText` shrinks text to its room before cutting it. Show names inside sentences are marked with `StoryNames.mark` when filled in, and take the card's name colour (`StoryColors.names`).
- Insights opens last month's story from an entry card that says New until opened; older months come from Earlier stories; Share your listening opens the latest at its share card.
- Echo says one line a card (`StoryEchoLines`, `res/values/story_echo_lines.xml`). Special situations speak when they fit; otherwise a seed picked when the story opens chooses among the situations that fit. Genres and the finish rate come in `StoryEchoFacts`.
- Lines fill facts through `StoryEchoLines.PLACEHOLDER`, which escapes both braces because Android's ICU regex rejects a bare `}`. A line naming a missing fact, or too long once filled, gives way to the next.
- The story is a fixed frame scaled to fit the window, growing a little on wide windows, with a minimum scale below which it scrolls. On a spanned foldable it keeps to one side of the hinge (`boxloreFoldSafeViewport`). When there is room beside the frame, round previous, pause and next buttons sit there.
- Cards advance on a timer; tapping moves back or forward and holding pauses. With TalkBack on, or while part of the card is off screen (the frame scrolls), cards wait to be moved on, and a card that waited keeps waiting once the window grows; with animations off, each card shows its final state.
- The story dialog draws under the system bars (`StoryWindowBars`), choosing bar icon colours that read on the card (`StoryWindowLogic`).
- `StoryPalette` turns the story's colours to the current theme's hue; Echo's accents come from `EchoAccents`. `StoryScene` stages each card: `StoryTone` gives some cards colours of their own and the others colours neither neighbour has, and Echo changes sides.
- `StoryEcho` hops Echo between cards and plays each card's act; the hop and the act are separate players and `StoryEchoHandoff` swaps them so Echo never jumps in size.
- Sharing renders the share card and sends it through `ShareManager.shareImage`. The story has no sound.

## Adaptive layouts

Window gates and state retention follow [`ARCHITECTURE.md#adaptive-ui-and-state`](../../ARCHITECTURE.md#adaptive-ui-and-state). On upright phones the header fills the top of the window and the bar takes its colour (`HistoryHeader`, `HistoryTopBar`); elsewhere it is a card under the bar. Wide content lets Insights pair its cards in two columns, and `InsightsPlace` brings the listener back to the same card when the columns change. The Timeline keeps the Reading card column. Each tab keeps its scroll position while the other is open, the open story lives in the ViewModel, and the story frame keeps its card through resizing and rotation.

## Internal structure

```text
src/main/java/cx/aswin/boxlore/feature/history/
  HistoryScreen.kt, HistoryScreenEffects.kt  # screen, tab switcher, screen effects and Timeline scrolls
  HistoryTopBar.kt                           # the bar over either tab's header
  HistoryViewModel.kt, HistoryVisit.kt       # tabs, filter, grouping, search, period, stories; visit analytics
  HistoryDialogs.kt, HistoryEmptyState.kt, HistoryLoading.kt
  HistoryText.kt                             # historyTextStyle
  timeline/                                  # Timeline tab, rows, show cards, Jump to a day, fast scroller
  insights/                                  # Insights tab: header, logic, cards, wording
  story/                                     # monthly story: logic, cards, Echo lines and motion,
                                             #   patterns, palette, window, entry card
src/main/res/values/story_echo_lines.xml
```

## Dependencies

- → `:core:model`, `:core:catalog` (translated genre names), `:core:domain`, `:core:designsystem`, `:core:analytics`.
- Libraries: Compose, Material 3, lifecycle, Material Color Utilities (story palette), Coil through `OptimizedImage`; tests add Robolectric for dates written in the listener's language.
- Feature modules never depend on other features, and never call PostHog directly; analytics go through `:core:analytics`.

## Threading / lifecycle

- `HistoryViewModel` is scoped to the History navigation entry. It builds each tab on `Dispatchers.Default` and only while that tab is open (`whileOpen`).
- The port's whole-history reads are throttled in `:core:playback`, so playback progress does not rebuild the screen on every tick.
- A story is built once when it opens, from the history as it is then.
- Story motion runs on one clock per card that stops once the card settles; Echo's clock pauses with the story and in the background.

## Persistence & identity

- `seen_listening_story` (`:core:prefs`): the last story month opened, as `yyyy-MM`.
- Echo sequence ids read by name from `assets/echo-character/manifest.json` (`:core:designsystem`): `story-hello`, `story-hop`, `story-<outfit>` and `story-<outfit>-still` (`EchoOutfit`).
- Episodes played from the history use entry point `library_history`.
- Analytics: the screen sends `library_destination_viewed`; tabs, Jump to a day, the clear confirmation, the story and each story card send `screen_viewed`; sharing sends `share_content`. Events are listed in [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md).

## Testing notes

Hermetic JVM tests live in `feature/history/src/test`, using fakes from [`:core:testing`](../../core/testing/README.md).

| Area | Tests |
| :--- | :--- |
| ViewModel, tabs and stories shelf | `HistoryViewModelTest` |
| Timeline | `HistoryTimelineLogicTest`, `TimelinePiecesTest`, `TimelineTimeFormatTest`, `TimelineScrollFollowTest` |
| Insights and the bar | `InsightsLogicTest`, `BarPlaceTest` |
| What a story tells, its order and layout | `StoryPatternsTest`, `StoryLogicTest`, `StoryNamesTest`, `StoryMonthFitTest`, `StoryDayPartsCardTest`, `StorySharePictureTest` |
| Echo lines, assets and handoff | `StoryEchoLinesTest`, `StoryEchoAssetsTest`, `StoryEchoHandoffTest` |
| Screen in the app shell (`:app`) | `HistoryTabsStateTest`, `HistoryControlsTest`, `HistoryTimelineGroupingTest` |

Text uses `historyTextStyle`, because copying a theme style with another `fontWeight` keeps the font's own weight. `HistoryTabletAuditCaptureTest` in `:app` writes local review captures; see [`docs/TESTING.md#screenshots`](../../docs/TESTING.md#screenshots).

```bash
./gradlew :feature:history:testDebugUnitTest
```

## CI relevance

- `unit-tests.yml` runs History JVM tests in the features shard and includes the module in merged coverage verification; the `:app` History tests run in the app shard.

## See also

- [`ARCHITECTURE.md`](../../ARCHITECTURE.md)
- [`docs/TESTING.md`](../../docs/TESTING.md)
- [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md)
- [`:feature:library` README](../library/README.md)
- [`:core:designsystem` README](../../core/designsystem/README.md)
- [`:core:playback` README](../../core/playback/README.md)
