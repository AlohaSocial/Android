# 12 — Store listing, Data safety and content rating

What the Play Console and F-Droid are told, and why each answer is true of the build. The listing text itself is in [`fastlane/metadata/android/en-US`](../fastlane/metadata/android/en-US): F-Droid reads it from there, and the `play-listing` workflow uploads the same text to Play ([Play listing](#play-listing)).

## Flavours

`generic` (F-Droid) carries no Google library apart from the open-source LiteRT runtime its alt-text drafts use, which reports to no one. `gplay` (Google Play) adds Google's ML Kit to reach Gemini Nano and to read the text in pictures with a model it carries ([10-intelligence.md](10-intelligence.md)), each off until the reader turns it on, and Google's Wear OS Data Layer, through which the watch app can ask the phone app for the account in use; it registers no component and reports nothing of its own, and the two messages pass between the reader's own phone and watch without being kept. ML Kit would send Google diagnostics about its own use; the Play build removes the backend that sends them, so the app transmits none, and the answers below hold for both builds. Gemini Nano runs in Android's AICore service, which is part of Android, not of the app, and is not the app's to declare.

## Data safety (Play Console)

| Question | Answer | Why |
|---|---|---|
| Does the app collect or share any of the required user data types? | Yes | Posts, messages and pictures the reader writes go to the server they signed in to. |
| Is all collected data encrypted in transit? | Yes | Release builds refuse `http://`; every server is reached over TLS. |
| Can users request that their data be deleted? | Yes | Settings, Delete account, which deletes the account on Nextcloud Social and opens the server’s own page on Mastodon. |
| Which methods of account creation does the app support? | OAuth | Create an account opens the server’s own sign-up page, and the app receives only an OAuth token or, through Nextcloud’s login flow, an app password; it never handles the password. |
| Link to request account deletion | `https://aloha.social/delete-account/` | The page below, published there. The privacy policy, asked for under App content, is `https://aloha.social/privacy/`. |
| Can users request deletion of some data without deleting the account? | Yes | Deleting a post, message or picture removes it from the server. The optional link is `https://aloha.social/delete-data/`, which says how to delete each kind. |
| Data collected: Personal info, name, email, user IDs | Yes: user IDs (the account handle), required; name, optional | The handle is shown to and kept by the reader’s own server and is needed to sign in. Editing the profile sends the display name the reader chose. |
| Data collected: Messages, other in-app messages | Yes, optional | Direct messages go to the reader’s server. |
| Data collected: Photos and videos, photos; videos | Yes, optional | Attachments, the avatar and the header go to the reader’s server. Pictures lose their GPS tags before upload. |
| Data collected: Audio files, music files and other audio files | Yes, optional | Audio attachments go to the reader’s server. Not voice or sound recordings: the app has no `RECORD_AUDIO` permission. |
| Data collected: Files and docs | Yes, optional | The composer’s Nextcloud file browser uploads the files the reader picks to their Nextcloud, and account import sends the CSV files they pick to their server. |
| Data collected: App activity, other user-generated content | Yes, optional | Posts and replies go to the reader’s server. |
| Data collected: App activity, app interactions | Yes, optional | Follows, favourites, boosts and followed tags go to the reader’s server. |
| Data collected: App activity, in-app search history | Yes, optional | A search sends its query to the reader’s server, which may keep it; the exemption for ephemeral processing cannot be claimed for a server the developer does not run. |
| Data collected: Device or other IDs | Yes, optional | With notifications through a UnifiedPush distributor, the push address the distributor made for this installation goes to the reader’s server with its encryption keys, and the server keeps the subscription to reach this installation, as it would an FCM token. Without a distributor the app polls and sends none. No IMEI, MAC address, Android ID, advertising ID or Firebase installation ID: the app reads none, has no `AD_ID` permission and no Firebase installations library. |
| Data shared with third parties | No | The developer receives nothing. The reader’s server is the service they chose and sign in to, not a third party of the developer’s; a translation goes to the server, which hands it to the translation service it uses. |
| Is it processed ephemerally? | No | The server keeps what the reader posts. |
| Is collection required or optional? | Per type: only user IDs are required | Signing in needs the handle. Everything else leaves only when the reader posts, messages, uploads, edits the profile, searches, follows or turns on notifications, and Play counts data as optional when the app can be used without it. |
| Purposes | App functionality, account management | Nothing else: no analytics, advertising or personalisation by the developer, and none by the libraries in either build ([10-intelligence.md](10-intelligence.md), Telemetry). |
| Location, financial info, health and fitness, calendar, contacts, web browsing, app info and performance (crash logs, diagnostics) | Not collected | No such permission, no crash reporting or analytics library. An event card opens the calendar app with the event filled in and reads nothing back; links open in the browser, and the app keeps no browsing history. Settings, About, Share diagnostics builds a report of the build, the device, the servers’ software and the recent log on the device, and shows it; it leaves only when the person taps Share and picks an app in the system share sheet. Play counts as collected only what the app transmits off the device, which it does not, and exempts from sharing a transfer the user starts and expects. |

### Account deletion page

Play asks for a public web page, open without the app, that names the app as the listing does, gives the steps to request deletion, and says what is deleted and what is kept. The developer holds no account data, so the page sends the reader to their own server. Its text:

> **Delete your Aloha Social account**
>
> Aloha Social is an app that connects you to a social server you choose. The account and everything in it (posts, messages, media, followers, profile) are stored on that server, not by the Aloha Social developers. We hold no account data about you.
>
> **In the app:** Settings → Delete account.
>
> - On a Nextcloud Social server, the app deletes the account directly after you type your handle to confirm.
> - On Mastodon, the app opens the server’s own deletion page. On other servers, delete the account on the server’s website, as below.
>
> **Without the app:** sign in to your server’s website and delete the account in its settings (on Mastodon: Preferences → Account → Delete account). If you can’t, contact your server’s administrator.
>
> **What is deleted and what is kept:** your server deletes the account and its content according to its own policy. Copies already delivered to other servers in the fediverse are removed when those servers process the deletion, which can take time and which they may not honour. Drafts synced to your Nextcloud stay in its Aloha Social/Drafts folder until you delete them there. Signing out removes that account and what the app stored for it from your device; the app’s own settings and any other accounts stay until you uninstall the app, which removes everything.

## Content rating (IARC questionnaire)

- Category: Social or communication.
- The app lets users interact and exchange content (posts, messages, pictures, video): **yes**.
- It shares the user’s location with others: **no**; the app has no location permission. A post may carry a place the writer chose, as text.
- Digital purchases: **no**. Gambling: **no**.
- It permits public sharing of real-world graphic violence outside a newsworthy context: **no**; the terms forbid graphically violent posts, and reporting, blocking and filters act on them.
- It permits public sharing of nudity: **yes**; the terms forbid only sexual content involving minors, many servers allow adult media marked sensitive, and the reader may choose to show it.
- It lets users block users or user-generated content: **yes**; see the user-generated content policy below.
- It lets users report users or user-generated content: **yes**; a post’s or a profile’s menu, Report, to the server’s moderators.
- It includes chat moderation: **yes**; a direct message opens as a thread whose posts can be reported like any other, senders can be blocked or muted, and filters apply. The server’s moderators act on reports; nothing scans messages before delivery.
- Interactions can be limited to invited friends only: **no**; a locked account, followers-only posts and the notification policy narrow them, but a stranger can still mention or message the reader, and the policy only moves such messages to requests on servers that offer it.
- The content comes from other users across the fediverse, unfiltered by the developer: answer the user-generated content questions accordingly, which places the app at the rating for unrestricted web content.
- Expected result: Mature 17+, as the Mastodon app and Tusky carry.

## Target audience and category

- Target age groups: **18 and over** only. A group under 13 would bring the Families policy, and teenage groups would not fit a rating that permits nudity.
- Restrict users that Google has determined to be minors: **off**. Servers set their own minimum age, many at 16; the rating already lets parental controls block the app, and Google’s estimate would send wrongly flagged adults to an age check.
- App type and category: **App**, **Social**, beside Mastodon and Tusky. Communication is for messengers and e-mail.

## User-generated content policy

Each requirement, and where the app meets it:

| Requirement | Where |
|---|---|
| Terms that forbid objectionable content and abuse, accepted before any content shows | The terms on first launch (with Decline, which leaves the app), again in Settings, About |
| Reporting content and users | A post’s menu, Report; a profile’s menu, Report; the report goes to the server’s moderators with the posts chosen |
| Blocking users | A profile’s menu, Block; Settings, Blocked and muted lists them and takes a block back |
| Blocking whole servers | A profile’s menu, block the server; Settings, Blocked and muted, Servers |
| Filtering objectionable content | Filtered words (account sheet and Settings): keywords, where, warn or hide, expiry; media marked sensitive shown as the account chose |
| Moderation of the service | The reader’s server moderates; About this server shows its rules and moderated servers |
| Contact | Settings, About, Report a problem (the issue tracker). The developer e-mail is the Play Console account’s. |

## Permissions

| Permission | Why |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Reaching the server; checking whether a network is up and whether it is mobile data |
| `POST_NOTIFICATIONS` | Notifications, asked once an account exists |
| `POST_PROMOTED_NOTIFICATIONS` | The countdown of a poll the reader voted in or made, which Android 16 may show as a live update in the status bar until the poll closes |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Sending the outbox and uploads while the app is closed |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Audio and video that keep playing in the background |
| `USE_BIOMETRIC` | The app lock |
| `WRITE_EXTERNAL_STORAGE` (Android 9 and older only) | Saving a picture to the shared Pictures folder |
| `READ_EXTERNAL_STORAGE` (Android 12L and older only) | Nothing reads shared storage. The build adds it beside the permission above, so the app declares it to cap it |
| `WAKE_LOCK` | Keeping playback (Media3) and background work (WorkManager) running with the screen off; both libraries declare it |
| `RECEIVE_BOOT_COMPLETED` | WorkManager scheduling its work again after a restart: background refresh and the outbox |

## Version codes

The phone, TV and Wear OS apps are three artifacts under one application id, `social.aloha.android`, so Play lists them in one listing. Play needs a version code of its own for each of them. And where a device qualifies for two, it serves the one with the higher code. Every app's code therefore puts its form-factor slot in the leading digits, the release counter below, and an ABI digit last:

`versionCode = slot × 100,000,000 + aloha.versionBase × 10 + ABI digit`

Every build has ABI digit 0 and carries every ABI. Building with `-Paloha.abi=<abi>` keeps only that ABI's native libraries and takes its digit: 1 `armeabi-v7a`, 2 `arm64-v8a`, 3 `x86`, 4 `x86_64`. F-Droid builds one `generic` APK per ABI, since the native libraries, mostly LiteRT's, are more than half of the 32 MB APK (an `arm64-v8a` one is 18 MB), and gives a device the installable APK with the highest code, so the digits run from the oldest ABI to the most capable and each of a release's APKs updates its all-ABI APK.

| Slot | App | Devices |
|---|---|---|
| 1 | `:app` | phones, tablets, foldables, Chromebooks |
| 2 | `:tv` | Android TV, Google TV |
| 3 | `:wear` | Wear OS |
| 4–20 | free | a merged or new app |

Play takes codes up to 2,100,000,000, so slot 20 is the last. The table lives in `build-logic` (`VersionSlots`), and CI's "Version codes" step (`scripts/check-version-codes.sh`) fails the build when two APKs of a flavour share a code, an APK is not in its slot, or the TV app does not outrank the phone app.

**The rule: an app only ever moves to a higher slot, and a retired slot is never reused.** Play offers no update with a lower code than the one installed.
- Chromebooks run the phone app and need no slot of their own. Once the phone app no longer requires a touchscreen, a TV qualifies for it too, and still gets the TV app, whose slot is higher in every release.
- Moving TV support into the phone app means the merged app takes slot 4, above both 1 and 2, so phones, Chromebooks and TVs all update to it; slots 1 and 2 are then retired.

**Cutting a release:** raise `aloha.versionBase` in `gradle.properties` by one and set `aloha.versionName` (the name every app shows). Write the release's notes into `fastlane/metadata/android/en-US/changelogs/default.txt`, replacing the last release's: F-Droid reads it when no changelog is named after a release's code, and with one code per ABI no single name would serve both; Play gets it from the `play-listing` workflow ([Play listing](#play-listing)). Then publish a GitHub release for the tag `v` and `aloha.versionName` on that commit: `release.yml` attaches the signed `generic` APK for every ABI (`aloha-social-1.0.0.apk`) and one per ABI, named after its code (`aloha-social-100000032.apk`), and the R8 mappings ([12-conventions-quality.md](12-conventions-quality.md#release-signing)). F-Droid builds only the `generic` phone app; the TV and Wear apps are on Play only.

## Play listing

`play-listing.yml`, run by hand, uploads `fastlane/metadata/android` to Play with `fastlane supply`: the texts, the icon, the feature graphic, the TV banner and the phone, 7-inch and 10-inch screenshots, each image only when it changed. Supply knows no desktop or foldable screenshots; those go up in the Play Console by hand. Its inputs:

- `track`: a track that already holds a release, `internal` by default. Supply edits the listing through a track, so it cannot run before the first bundle is uploaded in the Play Console, and fails when the track holds more than one release and no version code is given.
- `version_code`: the code of that track's release. With one, the release's "What's new" is set from `changelogs/default.txt`; without, the release notes are left alone.
- `validate_only`: on by default; Play checks the changes and saves nothing.

It fails when `changelogs/default.txt` is longer than 500 characters, the limit of Play's "What's new" and of F-Droid, which cuts the text there. It needs the secret `PLAY_SERVICE_ACCOUNT_JSON` of the `play` environment: the JSON key of a Google Cloud service account with the Google Play Android Developer API enabled, invited in the Play Console's Users and permissions with access to this app's store presence and releases. The `play` environment asks a maintainer to approve each run. Supply's usage reports and update check are off.

On F-Droid, "What's new" needs no step: fdroidserver reads `changelogs/<code>.txt` for the version it publishes and falls back to `changelogs/default.txt`, from the tag it built.

## F-Droid

- `generic` is the F-Droid build: no Google library, no proprietary dependency. The app is MIT; the Gradle wrapper and the bundled picture classifier (EfficientNet-Lite0, `core/intelligence/src/main/assets`, by the TensorFlow Authors) are Apache-2.0, as `REUSE.toml` records.
- Reproducible builds are what F-Droid checks, building from the tag and comparing with the signed APK published on the GitHub release; `reproducibility.yml`, run by hand for a tag or commit, builds the `generic` APK of every ABI both as `release.yml` does and in F-Droid's buildserver image with `fdroid build`, and fails when any unsigned pair differs; it needs no signing key, since the signature F-Droid copies covers everything else in the file. Run it before tagging a release F-Droid is to ship, and tag the commit its summary names: a run vouches only for the commit it built. F-Droid's reviewers ask a new app for this even when it is published nowhere else, and an app F-Droid has once signed with its own key cannot move to the developer's.
- Metadata: `fastlane/metadata/android/en-US` (title, short and full description, and the latest release's notes in `changelogs/default.txt`). The icon is `images/icon.png` in every locale Fastlane holds, 512 px, drawn from `.idea/icon.svg` as a full square, since Play rounds the corners itself. `images/featureGraphic.png` (1024 × 500) and `images/tvBanner.png` (1280 × 720) centre the wordmark of `tv/src/main/res/drawable/tv_banner_logo.xml` on sand, as the TV app's banner does. All three are PNGs without transparency and under the Aloha Social marks' notice like every rendering of the logo. Play takes 2 to 8 phone screenshots of 16:9 or 9:16, each side 320 to 3,840 px. Phone screenshots are [`images/phoneScreenshots/1.png` to `5.png`](../fastlane/metadata/android/en-US/images/phoneScreenshots), 1080 × 1920 (9:16): My Feed, the Photos grid, a thread, a profile and Activities, taken from the `generic` debug build on the emulator with the display set to 1080 × 1920 and the system bar in demo mode, signed in to the dev instance. The people, posts and pictures are made up for the listing, the pictures drawn for it. The app lock blocks screen capture while it is on.
- Large-screen screenshots show the same five screens, taken the same way on a Pixel Tablet emulator whose display size and density `adb shell wm` sets, so each shows the layout that device class gets: `sevenInchScreenshots` at 1080 × 1920 and 280 dpi (9:16, navigation rail), `tenInchScreenshots` at 2560 × 1440 and 320 dpi (16:9, feed with the post or profile beside it), `desktopScreenshots` at 2560 × 1440 and 240 dpi (16:9, with the trending pane), and `foldableScreenshots`, which Play wants in three shapes: unfolded at 2400 × 1800 (4:3, `1.png` and `3.png`) and 2160 × 2160 (1:1, `2.png` and `5.png`), and the outer screen at 1200 × 1920 (10:16, `4.png`), all at 420 dpi. The thread is the welcome post, since a tap on a post with a picture opens the picture. `fastlane supply` uploads the 7-inch and 10-inch folders; it knows only phone, 7-inch, 10-inch, TV and Wear OS screenshots, so the desktop and foldable folders are uploaded in the Play Console by hand. No Android XR screenshots: the app has no XR support and runs there as an ordinary window.
- Every release is tagged `v` and its `aloha.versionName` (`v1.0.0`) on the commit that sets it. F-Droid finds new releases by those tags; its update check takes only tags of digits and dots, so a release candidate (`v1.0.0-rc.1`) never reaches F-Droid. A release candidate is cut like any release, raising `aloha.versionBase`, and published on GitHub as a pre-release.

### fdroiddata

The build recipe lives in F-Droid's own repository, as `metadata/social.aloha.android.yml`, opened as a merge request titled "New app: Aloha Social" with fdroiddata's template filled in. Descriptions, changelogs and pictures stay here in `fastlane/`. F-Droid never runs Gradle to learn a version: it reads `gradle.properties` with a regular expression and works out each ABI's code from the release counter, one `VercodeOperation` per build block.

```yaml
Categories:
  - Social Network
License: MIT
AuthorName: Aloha Social contributors
SourceCode: https://github.com/AlohaSocial/Android
IssueTracker: https://github.com/AlohaSocial/Android/issues

AutoName: Aloha Social

RepoType: git
Repo: https://github.com/AlohaSocial/Android.git
Binaries: https://github.com/AlohaSocial/Android/releases/download/v%v/aloha-social-%c.apk

Builds:
  - versionName: 1.0.0
    versionCode: 100000031
    commit: <the full hash the v1.0.0 tag points to>
    subdir: app
    gradle:
      - generic
    gradleprops:
      - aloha.abi=armeabi-v7a

  - versionName: 1.0.0
    versionCode: 100000032
    commit: <the full hash the v1.0.0 tag points to>
    subdir: app
    gradle:
      - generic
    gradleprops:
      - aloha.abi=arm64-v8a

  - versionName: 1.0.0
    versionCode: 100000033
    commit: <the full hash the v1.0.0 tag points to>
    subdir: app
    gradle:
      - generic
    gradleprops:
      - aloha.abi=x86

  - versionName: 1.0.0
    versionCode: 100000034
    commit: <the full hash the v1.0.0 tag points to>
    subdir: app
    gradle:
      - generic
    gradleprops:
      - aloha.abi=x86_64

AllowedAPKSigningKeys: <SHA-256 of the release signing certificate>

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9.]+$
UpdateCheckData: gradle.properties|aloha\.versionBase=(\d+)|.|aloha\.versionName=(.+)
VercodeOperation:
  - 100000000 + 10 * %c + 1
  - 100000000 + 10 * %c + 2
  - 100000000 + 10 * %c + 3
  - 100000000 + 10 * %c + 4
CurrentVersion: 1.0.0
CurrentVersionCode: 100000034
```

`fdroid lint` and `fdroid build -v -l social.aloha.android` check the recipe before the merge request, or fdroiddata's CI does on a fork. `Binaries:` names the signed `generic` APK per ABI attached to each GitHub release (`%v` is the version name, `%c` the APK's code) and `AllowedAPKSigningKeys:` the SHA-256 of its certificate: F-Droid ships that APK once its own build of the tag matches it, and ships nothing for a release where it does not.

The merge request's pipeline adds a code quality report that the description answers before a reviewer asks: that R8 shrinks the release, why each permission is there (the table above), and the APK's size per ABI, which the four builds, one per ABI, answer.

F-Droid's issue bot lists every dependency the build resolves, taken from Gradle's verification metadata, so build tooling and the `gplay` flavour's ML Kit, Play services and data transport appear in it too. What answers it is `./gradlew :app:dependencies --configuration genericReleaseRuntimeClasspath`, which holds none of them, and `dexdump` of the `generic` APK, which carries none of their classes.

The app declares no anti-feature: it talks only to the servers the reader signs in to (GIFs come from that server's `api/v1/gifs`, not from a GIF service) and, when someone looks for a server, to the Aloha Directory for its signed list, which is free software too, and to the server they open there. It offers no default server, and opens joinmastodon.org's server list and Bluesky profile links only when tapped. Apps that reach a proprietary service on their own are listed with `NonFreeNet`: Mastodon's own app for loading its server list from joinmastodon.org, which this app only opens in the browser.

Once listed, F-Droid's bot reads each new tag and opens the update itself (fdroiddata's "bot: Update …" merge requests), copying the last build block, so a release needs nothing in fdroiddata unless the build changes. F-Droid's build server installs the Android platform the build asks for; Mastodon's app needed a `prebuild` that pins `compileSdk` to minor API level 0, so this build's `37.1` is the first thing to look at should F-Droid's build fail at configuration.

F-Droid's rules ask for an app maintained in public for some months before it is listed (the inclusion policy says three, the merge request template six), unless its authors already maintain apps on F-Droid or it has proven users, which the description then names. This repository has been public since 2026-09-29.
