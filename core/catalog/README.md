# `:core:catalog`

## Purpose

Owns `PodcastRepository`, subscriptions, feed addresses, show-page sources, episode links and shares, cloud sync, backup and import, notification registration, content slates, cross-promotion, chapters, transcripts, install referrals, campaigns and app-scoped worker and service bridges.

It does not own playback, downloads, Compose UI, Room schema ([`:core:database`](../database/README.md)), feed parsing and copies ([`:core:rss`](../rss/README.md)), network DTOs ([`:core:network`](../network/README.md)) or ranking storage ([`:core:ranking`](../ranking/README.md)).

## Public API

### Repository and discovery

- `PodcastRepository`: the app-scoped repository for discovery, Home bootstrap, briefings, content catalog v3, feedback and episode lists; lazy `api`/`apiV2` share a client.
- Episode-list sources: RSS table for `rss:` shows, Room only for ready followed catalogs, else the server's list (`/v2/episodes`, local owner IDs).
- Limits: `clampPageLimit` per page, a bounded `getEpisodes` window and `TimedLruCache` caches; `getEpisodeWindow` gives an episode and newer ones, searching from near the last found row (empty if unlisted).
- `ApiRouteBudget` (`PodcastRepository.routeBudget`) paces library-wide jobs per route; a 429 holds the route until `Retry-After`.
- An unreadable server-list page is `EpisodePage.failed`, not the end; a list keeps its first page's ID scheme (`ShowListSchemes`); `strict` reads throw.
- `syncSubscriptions`: each show's latest episode from Room (ready catalogs), cached extras (opted-in shows), else batched `/sync` calls.
- `loadPiEpisodesForSupplement`: the strict Podcast Index baseline for feed-only extras; failure stops the extras refresh.
- Discovery and show search use `/v2` (`/v2/search?apple=1` keeps Apple-only shows as `itunes:` IDs); typeahead, onboarding, content catalog, feedback, `/sync` and address lookups stay v1.
- `DiscoveryEpisodeIds` (`RoomDiscoveryEpisodeIds`) maps `/v2` recipe IDs to owner IDs and sends seeds and exclusions as recipe IDs; follow seeds and followed IDs go by latest play, then follow day (same-day follows rotate daily); picks of followed shows are dropped.
- Hidden shows leave discovery answers and go out as `excludedPodcastIds`; show search keeps them.
- Failed `/v2` requests never fall back to v1: they keep the last good answer (`V2DiscoveryLastGood`, not for Lore's new-card check; `RecommendationsLastGood` per country, `fromLastGood`), else mark Home results `failed`, keeping what's shown. Quick-check refusals set `needsCheck`.
- `/v2` answers cache under separate `v2|` keys.
- `DiscoveryRouting` shares the ID translation; `BriefingLinks` builds Brief chapters and transcript links.
- `RolloutSwitches`: feed-first show pages (default off, fixed per process); upgrade repair and daily address check (default on). Off pauses without marking done.
- `ChapterRepository`, `TranscriptRepository`: chapters and transcripts, remote, from descriptions or saved offline; remote reads share one `RemoteText` read per address and cache untranslated, so related-episode IDs translate on every return.
- `shownotes.ShowNotesParser`: publisher HTML links, handles and description chapters, without fetching pages.

### Subscriptions and feed addresses

- `SubscriptionRepository`: follows, per-show settings, notification toggles; changes mark the row dirty; unfollowing sets `unsubscribedAt`, starting the catalog's removal countdown.
- `toggleSubscription(podcast, shownFollowed)` takes its direction from `shownFollowed`: never a second follow; Subscribe never unfollows.
- `FeedAddressUpdater` (`SubscriptionRepository.feedAddresses`): the only writer of saved addresses, restores and cloud pulls included.
- One address write is one compare-and-set transaction (`PodcastDao.replaceFeedAddress`): both addresses, `previousFeedUrl`, source (`FeedUrlSources`), check time, cleared validators, dirty mark; refuses `rss:` shows and non-HTTPS addresses.
- A cloud pull never restores an address a confirmed correction replaced (`KEPT_CORRECTION`); merges use `PodcastDao.upsertKeepingFeedAddress`.
- Address writes fail closed: no `PendingNotificationRegistrations` record first, no write (`NOT_SAVED`).
- `SubscriptionForegroundSync`, the foreground pass, sweeps expired catalogs, recovers addresses (`FeedUrlLookup`), sends shows without an HTTPS feed or ready catalog to `/sync`, and reads `DirectFeedRefreshBatch`'s picks, longest unread first; pull to refresh (`RefreshReason.PULL`) skips their wait, not the conditional check. Full downloads share `:core:rss`'s feed gate; feeds failing after `DirectFeedRecovery` use `/sync` while `FeedFixToggles.syncFallback` is on.
- `ForegroundCatchUp` then fills pulled placeholder rows and pending OPML outlines while the app is open.
- `requestRefresh` respects a cooldown; `refreshNow` (pull to refresh) skips it and waits at most `PULL_WAIT_MAX_MS`; `requestCatalogIngest` reads a newly followed show's feed on the application scope.
- `DirectFeedRecovery`: reports a failed read and tries a replacement, saved only if it reads; `FeedFixToggles` stay on without an answer.
- `FeedAddressDailyCheck`: asks `/v2/shows/feeds` daily per followed show and swaps only a confirmed move that reads; follows not yet pushed wait.
- `FollowedShowFeedRead.readNow` reads one followed show's feed past its wait (Home's show chip; callers throttle).
- `FeedReporter` / `FeedReportLimiter`: broken-feed reports through one app-wide daily limiter, once per show, with `FOLLOWED_SHOWS_RESERVE` for followed shows, longest-unreported first (`lastReportedAt`).
- `RenumberedShowFollows` (`SubscriptionRepository.renumberedFollows`, rules in `RenumberedFollowMerge`) keeps one follow when Podcast Index renumbers a show.
- `SubscribedEpisodeCatalog`: routes the local catalog port to the Podcast Index or RSS adapter; a `FeedMoveFollower` saves permanent feed moves.
- `UpgradeAddressRepair`: one-time post-upgrade address repair run by the app's `UpgradeRepairWorker`; finished steps survive process death.
- `LegacyRssRepair`: one-time pass turning old OPML `rss:` rows into Podcast Index shows on exact feed-URL or GUID match.
- `FolderRepository` / `RoomFolderRepository`: folders and auto-organize; deleting one never unfollows its shows.
- `PlaylistRepository`: show playlists, backed up, never synced, kept through renumbering; `nextEpisodes` mixes followed, unhidden shows' unfinished stored episodes.

### Show pages and episode sources

- `showPageSource(feedId)`: `RSS`, `FOLLOWED_CATALOG`, `FEED` (feed-first on, a Podcast Index show not in fallback) or `SERVER_LIST`.
- Only show-page reads use the feed-first stored copy: `getShowPageEpisodes`, `getWholeShowPage`, in-show search and `getEpisodeWindow` around an episode.
- `FeedFirstShowPages` reads the feed into the copy, shown offline; a failed read is retried once and reported (not for followed shows), then the server's list serves (`FALLBACK`) until reopened.
- In-show search (`searchShowEpisodes`, `searchEpisodes`) reads stored episodes or `/v2/episodes` (never v1), throws when unreadable and reports `searchedNewest`; `showSearchCache` keeps one show's scan apart from the page cache, newest rows whole, older as title and start of notes (`showSearchMatches` keeps matches whole).
- `getWholeShowPage` (Select all, Mark all) throws on a failed page or past `/v2/episodes`' last offset (`ShowListTooLongException`) and never mixes `/v2` and v1 pages.

### Episode links and shares

- `resolveEpisodeLink` (`EpisodeLinkResolver`): stored row, trusted alias, API, then one feed read on `needsFeed`, giving `Found`, `NotFound` or `Unavailable`; `getEpisode` skips the feed read.
- `EpisodeAliasReads` / `RoomEpisodeAliasReads`: trusted alias reads for links, pushes and Android Auto.
- `EpisodeSharePreparer` never shares a phone-only ID; `EpisodeShareRegistrar.registerOnce` waits at most `DEFAULT_TIMEOUT_MS`; failures go to the retry worker.
- `InstallReferrerManager`: parses Play referrers to `ReferralIntent`, opens the shared page only on fresh installs and reports attribution (`onInstallReferrerResolved`).

### Cloud sync

- `sync.UserSyncCoordinator`: bounded dirty-row pushes, pulls, account-switch purge, `deleteCloudSyncData`; results: `SyncResult`, `CloudSyncUiStatus`. Watch link: `linkedDeviceRows` (follows, newest history), `applyLinkedDeviceChanges` (merged by pull rules, marked dirty).
- `SubscriptionSyncResolver`, `HistorySyncResolver` (shields the playing episode) and `QueueSyncResolver` (one entry per episode) merge pulls; `QueueItemHydration` builds pulled queue rows.
- Pulled placeholder rows (`STUB_TITLE`) fill in while budget allows, the rest via `healStubRows`.
- `SyncEpisodeIdentity` carries identity beside each row's stored ID; catch-up runs after upgrade or account switch and on `requestIdentityCatchUp()`. Rules: [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md) §5.
- `sync.ListeningSync`: uses the listening device ID, not the sync one; days count as sent once accepted. Wire fields: [`core/network/README.md`](../network/README.md).

### Backup and import

- `backup.LibraryBackupManager`: JSON (subscriptions, folders, playlists, stored history, preferences, ranking, identity, listening) and OPML, export and import.
- Identity, listening and playlist restores only add, never reverse local decisions and are idempotent.
- OPML import matches Podcast Index before creating an `rss:` row; unanswered outlines wait in `PendingOpmlImports` for `finishPendingOpmlImports`. OPML export writes saved publisher addresses only.

### Notifications

- `PodcastNotificationRegistrar` (`SubscriptionRepository.registerPodcastNotifications`): re-registers a show and waits for Firebase; outcomes `DONE`, `DROPPED` or `RETRY`.
- RSS notifications need per-feed-URL consent (`DeviceRssNotificationConsent`); `DeviceRssNotificationRegistrations` journals them, `RssNotificationReconciler` publishes and cleans up; no journal, no activation.
- `canPresentEpisodeNotification` checks saved URL, follow, toggle and consent before showing a notification.

### Content and cross-promotion

- `content.ContentOrchestrator`, `ContentContextEngine` and `ServerGroupedSectionProvider` assemble slates from content catalog v3; `content.CuratedMoods` lists curated-mood IDs.
- `crosspromo.CrossPromotionDetector` and `CrossPromotionResolver` find and resolve the show an episode promotes.
- `EngagementPromptCoordinator`: at most one proactive prompt per session, only at a finish moment.
- `privacy.ConsentManager`: crash-reporting and analytics consent.

### Campaigns

- `campaign.CampaignRepository` keeps the `campaign` spec across launches; `activeCampaign` changes only at presentation boundaries (`boundaries`; `presentedCampaign` from the first); `runPendingWork` downloads, checks, arms.
- `CampaignFlagRead`: null keeps state; false or broken payloads: off (reported once). `CampaignSpecParser` rejects whole specs, allows any `boxlore.in` page; schema 1 only grows (optional fields, enum fallbacks, breaking changes in `alternates`).

### Shared wiring and ports

- `SharedAppDependencies` / `SharedAppDependenciesHolder`: app-scoped instances for workers and services.
- `RoomLocalCatalog`, `RoomEpisodeOfflineLookup`: production port implementations.
- `ports.*` keep catalog free of playback; backups read `ListeningHistoryBackupPort.exportStoredHistory`, never the screens' capped list.
- Android Auto `auto_*` strings live here; `auto_app_name` stays `boxlore`. `genreLabelRes` names a genre tag from `auto_genre_*` (null when blank or "Podcast").

## Internal structure

```text
src/main/java/cx/aswin/boxlore/core/catalog/
  PodcastRepository*.kt        # repository, split by concern (DiscoveryV2, ShowPages, EpisodeLinks…)
  Discovery*.kt, BriefingLinks.kt, EpisodeLinkResolver.kt, EpisodeShareRegistration.kt
  Subscription*.kt, SubscribedEpisodeCatalog.kt, *FolderRepository.kt, *Playlist*.kt
  FeedAddress*.kt, DirectFeedRecovery.kt, FeedReports.kt, FeedFirstShowPages.kt
  Renumbered*.kt, Upgrade*.kt, LegacyRssRepair.kt, RolloutSwitches.kt
  PodcastNotificationRegistrar.kt, PendingNotificationRegistrations.kt, RssNotification*.kt
  SharedAppDependencies.kt, InstallReferrerManager.kt, ChapterRepository.kt, TranscriptRepository.kt, RemoteText.kt, SharedLoads.kt
  backup/  campaign/  content/  crosspromo/  logic/  ports/  privacy/  shownotes/  sync/
src/main/res/                  # auto_*, download_*, mood_* strings; Auto drawables
```

## Dependencies

- `api`: `:core:domain`, `:core:database`, `:core:prefs`, `:core:rss`.
- `implementation`: `:core:model`, `:core:network`, `:core:ranking`.
- Libraries: Retrofit, OkHttp, Gson, kotlinx-serialization-json, coroutines, DataStore, Jsoup, Firebase Realtime Database and Messaging, Play Install Referrer.
- Forbidden: playback, downloads, designsystem, analytics or feature modules; `:core:ranking` and `:core:analytics` never go through `api`.

## Threading / lifecycle

- Instances are application-scoped, built by `AppContainer`; workers and services use `SharedAppDependenciesHolder`.
- Repository APIs are `suspend` and do network and database work on IO.
- `PodcastRepository` is built on the main thread, so its preferences and clients open lazily.
- `SubscriptionForegroundSync` pauses its timer outside the foreground; manual and ingest passes aren't. Only `NewEpisodeCheckGate` opens it: on screen, and once when Android Auto opens New episodes or Shows; never widgets or the watch.
- Sync pushes run one at a time (`pushMutex`); address and renumbering read-modify-writes are single transactions.

## Persistence & identity

Never rename these:

- SharedPreferences: `boxlore_discovery_last_good` (keys `v2_recommendations|<personal or home>|<country>`, each with `|fallback`), `boxlore_feed_reports`, `boxlore_notification_reregistrations`, `boxlore_pending_opml_imports` (feed address keys, plus `#misses:`, `#first_miss:` and `#last_miss:` keys), `boxlore_upgrade_repair_report`, `content_catalog_cache`, and `boxlore_player` / `boxlore_referrer_prefs`.
- `noBackupFilesDir`: `upgrade_repair_notifications`, `campaign/` (`state.json`, assets by hash), and the RSS consent and registration journals (URL fingerprints only).
- `FeedUrlSources` values: `feed_move`, `podcast_lookup`, `cloud_sync`, `feed_report`, `backup_restore`, `registry`, or a `registry:` source.
- RTDB `tracked_podcasts/<show ID>` holds only `title`, `imageUrl` and optional HTTPS `feedUrl`; RSS rows use per-device keys. FCM topics: `new_ep_<show ID>`; `rss:` becomes `rss_` plus feed fingerprint.
- Sync metadata version 3 (`IDENTITY_SYNC_METADATA_VERSION`) marks the identity catch-up done.
- Work names, `boxlore_renumbered_shows` and other identities: [`ARCHITECTURE.md`](../../ARCHITECTURE.md#identity-and-storage). Episode IDs: [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md).
- JSON backup fields stay optional and restore-compatible; the current version is 11 (`LibraryBackupDirectFeedLogic.VERSION`):

| Version | Adds |
| :--- | :--- |
| 6 | `directFeedOptIns` (read; exported empty) |
| 7 | `episodeIdentity`: aliases, group states, renumbered shows |
| 8 | `listening`; history `firstPlayedAt` and `finishedAt` |
| 9 | Richer daily summary totals |
| 10 | Each summary's `releaseKnownMs` |
| 11 | Each show's `playbackSpeedOverride` and `skipSilenceOverride`; `playlists`; history `dismissedAt` |

- `LibraryBackupFieldPolicy` keeps the feed identity and address columns out of exports.

## Testing notes

Tests in `src/test` use JUnit 5, Robolectric Room and MockWebServer; recorded `/v2` answers live in `src/test/resources/fixtures/v2`.

| Area | Test classes |
| :--- | :--- |
| Episode lists | `PodcastRepositoryCatalogTest`, `PodcastRepositoryEpisodeSupplementTest`, `PodcastRepositoryRequestBoundsTest` |
| Discovery | `PodcastRepositoryV2DiscoveryTest`, `RoomDiscoveryEpisodeIdsTest`, `BriefingLinksTest` |
| Show pages | `FeedFirstShowPagesTest`, `PodcastRepositoryShowPagesTest` |
| Feed addresses | `FeedAddressUpdaterTest`, `FeedAddressDailyCheckTest`, `FeedReportsTest`, `DirectFeedRecoveryTest` |
| Renumbering | `RenumberedShowFollowsTest`, `RenumberedFollowMergeTest` |
| Upgrade | `UpgradeAddressRepairTest`, `UpgradeAddressRepairApiTest`, `UpgradeGateTest` |
| Foreground sync | `SubscriptionForegroundSyncTest`, `SubscriptionForegroundSyncIngestTest` |
| Subscriptions, folders | `SubscriptionRepositoryTest`, `RoomFolderRepositoryTest` |
| Links, shares | `EpisodeLinkResolverTest`, `EpisodeLinkRoomTest`, `EpisodeSharePreparerTest` |
| Cloud sync | `CloudSyncIdentityTest`, `SyncEpisodeIdentityTest`, `ListeningCloudSyncTest`, `sync/*ResolverTest` |
| Backup | `LibraryBackupExportTest`, `LibraryBackupIdentityRoomTest`, `LibraryBackupListeningRoomTest` |
| Notifications | `PodcastNotificationRegistrarTest`, `RssNotificationReconcilerTest` |
| Content, cross-promotion, genre names | `content/*Test`, `crosspromo/*Test`, `ShowNotesParserTest`, `GenreLabelsTest` |
| Campaigns | `campaign/*Test` |

```bash
./gradlew :core:catalog:testDebugUnitTest
```

## CI relevance

- `unit-tests.yml` runs these tests, merges their Kover coverage and checks `:core:catalog:dependencyGuard`.
- `:core:testing` architecture guards check this README and the dependency rules.
- Release keeps only the reflectively used backup and cache models; `release-contracts.yml` verifies them.

## See also

- [`ARCHITECTURE.md`](../../ARCHITECTURE.md)
- [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md)
- [`docs/TESTING.md`](../../docs/TESTING.md)
- [`:core:rss` README](../rss/README.md)
- [`:core:database` README](../database/README.md)
- [`:core:network` README](../network/README.md)
- [`:core:prefs` README](../prefs/README.md)
- [`:core:playback` README](../playback/README.md)
