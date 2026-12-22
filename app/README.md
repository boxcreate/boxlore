# `:app`

## Purpose

`:app`, the shell and only production composition root, owns `BoxLoreApplication`, `MainActivity`, `AppContainer`, navigation and the adaptive shell, push and App Link entry points, announcements, campaigns, updates, the import overlay, API sessions and whole-graph jobs; screens and engines live in `:feature:*` and `:core:*`.

## Public API

- `BoxLoreApplication.container` exposes the process-scoped `AppContainer`, read by `MainActivity`, `BoxLoreNavHost` and feature assemblers; nothing else builds repositories or a second graph.
- `AppContainer` implements `SharedAppDependencies` and `DownloadsDependencies` and fills `SharedAppDependenciesHolder` and `DownloadsDependenciesHolder`, so workers, widgets and Media3 services share it.
- `ui/BoxLoreAppRoot`: the root composable (theme, NavHost, player overlay, startup effects, the Turnstile host, server cards' host).
- `BoxLoreNavHost`, `NavGraph*Destinations` register routes with `PageNavHost`'s `page`; features draw screens.
- `LegacyWorkerFactory` resolves historical worker class names for WorkManager.
- `PushTargetRouteAllowlist`: every route a push, link, announcement or card may open.

## Composition root and startup

- `AppContainer`, created once in `BoxLoreApplication.onCreate`, wires every repository in [object graph order](../ARCHITECTURE.md#identity-and-storage).
- `ui/rememberOnboardingViewModel`, `ui/rememberLibraryImportViewModel` and `ui/rememberShellPendingDialogs` live in the activity's `ViewModelStore`; never create them with `remember`.
- The one `PlaybackRepository` is built lazily; Cast state waits in `DeferredCastSessionState`, so widget, worker and notification starts never build it on the main thread.
- The container gives core modules ports (`feedTelemetry`, `rolloutSwitches`, `DownloadServiceLauncherHolder`), not reverse dependencies.
- `onCreate` order: API sessions, the Coil image loader, Media3 Cast from `BoxLoreCastOptionsProvider`, `UserPreferencesRepository`, the container and its holders. PostHog starts later (`PostHogStartup`), after `AnalyticsHelper.initPolicy`.
- `StartupWorkGate` holds optional work (sync, Smart Downloads, repairs, the first widget preview) until the first screen commits, one initializer at a time.
- Home releases the gate two frames after its content, other routes after two frames, headless launches at the first idle main queue; an early stop releases it, recreation doesn't.
- The theme fast cache fills missing appearance keys off the main thread, never overwriting.
- `TabletAlphaStartupGate` shows a one-time notice on tablet-sized windows before the root composes; update and survey prompts wait.

## Navigation and adaptive shell

- `MainActivity` owns edge-to-edge, the splash (`SplashHoldPolicy`), the window and posture collector, `SafeUriHandler` as `LocalUriHandler`, email-link intents and the import overlay.
- `resolveStartDestination` picks the cold-start route: incomplete onboarding, offline Downloads, **Open app to**, then Home. Deep links and push `target_route` win over Open app to, whose landing goes Back to Home.
- Floating and Classic navigation share Home, Explore, Library and Lore (`learn`). Reselecting Explore while it shows opens search (`ExploreSearchRequestKey`).
- `AdaptivePlayerChrome` compacts the Floating bar and docks the mini player while browsing; Lore forces compact. Screens read `LocalAdaptivePlayerCompactProgress` ([product surfaces](../ARCHITECTURE.md#product-surfaces)).
- `TabletAppShell` keeps both NavHosts (`TabletDetailNavigation`) alive while resizing, with a rail on tablets and player and detail panes in split windows and half-open folds; a hidden detail host drops to CREATED, ignoring Back.
- `ArtworkNavigationHostTheme` lets details and the Brief colour navigation per back-stack entry; regular pages use the saved theme from their first frame, even during predictive Back.
- Email sign-in opens Settings on Account (`ACCOUNT_PAGE_ROUTE`) once a request; Account and onboarding hide the player overlay.
- Gates, state retention and transition coverage: the [adaptive UI and state contract](../ARCHITECTURE.md#adaptive-ui-and-state).
- `AppLanguageController` (`AppContainer.appLanguage`) applies the App language: per-app on Android 13+, else a stored choice in `MainActivity.attachBaseContext`, where notifications, widgets and Android Auto keep the phone's language ([translating](../docs/i18n/TRANSLATING.md)).

## Push, links and sharing

- `navigation/WebAppLinks` lists the verified hosts and paths and must match the manifest's `autoVerify` filters (one host each): `boxlore.in` `/share`, `/auth`, `/__/auth/links`; `aswin.cx` `/boxlore/share`, `/boxcast/share`, `/boxlore/auth` for older shared links.
- `boxlore://` and `boxcast://` stay registered. Episode deep links live in `navigation/EpisodeShowLinks`; patterns are only added; `show=` fills the route's `podcastId` ([episode IDs](../docs/EPISODE_IDS.md)).
- `MainActivity` handles email sign-in links (`AppContainer.emailLinkSignIn`): clears the intent data, refuses replay across recreation and asks for the address (`CrossDeviceEmailDialog`) on another device.
- `BoxLoreFcmService` saves each new-episode push as unique `NewEpisodeDeliveryWorker` work before any network call. Download scheduling and notification display fail independently.
- `NewEpisodePushHydration` matches a push by GUID or enclosure, then catalog key, then show and recipe ID; unmatched, the notification opens the push's own IDs.
- New-episode notifications, tagged by show ID, group under `boxlore_new_episodes` (silent summary from two; at most 16, newest replacing oldest). Taps open `MainActivity` with `target_route`, one PendingIntent per show; no quota, no tap action.
- `dispatchAppAction` opens pushes, launch links, announcement and card buttons: routes navigate, `player` opens the player, `echo` starts Echo, other links use Navigation (URI-only Intents), the updater or browser; `sanitizeLaunchIntent` drops Navigation's extras.
- An `rss:` push shows only if it matches the saved feed URL and local consent; `RssNotificationSyncWorker` reconciles registrations and topics.
- Announcements are Compose sheets with a Markdown subset (HTML stays text); `poll` pushes stay in-app. Only release alerts get channel and version filters.
- A `message_id` notification is tagged with it and taps carry it; `MessagePushes` holds it in `MessageNotificationWorker` until `starts_at`, drops it after `ends_at` or a finished card, and a resend only replaces a showing copy. The next card waits while the updater or a Home prompt is up (`PromptSheetGate`), or for the next session after a card's button opened something.
- `AndroidAutoTip` shows a non-Play install once how to put boxlore on the car's screen (an announcement while driving, else a notification), never after Android Auto opened boxlore; `boxlore_android_auto_tip` isn't backed up.
- `SupportPushTopicSync` syncs support topics each conversation refresh. A reply push opens `feedback?thread=<id>`, closing any tablet detail first.
- `ShareManager.episodeShareTargets` comes from `AppContainer.episodeSharePreparer`; `EpisodeShareRegistrationWorker` retries registrations that miss their short wait.
- `campaign/` opens campaign pages via `openCampaignPage`: full-window (`campaign/{campaignId}`), or in the browser for `opensIn: browser` or without WebView. Only the page and its `#` links load; share links open their show or episode, others go out.
- Only `/c/<id>/` pages get the `BoxloreCampaign` bridge (origin-locked `hello`, real-tap actions) and `shell.js`; others get colour, safe area and swipe-down close once their `og:url` or canonical link names them. `CampaignPageSession` survives resizing and recreation.

## In-app updates

- `InstallChannel` picks the flow and API channel header: Play builds and installs use Play Core (`PlayAppUpdateHelper`), others a versioned `update.json` from GitHub's Latest release.
- Foreground checks are rate-limited with failure backoff; Settings → Check for updates bypasses it. Background checks never prompt or download.
- Direct updates download, verify and install as separate steps, rechecking checksum, package, version, minimum Android and signer at each handoff; sessions survive permission screens and restarts.
- `ServerUpdateAsks` prompts daily at most per version; the update page shows only online after a `required` ask, holding messages and polls (`UpdatePageGate`); a release message defers the prompt.
- Build types: `release` is the direct APK with the installer and `REQUEST_INSTALL_PACKAGES` (`src/direct`); `playRelease` is the Play AAB without either; `updateTest` is isolated and never published ([isolated testing](../docs/TESTING.md#isolated-update-and-announcement-testing)).

## API sessions

- `ApiSessionSetup.install` starts the `:core:network` session manager behind the splash, sets client headers (`ClientFormFactor`), supplies App Check (`FirebaseAppCheckTokenSource`) to the session exchange only, and forwards foreground and connectivity.
- `session/turnstile` runs the check (sign-in without App Check, or a route asking for verification) while on screen: an invisible, origin-locked WebView, in the shared sheet when it needs interaction. Failure, timeout or Skip continues without it; a remote switch stops step-ups.

## Sync, switches and repair jobs

- `CloudSyncTriggerCoordinator` syncs on process lifecycle, auth, connectivity, playback milestones and database changes, exposing `syncStatusFlow` and `triggerManualSync` to Account. `CloudSyncWorker` adds periodic sync and a one-shot flush.
- Feed fix switches (`FeedFixSwitches`) fail open: a fix runs unless its switch is on.
- Job pause switches (`SavedKillSwitch`) follow the live answer and save it; until then the saved answer decides (none: the job runs).
- Rollouts (`ProcessRolloutSwitch`: `feed_first`, `home_server_rows`) fail closed (saved answer, else off), fixed per process. `RolloutFlagMemory` saves answers when flags load; all reach `:core:catalog` via `AppContainer.rolloutSwitches`.
- `UpgradeRepairWorker.scheduleIfNeeded` runs every launch (headless too), enqueuing the feed address repair only while work is left, and after a restore.
- `PodcastNotificationRegistrationWorker` re-registers a Podcast Index show's notifications after its address changes.
- `LegacyRssRepairLaunchGate` enables legacy RSS repair only for upgraded installs of allow-listed versions; anything else (fresh installs too) fails closed.
- `AutoDownloadLifecycle` scans cached release claims only in the foreground; background discovery keeps its own consent.
- `AutoBackupWorker` writes JSON backups to the picked folder, pruning older `boxlore_auto_backup_*` files; a lost folder isn't retried.

## Internal structure

```text
src/main/java/cx/aswin/boxlore/
  BoxLoreApplication.kt  AppContainer.kt  MainActivity.kt  LegacyWorkerFactory.kt
  analytics/      PostHogWiring, FeatureAdoptionWiring
  campaign/       CampaignStartup, AppHomeCampaigns, page route, session, bridge, preloader
  servercards/    cards repository, refresh policy, root slot host
  connectivity/   AndroidConnectivityObserver
  language/       AppLanguageController
  fcm/            BoxLoreFcmService, FcmPayloadParser, NewEpisodePushHydration,
                  delivery and registration workers, SupportReplies
  backup/         automatic backups
  lifecycle/      AutoDownloadLifecycle, AutoDownloadForegroundScan
  navigation/     BoxLoreNavHost, NavGraph*Destinations, StartDestinationResolver,
                  WebAppLinks, EpisodeShowLinks, PushActionRouter,
                  PushTargetRouteAllowlist, TabletDetailNavigation, AccountPageRoute
  session/        ApiSessionSetup, InstallChannel, turnstile/
  share/          EpisodeShareRegistrationWorker
  sync/           CloudSyncWorker, CloudSyncTriggerCoordinator, UpgradeRepairWorker,
                  switches, AnalyticsFeedTelemetry
  wearlink/       WearLinkListenerService, PhoneLinkAdapters, wiring
  ui/             BoxLoreAppRoot, StartupWorkGate, TabletAppShell, TabletAppPlayer,
                  AdaptivePlayerChrome, announcement/, libraryimport/, logic/
  updates/        AppUpdates, UpdateChecker, direct and Play sources, AppUpdatesPanel
  util/           InstallSource
  widgets/        HomeScreenWidgetsInstaller, widget adapters, HomeScreenWidgetPreview
src/direct/       APK downloader and installer (debug, release, updateTest)
src/playRelease/  Play stub installer
src/debug/        App Check debug provider, ADB-only notification preview receiver
```

## Dependencies

- Project: every `:feature:*` module, plus `:core:analytics`, `:core:auth`, `:core:catalog`, `:core:designsystem`, `:core:domain`, `:core:downloads`, `:core:model`, `:core:network`, `:core:playback`, `:core:ranking`, `:core:rss` and `:core:support`. Tests use `:core:testing`.
- Libraries: Compose (Material 3 Adaptive, WindowManager), Navigation, Firebase, PostHog, WorkManager, Media3 Cast and Session, Coil, Retrofit, Haze, AndroidX WebKit and Play Core.
- Core and feature modules never build a graph; they use `AppContainer` or the dependency holders.

## Threading / lifecycle

- `AppContainer`, `StartupWorkGate`, the updater and sync coordinators are application-scoped; long work runs on IO.
- Composition, navigation, import and player overlay state are Activity-scoped. Activity start and stop tell the shared `PlaybackRepository` whether to poll UI position.
- Background audio, notifications, Cast and the MediaSession stay with `BoxLorePlaybackService`.
- Widget transport calls hop to `Dispatchers.Main.immediate` before touching the MediaController; update UI actions are serialized on the main thread.

## Persistence & identity

Shared contracts are in [identity and storage](../ARCHITECTURE.md#identity-and-storage) and [upgrade failsafes](../ARCHITECTURE.md#upgrade-failsafes). App-owned names that never change:

- Manifest components: `.BoxLoreApplication`, `.MainActivity`, `.fcm.BoxLoreFcmService`, `.wearlink.WearLinkListenerService` and the `BoxLoreCastOptionsProvider` metadata.
- Worker classes: `CloudSyncWorker`, `UpgradeRepairWorker`, `PodcastNotificationRegistrationWorker`, `EpisodeShareRegistrationWorker`, `NewEpisodeDeliveryWorker`, `TargetedMessageWorker`, `MessageNotificationWorker`, `RssNotificationSyncWorker`, `AutoBackupWorker`.
- Unique work: `boxlore_cloud_sync_periodic`, `boxlore_cloud_sync_flush`, `boxlore_auto_backup_periodic`, `boxlore_auto_backup_now`, `rss-notification-registration-sync`, `new-episode-delivery-<hash>`, `targeted-message-<id>`, `message-notification-<id>`.
- Notification channels: `boxlore_announcements_v2`, `boxlore_new_episodes_v1`, `boxlore_silent_v1`, `boxlore_feedback_replies_v1`.
- SharedPreferences: `boxlore_support`, `boxlore_direct_updates`, `boxlore_play_updates`, `boxlore_update_session` and their `boxlore_test_*` counterparts.
- FCM topics: `client_caps_1`, joined beside the audience by builds that open every message link form.
- `noBackupFilesDir` files: `feed_first_flag`, `home_server_rows_flag`, `home_section_v1.json`, `server_cards_v1.json`, `server_cards_memory_v1.json`, `kill_switch_<switch>`, `upgrade_repair_notifications`, `rss_notification_consent`, `rss_notification_registrations`, `fcm_topics_synced`.
- Routes: `ACCOUNT_PAGE_ROUTE` (`settings?page=account`), `tablet_context_root`, and every route in `PushTargetRouteAllowlist`.
- Campaign page contract: `BoxloreCampaign`, `window.boxloreApp` (version 1), the font address.
- Backup and device transfer include Room, SharedPreferences and `files/datastore/`, excluding WorkManager's database, API session, NPS store, update state, background download consent and `auto_backup` (`res/xml/data_extraction_rules.xml`).
- `generateLocaleConfig` (`res/resources.properties`) and `localeFilters` define the app's languages; debug adds en-XA and ar-XB pseudo-locales.
- Build config reads `BOXLORE_API_BASE_URL`, `BOXLORE_PUBLIC_KEY` (both accept `BOXCAST_*` fallbacks) and `BOXLORE_CAST_RECEIVER_ID`; debug builds may read `BOXLORE_APPCHECK_DEBUG_SECRET` from `local.properties`.

## Testing notes

JVM tests use `:core:testing` fixtures, Robolectric and real NavHosts.

| Area | Test classes |
| :--- | :--- |
| Composition root and startup | `AppContainerSmokeTest`, `StartupWorkGateTest`, `LegacyWorkerFactoryTest`, `DeferredCastSessionStateTest`, `SplashHoldPolicyTest`, `TabletAlphaStartupDecisionTest` |
| App language | `AppLanguageControllerTest`, `OnboardingAppLanguageRecreationTest` |
| Navigation | `StartDestinationResolverTest`, `LaunchSubscriptionsBackDecisionTest`, `ExploreTabReselectTest`, `EpisodeNavRouteRegressionTest`, `AccountPageRouteTest`, `ArtworkNavigationHostThemeTest` |
| Adaptive shell | `TabletAppShellTest`, `TabletPlayerReflowTest`, `TabletShellGeometryTest`, `TabletNavigationRailTest`, `BoxloreFoldAdapterTest`, `AdaptivePlayerChromeControllerTest` |
| Links and push | `WebAppLinksTest`, `WebAppLinksManifestTest`, `EpisodeShowLinksTest`, `PushActionRouterTest`, `FcmPayloadParserTest`, `NewEpisodePushHydrationTest`, `AnnouncementPolicyTest` |
| Workers and sync | `CloudSyncWorkerTest`, `CloudSyncTriggerCoordinatorTest`, `UpgradeRepairWorkerTest`, `PodcastNotificationRegistrationWorkerTest`, `EpisodeShareRegistrationWorkerTest`, `NewEpisodeDeliveryWorkerTest` |
| Switches and analytics | `FeedFirstSwitchTest`, `SavedKillSwitchTest`, `RolloutFlagMemoryTest`, `PostHogWiringTest` |
| Updates | `UpdateCheckerTest`, `AppUpdatesTest`, `AppUpdatesPanelTest`, `UpdateSessionTest`, `ApkIdentityTest`, `ServerUpdateAsksTest`, `ServerUpdateAskHostTest` |
| API sessions | `ApiSessionAppTest`, `TurnstileStepUpControllerTest`, `TurnstileStepUpHostAdaptiveTest` |
| Campaign pages, cards | `campaign/Campaign*Test`, `ServerCardsAppTest` |
| Library import | `ImportFlowModelTest`, `ImportDialogAdaptiveTest`, `ImportAccountHandoffTest` |
| Backup rules | `BackgroundCheckBackupRulesTest` |

`ShellPhoneGoldenTest` is opt-in ([screenshots](../docs/TESTING.md#screenshots)).

```bash
./gradlew :app:testDebugUnitTest
```

## CI relevance

- `unit-tests.yml` runs app JVM tests in their own shard with a CI Firebase stub, plus detekt and `:app:dependencyGuard`.
- `release-contracts.yml` builds the optimized APK and Play bundle and checks their release contracts ([optimized release validation](../docs/TESTING.md#optimized-release-validation)).

## See also

- [`ARCHITECTURE.md`](../ARCHITECTURE.md)
- [`docs/TESTING.md`](../docs/TESTING.md)
- [`:core:network` README](../core/network/README.md)
- [`:core:catalog` README](../core/catalog/README.md)
- [`:core:playback` README](../core/playback/README.md)
- [`:core:designsystem` README](../core/designsystem/README.md)
