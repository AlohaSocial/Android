# 12 — Conventions and quality

How the app is tested, what CI runs and gates on, and the conventions a change follows. [CONTRIBUTING.md](../CONTRIBUTING.md) is the short version; this is the long one. Written from the build, the workflows and the scripts.

## Testing layers

### Unit tests and the mock server

Every module has JVM unit tests: JUnit 5 for plain code, JUnit 4 on Robolectric where Android is needed. `./gradlew alohaUnitTests` runs them all (`Aggregates.kt` collects every module's `test` or `test*DebugUnitTest` task); `:app`'s own `testGenericDebugUnitTest` would leave every other module out.

Server behaviour comes from a recorded corpus, never from assumptions. `:core:testing` provides:

- **`MockSocialServer`**, a MockWebServer that answers from the corpus in the shape of one `MockServerConfiguration`: Nextcloud Social with and without the root rewrite rules, Nextcloud with the Nextcloud connected, Mastodon, a core-only server whose extension routes answer 404, a rate-limited server (the first read of each path answers 429), and one that sends malformed entities. Absolute addresses in bodies and headers are rewritten to the mock's origin, every request is recorded, and a test can pin a fixture or a status to a route.
- **The fixture corpus** in `core/testing/src/main/resources/fixtures/`: `nextcloud-social-0.26.97/` (captured from the dev instance; `api/`, `plain/` and `root/` for the two address shapes, `errors/` and `writes/`) and `mastodon-social-4.8.0-alpha.3/` (instance, NodeInfo and OAuth metadata). Each file is one request and its answer, secrets redacted, listed in the folder's `index.txt`.
- **`scripts/capture-mastodon-fixtures.py`** captures the Mastodon files from `https://mastodon.social`, replacing the contact account and e-mail with fictional ones; add new names to `index.txt` by hand.
- **`LiveInstanceTest`** signs in end to end against a real Nextcloud Social when `ALOHA_LIVE_SERVER`, `ALOHA_LIVE_USER` and `ALOHA_LIVE_PASSWORD` are set, and skips otherwise. CI never sets them.

### Screenshots and accessibility

Screens are tested as screenshots with Roborazzi on Robolectric (`aloha.screenshot`): hand-written test classes render a screen in fixed states on a Pixel 7 profile and compare it with the reference image in the module's `src/test/screenshots/`. `./gradlew alohaScreenshotTests` verifies every module. When a change to the UI is intended, record again and review the new images in the pull request:

```sh
./gradlew recordRoborazziDebug recordRoborazziGenericDebug
```

Before capturing, the tests run `checkAccessibility()` (`:core:testing`) over the screen, so an action without a name fails the test. It runs the Accessibility Test Framework too (`enableAccessibilityChecks()`), but on Robolectric the framework sees none of Compose's nodes: touch target size and contrast are not checked there. Some tests render in the pseudolocales and right to left. `SemanticContrastTest` checks that boost, favorite and bookmark stay distinct.

`@AlohaPreviews` (light, dark, 200 % font, right to left, tablet) is the preview set for Android Studio.

### UI flows on a device

Maestro flows in `.maestro/` run against a real build on an emulator:

- `smoke.yaml` installs a release build, accepts the terms, restarts and checks that the state survived R8.
- `signed-in/` drives the debug build signed in to the mock server: sign-in, text shared from another app, launcher shortcuts, "Open in Aloha", a thread, and the watch page. `system-ui.yaml` is a subflow that dismisses an "isn't responding" dialog.

`scripts/ui-flows.sh` runs the signed-in set locally: it serves `MockSocialServer` on the device through `adb reverse` (the `ServeForDevice` test), installs the generic debug build, runs the flows, checks the published shortcuts and Direct Share target, opens a link in a freeform window, and on a foldable checks the watch page in tabletop posture.

```sh
./gradlew :app:assembleGenericDebug && scripts/ui-flows.sh
```

A change to sign-in, sharing, shortcuts, links or the watch page should pass it before review.

### Benchmarks

`:benchmark` holds `StartupBenchmark`, `TimelineScrollBenchmark` and the baseline profile generator. The budgets, measured on a Pixel 6a class phone, are TTID ≤ 800 ms and TTFD ≤ 1.2 s at the median, and a frame overrun of at most 0 ms at P90 and 8 ms at P99 while scrolling Home. The Apple specification's 400 ms to the first timeline row on an iPhone 15 ([00-overview.md](00-overview.md) §8) does not apply. Its Android counterpart is TTFD, which the app reports once the first row is drawn, budgeted at 1.2 s on a much slower phone; TTID, the first frame, is budgeted at 800 ms. How to run them, and the last results, are in [benchmarking.md](benchmarking.md); the medians are kept in `config/benchmark-baseline.json` and compared by hand. The baseline and startup profiles are checked in under `app/src/main/generated/baselineProfiles/`.

## CI

Every workflow starts with no permissions and grants each job what it needs, pins actions by commit, uses Temurin JDK 21, and installs `platforms;android-37.1` and `build-tools;37.0.0`.

| Workflow | When | What it runs | Can fail a pull request |
|---|---|---|---|
| `checks.yml` | Push to `main`, pull requests | `static`: `detekt ktlintCheck lint alohaArchitectureCheck`, and on pull requests `scripts/check-baseline-growth.sh`; `unit`: `alohaUnitTests`; `screenshot`: `alohaScreenshotTests`, uploading the diffs when it fails | Yes |
| `build.yml` | Push to `main`, pull requests | Assembles debug and release of both flavours and the benchmark module, then `scripts/check-apk-size.sh` | Yes |
| `reuse.yml` | Push to `main`, pull requests | REUSE compliance | Yes |
| `ai-trailer.yml` | Pull requests | Labels the pull request "AI assisted" when a commit carries `Assisted-by:`, and fails when a `Signed-off-by:` names a bot or an AI tool: only a person certifies the DCO | Yes |
| `pr-apk.yml` | Pull requests from this repository | A QA build that installs alongside any other build and updates the last QA build, linked in a comment with a QR code; needs the QA secrets, see [QA builds](#qa-builds) | No |
| `ui.yml` | Mondays, or by hand | Release builds and the Maestro smoke flow on an emulator, the benchmarks as a smoke test, and `scripts/ui-flows.sh` on a foldable emulator | No |
| `osv.yml` | Mondays, or by hand | OSV-Scanner over the dependencies | No |
| `supply-chain.yml` | Push to `main` | Submits the Gradle dependency graph, so dependency alerts cover it | No |
| `verification-metadata.yml` | By hand | Regenerates `gradle/verification-metadata.xml` and the keyring on Linux, for review | No |
| `reproducibility.yml` | By hand for a tag, branch or commit, and on pull requests that change it | Builds the `generic` APK of every ABI as `release.yml` does and as F-Droid's build server does (fdroiddata's `fdroid build` job: its buildserver image, OpenJDK 21, the fdroidserver commit fdroiddata pins), and fails when any unsigned pair differs, naming the differing entries | Yes |
| `play-listing.yml` | By hand | Uploads the store listing, and a release's "What's new", to Play with `fastlane supply`; needs the Play secret, see [12-store.md](12-store.md#play-listing) | No |
| `release.yml` | A release is published | Builds both release flavours from its tag, without the Gradle cache, and attaches the `generic` APK signed with the release key and both R8 mappings to the release; needs the release secrets, see [Release signing](#release-signing) | No |

Every artifact is kept five days.

### QA builds

`pr-apk.yml` needs two repository secrets, and fails without them, naming them:

- `QA_KEYSTORE`: the QA keystore, a PKCS12 file holding the key `qa`, base64-encoded.
- `QA_KEYSTORE_PASSWORD`: the password of both the keystore and the key.

Every QA build is signed with that one key, so a tester's QA install updates from one pull request's build to the next. A fork's pull request gets no QA build: it has no access to the secrets, and the job is skipped, not failed. GitHub never shows a secret again, so the keystore and its password are kept in the maintainers' password manager as well. A new key, after a loss or a leak, makes every tester uninstall the QA build once:

```sh
keytool -genkeypair -keystore qa.p12 -storetype PKCS12 -alias qa -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Aloha Social QA, O=Aloha Social"
base64 -w0 qa.p12 | gh secret set QA_KEYSTORE
gh secret set QA_KEYSTORE_PASSWORD
```

### Release signing

`release.yml` signs the `generic` release APK it attaches to each GitHub release, the APK F-Droid ships once its own build of the tag matches it ([12-store.md](12-store.md#f-droid)). It checks that the release's tag is `v` and `aloha.versionName`, and fails without these secrets of the `release` environment, naming them:

- `RELEASE_KEYSTORE`: the release keystore, a PKCS12 file holding the key `release`, base64-encoded.
- `RELEASE_KEYSTORE_PASSWORD`: the password of both the keystore and the key.

The release key is the app's identity outside Play: Android installs an update only when it is signed with the same key, so F-Droid can never ship another release if it is lost, and anyone holding it can sign an update that installs over the app. It is not Play's upload key. It is made once, kept offline in the maintainers' password manager as well as in the environment. The `release` environment is set, in the repository's settings, to allow only `v*` tags and to ask a maintainer to approve each run. The job summary names the certificate's SHA-256, which fdroiddata's `AllowedAPKSigningKeys:` holds. It signs with `apksigner` from build-tools 34: F-Droid cannot copy a signature written by version 35 or later onto its own build.

```sh
keytool -genkeypair -keystore release.p12 -storetype PKCS12 -alias release -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Aloha Social, O=Aloha Social"
base64 -w0 release.p12 | gh secret set RELEASE_KEYSTORE --env release
gh secret set RELEASE_KEYSTORE_PASSWORD --env release
```

The QA build is the generic debug build with `-Paloha.qa=true`: application ID `social.aloha.android.qa`, the name "Aloha Social QA" and its own sign-in callback, `alohasocial-qa://oauth-callback`, which the app registers with the server like any other redirect URI, so no server needs to know about it. Without the property, every build is unchanged.

### Static analysis

- **`alohaBannedCodeCheck`**, run with `alohaArchitectureCheck`: no `!!` anywhere, tests included (use `checkNotNull` or `requireNotNull`), and in production code no `runBlocking`, `println`, `System.currentTimeMillis` (inject a `Clock`) or `allowMainThreadQueries`. detekt's rules for these (`UnsafeCallOnNullableType`, `ForbiddenMethodCall`) need type resolution, which the `detekt` task does not have and detekt 1.23 cannot give the Android modules on AGP 9, so this reads the text, leaving strings and comments alone.
- **detekt** with zero findings (`config/detekt/detekt.yml`): no `GlobalScope`, no WebView, no `android.util.Log`, no Jetpack Security crypto (secrets go to the vault), no RxJava, Glide or `AsyncTask`; a `TODO` carries an issue link.
- **ktlint**, android_studio style, 120 columns (`.editorconfig`).
- **Android Lint** with warnings as errors, and Kotlin compiler warnings as errors. Version-drift checks are off: that is Renovate's job.
- **`alohaArchitectureCheck`**: the module graph ([01-architecture.md](01-architecture.md)). It also runs **`alohaStringsCheck`**: every translatable string and plural has a comment for translators on the line directly above it, and no string name is defined in two modules.
- **No baselines.** None exists today; `check-baseline-growth.sh` fails a pull request that grows one, and one that is unavoidable comes with an issue link.

### APK size

`scripts/check-apk-size.sh` fails the build when a release APK grows more than 2 % beyond its entry in `config/size-baseline.json`. A pull request that grows the app on purpose moves the baseline to what CI measured, in the same pull request.

### Dependencies

- Every dependency and plugin is in `gradle/libs.versions.toml`, verified against Maven Central or Google Maven before it is added.
- Gradle dependency verification checks the checksum and signature of every artifact (`gradle/verification-metadata.xml`); after a dependency change, regenerate it with the `verification-metadata` workflow.
- `gradle/security-floors.settings.gradle.kts` raises vulnerable versions of the build tools' own transitive dependencies to a fixed floor.
- Renovate proposes updates weekly, the Compose BOM monthly. AGP, Kotlin and KSP come as one pull request labelled `toolchain`, which runs `ui.yml` (the release builds' smoke flows and the startup Macrobenchmark) before it merges.

## Strings and locales

- Every user-facing string is in a module's `strings.xml`, with a comment for translators directly above it saying where it shows and what each placeholder holds. Apostrophes are typographic (’).
- English is the language the texts are written in. Only the sign-in (`:feature:signin`) is in German too, in `values-de/strings.xml`, and shows on a device set to German; the rest of the app stays English there. A module is translated whole or not at all, or lint fails. `app/src/main/res/xml/locales_config.xml` offers a language to choose for the app, and gains one once every module has it.
- Debug builds of every module carry the pseudolocales `en-XA` (accented and longer) and `ar-XB` (mirrored), for screenshots and for a look on a device.

## Logging

Logging goes through Timber; detekt forbids `android.util.Log` and `println`. Every line names its area with a tag from `LogArea` (`App`, `Auth`, `Network`, `Sync`, `Push`, `Compose`, `Media`, `Moderation`): `Timber.tag(LogArea.Network.name).w(…)`. The tag Timber would derive is a lambda's name in a debug build and an obfuscated letter in a release build.

- A debug build logs to logcat.
- A release build keeps the last 500 lines at `INFO` and above in memory (`LogBuffer`), each redacted and then cut at 1,000 characters. R8 removes the `VERBOSE` and `DEBUG` calls with their arguments. Nothing is written to disk and nothing is sent: Settings, About, Share diagnostics shows the report, and the person shares it if they choose.
- A line may carry ids, paths without their query, status codes, exception class names and durations. Never a token, password, post or message text, handle, display name or media address, and never an exception's message or the throwable itself, since either may quote a response or an address.
- `DEBUG` is for the developer at the device: each request that succeeded, each poll that did. `INFO` is the lifecycle: a request or poll that failed, push registration, retries, an account asked to sign in again. `WARN` is a failure the app gets over without telling anyone: a stored value it could not read, a row lossy decoding dropped, a post it gave up on.
- A caught failure shows on screen, logs a `WARN`, or carries a comment saying why silence is right.
- `release.yml` attaches each flavour's R8 mapping to its GitHub release, so a trace from a shared report can go through `retrace`; Play gets the mapping with the app bundle.
- No crash reporter or analytics library is included in either flavour.

## Code conventions

- Kotlin only, with explicit API mode in `:core:*` and KDoc on every public declaration stating behaviour and constraints.
- Comments say what the code does or which server behaviour it works around, never how the code came to be. `ponytail:` marks a deliberate ceiling and names its upgrade path.
- Every interactive element has a 48 dp target and a label; every new screen has a heading and a `paneTitle`.
- Every source file starts with an SPDX header; Markdown, fixtures, screenshots and schemas are covered by `REUSE.toml`.
- Never two consecutive blank lines in any file.

## Commits and pull requests

- [Conventional Commits](https://www.conventionalcommits.org/): `feat(timeline): …`, `fix(network): …`, `build: …`, `ci: …`, `docs: …`; one concern per commit.
- Every commit is signed off and signed: `git commit -s -S`. The sign-off is the author's Developer Certificate of Origin, so it names a person.
- AI-assisted commits carry an `Assisted-by: <tool>:<model>` trailer, which labels the pull request; no `Co-Authored-By` trailer and no session links.
- One concern per pull request; split anything approaching a thousand changed lines. The pull request template's checklist is the definition of done: tests, green checks, intended screenshots, accessibility, translator comments, a line for every new exported component, permission or dependency, and `docs/` updated where behaviour changed.
