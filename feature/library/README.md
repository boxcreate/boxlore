# `:feature:library`

## Purpose

Owns the Library tab: the hub, Subscriptions (Shows and New Episodes, with folders), Liked episodes, Playlists and Downloads. It presents data from injected core dependencies and does not own Listening history (`:feature:history`), show or episode details (`:feature:info`), download settings (`:feature:settings`), download workers, playback services, ranking, folder or playlist storage or route registration.

## Public API

- `LibraryScreen`: the hub on the app's `library` route, with full-width layers for Subscriptions (first; the page's title is only for screen readers), Liked episodes, Downloads, Listening history and, last, Playlists (when the app passes a `LibraryPlaylistsCard`). Every layer has a name and up to three covers, with empty shapes where there are fewer, or its mark when empty. Subscriptions' are its first shows: pinned ones (Home's pins), then by the listener's `LibraryShowOrder`, whatever the Subscriptions page's own sort. Each opens its show (`onPodcastClick`); with no shows Subscriptions' button calls `onFindPodcasts`.
- `SubscriptionsScreen`: Shows and New Episodes on `library/subscriptions?tab={tab}`. `LocalLastSeenEpisodes` supplies the last-seen episode per show for NEW badges.
- `LikedEpisodesScreen` (its optional `onPlayEpisodes` is Play all's multi-show queue, a plain one without New Episodes' list tag), `DownloadedEpisodesScreen` and `DownloadedShowEpisodesScreen` (wrappers over `downloads/`).
- `DownloadedEpisodeEntity.toEpisode()` / `toPodcast()`: map a download to domain models, keeping its own show ID and name and its chapter and transcript links.
- `LibraryViewModel` and `LibraryUiState`: one ViewModel class for every Library destination, built by the app from core repositories, `AdaptiveCandidateScorer` and an optional `FolderRepository`.
- `SubscriptionSort`, `DownloadsSortOrder` and `ShowSortOrder`: sort choices shown by the screens.
- `PlayAllFab`: the shared Play All button.
- `PlaylistsScreen`, `PlaylistDetailScreen` and `PlaylistsViewModel` (`playlists/`): Library › Playlists and one playlist's page, built by the app from `:core:catalog`'s `PlaylistRepository` and `PlaylistPlaybackPorts` (followed shows, folders, completed IDs, play and Up next Undo).

## Subscriptions

- `tab=0` opens Shows and `tab=1` New Episodes. Without `tab` (the hub, **Open app to** Subscriptions) the app resolves Appearance **Default tabs** (`SubscriptionsDefaultTab`); an explicit `tab` wins (Home, widgets).
- The tab switcher is designsystem's `DiscoveryTabSwitcher`, in the top bar or as a floating selector (`SubscriptionsTabStyle`). Play All keeps clear of the floating selector and the player.
- Shows is a grid or a list; the choice persists. Genre chips (`SubscriptionChip`) filter both tabs; genre labels and icons come from `SubscriptionGenreCatalog`, which mirrors Explore without importing it.
- Smart sort uses the shared Your shows score (`RankingObjective.YOUR_SHOWS` on `RankingSurface.LIBRARY`), then title (`SubscriptionSmartOrderLogic`). Most listened counts real listening, not episodes only marked played, under every ID of a show (`sortedByListening` in `:core:database`).
- Each show's latest-episode status reads the whole history (`PlaybackRepository.completedEpisodeIds`, `inProgressForEpisodeLookup`), so an episode stored under several IDs shows its state whichever ID the show lists; see [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md).
- Manual order: the first drop seeds the saved order from the visible list and switches the sort to Manual; new shows append A–Z; unsubscribing drops the ID from the manual order and Home pins (`SubscriptionManualOrderLogic`).
- The Shows grid and list never receive the same show twice: the saved order and subscription rows are de-duplicated before they reach the keyed lists.
- NEW badges use the shared `isLatestEpisodeNew` rule from `:core:model`.

### Folders

- Folder pages draw over Subscriptions without routes of their own: the open folder (`SubscriptionFolderPage`) and three editors, New folder (`NewFolderFlow`), Edit folder (`EditFolderPage`) and Auto-organize (`AutoOrganizePage`).
- `FolderPagesState` (saved state) holds which pages are open and every unsaved draft, so they survive rotation, resizing, folding and recreation. `SubscriptionFolderPages` hosts them and reports changes through `FolderPagesActions`, which `SubscriptionsScreen` implements with `LibraryViewModel`.
- The editors use `BoxloreDialog`: full screen on phones, a framed panel on tablets. Tapping outside a panel never discards an unsaved draft.
- Folder rules (enforced by `FolderRepository` in `:core:catalog`): a show can be in many folders; filed shows leave the main grid; a genre-linked folder gains and loses shows of its genre; deleting a folder never unsubscribes.
- Auto-organize groups by custom genre, else the first genre, and fills existing folders of that genre. `AutoOrganizePreviewLogic` mirrors the repository's grouping for the preview.
- Sorting has three levels in `SubscriptionSortSheet`: shows outside folders, folders (`FolderInterSort`) and shows inside folders (`FolderIntraSort`). Reorder mode (`SubscriptionReorderBar`) never drags across sections.
- A long-press on a show opens the same actions wherever it is (`showContextActions`): Pin to or Unpin from Home (`LibraryViewModel.toggleHomePin`, which reports when Home is full), Add to or Move to folder, Remove from folder (in a folder only), Reorder, and Unsubscribe last, asked first.

### New Episodes

- Its sort is `LatestSortSheet`: Smart or Chronological, and Hide played as a switch row.
- Rows show each show's latest episode. Opening the screen calls `SubscriptionForegroundSync.requestRefresh` (`:core:catalog`, reached through `SharedAppDependenciesHolder`); pull to refresh calls `refreshNow`, which joins a pass already running.
- Tapping a row plays it and the visible rows after it; Play All starts at the first unfinished row. Both snapshot the visible order at tap time and skip finished rows (`latestPlaybackEpisodes`).
- Swiping a row queues it or marks it played (both also TalkBack actions). Undoing a queue add removes it with `deferSkipSignal`, so it is not a Smart Queue rejection.
- Marked played is held in `LibraryViewModel.pendingPlayedEpisodeIds` while its Undo shows, then saved with `markAllEpisodesCompleted` however the message closes, because saving clears the listening position. Pure rules live in `LatestSwipeLogic`.

## Playlists

- A playlist is a set of followed shows with an icon and how it plays: a mix (take turns, newest first, or one show at a time) and the most episodes it takes from each show. The Playlists page is a New playlist button over a grid of cards, each with its cover (the icon, else up to four shows' artwork), a Play button, its show count and mix; Rename and Delete (asked first) are dialogs.
- New playlist (`NewPlaylistFlow`, in the folder editors' window dialog) has three steps: suggestions made from the listener's shows (genres with two or more shows, folders they made, recent follows; `NewPlaylistFlowLogic.suggestions`) or picking shows yourself; a cover grid with genre chips and search; then name, icon and How it plays (`PlaylistPlaybackSettings`). A suggestion goes straight to the last step; creating one opens it.
- A playlist's page opens with a block holding its cover, show count and mix, Play, and How it plays (the same settings, in a sheet). Coming up (the next ten episodes Play would queue, worked out again when the page comes back) leads with an Up next card, then numbered episodes; its shows are a grid of covers: Add shows is the flow's show grid, remove has Undo, and a show no longer followed or hidden stays, dimmed and marked as skipped. With no shows it says how to add some.
- Play queues the first 20 episodes (never past `PlaybackRepository.QUEUE_LIMIT`) through `QueueManager.playPlaylist`; the playback service tops the queue up from the playlist. When it replaces a queue, an Up next replaced snackbar offers Undo (`QueueManager.restoreUpNext`).
- `PlaylistPagesState` (saved state) holds the flow's `NewPlaylistDraft` (step, picks, name, icon, how it plays) and the open dialog with the name being typed.

## Downloads and Liked

- Downloads groups by show, sorts by `DownloadsSortOrder`, and supports multi-select delete (checklist in the top bar, or long-press a row); the selection is saved state. A failed download, other than an auto-download, offers Download Again in place of Play.
- Liked shows its count and time left, and Play all queues the unfinished liked episodes in order. Liked, New Episodes and a show's downloads share one episode row (`LibraryEpisodeRow`).
- Removing a single downloaded episode asks first through designsystem's `RemoveDownloadConfirmationDialog`.
- The Smart Downloads dashboard card (`SmartDownloadsDashboardCard`) shows status and a sync action; its settings live in `:feature:settings`.

## Adaptive layouts

Window gates and state retention follow [`ARCHITECTURE.md#adaptive-ui-and-state`](../../ARCHITECTURE.md#adaptive-ui-and-state). Library-specific behaviour: the hub is one layout on every window (`LibraryLayersHub`; `libraryLayersPlan` stacks its layers, or puts Subscriptions beside the others in wide panes, split at an upright hinge). As it scrolls, Subscriptions shrinks and the layers close in over each other (`LibraryFold`). Its covers arrive with a short entrance each time the listener comes to Library, but not when they return from something they opened there or with animations off (`rememberLibraryEntrance`). `LibraryPlaybackLayout` keeps one layout and gives Play All its own row on tablets so it never covers episode controls, and Subscriptions keeps its search, open sheets, menus, questions and unsaved reorder in saved state by ID (`SubscriptionsScreenState`). Large page titles step down and wrap before an ellipsis and start slim in short windows (`LibraryHeader.kt`). Folder and playlist pages keep one owner across window changes.

## Internal structure

```text
src/main/java/cx/aswin/boxlore/feature/library/
  LibraryScreen.kt, LibraryLayers.kt        # hub and its layers
  LibraryLayerParts.kt, LibraryLayersPlan.kt # a layer's parts; layout and colours
  LibraryCovers.kt                          # cover shapes and the stacks of three
  LibraryReveal.kt, LibraryFold.kt          # the covers' entrance; how the layers move on scroll
  LibraryHeader.kt, LibraryLayout.kt        # large page titles, grid width
  LibraryEmptyState.kt, LibrarySkeletons.kt # empty pages, loading outlines
  LibraryEpisodeRow.kt                      # the shared episode row
  LibraryViewModel.kt                       # state, sorting, folders, New Episodes actions
  SubscriptionsScreen.kt
  LikedEpisodesScreen.kt
  DownloadedEpisodesScreen.kt               # public wrappers over downloads/
  LibraryPlaybackLayout.kt, PlayAllFab.kt
  FolderEditLogic.kt                        # folder save rules shared by the editors
  LibraryPlaylistsCard.kt                   # the hub's Playlists layer, as the app passes it
  downloads/                                # Downloads list, a show's downloads, Smart Downloads card, models
  logic/                                    # LibraryHubShowsLogic, SubscriptionManualOrderLogic, SubscriptionSmartOrderLogic, LibraryEpisodeStatusLogic
  playlists/                                # Playlists and playlist pages, New playlist flow, How it plays, ViewModel and saved state
  subscriptions/                            # screen saved state, tabs, rows, chips, sort sheets, reorder, context menus,
                                            #   folder pages and editors, New Episodes swipe, refresh
                                            #   and playback queue logic
```

## Dependencies

- → `:core:model`, `:core:domain`, `:core:catalog`, `:core:downloads`, `:core:playback`, `:core:designsystem`, `:core:prefs`, `:core:analytics`, `:core:ranking`.
- Libraries: Compose, Material 3, graphics-shapes, Navigation, lifecycle, Activity Compose, Coil, calvin reorderable; tests add JUnit 5, Turbine and Robolectric through `:core:testing`.
- Feature modules never depend on other features, and never call PostHog directly; analytics go through `:core:analytics`.

## Threading / lifecycle

- `LibraryViewModel` is scoped to each Library navigation entry; repositories, playback, downloads, prefs and the scorer are application-scoped instances from app wiring.
- The Library state pipeline (status enrichment, scoring, sorting) runs on `Dispatchers.Default`; database, download and subscription work goes through injected suspend APIs.
- On start the ViewModel runs auto-organize when it is on, else syncs genre-linked folders.
- UI state is exposed as flows and collected by Compose on the main thread.

## Persistence & identity

- This module owns no storage files. Keys it reads and writes live in `:core:prefs`: `subscription_sort`, `subscription_manual_order`, `subscription_folder_sort`, `subscription_intra_folder_sort`, `subscriptions_grid_view`, `hide_completed_in_subs`, `subscriptions_tab_style`, `home_shortcuts_in_library`, `auto_organize_folders_enabled`, `auto_organize_folder_size`, `auto_organize_tile_covers`, `library_show_order` (read only) and `home_pinned_podcast_ids`.
- Folders, playlists and their members are stored by `:core:catalog` and `:core:database`; download entries and workers by `:core:downloads`; media IDs by `:core:playback`.
- Routes `library`, `library/subscriptions?tab={tab}`, `library/liked`, `library/playlists`, `library/playlists/{playlistId}`, `library/downloads` and the `boxlore://library/subscriptions` deep link are registered in `:app` and must stay stable.
- Analytics: hub and destination views send `library_destination_viewed`; folder and playlist pages and sheets send `screen_viewed`; playlist changes send `playlist_modified` (source `library`), and a new playlist's origin and How it plays changes send `settings_interaction`. Events are listed in [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md).

## Testing notes

Hermetic JVM tests live in `feature/library/src/test`, using fakes from [`:core:testing`](../../core/testing/README.md) and Robolectric for Compose.

| Area | Tests |
| :--- | :--- |
| Sorting and order | `SubscriptionSortTest`, `SubscriptionManualOrderLogicTest`, `SubscriptionSmartOrderLogicTest`, `SubscriptionReorderControlsTest` |
| Genres, filters and tabs | `SubscriptionFilterLogicTest`, `SubscriptionsTabStyleTest` |
| Folders | `FolderEditLogicTest`, `SubscriptionFolderLayoutLogicTest`, `FolderSummaryLogicTest`, `AutoOrganizePreviewLogicTest`, `FolderFlowLogicTest` |
| New Episodes | `LatestEpisodesDisplayLogicTest`, `LatestPlaybackQueueLogicTest`, `LatestSwipeLogicTest`, `LatestEpisodeActionsTest` |
| Playlists | `PlaylistPagesStateTest`, `NewPlaylistFlowLogicTest`, `PlaylistsViewModelTest` |
| Downloads | `DownloadModelsTest` |
| Adaptive layouts | `FolderPagesAdaptiveTest`, `PlaylistPagesAdaptiveTest`, `LibraryPlaybackLayoutTest` |

`SubscriptionsScreensCaptureTest` and `LibraryTabletAuditCaptureTest` are local review captures that skip unless asked for; see [`docs/TESTING.md#screenshots`](../../docs/TESTING.md#screenshots).

```bash
./gradlew :feature:library:testDebugUnitTest
```

## CI relevance

- `unit-tests.yml` runs Library JVM tests and includes the module in merged coverage verification.

## See also

- [`ARCHITECTURE.md`](../../ARCHITECTURE.md)
- [`docs/TESTING.md`](../../docs/TESTING.md)
- [`docs/ANALYTICS_EVENT_GLOSSARY.md`](../../docs/ANALYTICS_EVENT_GLOSSARY.md)
- [`:app` README](../../app/README.md)
- [`:feature:history` README](../history/README.md)
- [`:core:catalog` README](../../core/catalog/README.md)
- [`:core:downloads` README](../../core/downloads/README.md)
- [`:core:prefs` README](../../core/prefs/README.md)
