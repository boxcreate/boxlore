# Testing

How Boxlore is tested: layers, commands, coverage floors, architecture gates, and the coverage checklist.

## Status legend

| Status | Meaning |
| :--- | :--- |
| **Done** | Present and exercised at the bar |
| **WIP** | Exists but below the bar |
| **Yet to start** | Not implemented yet |
| **Excluded** | Irreducible exclusion with an alternate coverage layer |

## Goal

Automated coverage focused on **hermetic JVM** for product logic (queue fill, ranking, catalog, prefs, feature `logic/`). High Kover floors fail CI on drop. Architecture guards fail the unit PR job on graph drift.

**Strategy:** constructors, domain ports, shared fakes in `:core:testing`, assemblers, Turbine. No MockK/Hilt. No Application-backed Home/Info suites. Media3 service / `PlaybackRepository` stay out of the line gate; covered by policy unit tests. Maestro YAML is validated nightly; the existing optional Cloud job runs only when its credentials are configured and is not a PR gate.

## Layers

| Layer | Command / location | Catches | Status |
| :--- | :--- | :--- | :--- |
| JVM unit | `./gradlew testDebugUnitTest` | Logic / state bugs | WIP |
| Architecture-as-code | `:core:testing` Konsist / scripts | Feature isolation, graph, allowlists, new-code tests | Done |
| Static analysis | `./gradlew detekt` | Style / quality beyond baselines | Done |
| Android lint | `./gradlew lintDebug` | Manifest / resource / API lint | Done |
| Coverage (Kover) | `./gradlew :koverVerifyMerged` | Merged floor (ratchet toward 80%) | WIP |
| Screenshots | `screenshots/baselines/` + optional Roborazzi (local) | Visual regressions | Optional |
| Maestro | `maestro/` flows on a device | Installed-app smoke checks | Optional, local only |

Architecture boundaries: [`ARCHITECTURE.md`](../ARCHITECTURE.md).

## Choose checks for a change

Run commands from the repository root. Start with the affected behavior and broaden to shared consumers when a change crosses module boundaries. See [local setup](../CONTRIBUTING.md#local-development--personal-use) for tool and configuration requirements.

| Change | Checks |
| :--- | :--- |
| Android logic or state | Add or extend JVM regression coverage; run `./gradlew :<module>:testDebugUnitTest` for affected modules (for example, `:core:playback:testDebugUnitTest`), then `./gradlew testDebugUnitTest --continue` for shared behavior |
| Module boundaries, dependencies, or composition | Run both `scripts/ci/check-feature-no-boxlore-database.sh` and `scripts/ci/check-feature-no-posthog.sh` with Bash; run `./gradlew :core:testing:testDebugUnitTest :app:dependencyGuard :core:catalog:dependencyGuard :core:playback:dependencyGuard` |
| Kotlin, Android resources, or manifests | Run `./gradlew detekt ktlintCheck lintDebug`; include affected JVM tests for changed behavior |
| Listener text, string resources or translations | Run `./gradlew :core:testing:testDebugUnitTest` (translation, brand and hard-coded text guards); rules and the baseline in [`docs/i18n/TRANSLATING.md`](i18n/TRANSLATING.md) |
| App UI or runtime behavior | Build/install with `./gradlew installDebug` on an available device; verify the affected screen and action; use optional local Roborazzi when appropriate |
| Catalog sync logic | Run `npm ci --prefix scripts` once, then `npm run test:sync --prefix scripts`; deployment is a separate operation requiring the internal runbook |
| New-episode notification checker | Run `npm ci --prefix scripts` once, then `npm run test:check-new-episodes --prefix scripts` |
| Tracked-feed repair | Run `npm ci --prefix scripts` once, then `node --test scripts/backfill-tracked-podcast-feeds-lib.test.js` |
| Changelog or release tooling | Run `python3 -m unittest discover -s .github/scripts -p 'test_*.py' -v` |
| Documentation only | Review local links and instruction destinations; run `git diff --check` |

Before pushing, `scripts/check-changed.sh` runs the checks for what the branch changed: the changed modules' tests, lint and ktlint, detekt, and the repository-wide guards in `:core:testing` and `:core:analytics`. Add `--users` when shared code changed, to run the tests of the modules that use it directly too; `--help` lists the options. CI still runs everything.

For Android code changes, CI runs the same gate as `./gradlew detekt testDebugUnitTest :koverVerifyMerged :app:dependencyGuard :core:catalog:dependencyGuard :core:playback:dependencyGuard :app:compileUpdateTestKotlin lintDebug --continue`, split into parallel jobs (`.github/workflows/unit-tests.yml`):

- **Static checks:** detekt, the dependency guards, the architecture shell guards, the release-tooling script tests, and the update test build's own Kotlin.
- **Unit tests:** the modules in groups of similar run time, listed in `TEST_GROUPS`. The `rest` group tests every module that isn't listed, new ones included.
- **Coverage:** asks Gradle for every module's tests and the merged Kover floor. The groups pass their results on through the build cache (`.github/actions/build-cache-share`), so nothing is tested twice, a module's code covered by another module's tests still counts, and a module no group tested is tested here.
- **Lint:** `lintDebug` for every module in one job. Linting a module needs the analysis of every module it uses, so separate lint jobs would repeat each other's work.

`testDebugUnitTest` passes only when all of them pass. All jobs read one Gradle cache. A last job on `master` saves it from the other jobs' results, so a run in progress on `master` is never cancelled. A test's cached result is reused only while everything it reads is unchanged: a test that reads files outside its own module needs them listed in `filesTestsReadElsewhere` in the root [`build.gradle.kts`](../build.gradle.kts). Robolectric's Android runtimes come from the same Maven Central mirror as the build's dependencies, and `master` caches them. `ktlintCheck` is a local check; it is not part of the current PR workflow.

For release-notes and announcement changes, the Python suite covers the notes list's rules, the PR check (developer copy, impact label, list edited or covered), README rendering, release preparation (archive, fresh list, PRs missing from CHANGELOG, no file changed when the list is empty), the announcement drawn from the released notes, update-feed trimming to the app's limits, UTF-8 payload limits, provider dry-run flags and test-mode audience rejection with a fake sender. **Release copy** checks the PR's body, labels and changed files without an Android build. See [release notes and announcements](../scripts/README.md#release-notes-and-announcements) before testing live notifications. These are offline checks; APK installation and actual notification receipt require separate device acceptance.

Report which checks completed and distinguish automated coverage from manual checks or paths that still need verification. Script tests exercise local logic; they do not verify a production deployment.

For updater work, run `./gradlew :app:testDebugUnitTest --tests 'cx.aswin.boxlore.updates.*'` for offline/fake HTTP fixtures. These tests never publish releases, deliver FCM or install APKs. The optimized preflight builds the direct APK and `bundlePlayRelease`, checks each variant's R8 contracts, and rejects installer code/permission in Play. A real new-version installation still needs device acceptance with a separately approved staged APK; do not create a production release or alert for testing. On-device acceptance: Settings → Check for updates → inspect available/current/error state; for an approved available candidate, Download update → verify progress → Install update → confirm Android installation. Repeat interruption, permission return and cancellation, checking that listening data survives.

## Isolated update and announcement testing

No production release or shared production alert is needed. Use a dedicated test phone where possible. updateTest keeps the normal package/signature: installation preserves listening data, but installing a higher-code test candidate can prevent returning to an older production APK without a downgrade. Plan the exit build before testing installation; never uninstall merely to bypass this.

```sh
./gradlew :app:assembleUpdateTest
cp app/build/outputs/apk/updateTest/app-updateTest.apk /tmp/boxlore-test-current.apk
./gradlew :app:assembleUpdateTest -PboxloreUpdateTestVersionCode=<current-code-plus-one>
cp app/build/outputs/apk/updateTest/app-updateTest.apk /tmp/boxlore-test-next.apk
adb install -r /tmp/boxlore-test-current.apk
adb reverse tcp:8765 tcp:8765
python3 .github/scripts/serve_update_test.py --apk /tmp/boxlore-test-next.apk --version-code <current-code-plus-one>
```

Install the current test APK, open boxlore, then Settings → Check for updates. The available icon appears only after a valid newer compatible result. Open it, download, pause/resume, and install. When Android opens Allow from this source, enable it yourself, return to boxlore, and tap Install update again. The screen and verified file remain; returning never auto-installs. Cancel Android installation and check that Install remains available. Process restart re-verifies the existing file; removing its cache file returns to Download without a new automatic transfer.

Restart the local server with `--state unavailable`, `--state incompatible`, or `--state corrupt` to test failures. Use Settings' manual check to bypass intervals. A manifest at the installed code should hide the icon. Integrity/signature/package/version checks must reject invalid candidates. The shipping app rejects testOnly/loopback manifests; Play bundles exclude the direct installer and install permission.

For a long release-note test, add `--notes-file /tmp/boxlore-test-notes.txt` with UTF-8 sample text. The fixture rejects notes beyond the app's 24,000 UTF-16 character or 64 KiB response bounds. Scroll the notes to the end and confirm the close control and download/install footer remain visible. The `/notes` link shows the same sample text. This does not publish release notes or send an alert.

For local visual review, take `announcement-preview.json` from the `announcement-preview` artifact of a preview run or of the release run (`gh run download <run-id> -n announcement-preview -D /tmp`), then run:

```sh
python3 .github/scripts/preview_announcement_on_device.py --preview /tmp/announcement-preview.json --serial <device>
```

This uses an ADB-only receiver present in updateTest and no FCM. The receiver routes the payload as a delivered message is routed, so it previews what a phone would show: a message's card whatever its type, a poll's sheet (with or without a line under its question), a delivery-list message as the ordinary message its phones show whoever is on the list, and nothing for a type the build ignores (close the previous preview first, since an ignored payload leaves it showing). The preview clears version eligibility locally so current devices can show its layout; delivery filtering is tested separately. Open the app and check Compact/Full screen, large text, light/dark, RTL, long titles, imagery and scrollable body. Release actions: Download update starts the native updater, View on GitHub keeps the message available on return, Not now sets it aside until the next session, and the close icon (or Got it on tips and important notes) clears it. Permission/settings round-trips retain the updater.

For a real transport test, run `gh workflow run send-notification.yml` with `-f test_mode=true -f target=test_users` and the message fields. First validate without delivery by adding `-f dry_run=true`. Then send one real test message in two steps: run it without `dry_run` (or with `-f dry_run=false`) and with `-f preview_only=true`, read `approval_digest` from its `announcement-preview` artifact, and run it again with the same `test_mode`, `target` and message fields plus `-f preview_only=false` and `-f approval_digest=<digest>`. Production builds neither subscribe to this audience nor accept test-only payloads. Test Ordinary alert versus Release, both presentations, installed-version suppression, explicit Play override and normal episode notification independence. Do not select all_users/prod_users for an isolated test.

Run the Python suite (`python3 -m unittest discover -s .github/scripts -p 'test_*.py'`) for approval, payload bounds, audience restrictions and preview action semantics. Announcements render natively; verify preview style against phone screenshots. The optimized artifact gate rejects the isolated receiver/marker in shipping outputs. Report local/device/provider verification separately.

## Stack

- JUnit 5 (+ Vintage where leftovers remain)
- Turbine, MockWebServer, Robolectric
- Konsist (architecture guards in `:core:testing`)
- Shared fixtures / fakes: `:core:testing` (`TestFixtures`, `MainDispatcherExtension`, `core.testing.fakes.*`)
- No MockK / Hilt
- Optional Roborazzi JVM screenshot goldens (not CI-gated)

## Coverage bars

| Layer | Bar | CI fail |
| :--- | :--- | :--- |
| JVM | Every public behavior-owning type has a suite (happy/empty/error/branches) or an irreducible exclusion | `testDebugUnitTest` |
| ViewModels | Behaviors via hermetic `logic/` + Settings Turbine; AndroidViewModels allowlisted when logic suites exist | unit job |
| Screenshots | Immutable phone screen matrix and Settings dialogs (local record/verify) | Manual / local only |
| Maestro | Flows run on a device when needed | Manual / local only |
| Kover merged | **≥ 80%** end state (ratchet **40 → 45 → 55 → 70 → 80**) | `:koverVerifyMerged` |
| Kover per-module | **≥ 70%** on logic-heavy modules (ratchet as suites land) | module verify |
| Architecture | ARCHITECTURE.md boundaries | scripts + `ArchitectureGuardTest` + dependencyGuard |
| New code | `*ViewModel` / `*Repository` need matching `*Test.kt` (allowlists for stubs / Media3 / hard AndroidViewModels) | `ArchitectureGuardTest` |
| `ModuleReadmeBudgetTest` | Module READMEs stay under 2,000 words with no dates, plan labels or text after "See also"; older READMEs may only shrink (`core/testing/src/test/resources/module-readme-budget.txt`) |

### Current Kover floor

| Target | Status |
| :--- | :--- |
| Merged floor ≥ **45%** on full gated set | Done (enforced by `:koverVerifyMerged`) |
| Measured merged line coverage | **≈ 47.9%** (13,358 / 27,869 lines) |
| Per-module ≥ 70% on logic modules | Yet to start |
| Merged floor ≥ 55% / 70% / **80%** | Yet to start (next ratchets) |

The CI floor is locked at **45** (never lower). Reaching **55+** requires more hermetic suites on remaining pure helpers. Media3-bound types (`PlaybackRepository`, queue/telemetry coordinators, `DownloadRepository`, `SmartDownloadManager`) stay on alternate layers (policy tests, `logic/` packages).

`:app` Compose nav / FCM / survey chrome is excluded from the line gate; see root [`build.gradle.kts`](../build.gradle.kts) `kover { }`.

Gated modules: `:core:catalog`, `:core:domain`, `:core:analytics`, `:core:rss`, `:core:downloads`, `:core:playback`, `:core:ranking`, `:core:prefs`, `:core:network`, `:core:database`, `:core:model`, `:feature:home`, `:feature:info`, `:feature:explore`, `:feature:library`, `:feature:onboarding`, `:feature:briefing`, `:feature:player`, `:app`.

```bash
./gradlew testDebugUnitTest
./gradlew :core:testing:testDebugUnitTest
./gradlew :koverVerifyMerged
./gradlew :koverHtmlReportMerged
./gradlew :koverXmlReportMerged
```

Reports: `build/reports/kover/`.

### Irreducible exclusions (line gate only)

| Exclusion | Alternate coverage |
| :--- | :--- |
| `PlaybackRepository` + `core.playback.service.*` / Auto | Policy unit tests |
| `@Composable` / `@Preview` | Manual (+ optional local Roborazzi) |
| `:app` `navigation.*` / `ui.*` / `fcm.*` / `surveys.*` | Manual / optional local Maestro |
| PostHog / Firebase SDK internals | Not our code; features must not import PostHog |
| Generated `R` / `BuildConfig` / databinding | Generated |

## Architecture CI (fail on deviate)

`unit-tests.yml` (PR / dispatch) fails when architecture drifts:

| Guard | What it enforces |
| :--- | :--- |
| `ArchitectureGuardTest` | No feature→feature Gradle deps or imports; catalog↛designsystem; catalog↛playback; catalog must not `api` analytics/ranking; module READMEs; `getInstance` allowlist; package=module (+ `core.data` stubs); no Hilt/Koin/Dagger/MockK; new `*ViewModel`/`*Repository` need matching `*Test.kt` |
| `GlossaryCoverageGuardTest` | `event_glossary.csv` ↔ `AnalyticsGlossary` allowlist; every event has `glossary_emission_coverage.csv` mode (`emission` / `sdk_backed` / `person_props_only`); no dual open/install volume |
| `GlossaryRecipeIdTest` (`:core:analytics`) | Events carrying `episode_id` in `event_glossary.csv` ↔ `AnalyticsGlossary.EPISODE_ID_EVENTS`; each declares `recipe_id:string:N` in the CSV and optional `recipe_id:string` in `ANALYTICS_EVENT_GLOSSARY.md`; `home_surface_impression` declares `recipe_ids:list:N` |
| `AnalyticsPolicyTest` (`:core:analytics`) | Event levels: defaults, sampling by bucket, the `analytics-policy-v1` payload (base, per version, bad input), the remembered switch, `AnalyticsEmit` dropping off events, `AnalyticsBeforeSend` tagging every event and dropping SDK events that are off |
| `AnalyticsBudgetTest` (`:core:analytics`) | Every `event_glossary.csv` row has a `level` matching `AnalyticsPolicy.DEFAULT_LEVELS` and a `monthly_per_install` estimate; estimated monthly events per active install stay within the budget |
| `GlossaryAllEventsEmissionTest` (`:core:analytics`) | Every `emission:` inventory row captures via façade; lifecycle helpers never emit `app_open` / `app_background` / `install_attributed` |
| `scripts/ci/check-feature-no-posthog.sh` | Features never import/capture via PostHog |
| `scripts/ci/check-feature-no-boxlore-database.sh` | Home/Info VMs/assemblers do not take `BoxLoreDatabase` |
| `dependencyGuard` | Locked dependency lists for `:app`, `:core:catalog`, `:core:playback` |

```bash
bash scripts/ci/check-feature-no-boxlore-database.sh
bash scripts/ci/check-feature-no-posthog.sh
./gradlew :core:testing:testDebugUnitTest
./gradlew :app:dependencyGuard :core:catalog:dependencyGuard :core:playback:dependencyGuard
```

## Static analysis

```bash
./gradlew detekt
./gradlew ktlintCheck
./gradlew lintDebug
```

Detekt: `config/detekt/{detekt.yml,baseline.xml}`.  
ktlint: per-project baselines under `config/ktlint/`.
Use the root `detekt` task; individual modules do not all define one. These commands do not rewrite source files.

## Module × layer checklist

| Module | JVM | VM / logic | Notes |
| :--- | :--- | :--- | :--- |
| `:core:ranking` | Done | n/a | Repos, scorer, runtime controls |
| `:core:catalog` | WIP | n/a | Ports/consent/content Done; backup WIP |
| `:core:playback` | WIP | n/a | Queue/mixtape/policy Done; service excluded |
| `:core:downloads` | WIP | n/a | Candidate logic Done; Media3 manager Excluded |
| `:core:prefs` | Done | n/a | DataStore + migrator |
| `:core:database` | Done | n/a | In-memory DAOs |
| `:core:rss` | Done | n/a | Feed fixtures + helpers; catalog refreshes through in-memory Room (Robolectric) |
| `:core:analytics` | Done | n/a | Tracks + glossary + facade |
| `:core:network` | Done | n/a | MockWebServer contracts |
| `:core:domain` | Done | n/a | Port contracts |
| `:core:model` | Done | n/a | Behavior helpers |
| `:feature:home` | Done | Done | Settings Turbine + logic (+ optional Roborazzi goldens) |
| `:feature:info` | Done | Done | Port/logic suites |
| `:feature:explore` | Done | Done | Logic + Learn store |
| `:feature:library` | Done | Done | Sort/filter + download models |
| `:feature:onboarding` | Done | Done | Logic suites |
| `:feature:briefing` | Done | Done | Story text helpers |
| `:feature:player` | Done | n/a | v2 logic JVM |
| `:app` | WIP | n/a | Worker/push allowlists |

Application-backed Home/Info suites are **not** pursued; hermetic `logic/` + assembler/port suites replace them.

## Maestro

| Target | Status |
| :--- | :--- |
| Flow YAML under `maestro/` | Done |
| Device runs | Optional, local only; no CI workflow |

See [`maestro/README.md`](../maestro/README.md).

## Screenshots

The phone regression matrix is a local tool excluded from ordinary unit-test and CI runs. It captures Home (loaded/loading), Explore, Lore, Library, podcast/episode info, Standard full player, mini player over Home, Echo and Settings at 360×800, 412×915 and 800×360dp in light/dark (66 PNGs). The phone fixtures compose each screen, and for the shell captures a static navigation bar and `MiniPlayerV2`, directly. They do not run `BoxLoreAppRoot`, `TabletAppShell`, `RetainedPlayerPresentation` or `PlayerSheetScaffold`, so phone shell wiring, player-sheet expansion and retained player state are covered by JVM tests, not by these images. Run with JDK 17 and the normal Gradle home:

```bash
GRADLE_USER_HOME="$HOME/.gradle" ./gradlew :app:testDebugUnitTest :feature:explore:testDebugUnitTest :feature:info:testDebugUnitTest :feature:player:testDebugUnitTest :feature:onboarding:testDebugUnitTest :feature:settings:testDebugUnitTest -PphoneGoldens=verify --tests '*PhoneGoldenTest'
```

The first baseline capture uses `-PphoneGoldens=record` with the same command. Recording refuses to overwrite any existing phone golden. Never refresh phone goldens to accept an adaptive-layout change. Verification compares exact dimensions and ARGB pixels without tolerance; current renders are written to `build/reports/phone-goldens/actual/`. All phases must pass this check. See [capture details](screenshots/README.md) for fixtures, limitations and the separate Settings dialog commands.

The same command with `-PtabletCaptures=before` or `-PtabletCaptures=after` in place of `-PphoneGoldens=verify` writes review captures to `build/reports/tablet-captures/{before,after}/`. The tablet matrix covers 600×960, 840×1280, 1280×800, 1600×1000 and 673×841 flat/tabletop, in light/dark (132 images per pass). Before selects the preserved legacy presentation; after provides the actual adaptive model. Standalone non-player feature fixtures select the shell's contiguous fold-safe viewport; the player fixture keeps its separate art/control placement. Phone fixtures retain their original direct composition. These are JVM renders with synthetic hinges, not device posture validation. Use `--max-workers=2` to limit local resource use.

`-PtabletCaptures=audit` writes adaptive review captures to `build/reports/tablet-captures/audit/`. The default matrix is light (a suite can add dark sizes of its own): phones (412×915, 915×412), a phone split-screen half (412×450), the Galaxy Z Fold 8 cover (443×649, 475×695), 599×479 and 600×480 either side of the tablet gate, 540×860, 600×960, 750×832 flat and upright-book, 800×1280, 841×701, 932×650 flat, tabletop and book, 1280×800 and 1600×1000, plus long text: 130% text at 475×695, 412×915 at 130% in German, and German and en-XA at 475×695 (and German at 932×650). Library modules' debug unit tests have the en-XA and ar-XB pseudo-locales, so feature captures show pseudo text. The `insets` sizes (915×412 and 695×475 with 3-button navigation at the end, a camera cutout at the start and a status bar) and 932×650 `tabletop-insets` (status bar), and the opt-in `bars` sizes (412×915, 360×800, 443×649 and 475×695 with a status and a gesture bar, `PhoneGoldenConfiguration.PHONE_BARS_CONFIGURATIONS`), send fake system insets to the window and tint every inset area 30% red in the picture, so content under a bar or cutout shows. `-PauditSizes=412x915,915x412-insets` keeps only the named sizes (the capture name without `light`); a size outside the matrix, such as `360x800`, is captured in light. `PhoneGoldenRule.captureSequence` writes numbered frames of a motion (`screen-fNN-size.png`), with an optional reduced-motion pass. Shared-component and shell fixtures live in `*AuditCaptureTest` classes, which skip themselves outside audit runs; add `--tests '*AuditCaptureTest'` to capture them (`:core:designsystem`, `:app` and `:feature:onboarding`). Audit captures are review images only and never replace phone goldens.

| Target | Status |
| :--- | :--- |
| Reserved `screenshots/baselines/` | Done |
| Checked-in PNG goldens (Add RSS, Reset analytics, Downloads) | Done |
| Roborazzi CI gate | Removed (local optional only) |

See [`docs/screenshots/README.md`](screenshots/README.md).

## CI

| Workflow | Runs | When | Status |
| :--- | :--- | :--- | :--- |
| `unit-tests.yml` | Architecture + detekt + unit + Kover + lint + Dependency Guard + Python release tests | PR / master push / dispatch | Done |
| `release-copy.yml` | Developer copy, exactly one impact label, and the listener notes list | PR, including body / label edits | Configured |
| `gitleaks.yml` | Secret scan | PR / push to master | Done |

**Gitleaks allowlist:** `.gitleaks.toml` allows only the `lastRssKey` lines in `scripts/data/episode-tracker.json`. They hold public RSS item GUIDs written by the episode tracker bot. Without it, the local `gitleaks protect --staged` hook flags them whenever master is merged into a branch.

**Merge gate:** master uses a branch ruleset with no merge queue. The required check is **`testDebugUnitTest`**, and the ruleset requires every review conversation to be resolved before merging (GitHub's conversation resolution, which covers CodeRabbit's threads, outdated ones included). SonarCloud, CodeRabbit, and Gitleaks also run on PRs. Fix all Sonar new-code issues and address every CodeRabbit finding, marking every review thread Resolved; the bare CodeRabbit status only confirms that the review completed. The full process is in [pull requests](PULL_REQUESTS.md#merge-gate).

The unit suite cancels prior in-progress runs on each PR push. `[skip unit]` in the PR title no-ops the suite only for docs/chore changes with no logic risk, and a PR that changes only documentation (Markdown outside source sets, `docs/`, `screenshots/`, the license) skips it on its own; both still report green. Files that tests check (module READMEs, the analytics glossary, the hard-coded text baseline) count as code. **Release copy** applies the impact labels the PR body's checkboxes pick, then checks the developer copy and the listener notes against the labels as they are now, in one job. Actions → Run workflow always runs the full suite. If the review decision is `CHANGES_REQUESTED`, stop automated merging and have a maintainer handle the review or merge manually. Otherwise squash-merge after the required checks are green and review requirements are satisfied. A maintainer may explicitly authorize bypassing required status checks for a specific PR; report remaining checks and known risks first. General merge authorization does not authorize a bypass, and review requirements still apply.

Protected inputs: `app/google-services.json` is gitignored; CI writes a non-secret stub.

## Conventions

- Prefer constructor injection + fakes (`core.testing.fakes`) over `getInstance` in new tests.
- Hard ViewModels use assemblers + ports from `:core:domain` and Turbine + `MainDispatcherExtension` when constructible; otherwise exhaust `logic/` packages.
- Do not rewrite `feature/player` `v2/logic` behavior when migrating runners.
- Keep DataStore name `user_preferences`, DB filename, and `rss:` / negative IDs stable in fixtures.
- Room/Robolectric DAO tests need `unitTests.isIncludeAndroidResources = true` where required.
- Workers that need listen history use `HistoryRecommendationSource` / ports — not a second `PlaybackRepository`.

## Module README checklist

Every `app/`, `core/*/`, and `feature/*/` module keeps a folder README. Shape: [`MODULE_README_TEMPLATE.md`](MODULE_README_TEMPLATE.md). Konsist fails if an included module lacks `README.md`.

## Optimized release validation

Debug JVM tests do not run optimized DEX. `testReleaseUnitTest` also uses JVM classes before R8, so it cannot replace a release-artifact gate or device acceptance.

`release-contracts.yml` is the **Release dry run**. It runs on every release PR (a `release/v*` branch: the commit that will be released, with its new version code), so a publication failure shows up before the merge, and on demand from Actions → Release dry run → Run workflow on any branch. It builds unsigned optimized APK/AAB artifacts for the phone, Wear OS and Android TV apps and runs release lint using the same release rules and resource shrinking, a build-only Firebase stub, no production signing key, and no Crashlytics mapping upload. It does not publish a release or send notifications, and it is not a ruleset-required check. The one signed build in `changelog-on-merge.yml`, shared by publication and refresh, always runs the contract gate before publishing. Fast hermetic contract-regression tests remain in PR CI; existing unit/review merge requirements are unchanged.

The gate derives contracts from pre-R8 release class files and the merged manifest, then checks the actual APK **and** AAB DEX with the matching R8 mapping. The phone app is checked against the whole table below. The Wear OS and TV apps (`--module wear`, `--module tv`) load only the modules they ship and are checked for their manifest entry points, Retrofit APIs (Wear OS adds `WatchAccountApi`), dynamic API serializers, literal resource URIs and debug-only components; their workers, Room implementations and TypeTokens are checked when R8 keeps them, and they have no stored Gson graph, legacy aliases, widgets, onboarding resources or installer:

| Contract | Regression rejected |
| :--- | :--- |
| All concrete project workers and bundled input mergers | Renamed persisted classes; missing/private/wrong-argument constructors |
| Manifest components, startup initializers, Firebase registrars, Cast/credential providers | Missing runtime entry points or reflection constructors |
| Legacy service/provider aliases and both Room implementations | Broken upgraded-install or database initialization identities |
| Gson backup/cache/Room model graphs | Removed/renamed nested fields; erased generic field types; lost default-value constructors or enum constants |
| Concrete Gson TypeTokens | Lost generic superclass signatures |
| Every Retrofit API method (`BoxLoreApi` and `BoxLoreApiV2`, listed in `APIS`) | A removed API interface, erased generic response types or lost endpoint/parameter annotations |
| Dynamic API serializers and widget snapshot models | Lost `Companion` fields or public `serializer` methods |
| Dynamic onboarding covers, Android Auto label font and literal resource URIs | Required resource names removed from the APK resource table; named raw payloads absent or changed in APK/AAB |
| Debug-only App Check provider and test notification receiver | Development components accidentally included in release |

Gson roots are intentionally declared in `verify_release_contracts.py`; add a new reflective JSON entry point there when introducing one. Nested model/field additions, new workers, new manifest components, and new API methods are discovered from compiled release classes automatically. This compares optimization against current source; it does not detect an intentional source-level schema rename or prove SDK/network behavior. A successful build alone is never release acceptance.

```sh
./gradlew :app:assembleRelease :app:bundlePlayRelease :app:lintRelease :app:lintPlayRelease
python3 .github/scripts/verify_release_contracts.py --sdk <android-sdk> \
  --report app/build/reports/release-contracts.json \
  app/build/outputs/apk/release/app-release.apk
python3 .github/scripts/verify_release_contracts.py --sdk <android-sdk> --app-variant playRelease \
  --report app/build/reports/play-release-contracts.json \
  app/build/outputs/bundle/playRelease/app-playRelease.aab
./gradlew :wear:assembleRelease :wear:bundleRelease :tv:assembleRelease :tv:bundleRelease
for module in wear tv; do
  python3 .github/scripts/verify_release_contracts.py --sdk <android-sdk> --module "$module" \
    "$module"/build/outputs/apk/release/"$module"-release*.apk "$module/build/outputs/bundle/release/$module-release.aab"
done
python3 -m unittest discover -s .github/scripts -p 'test_*.py' -v
```

Keep the release `mapping.txt`, effective `configuration.txt`, `seeds.txt`, `usage.txt`, lint output and gate report for diagnosis. The release dry run preserves these as diagnostic artifacts; AABs also contain their mapping and signed release builds retain normal Crashlytics upload. Never upload signing keys, local properties or service configuration.

### Release-device acceptance

Install the signed release over the existing app without uninstalling or clearing data. Check:

1. Cold launch → Home: feed and artwork load; saved subscriptions remain; search/detail pages load.
2. Existing library → downloads: manual download runs. A genuine new release with auto-download enabled starts work; pending ledger entries can recover through existing foreground reconciliation. Avoid shared-topic test alerts unless explicitly authorized.
3. Settings → Account: sign-in, cloud refresh and a foreground sync complete; account reauthentication errors remain actionable.
4. Settings → backup: export/restore a controlled fixture containing subscriptions, history, folders, preferences and ranking state; old JSON keys/default values remain compatible.
5. Playback → Cast/Android Auto: providers initialize, playback controls and restored sessions work; warnings/errors remain available.
6. Installed widgets → force-stop/process restart: saved snapshots render; library/playback controls and deep links work. Onboarding covers and Auto collage labels retain their artwork/font.

Record device/runtime verification separately from optimized-artifact checks. Static checks cannot establish every vendor-ROM behavior, live SDK response, or background-delivery timing.

