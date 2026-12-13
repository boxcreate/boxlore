# `:core:network`

## Purpose

Owns boxlore's HTTP API boundary: the Retrofit services, OkHttp and Retrofit construction, request and response DTOs, JSON serialization, and the client side of API sessions and request proofs.

It does not own repositories ([`:core:catalog`](../catalog/README.md)), RSS parsing ([`:core:rss`](../rss/README.md)), Room, Compose UI or feature workflows. Firebase is not a dependency: App Check and other attestation reach it through ports.

## Public API

### Services and clients

- `BoxLoreApi`: the v1 service (typeahead, shows by address, episodes and old episode links, onboarding, content catalog, `/sync`, cloud sync push, pull and delete, feedback). `GET episodes/match` serves only the comparison list for a Podcast Index show's feed-only extras.
- `BoxLoreApiV2`: the `/v2` service for boxlore's own episode IDs (shows and feed addresses, episodes, registration, search, discovery, Home's section, server cards, briefings). Paths are relative and carry no app key; discovery routes answer in the v1 shapes, `getHomeSection` answers `HomeSectionResponse` (its rows carry v1 feeds) and `getCards` the raw document; a 304 is not a successful response.
- `WatchAccountApi`: signing boxlore on a watch in to the account through a signed-in phone, signing a TV in with a code a signed-in phone approves, and their own cloud sync push and pull.
- `SupportApi`: the support conversation routes used by [`:core:support`](../support/README.md); nothing it returns enters the HTTP cache.
- `NetworkModule.createCachedClient(context)`: the one shared OkHttp client with the HTTP cache. Build every service on it (`createBoxLoreApi`, `createBoxLoreApiV2`, `createWatchAccountApi`, `createSupportApi`); two caches must never share a directory, so there is no context-based shortcut.
- `NetworkModule.createSessionExchangeClient()`: the plain client for session exchanges (no session interceptor, no authenticator, no cache).
- `NetworkModule.appVersion`, `appChannel` and `clientIdentity` are sent as `X-App-Version`, `X-App-Channel` and `X-App-Client`, each when its value is set, on every request through the cached client. The session exchange client adds none: `OkHttpSessionExchanger` and `OkHttpPairedSessionTrader` send the same headers from the providers their callers pass, so every caller must pass them. `sessionManager`, `authenticator` and `accountToken` are set by the app at startup.
- `ClientIdentity`: the `X-App-Client` value, `[form=…;]build=…;caps=…` (device form, absent until the phone app has measured its display; the release number the phone, TV and watch share; feature level).
- `NetworkModule.appUpdateSignal` (`AppUpdateSignal`): the server's latest update ask in this process (`AppUpdateAsk`: none, soft with an optional date, or required), read from the `X-App-Update` header (`soft` or `required`, optionally `;until=YYYY-MM-DD`) and from a 426 `app_update_required` on any answer through these clients. It fails open: it starts at none in every launch, a successful answer without the header clears it, and cached or on-device answers, error answers without the header and unreadable values change nothing.
- Debug logging redacts every credential, App Check, session and proof header, and a watch's or TV's renewed account token; release builds log nothing.
- `StreamingJsonConverterFactory`: decodes responses straight from the body stream, without buffering a whole string, and ignores unknown fields on every route.
- A null in a non-nullable field with a default takes the default (nullable fields keep the null), except on `@StrictJson` routes (every cloud sync route must carry it), which fail instead.
- `EnglishOffInterceptor` (first on the API client): adds `englishOff` to requests whose `languages` leave English out; every other request passes through unchanged.
- `FirebaseAuthAuthenticator`: refreshes the Firebase ID token on a 401 from the API base URL's origin only, one refresh at a time (`Mutex`), using `AuthRepository` from [`:core:auth`](../auth/README.md). It ignores other hosts' 401s and 401s carrying `ApiErrorCodes.SHIELD_CODES`, which belong to the session layer.
- `AccountTokenInterceptor`: adds the signed-in account's ID token to support requests.

### API sessions and request proofs (`session/`)

- `ApiSessionManager`: owns this install's API session (obtaining it, attaching it to requests and keeping it valid). The bundled app key is never sent. Built with a `PairedSessionTrader` (a watch or TV), it sends only the pairing routes (`PAIRING_ROUTES`) until signed in, then a paired session traded for the device's account token; the device reports sign-in and sign-out with `onPairedAccountChanged`. On a phone, `checkNow` runs the quick check (Turnstile) when the listener starts it from a screen, even after a Skip.
- `ApiSessionInterceptor`: the OkHttp side of the session; it removes the bundled app key from every request.
- `ApiSessionPorts.kt`: the ports for attestation tokens, the device key (`DeviceKeySigner`), storage (`ApiSessionStore`), the exchange (`SessionExchanger`), a watch's or TV's account and trade (`PairedSessionAccount`, `PairedSessionTrader`) and outcomes (`ApiSessionListener`, which the app forwards to [`:core:analytics`](../analytics/README.md)).
- `OkHttpSessionExchanger`, `OkHttpPairedSessionTrader`, `AndroidKeystoreDeviceKey` (non-exportable Keystore key) and `DataStoreApiSessionStore`: the production adapters for those ports.
- `ApiErrorCodes`: reads the API's error codes; callers branch on its constants instead of string literals. `needsCheck` marks a read refused until the phone passes the quick check, so its screen can offer `checkNow` instead of showing nothing. `asksForUpdate` reads a 426 `app_update_required`, which is never a sign-out, a refused session or a missing show, episode or address.
- `RequestProofSigner` and `RequestProofInterceptor`: prove that support requests for an install's private data come from that install.

### `/v2` models (`model/V2Models.kt`)

- `V2EpisodeIds`: the range checks for recipe IDs, show IDs and lookup IDs, and strict `parseShowId` (`rss:` shows return null). Check before calling: the routes refuse IDs outside these ranges permanently, so never retry them.
- `V2EpisodesPaging.isValid` mirrors the `/v2/episodes` bounds.
- `EpisodeItem.v2Identity()`: recipe ID, show ID, catalog key and served ID from a `/v2` episode, or null; use it only on `/v2` answers.
- `V2FeedAddress` (on `V2PodcastResponse`, `V2ShowAddress`, `V2FeedReportResponse` and `V2EpisodeReply.NeedsFeed`): `readTarget(showId)` returns `V2FeedReadTarget.Direct(url)` or `ViaApi(showId)`. A proxied show is read only with `getFeed`; its transport URL is never fetched by the RSS client or saved as an address.
- `V2EpisodeReply`: `getEpisode` decodes a 200 into `Found` or `NeedsFeed` (read the feed and match by recipe ID); a 404 is an error response.
- `getFeed` streams the document with `Cache-Control: no-store` and an optional `If-None-Match`; a 304 is not a successful Retrofit response, so callers check `code()`.
- Request models validate on construction: `V2ShowsFeedsRequest`, `V2FeedReportRequest` (a `V2FeedReportStatus` value) and `V2EpisodeRegisterRequest`.
- `V2BriefingRoute.url(...)` builds briefing resource links.
- `V2BootstrapRequest` carries the current recommendation body (`RecommendationsV2Request`), because `/v2` reads seeds and exclusions as recipe IDs.

### Other DTOs (`model/`)

- `RecommendationsV2Request.contractVersion` has no default; pass `RecommendationsV2Request.CONTRACT_VERSION` on every recommendations request, v1 and `/v2`.
- `BootstrapRequest.include` lists the reply parts the app uses (`INCLUDE_*`); null means every part.
- Cloud sync (`UserSyncModels.kt`): `SyncPushRequest`, `SyncPullRequest` and their responses, with optional episode identity (`recipeId`, `catalogKey`, rich queue removals), listening days and history rows' completion kind (`isManualCompletion`, `isBulkCompletion`; null means the server doesn't store it). `SyncEpisodeIdentityFields` treats out-of-range values as unknown. Semantics: [listening and cloud sync](../catalog/README.md#cloud-sync).
- Onboarding (`OnboardingModels.kt`): opt-in fields (`responseFormat` for `GuidedOnboardingTurn` answers, `features`, `languages`, `recommendationFormat`, `probeReactions`) are omitted when null, so older request shapes are unchanged. `OnboardingProbeCard.toPodcast()` maps a show-deck card.
- `SupportModels.kt`, `SyncModels.kt`, `PodcastIndexModels.kt`, `CuratedCuriosityModels.kt` and `ITunesResponse.kt` hold the remaining wire models.

## Internal structure

```text
src/main/java/cx/aswin/boxlore/core/network/
  BoxLoreApi.kt                  # v1 routes
  BoxLoreApiV2.kt                # /v2 routes, V2BriefingRoute
  WatchAccountApi.kt             # watch and TV sign-in, and their cloud sync
  SupportApi.kt                  # support conversation routes
  NetworkModule.kt               # clients, cache, service factories
  ClientIdentity.kt              # X-App-Client value
  AppUpdateSignal.kt             # X-App-Update and 426 update asks
  EnglishOffInterceptor.kt
  AccountTokenInterceptor.kt
  FirebaseAuthAuthenticator.kt
  StreamingJsonConverterFactory.kt
  model/
    V2Models.kt                  # /v2 models and range checks
    UserSyncModels.kt            # cloud sync push and pull
    SyncModels.kt                # recommendations, bootstrap, /sync
    OnboardingModels.kt
    SupportModels.kt
    PodcastIndexModels.kt
    CuratedCuriosityModels.kt
    ITunesResponse.kt
  session/
    ApiSessionManager.kt         # owns the install's session
    ApiSessionBook.kt            # the manager's in-memory state
    ApiSessionScheduler.kt       # background session upkeep
    ApiSessionSignIn.kt          # one sign-in: App Check, then Turnstile
    ApiSessionStepUp.kt          # Turnstile when a route asks for it
    ApiSessionCheckGate.kt       # one Turnstile check at a time, and the listener's Skip
    ApiSessionPairing.kt         # a watch's or TV's paired session
    ApiSessionPolicy.kt          # pure session rules
    ApiSessionInterceptor.kt
    ApiSessionToken.kt           # reads session claims
    ApiSessionPorts.kt
    ApiErrorCodes.kt
    OkHttpSessionExchanger.kt
    OkHttpPairedSessionTrader.kt
    AndroidKeystoreDeviceKey.kt
    DataStoreApiSessionStore.kt
    RequestProofSigner.kt
    RequestProofInterceptor.kt
```

## Dependencies

- `implementation`: `:core:model`, `:core:auth`.
- Libraries: Retrofit, OkHttp and its logging interceptor, kotlinx-serialization-json, Gson, coroutines, AndroidX annotation and DataStore Preferences (the session store).
- Forbidden: catalog, database, playback, downloads, designsystem or feature modules; no Firebase SDK.

## Threading / lifecycle

- Retrofit services are `suspend` and called from repository IO paths; OkHttp runs on its own dispatcher threads, at most 16 requests per host (`NetworkModule.MAX_REQUESTS_PER_HOST`), so a few held by a step-up don't stall the rest.
- Clients are process-scoped. `PodcastRepository` builds both API versions and the support service on the one cached client.
- `ApiSessionManager` runs on the application scope it is given. The interceptor calls it on OkHttp threads and may block a request while a session is obtained: briefly, or until a Turnstile check on screen ends (bounded by `ApiSessionTiming.stepUpTimeoutMs`; a request that starts or joins a route step-up, `stepUpRequestWaitMs`).
- Session persistence is asynchronous and serialized; `ApiSessionListener` callbacks arrive off the main thread.

## Persistence & identity

Never rename these:

- DataStore file `boxlore_api_session` (`DataStoreApiSessionStore.FILE_NAME`) and its keys; the app's backup rules exclude it because it is bound to this phone's Keystore key.
- Keystore alias `boxlore_api_session_device_key` (`AndroidKeystoreDeviceKey.DEFAULT_ALIAS`). Renaming either signs every install out of its session.
- The install ID inside the session store is random and separate from the analytics and sync device IDs.
- Recipe IDs, show IDs and legacy episode IDs on the wire follow [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md); negative `rss:` IDs are never sent.
- Header `X-App-Client`, its keys `form`, `build`, `caps` and forms `phone`, `tablet`, `tv`, `watch`; `caps` is counted per app (phone and tablet, TV, watch; no form means the phone) and only ever rises.
- Response header `X-App-Update`, its values `soft` and `required` and parameter `until`; status 426 with error `app_update_required`.
- No other user data is stored here. Base URL, app version, attestation tokens and device identifiers come from app wiring at runtime.

## Testing notes

Tests live in `core/network/src/test` (JUnit 5, MockWebServer, virtual time); recorded answers are in `src/test/resources/fixtures`. Treat a path or payload change as a contract change and cover it here.

| Area | Test classes |
| :--- | :--- |
| v1 routes | `BoxLoreApiContractTest` |
| `/v2` routes and models | `BoxLoreApiV2ContractTest`, `model/V2ModelsTest` |
| Cloud sync payloads | `BoxLoreApiSyncContractTest` |
| Onboarding payloads | `OnboardingGuidedContractTest` |
| Interceptors, converter | `EnglishOffInterceptorTest`, `StreamingJsonConverterFactoryTest` |
| Token refresh, auth types | `FirebaseAuthAuthenticatorTest`, `AuthExceptionsTest` |
| Sessions and proofs | `session/ApiSessionInterceptorTest`, `ApiSessionSchedulerTest`, `ApiSessionPolicyTest`, `OkHttpSessionExchangerTest`, `RequestProofTest`, `PairedSessionTest` |
| Turnstile checks taking turns, a Skip, waits for a check on screen | `session/ApiSessionCheckTurnsTest`, `ApiSessionCheckGateTest` |
| Lending a watch or TV the sign-in: step up first, never from a limited session | `session/ApiSessionLendingTest` |
| Client limits and headers, redacted debug logs | `NetworkModuleTest` |
| Update asks: header, 426, what never changes them | `AppUpdateSignalTest` |

```bash
./gradlew :core:network:testDebugUnitTest
```

## CI relevance

- `unit-tests.yml` runs these tests and merges their Kover coverage.
- DTO compile failures block catalog, support and the feature modules that map API responses.
- Release keeps both Retrofit services and their JSON DTOs; `release-contracts.yml` verifies every API method and serializer in the optimized build, which JVM tests cannot prove.

## See also

- [`ARCHITECTURE.md`](../../ARCHITECTURE.md)
- [`docs/EPISODE_IDS.md`](../../docs/EPISODE_IDS.md)
- [`docs/TESTING.md`](../../docs/TESTING.md)
- [`:core:catalog` README](../catalog/README.md)
- [`:core:rss` README](../rss/README.md)
- [`:core:support` README](../support/README.md)
- [`:core:auth` README](../auth/README.md)
