# `:core:catalog`

## Purpose

Owns `PodcastRepository`, subscriptions, feed addresses, show-page sources, episode links and shares, cloud sync, backup and import, notification registration, content slates, cross-promotion, chapters, transcripts, install referrals, campaigns and app-scoped worker and service bridges.

It does not own playback, downloads, Compose UI, Room schema ([`:core:database`](../database/README.md)), feed parsing and copies ([`:core:rss`](../rss/README.md)), network DTOs ([`:core:network`](../network/README.md)) or ranking storage ([`:core:ranking`](../ranking/README.md)).

## Public API

### Repository and discovery

- `PodcastRepository` (app-scoped): discovery, Home bootstrap, briefings, content catalog v3, feedback, episode lists; lazy `api`/`apiV2` share one OkHttp client.
- Episode-list sources: RSS table for `rss:` shows, Room only for ready followed catalogs, else the server's list (`/v2/episodes`, local owner IDs).
- Limits: 100 per page (`clampPageLimit`), a 200-episode `getEpisodes` window, bounded `TimedLruCache` caches. `getEpisodeWindow`: an episode and up to 199 newer, searched from near the last found row; empty if unlisted.
- `ApiRouteBudget` (`PodcastRepository.routeBudget`) paces library-wide jobs per route; a 429 holds the route until `Retry-After`.
- An unreadable server-list page is `EpisodePage.failed`, not the end; a list keeps its first page's ID scheme (`ShowListSchemes`); `strict` reads throw.
- `syncSubscriptions`: each show's latest episode from Room (ready catalogs), cached extras (opted-in shows), else `/sync` in 20-ID calls, two at a time.
- `loadPiEpisodesForSupplement`: strict Podcast Index baseline for feed-only extras; failure stops their refresh.
- Discovery and show search use `/v2` (`/v2/search?apple=1` keeps Apple-only shows as `itunes:` IDs); typeahead, onboarding, content catalog, feedback, `/sync` and address lookups stay v1.
- `DiscoveryEpisodeIds` (`RoomDiscoveryEpisodeIds` in production) maps `/v2` recipe IDs to local owner IDs and sends seeds and exclusions as recipe IDs. Follow seeds and sent followed IDs go by latest play, then follow day (same-day follows take turns daily); picks of followed shows are dropped.
- Hidden shows leave discovery answers and go out as `excludedPodcastIds`; show search keeps them.
- Failed `/v2` requests never fall back to v1: they keep the last good answer (`V2DiscoveryLastGood`, not for Lore's new-card check; `RecommendationsLastGood` per country, `fromLastGood`), else mark Home results `failed`, keeping what's shown. Quick-check refusals set `needsCheck`; `/v2` answers cache under separate `v2|` keys.
- `DiscoveryRouting` shares the ID translation; `BriefingLinks` builds Brief chapters and transcript links.
- `RolloutSwitches`: feed-first show pages, Home's server section (off, fixed per process); upgrade repair, daily address check (on). Off pauses without marking done.
- `homeSection(key, allowNetwork)` (`homesection/`): Home's time-of-day section (`/v2/home/section`), reused request-free until expiry (server `Date`, ≤6 h) while `HomeSectionKey` (zone, offset, region, languages, English-off) holds. Failures and session 401s back off; other 4xx and offset mismatches (after a whole-hour `Etc/GMT∓H` retry) are refused a day ([rules](../../docs/recommendation-system.md)). `cachedHomeSection(key)` never fetches; `HomeSection.drawableRows()`: Home and Explore's row rule.
- `content.SectionRowStrings`: row title keys (`mood_<vibe>_title`) to mood strings, by explicit table only.
- `ChapterRepository`, `TranscriptRepository` and their offline storage: chapters and transcripts, remote, from descriptions or saved for downloads. Remote reads share one `RemoteText` read per address; a bounded `TimedLruCache` holds results untranslated, so each return translates related-episode IDs.
- `shownotes.ShowNotesParser`: publisher HTML links, handles and description chapters, without fetching pages.

### Subscriptions and feed addresses

- `SubscriptionRepository`: follows, per-show settings, notification toggles; changes mark rows dirty; unfollowing sets `unsubscribedAt`, starting the catalog's 14-day countdown.
- `toggleSubscription(podcast, shownFollowed)` takes its direction from `shownFollowed`: never a second follow; Subscribe never unfollows.
- `FeedAddressUpdater` (`SubscriptionRepository.feedAddresses`): sole writer of saved addresses on every path, restores and cloud pulls included.
- One address write is one compare-and-set transaction (`PodcastDao.replaceFeedAddress`): both addresses, `previousFeedUrl`, source (`FeedUrlSources`), check time, cleared validators, dirty mark; refuses `rss:` shows and non-HTTPS addresses.
- A cloud pull never restores an address a confirmed correction replaced (`KEPT_CORRECTION`); merges use `PodcastDao.upsertKeepingFeedAddress`.
- Address writes fail closed: without a `PendingNotificationRegistrations` record first, nothing is written (`NOT_SAVED`).
- `SubscriptionForegroundSync` (foreground pass): sweeps expired catalogs, recovers addresses (`FeedUrlLookup`), sends shows lacking an HTTPS feed or ready catalog to `/sync`, reads `DirectFeedRefreshBatch`'s picks longest-unread first; pull to refresh (`RefreshReason.PULL`) skips their wait, not the conditional check. Full downloads share `:core:rss`'s feed gate; feeds failing after `DirectFeedRecovery` use `/sync` while `FeedFixToggles.syncFallback` is on.
- `ForegroundCatchUp` then fills pulled placeholder rows and pending OPML outlines while the app is open.
- `requestRefresh` respects a cooldown; `refreshNow` (pull to refresh) skips it, waiting at most `PULL_WAIT_MAX_MS` while its pass runs on; `requestCatalogIngest` reads a new follow's feed, app-scoped.
- `DirectFeedRecovery`: reports a failed read and tries a replacement, saved only if it reads; `FeedFixToggles` stay on without an answer.
- `FeedAddressDailyCheck`: asks `/v2/shows/feeds` daily per followed show, swapping only a confirmed move that reads; unpushed follows wait.
- `FollowedShowFeedRead.readNow` reads one followed show's feed past its wait (Home's show chip; callers throttle).
- `FeedReporter` / `FeedReportLimiter`: broken-feed reports, once per show daily and 20 daily, `FOLLOWED_SHOWS_RESERVE` kept for followed shows; longest-unreported first (`lastReportedAt`), through one app-wide limiter.
- `RenumberedShowFollows` (`SubscriptionRepository.renumberedFollows`, rules in `RenumberedFollowMerge`) keeps one follow when Podcast Index renumbers a show.
- `SubscribedEpisodeCatalog`: routes the local catalog port to the Podcast Index or RSS adapter; `FeedMoveFollower` saves permanent feed moves.
- `UpgradeAddressRepair`: one-time post-upgrade address repair run by the app's `UpgradeRepairWorker`; finished steps survive process death.
- `LegacyRssRepair`: one-time pass turning old OPML `rss:` rows into Podcast Index shows on exact feed-URL or GUID match.
- `FolderRepository` / `RoomFolderRepository`: folders and auto-organize; deleting one never unfollows its shows.
- `PlaylistRepository`: show playlists, backed up, never synced, kept through renumbering; `nextEpisodes` mixes followed, unhidden shows' unfinished stored episodes.

### Show pages and episode sources

- `showPageSource(feedId)`: `RSS`, `FOLLOWED_CATALOG`, `FEED` (feed-first on, a Podcast Index show not in fallback) or `SERVER_LIST`.
- Only show-page reads use the feed-first stored copy: `getShowPageEpisodes`, `getWholeShowPage`, in-show search and `getEpisodeWindow` around an episode.
- `FeedFirstShowPages` reads the feed into the copy, shown offline; a failed read is retried once and reported (not for followed shows), then the server's list serves (`FALLBACK`) until reopened.
- In-show search (`searchShowEpisodes`; `searchEpisodes` for matches) reads stored episodes or `/v2/episodes` (never v1), throwing when unreadable; `searchedNewest` says how far it got. `showSearchCache` keeps one show's scan apart from the page cache: newest 1,000 rows whole, older ones as title and start of notes; `showSearchMatches` keeps older matches whole.
- `getWholeShowPage` (Select all, Mark all) reads the show page's sources and throws on a failed page, or `ShowListTooLongException` past `/v2/episodes`' last offset, never mixing `/v2` and v1 pages.

### Episode links and shares

- `resolveEpisodeLink` (`EpisodeLinkResolver`): stored row, trusted alias, API, then one feed read on `needsFeed`, giving `Found`, `NotFound` or `Unavailable`; `getEpisode` skips the feed read.
- `EpisodeAliasReads` / `RoomEpisodeAliasReads`: trusted alias reads for links, pushes and Android Auto.
- `EpisodeSharePreparer` never shares a phone-only ID; `EpisodeShareRegistrar.registerOnce` waits at most `DEFAULT_TIMEOUT_MS`; failures go to the app's retry worker.
- `InstallReferrerManager`: parses Play referrers to `ReferralIntent`, opens the shared page only on fresh installs and reports attribution (`onInstallReferrerResolved`).

### Cloud sync

- `sync.UserSyncCoordinator`: bounded dirty-row pushes, pulls, account-switch purge, `deleteCloudSyncData`; results: `SyncResult`, `CloudSyncUiStatus`. Watch link: `linkedDeviceRows` (follows, newest history), `applyLinkedDeviceChanges` (merged by pull rules, marked dirty).
- `SubscriptionSyncResolver`, `HistorySyncResolver` (shields the playing episode) and `QueueSyncResolver` (one entry per episode) merge pulls; `QueueItemHydration` builds pulled queue rows.
- Pulled placeholder rows (`STUB_TITLE`) fill in while budget allows, the rest via `healStubRows`.
- `SyncEpisodeIdentity` carries identity beside each row's stored ID; catch-up runs once after upgrade or account switch, again on `requestIdentityCatchUp()`. Rules: [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md) §5.
- `sync.ListeningSync`: uses the listening device ID, not the sync one; days count as sent once accepted. Wire fields: [`core/network/README.md`](../network/README.md).

### Backup and import

- `backup.LibraryBackupManager`: JSON (subscriptions, folders, playlists, stored history, preferences, ranking, identity, listening) and OPML, export and import.
- Identity, listening and playlist restores only add, never reverse local decisions, and change nothing when repeated.
- OPML import matches Podcast Index before creating an `rss:` row; unanswered outlines wait in `PendingOpmlImports` for `finishPendingOpmlImports`. OPML export writes saved publisher addresses only.

### Notifications

- `PodcastNotificationRegistrar` (`SubscriptionRepository.registerPodcastNotifications`): re-registers a show and waits for Firebase; outcomes `DONE`, `DROPPED` or `RETRY`.
- RSS notifications need per-feed-URL consent (`DeviceRssNotificationConsent`); `DeviceRssNotificationRegistrations` journals them, `RssNotificationReconciler` publishes and cleans up; no journal, no activation.
- `canPresentEpisodeNotification` checks saved URL, follow, toggle and consent before showing a notification.

### Content and cross-promotion

- `content.ContentOrchestrator`, `ContentContextEngine` and `ServerGroupedSectionProvider` assemble slates from content catalog v3; `content.CuratedMoods` lists curated-mood IDs.
- `crosspromo.CrossPromotionDetector` finds episodes promoting another show; `CrossPromotionResolver` resolves it.
- `EngagementPromptCoordinator`: at most one proactive prompt per session, only at a finish moment.
- `privacy.ConsentManager`: crash-reporting and analytics consent.

### Campaigns

- `campaign.CampaignRepository` keeps the `campaign` flag's spec across launches, changing `activeCampaign` only at presentation boundaries; `runPendingWork` downloads, checks art and web view, arms.
- `CampaignFlagRead`: null keeps state; false or broken payloads: off (reported once). `CampaignSpecParser` rejects whole specs, allows any `boxlore.in` page; schema 1 only grows (optional fields, enum fallbacks, breaking changes first in `alternates`).

### Shared wiring and ports

- `SharedAppDependencies` / `SharedAppDependenciesHolder`: app-scoped instances for workers and services.
- `RoomLocalCatalog`, `RoomEpisodeOfflineLookup`: production port implementations.
- `ports.*` keep catalog free of playback; backups read `ListeningHistoryBackupPort.exportStoredHistory`, never the screens' capped list.
- Android Auto `auto_*` strings live here; `auto_app_name` stays `boxlore`. `genreLabelRes` names a genre tag from `auto_genre_*` (null when blank or "Podcast").

## Internal structure

```text
src/main/java/cx/aswin/boxlore/core/catalog/
  PodcastRepository*.kt        # split by concern (DiscoveryV2, ShowPages, EpisodeLinks…)
  Discovery*.kt, BriefingLinks.kt, EpisodeLinkResolver.kt, EpisodeShareRegistration.kt
  Subscription*.kt, SubscribedEpisodeCatalog.kt, *FolderRepository.kt, *Playlist*.kt
  FeedAddress*.kt, DirectFeedRecovery.kt, FeedReports.kt, FeedFirstShowPages.kt
  Renumbered*.kt, Upgrade*.kt, LegacyRssRepair.kt, RolloutSwitches.kt
  PodcastNotificationRegistrar.kt, PendingNotificationRegistrations.kt, RssNotification*.kt
  SharedAppDependencies.kt, InstallReferrerManager.kt, ChapterRepository.kt, TranscriptRepository.kt, RemoteText.kt, SharedLoads.kt
  backup/  campaign/  content/  crosspromo/  homesection/  logic/  ports/  privacy/  shownotes/  sync/
src/main/res/                  # auto_*, download_*, mood_* strings; Auto drawables
```

## Dependencies

- `api`: `:core:domain`, `:core:database`, `:core:prefs`, `:core:rss`.
- `implementation`: `:core:model`, `:core:network`, `:core:ranking`.
- Libraries: Retrofit, OkHttp, Gson, kotlinx-serialization-json, coroutines, DataStore, Jsoup, Firebase Realtime Database and Messaging, Play Install Referrer.
- Forbidden: playback, downloads, designsystem, `:core:analytics` or feature modules; `:core:ranking` never goes through `api`.

## Threading / lifecycle

- Instances are application-scoped, built by `AppContainer` (workers and services: `SharedAppDependenciesHolder`).
- Repository APIs are `suspend`, doing network and database work on IO.
- `PodcastRepository` is built on the main thread, so its preferences and clients open lazily.
- `SubscriptionForegroundSync`'s timer pauses outside the foreground (manual and ingest passes don't). Only `NewEpisodeCheckGate` opens it: on screen, once when Android Auto opens New episodes or Shows; never widgets or the watch.
- Sync pushes run one at a time (`pushMutex`); address and renumbering read-modify-writes are single transactions.

## Persistence & identity

Never rename these:

- SharedPreferences: `boxlore_discovery_last_good` (keys `v2_recommendations|<personal or home>|<country>`, each with `|fallback`), `boxlore_feed_reports`, `boxlore_notification_reregistrations`, `boxlore_pending_opml_imports` (feed address, `#misses:`, `#first_miss:` and `#last_miss:` keys), `boxlore_upgrade_repair_report`, `content_catalog_cache`, and `boxlore_player` / `boxlore_referrer_prefs`.
- `noBackupFilesDir`: `upgrade_repair_notifications`, `home_section_v1.json` (Home's section and ETag), RSS consent and registration journals (URL fingerprints only).
- `FeedUrlSources` values: `feed_move`, `podcast_lookup`, `cloud_sync`, `feed_report`, `backup_restore`, `registry`, or a `registry:` source.
- RTDB `tracked_podcasts/<show ID>` holds only `title`, `imageUrl` and optional HTTPS `feedUrl`; RSS rows use per-device keys. FCM topics: `new_ep_<show ID>`; `rss:` becomes `rss_` plus feed fingerprint.
- Sync metadata version 3 (`IDENTITY_SYNC_METADATA_VERSION`) marks identity catch-up done.
- Work names, `boxlore_renumbered_shows` and other identities: [`ARCHITECTURE.md`](../../ARCHITECTURE.md#identity-and-storage). Episode IDs: [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md).
- JSON backup fields stay optional and restore-compatible; current version 11 (`LibraryBackupDirectFeedLogic.VERSION`):

| Version | Adds |
| :--- | :--- |
| 6 | `directFeedOptIns` (read; exported empty) |
| 7 | `episodeIdentity`: aliases, group states, renumbered shows |
| 8 | `listening`; history `firstPlayedAt` and `finishedAt` |
| 9 | Richer daily summary totals |
| 10 | Each summary's `releaseKnownMs` |
| 11 | Each show's `playbackSpeedOverride` and `skipSilenceOverride`; `playlists`; history `dismissedAt` |

- `LibraryBackupFieldPolicy` keeps feed identity and address columns out of exports.

## Testing notes

Tests in `src/test` use JUnit 5, Robolectric Room and MockWebServer (no MockK); recorded `/v2` answers: `src/test/resources/fixtures/v2`.

| Area | Test classes |
| :--- | :--- |
| Episode lists, show pages | `PodcastRepositoryCatalogTest`, `PodcastRepositoryEpisodeSupplementTest`, `PodcastRepositoryRequestBoundsTest`, `FeedFirstShowPagesTest`, `PodcastRepositoryShowPagesTest` |
| Discovery | `PodcastRepositoryV2DiscoveryTest`, `RoomDiscoveryEpisodeIdsTest`, `BriefingLinksTest` |
| Feed addresses, renumbering, upgrade | `FeedAddressUpdaterTest`, `FeedAddressDailyCheckTest`, `FeedReportsTest`, `DirectFeedRecoveryTest`, `RenumberedShowFollowsTest`, `RenumberedFollowMergeTest`, `UpgradeAddressRepairTest`, `UpgradeAddressRepairApiTest`, `UpgradeGateTest` |
| Subscriptions, folders, foreground sync | `SubscriptionRepositoryTest`, `RoomFolderRepositoryTest`, `SubscriptionForegroundSyncTest`, `SubscriptionForegroundSyncIngestTest` |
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

- `unit-tests.yml` runs these tests, merges Kover coverage and checks `:core:catalog:dependencyGuard`.
- `:core:testing` architecture guards check this README and dependency rules.
- Release keeps only reflectively used backup and cache models; `release-contracts.yml` verifies them.

## See also

- [`ARCHITECTURE.md`](../../ARCHITECTURE.md)
- [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md)
- [`docs/TESTING.md`](../../docs/TESTING.md)
- [`:core:rss` README](../rss/README.md)
- [`:core:database` README](../database/README.md)
- [`:core:network` README](../network/README.md)
- [`:core:prefs` README](../prefs/README.md)
- [`:core:playback` README](../playback/README.md)
