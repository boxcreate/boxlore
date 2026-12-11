# `:feature:home`

## Purpose

Owns the Home tab: hero carousel, Your shows (pins, Daily and Offline mixes, the selected show), Brief card, discovery sections, campaign logo, NPS survey, review prompt and debug screen. It presents injected core data; settings, catalog, ranking and playback live elsewhere.

## Public API

- `HomeRoute`: the Home destination on the app's `home` route; calls `onInitialContentReady` once the first loaded feed has committed two frames.
- `HomeScreen`, `HomeScreenCallbacks`, `HomeFeedCallbacks`, `HomeUiState`, `HomePlaybackUi` and `HomeSheetUi`: the screen and its state, used by app shell tests.
- `HomeViewModel`, built by `HomeViewModelAssembler` (`create` / `factory`) from `HomeViewModelDeps`.
- `SmartHeroItem` and `HeroType`: hero items passed to the app's navigation.
- `HeroStylePreview`: any hero style scaled into given bounds, for Settings previews.
- `ModeSwitchState`: an app-wide flag that hides the mini player during a mode switch.
- `DebugScreen` and `DebugViewModel`: learner, playback, flag, NPS and campaign diagnostics on the app's `debug` route, opened by long-pressing Home's Settings.
- Campaign logo: the `HomeCampaigns` port, `LocalHomeCovered` and the `LottieCampaignArtDecoder` art check, wired by `:app`; `CampaignLogo` replaces the wordmark, plays its loops, rests on the still, changes only at boundaries and waits while Home is covered.

## Your shows

- The cover picker lists subscriptions. Up to five pinned shows lead in pin order, then ranked order. With more than one show, Mix comes first; with one, that show is selected.
- Long-pressing a cover opens a Pin / Unpin menu; a sixth pin is refused with a snackbar. Pins go through `UserPreferencesRepository.toggleHomePinnedPodcastId`.
- The order uses `:core:ranking`'s Your shows score with a small hysteresis (`HomeShowsOrderLogic`). Subscription and pin changes update covers at once without scoring.
- The mix heading defaults to **Daily Mix**. It becomes a Daily / Offline dropdown only with at least two subscriptions and one unfinished downloaded episode; the choice persists.
- Offline lists unfinished downloads newest first, capped, and links to Library Downloads. The header play button queues the selected mix with `PlaybackEntryPoint.HOME_MIXTAPE`.
- Selecting a show lists its episodes by `HomeShowEpisodesLogic`: unfinished among the newest 50, or for a show heard in order, the one in progress and unfinished ones after the furthest finished (trailers skipped), loaded from the listener's place by `SeriesEpisodesLoader`. With nothing left, the latest episodes show as caught up; a failed load offers Try again (`SelectedShowLoadTransitions`). Daily mix's next in-order episode follows these rules.
- The selected show's episode list has one writer, the selected-show collector (`observeSelectedPodcast` in `HomeViewModelSelected.kt`). Base Home updates carry the list over (`withSelectedShowFrom`) instead of replacing it.
- The selected list reloads in place when its feed refreshes (`HomeForegroundSyncLogic`).
- Serial next-up and catch-up read listening under every ID of a show and episode (`Podcast.listenerShowIds`, `HomeSerialLogic.idInList`, `HomeCatchUpLogic.underEveryId`); see [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md).

### Ranking budget

- Home never ranks Your shows, Daily Mix or discovery, or reads unfinished episodes (`HomeTidyUpRefreshGate`), per playback tick or per synced row. `HomeYourShowsRanker` decides when a ranking pass runs; `HomeRankingBudgetTest` guards it.
- A pass runs on the first assembly; once after synced catalog changes settle (`settledCatalogChanges`: new or serial-next episodes, imported or synced subscriptions, rate-limited during long syncs); and when Home starts after an episode was started or finished, or on an old snapshot. A restart-setting change rebuilds Daily Mix alone.
- Discovery rows re-rank only when their candidates change or on a ranking pass, never on raw history.
- Shows hidden everywhere leave discovery, the kept Daily Mix and Because you like (never as its seed) after ranking (`HomeHiddenShowsLogic`), so hiding or unhiding one never ranks again.

### Unfinished episodes

- `UnfinishedTidyUpController` (in `HomeViewModel`) drives the card under Daily Mix, the list and the one-time question (`UnfinishedTidyUpHost`) via `:core:playback`'s `UnfinishedEpisodeStore`; actions apply in memory with Undo and request one ranking pass.
- The card needs three episodes idle a week (7–30 days with clean-up on); × hides it 14 days. The clean-up question follows the first Mark all played's snackbar; the clean-up runs at most daily on Home start, skipping the playing episode.

## Hero styles

The carousel shows Resume, then new episodes (newest first, grouped into a collection card when there are several), then Spotlight chart or trending picks (`HomeHeroLogic`). The style comes from `HeroCardStyle` in `:core:prefs` through `LocalHeroCardStyle`; style settings: [`feature/settings/README.md`](../settings/README.md).

- **Block** (`HeroCard`, `HeroGridCard`): a solid colour card beside a square cover.
- **Cover** (`CoverHeroCards.kt`), the default: the cover fills the card and fades into a shade behind the words.
- **Duotone** (`DuotoneHeroCards.kt`): the cover redrawn in two tones of one colour, with the words on it.
- **Tide** (`TideHeroCards.kt`): the whole cover above a wavy panel with a Play disc ringed by progress.
- **Halo** (`HaloHeroCards.kt`): a cookie-shaped cover inside a progress ring on a tinted card.
- **Marquee** (`Marquee*.kt`): one full-width card under a frosted top bar, next covers beside Play. Its words fade under the bar as Home scrolls; cards advance on their own except while touched, scrolled away, under TalkBack or with animations off.

Shared rules:

- Styles share ordering, playback, details and analytics callbacks; colours follow `LocalHeroCoverShade`.
- With a campaign hero entry (`HomeRoute`'s `campaign`), every style draws its slide (`PromoHeroCards.kt`) from payload text and pre-decoded art (`HeroPromoArt`), first or after a leading Resume card (`HeroPages`); analytics positions skip it; `HomeSectionsUiState` keeps the listener's card. Its animation plays once when settled, resting on the still (`PromoHeroMotion.kt`).
- Every style ships its own loading and slide skeletons (`HeroSkeletonCards.kt`, `PromoHeroSkeletonCards.kt`); `HeroSkeletonCardsTest` fails for any `HeroCardStyle` without both.
- `homeHeroStyle` shows Cover for Marquee on tablets, keeping the saved choice. `homeHeroHeight` fits the hero between the bars above a tabletop fold and shortens on sideways phones and split-screen halves to a floor that grows with text size. Below `ShortHeroHeight`, Halo shows as Cover and titles keep to two lines.
- `ResponsiveHeroCarousel` and its skeleton show one large card and a peek in compact windows, a row of whole cards on tablets and sideways phones, and one full-width card in narrow panes; a small end padding avoids a material3 crash (`HeroCarouselEndTest`).

## Discovery and switchable sections

- Below Your shows: **Because you like**, **Picked for you**, time-of-day picks under a daypart greeting, and **Explore shows** with genre chips.
- The Brief, Picked for you, Because you like and time-of-day picks can be switched off (`DiscoverySections` in `:core:prefs`); the rest always stay.
- Non-Brief switchable sections load through `collectDiscoverySection`, keyed on their region, languages or daypart; off clears it with no request. With `home_server_rows` on, one server answer gives the time-of-day header and rows when drawable, else the built-in section shows (`HomeSectionController` decides when to ask, `HomeSectionLogic` what to draw; [details](../../docs/recommendation-system.md)).
- Picked for you loads after trending (`loadRecommendations` in `HomeViewModelSections.kt`); a failed request keeps shown picks and saves nothing (`applyHomeRecommendations`).
- The Because you like seed rotates across morning, afternoon and night slots (`BecauseYouLikeRotationLogic`); a show picked in `ChangeRecommendationPodcastSheet` stays until reset.

## Brief

- The Brief card stays until the listener finishes that day's edition or hides it (for today or always, the Brief section's switch).
- The edition loads apart from discovery (`HomeViewModelBriefing.kt`), never changing the app region; a failed same-edition refresh keeps the card.
- Brief play uses `briefingShowPodcast` from `:core:designsystem` (the same identity as the Brief screen) and `PlaybackEntryPoint.BRIEFING`. Missing chapter or transcript links come from `:core:catalog` `BriefingLinks`.

## NPS survey and review prompt

- Home owns the NPS survey. `EngagementPromptCoordinator` (`:core:catalog`) decides it at a finish moment; `NpsSurveyController` runs the steps (score, one follow-up by score band, thanks) and sends survey events through `:core:analytics`.
- `NpsSurveyHost` waits while something plays, drops a survey past its finish moment, and counts it shown only on screen with Home resumed. Long-pressing Feedback opens it outside the schedule.
- On tablets the survey is a centered dialog, keeping its step and answer across window changes.
- The review prompt counts only episodes played to the end since install (`countFinishedSince`). `ReviewPromptRecorder` holds a decided prompt until its sheet is on screen, so a prompt nobody saw isn't used up.
- The Play Store page opens through `:core:designsystem` `startFirstAvailable`: the Play app, else the web page.

## Startup and loading

- `HomeCacheRestoreGate` lets local recommendation and Because you like caches restore before the first snapshot or refresh, waiting only for local storage.
- Local content can reveal Home before trending finishes.
- On a cold start `rememberHomeRevealStage` hands the skeleton over one section per frame: hero, then Your shows, then discovery.
- Loaded sections draw under an opaque loading cover that fades out (`HomeLoadingReveal`); the shared shimmer runs only while loading sections are visible.
- Serial next-episode lookups share two requests (`HomeSerialResolutionLimiter`).

## Adaptive layouts

Window gates and state retention follow [`ARCHITECTURE.md#adaptive-ui-and-state`](../../ARCHITECTURE.md#adaptive-ui-and-state). On tablets, `TabletHomeLeadingSections` pairs Your shows with the Brief; wide windows turn the Your shows picker into a sidebar scrolling past four rows (`TabletYourShowsModule.kt`) and recommendations into one bounded rail. `HomeSectionsUiState` (saved above the grid) keeps scroll, the Brief's hide step, open menus and the hero card across the tablet gates, Marquee's tablet switch and recreation. The unfinished list is a sheet or, when wide, a centred dialog; the controller keeps its rows and Undo. The top bar, grid and Marquee's words keep clear of side system bars and cutouts.

## Internal structure

```text
src/main/java/cx/aswin/boxlore/feature/home/
  HomeScreen.kt                 # HomeRoute, HomeScreen, top bar and sheets
  HomeSectionsUiState.kt        # saved Your shows, Brief, menu and hero state above the grid
  HomeFeed*.kt                  # feed sections: Your shows, Brief, recommendations, editorial rows
  HomeViewModel*.kt             # ViewModel split by concern: LoadData, Selected, Serial,
                                #   Sections, BecauseYouLike, Briefing
  HomeViewModelAssembler.kt
  HomeUiModels.kt, HomeDataModels.kt
  HomeCacheRestoreGate.kt, HomeRevealStage.kt, HomeSerialResolutionLimiter.kt
  NpsSurvey*.kt, ReviewPromptRecorder.kt
  UnfinishedTidyUp.kt, HomeUnfinishedTidyUp.kt
  TabletHomeLeadingSections.kt
  campaign/                     # campaign logo, port, art check
  Debug*.kt, AdaptiveLearnerDebugSection.kt
  components/                   # hero styles, Your shows, discovery, Brief card, sheets
  logic/                        # pure helpers, e.g. HomeYourShowsRanker, HomeShowsOrderLogic,
                                #   HomeUiAssemblyLogic, HomeHeroLogic, HomeSerialLogic,
                                #   HomeShowEpisodesLogic, SeriesEpisodesLoader
```

## Dependencies

- → `:core:model`, `:core:domain`, `:core:catalog` (which exposes `:core:prefs`), `:core:downloads`, `:core:playback`, `:core:network`, `:core:designsystem`, `:core:analytics`, `:core:ranking`, `:core:rss`.
- Libraries: Compose, Material 3, Navigation, lifecycle, Media3, Coil, Haze (Marquee's frosted bar), Lottie (campaigns), Kotlin serialization; tests add JUnit 5, Turbine, Robolectric, Roborazzi, Mockito.
- Feature modules never depend on other features or call PostHog directly; analytics go through `:core:analytics`.
- ViewModels and assemblers must not depend on `BoxLoreDatabase` directly.

## Threading / lifecycle

- `HomeViewModel` is scoped to the Home navigation entry; its dependencies are application-scoped instances from app wiring.
- The Home pipeline, section loaders and recommendation parsing and scoring run on `Dispatchers.Default`; network and database work goes through injected suspend APIs.
- UI state is exposed as flows Compose collects on the main thread.
- `collectDiscoverySection` collects with `collectLatest`, so switching a section off or changing its key cancels the request in flight.

## Persistence & identity

- This module owns no storage files. Keys it reads and writes live in `:core:prefs`: `home_pinned_podcast_ids` (pins), `home_mix_mode` (Daily / Offline) and `home_hero_card_style` (hero style).
- Stable Compose test tags: `home_settings_button` (used by Maestro), `nps_survey_sheet`, `nps_survey_answer`, `nps_score_0`…`nps_score_10`.
- Analytics: Home page views (`home`, `review_prompt`) only move the screen trail; other sheets send `screen_viewed`. Events: [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md).

## Testing notes

Hermetic JVM tests in `feature/home/src/test` use fakes from [`:core:testing`](../../core/testing/README.md) and the Robolectric Compose host for UI.

| Area | Tests |
| :--- | :--- |
| Ranking budget and order | `HomeRankingBudgetTest`, `HomeShowsOrderLogicTest`, `HomeUiAssemblyLogicTest` |
| Your shows and mixes | `HomeConnectedRailTest`, `HomeEpisodeListScrollTest`, `HomeMixModeLogicTest`, `YourShowsSkeletonTest` |
| Selected show and serials | `HomeShowEpisodesLogicTest`, `SeriesEpisodesLoaderTest`, `SelectedShowLoadTransitionsTest`, `HomeRefreshPresentationLogicTest`, `HomeSelectedPodcastLogicTest`, `HomeSerialLogicTest`, `HomeCatchUpLogicTest` |
| Hero styles | `HomeHeroCardTest`, `BlockHeroColorsTest`, `CoverHeroCardsTest`, `DuotoneHeroCardsTest`, `TideHeroCardsTest`, `HaloHeroCardsTest`, `MarqueeHeroCardsTest`, `ShortHeroCardsTest`, `PromoHeroCardsTest` |
| Hero skeletons and carousel | `HeroSkeletonCardsTest`, `HomeHeroSkeletonTest`, `HeroCarouselEndTest`, `HomeHeroLogicTest`, `HeroPromoCarouselTest`, `HeroPagesTest`, `HeroPromoArtTest` |
| Discovery and sections | `HomeDiscoverySectionsFeedTest`, `HomeDiscoveryFeedSpacingTest`, `HomeRecommendationsApplyTest`, `BecauseYouLikeRotationLogicTest` |
| Brief | `HomeViewModelBriefingTest`, `HomeBriefingRefreshTest`, `DailyBriefingCardTest` |
| NPS and review prompt | `NpsSurveyControllerTest`, `NpsSurveySheetAdaptiveTest`, `ReviewPromptRecorderTest`, `HomeListeningHistoryItemTest` |
| Startup and loading | `HomeCacheRestoreGateTest`, `HomeRevealStageTest`, `HomeLoadingRevealTest` |
| Adaptive layouts | `AdaptiveCardBoundsTest`, `TabletHomeLeadingSectionsTest`, `TabletHomeRefinementTest` |
| Campaign logo | `HomeCampaignLogoTest` |

```bash
./gradlew :feature:home:testDebugUnitTest
```

## CI relevance

- `scripts/ci/check-feature-no-boxlore-database.sh` guards direct database use in Home ViewModels and assemblers.

## See also

- [`ARCHITECTURE.md`](../../ARCHITECTURE.md)
- [`docs/TESTING.md`](../../docs/TESTING.md)
- [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md)
- [`:app` README](../../app/README.md)
- [`:feature:settings` README](../settings/README.md)
- [`:feature:library` README](../library/README.md)
- [`:core:ranking` README](../../core/ranking/README.md)
- [`:core:prefs` README](../../core/prefs/README.md)
