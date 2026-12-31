# 03 — Authentication and accounts

How the app finds a server's API, signs in, keeps the credentials, holds many accounts, asks again when a token stops working, connects the Nextcloud underneath, decides which certificates to trust, and signs out. Written from the code; the server facts were verified against Nextcloud Social 0.26.97.

## Finding the API base

Mastodon apps build `https://host/api/v1/…`. Nextcloud Social serves its routes under the app path, and at the domain root only where the administrator installed the rewrite rules. A native client can target the app path directly, so `ServerProbe` (`core/network/.../probe/ServerProbe.kt`) tries every shape at once:

| Rank | Candidate | Accepted when |
|---|---|---|
| 0 | the `issuer` of `/.well-known/oauth-authorization-server` at the domain root | the issuer is on the host the person typed |
| 1 | the domain root | |
| 2 | `/index.php/apps/social/` | |
| 3 | `/apps/social/` (pretty URLs) | |
| 4, 5 | a path the person typed, and the app path beneath it | a path was typed |

A candidate qualifies when `api/v2/instance`, or `api/v1/instance`, answers with a non-empty `domain`, so a Nextcloud login page answering 200 does not. The lowest rank that qualifies wins, however fast a worse one answered (`RankRace`). Each request has five seconds and the whole probe ten. NodeInfo is read from the domain root's `/.well-known/nodeinfo` directory, with 2.1 then 2.0 as fallbacks, as the cross-check of the software.

A hand-typed API address is probed on its own, keeping only scheme, host, port and path: credentials, a query or a fragment typed into it would otherwise be shown back and sent with every request. When no candidate gets any HTTP answer (the name does not resolve, the connection fails or times out), the server is reported unreachable, not as missing its API, so a typo never reads as a missing web-server rule. An untrusted certificate stops the probe with the chain, for the person to decide. A base that stopped answering is probed for anew at most once an hour per host (`ReprobeGate`).

`ServerFinder` (`core/data`) is what the sign-in screen calls: it takes a host, a URL, a path or a handle, and answers `Found`, `NothingAnswered`, `Unreachable`, `UntrustedCertificate`, `InvalidAddress` or `InsecureAddress`. Release builds refuse `http://`; debug builds allow it for the development hosts only. The server it found is shown with its title, domain, languages and how many people use it, the count left out where the instance answers 0: from Nextcloud Social 0.26.288 (read from source) an administrator can hide the counts, which the client API then sends as 0. The app reads no count from NodeInfo, where hidden counts are `"users": {}`.

## Signing in

OAuth 2 with PKCE: `OAuthFlow` builds the requests and parses the callback, `OAuthClient` talks to the server, and `SignInCoordinator` (`core/data`) runs the attempt.

- The app registers once per server (`POST /api/v1/apps`) with both redirect URIs, newline-separated, and the scopes `read write follow push`. A registration the token endpoint refuses with 401 is forgotten, so the next attempt registers again.
- The redirect is the verified App Link `https://aloha.social/oauth/callback`; the custom scheme `alohasocial://oauth-callback` is used only where link verification failed on the device (and before Android 12, which cannot tell). Nextcloud Social adds a `/` to the scheme redirect, so it arrives as `alohasocial://oauth-callback/?code=…`.
- The authorisation page opens in a Custom Tab, so Nextcloud's own single sign-on and second factor work as they do in the browser. `OAuthRedirectActivity` receives the callback, hands it on and closes.
- PKCE is S256 only, with a 64-byte verifier. Verified on 0.26.97: `code_challenge_method=plain` answers 400 `unsupported code_challenge_method`, a wrong verifier answers 401 `invalid code_verifier`, and a code is single-use.
- The authorisation, token and userinfo endpoints come from the server's metadata only when they are on the API base's origin, and are fixed when the attempt begins; the exchange never fetches metadata again. OAuth requests never follow a redirect, which would carry the code, the secret or the verifier to wherever it points.
- The attempt in flight (state, verifier, endpoints, NodeInfo) is kept in the encrypted vault, not in saved state, so it survives the process dying while the browser tab is open and never reaches a Bundle.
- A callback is matched by its `state` before anything else in it is read: one for another attempt, a denial included, is dropped, and the sign-in on screen keeps waiting.
- The attempt is read and claimed in one step before its code is exchanged (`SignInCoordinator`), so callbacks or typed codes that arrive together, or again, finish it once. The sign-in screen removes a callback from its inbox only after the claim, so a callback the screen did not live to finish is still there when it comes back.
- A new account that `verify_credentials` answers 500 for is created from `/oauth/userinfo` with its profile pending.
- After the exchange the server's capabilities are detected ([02-server-api.md](02-server-api.md)) and the account is stored.

### Creating an account

The server card offers Create an account under Sign in while the instance says its sign-up is open (`registrations` in v1, `registrations.enabled` in v2) and v2 names a sign-up page (`registrations.url`) over https, or over plain http on its own host where the server itself is reached over plain http, as only a debug build allows. A closed sign-up, or one that names no page, offers nothing: Mastodon's own sign-up page is not linked, and mastodon.social sends `url: null`.

- On Aloha Social (NodeInfo), after 0.26.299 (read from source, `SignupReturn`): the sign-in starts exactly as Sign in starts it (`SignInCoordinator.beginAuthorization`, the attempt kept in the vault), then the sign-up page opens in the same Custom Tab with `return`, the absolute authorisation URL, and `invite`, the token of an invite link the sign-in screen picked up for that host (`…/signup?invite=…`, or the code of a Mastodon `/invite/…` link). Once the account exists the page logs it in and continues the authorisation, and its redirect finishes the sign-in through the ordinary callback. The screen waits as it does for Sign in, and Open the browser again opens the authorisation page.
- With `approval_required` the card says an administrator approves new accounts first and that Log in in the welcome email finishes the sign-in. The attempt stays in the vault until a callback for it arrives or the person picks another server; closing the tab clears nothing, so the email's Log in, days later, still finishes it.
- Elsewhere the page the server names opens in the browser without `return`, and the person signs in afterwards.

### Finding a server

Find a server with free accounts on the first screen, and Don't have an account yet? under the address, open `FindServerScreen`: the servers of the Aloha Directory (`https://directory.aloha.social`) that have free accounts. The directory's address and its offline root key are built in; no server's is.

- `ServerDirectory` (`core/network`) reads `lists/v1/keys.json` and `lists/v1/servers.json`, signed as the directory's `docs/lists.md` says: the root key signs the keys, a key signs the servers, and the Ed25519 signature is checked over the payload's exact bytes before they are read (`Ed25519`, on `BigInteger`, because Android's own arrived after API 26). The signed files are kept in `no_backup/server-directory.json`, not in the cache, which the system may empty, and checked again on every use: an older `serial` never replaces a newer one, a list goes once no key that signed it counts any more, its serial with it, a device clock set back drops nothing kept, and offline a list serves until it is 90 days old. A key whose `not_after` has passed or cannot be read does not count. An entry the app cannot read is left out, as is one whose domain is not a plain host name; links that are not https are dropped.
- The list is asked for only when someone opens this screen, and the request carries nothing about them. Servers come in the directory's order: those that speak the person's language first, featured ones before the rest, then by chance in the measure of their weights, doubled for the person's own country (`DirectoryList.offer`). The order is worked out on the device.
- *Works with Bluesky* or *No Bluesky* is said of each server, in the list and on its page, from `atproto.enabled` in the directory's entry; an entry without it counts as no.
- A server's page shows its country, languages, who runs it, contact, the terms of a free account, whether it works with Bluesky, its rules and its terms and privacy pages. The contact, today's rules and whether the sign-up is open come from the server's own `/api/v2/instance`, asked when the page opens.
- Create an account here finds the server and opens its sign-up as below, without a stop at its card; a server that has closed since says so. Only a sign-up page on the server's own host counts: one elsewhere is not opened, and the server is shown as taking no one. All of it is other people's text, shown as plain text, and the pages open in the browser only when tapped.

### The admin scopes

Sign-in never asks for `admin:read admin:write`, so nobody who cannot moderate sees moderation permissions on the consent page. Whether an account may moderate comes from the `role` in `verify_credentials`. When the moderation console's first call answers 403 for lack of the scope, the console offers to allow moderation: a second authorisation of the same account with the admin scopes added (`SignInCoordinator.beginModeration`). A server refuses an authorisation for more than the app registered with, so the app first registers again with the admin scopes when the stored registration lacks them. Each account keeps the client its token was issued to, so signing out still revokes the token with the right client. The console itself is described in [11-safety-privacy-appstore.md](11-safety-privacy-appstore.md) §7.

## Where the credentials live

`TokenVault` (`core/datastore`) is a single encrypted map in `files/vault/secrets.bin`. It holds every secret and nothing else: each account's access token, its refresh token where the server issued one, and its Nextcloud app password, the client secret per host, the client each token was issued to, and the sign-in in flight. Room rows never hold a secret.

`KeystoreCipher` encrypts it with AES-256-GCM under the Android Keystore key `aloha-vault`, in StrongBox where the device has one. The key needs no user authentication, so background work can read tokens; the app lock guards the screen, not the vault. The vault is decrypted once per process and kept in memory.

The vault is excluded from backups and device transfers. When it cannot be decrypted (a restored backup, a reset Keystore), it starts empty, says so once, and every account is marked as needing to sign in again; the accounts and their cache stay.

## Many accounts

`AccountRepository` (`core/data`) holds the accounts: their rows are in `accounts.db`, their secrets in the vault. There is no limit on the number. An account is identified by its host and the server's account id, so signing in to an account that is already there updates it rather than adding a second.

- The avatar in the top bar opens the account sheet (`AccountSwitcher.kt`, `AccountSheet`): the own profile and pages (`AccountPlaces.kt`), then the accounts to switch to, those that need to sign in again among them, adding one, and signing out.
- Settings, Accounts reorders them (`AccountOrder`), and the order is the one the sheet, the launcher shortcuts and Direct Share use.
- The active account is a preference; when it is removed, the next one becomes active.
- With two accounts or more, every account shows together until the reader picks one (`AllAccounts`, `core/data`; the choice is `AccountViewPreferences`). "All accounts" heads the sheet, and the account button carries a mark while it is shown. Together, the first account in the order is the active one: posts are written, searched for and opened as it, and its theme is worn; `AllAccounts.keepFirstInUse` keeps it so when an account is added, signed out or moved to the top. Picking an account shows it alone. A notification, widget or shortcut for another account opens that account alone.
- Together, Home's Following is every account's home timeline as one list (`MergedTimelineViewModel`, `MergedRows`, merged as [04-data-model.md](04-data-model.md) says). Each account's posts are shaped by its own filters and reading settings; under each avatar, the accounts that see the post are marked, ringed in the account's own colour or its server's. A post only another account sees is shown under that server's name, the way another server's feed is (`Elsewhere`): it opens by its address and is replied to as that account. Boosting, favoriting, bookmarking and voting go out as the account the post belongs to, on its ids there. Photos, Video and News merge the same way (`MergedTimelineViewModel` for the feed), each account reading the source it chose for the mode; Photos keeps its grid and Video the active account's progress, and only Following moves read markers. Shorts and Audio, which build their own rows, merge through `ModeFeed` (`core/data`), each account asking its own server: a Social that narrows to shorts gets `only_short`, any other server's shorts are classified on the device. A short or a sound another account holds is shown under that server's name and marked with the accounts that see it; a short is favorited and boosted as that account, on its id there, its comments and its sound's post open by address, and it is not reported to the server in use. Newer shorts arriving above the one in view leave it playing where it is. What lets a row of another account show and act as it (`heldBy`, `namingFrom`, `Elsewhere`, `MergedActions`, `SeenByMark`) is in `core:ui`.
- Together, Notifications lists every account's notifications as one (`NotificationsViewModel`, `mergeNotifications`): each account's page is fetched at once, and the list ends where an account with more below has not loaded yet. Each row is marked with the account it came to; one that came to another account opens its post by address and its people by handle, and muting or answering a follow request goes out as that account. Showing them marks each account read on its own server, and the badge counts every account. The other feeds are still the active account's.

## Signing in again

Nextcloud Social since 0.26.299 (read from source) answers every account token with a `refresh_token` and an `expires_in`, and accepts `grant_type=refresh_token` with the client's id and secret. A token lasts 365 days from its issue, and once the app has refreshed it, every later token 24 hours. Each refresh replaces both tokens, and presenting a spent refresh token again revokes the whole authorization, the current pair included. The server answers an expired token and a revoked one with the same 401 `the access_token was revoked`, so the app cannot tell them apart.

A 401 on an account's request first tries to renew the token (`TokenRefresh`, `core/data`), where the account has a refresh token: one renewal per account at a time, under a lock; a request refused meanwhile waits for it and is sent with the token it stored. The new pair replaces the old in one vault write, and only while the refused token is still the account's, before the request that was refused is sent once more. A refresh the server refuses (400 `invalid_grant`, 401) leaves the account needing to sign in again; one that could not be asked (offline, a server error) keeps the pair, fails the request as a network failure, and is tried again on the next 401. Once asked, the refresh and the vault write finish even when the request that needed them is cancelled; an answer lost after the server rotated the pair (a broken connection) leaves the spent pair stored, and the server revokes the authorization when it is next presented. Downloads (exports) renew the same way. Signing out takes the same lock, so the token it revokes is the one a refresh in flight stored. Servers without refresh tokens (Mastodon, Social before 0.26.299), and accounts signed in before the server issued them, behave as before.

A 401 nothing renews marks the account as needing to sign in again (`ClientFactory` reports it, `AccountRepository.markNeedsReauth`). Its polling stops, its cache and unsent posts stay, and a banner offers "Sign in again". The banner, or the same row in Settings, raises `ReauthRequest`; the sign-in flow runs for the same server, and the account row it writes is the same one, which clears the mark and resumes the outbox.

## The Nextcloud underneath

On Nextcloud Social, Settings, Nextcloud connects the Nextcloud itself (`NextcloudConnection`, `core/data/.../nextcloud`):

- Login Flow v2: `status.php` confirms a Nextcloud, `POST index.php/login/v2` starts the flow, the person approves in the browser, and the app polls on the same origin (from one second, backing off to five, for at most five minutes).
- The app password it grants is kept in the vault and sent over HTTP Basic with `OCS-APIRequest: true`.
- It is what reaches the routes Social refuses a token for (review and account deletion; before 0.26.220 also authorised apps, memories, statistics, channels and the exports) and the notifications app's Web Push, which is how Nextcloud Social pushes ([08-notifications-sync.md](08-notifications-sync.md)).
- Disconnecting revokes the app password on the server (`DELETE ocs/v2.php/core/apppassword`).
- Its pages (`NextcloudExtras`, `core/data/.../nextcloud`; the screens in `feature/settings`) are listed in Settings right after Nextcloud for every account on Nextcloud Social, but for Statistics, which is on the profile. From 0.26.220 the server takes the sign-in token on them (`Authentication.SessionOrBearer`), so they open without the connection; the app password still goes out where the Nextcloud is connected. On older servers each says the Nextcloud is not connected yet, with a way to connect it, rather than failing:
  - Looking back: the weekly recap, with the switch that has the server count this week against last, and the reader's posts from this day in earlier years.
  - Statistics, a tab of the reader's own profile rather than a page in Settings: over 30 days, 90 days, a year or all time, counted by the server (`fresh` counts anew), with the numbers as a CSV. Quotes count beside favorites, boosts and replies, and where the engagement came from lists the servers of those who responded, the most first, with the share from the reader's own server; a server that sends neither shows neither.
  - Video channels, also in Video mode as Your channels: listed, made with a handle that cannot change later, and renamed.
  - Authorized apps: every app with a key to the account, each signed out with Revoke. Through the token alone the server lets an app sign out only itself, so without the connection the list has no Revoke and offers to connect instead.
  - Export your data: the whole account as an archive, or the accounts followed, the followers, blocks, mutes and lists one at a time as CSV.
- The two downloads, the statistics CSV and the export, are streamed into a file the reader picks with the system's save dialog, never through Android's download manager, which would keep the app password in its own database. Each runs as a WorkManager job in the foreground (`Exports`, `ExportWorker`), so it goes on when the reader leaves the page or the app: the server builds an archive before it sends the first byte, which can take minutes. The app keeps its grant to the document until the job ends. The running notification can cancel it, and a second one says whether it was saved; the page shows it going and how it ended while it is open. Nothing is retried, and an export that fails or is cancelled has what it wrote deleted where the file's provider allows it.

Attaching a file from Nextcloud Files does not need the connection: the composer sends a path to `POST /api/v1/media/from-file` with the account's token. Browsing the files does, and so does saving one there:

- `NextcloudFiles` (`core/nextcloud`) is a narrow WebDAV adapter, not a client: a `PROPFIND` of one level asking only for what the browser shows, and the server's preview of a file. No WebDAV library: dav4jvm moved to Ktor, lives on JitPack only and brings no Nextcloud properties.
- WebDAV paths are made of the user id, which the login name of an app password may not be (an e-mail address, say); it is asked of `ocs/v2.php/cloud/user` once per password and kept in memory.
- Every path segment is encoded on its own, so `#`, `?` and `%` in a name stay a name; a `.` or `..` segment is refused before anything is sent. Entries of an answer count only below the person's files root on the Nextcloud's own origin, and Android's pull parser reads no `DOCTYPE`, so no external entities.
- Saving a file (`FilesUploads` and `FilesUploadWorker`, `core/sync`): up to 10 MiB in one `PUT` streamed from disk, above that Nextcloud's chunking v2 (`MKCOL` an upload folder, numbered 10 MiB chunks, a `MOVE` of its `.file`), each request with `Destination` and `OC-Total-Length`. A file is never overwritten: the `PUT` sends `If-None-Match: *` and the `MOVE` `Overwrite: F`, and a 412 means the name is taken, so `name (2).ext` and on are tried; a taken name at the end costs another `MOVE`, not the chunks. The job runs in the foreground with the upload notification; a lost connection or a busy server is tried again and carries on from the chunks already there, a refusal is final, and a cancelled or failed upload has its chunks removed and the app's copy deleted.
- Draft sync (`DraftSync` and `DraftSynchronizer`, `core/sync`): one JSON file per draft in `Aloha Social/Drafts`, named and keyed by its id in capitals, in the Apple app's format (`format` 1, `updatedAt` to the millisecond, a tombstone with `deletedAt` and no `draft` for a deletion, cleared after 60 days). A `PROPFIND` lists the folder with each file's etag, made with `MKCOL` when it is missing; only files whose etag differs from the ledger are fetched with `GET`; a version is written with `PUT` and an expired tombstone removed with `DELETE`. The merge is three-way against a ledger kept in the app's no-backup files and removed with the account: newest wins, a deletion applies only to a draft unchanged here since the last sync, and two different edits keep the older as a copy beside the newer. Only drafts take part; a post queued or going out, and a draft open in a composer, are left alone. Fields this app does not show travel back as they came. It runs when the app comes to the front, in the background refresh, and two seconds after a draft is saved, deleted or sent, and is on by default once a Nextcloud is connected (Settings → Nextcloud).
- A 401 on these routes is the Nextcloud's, never the sign-in's: the browser says the connection was signed out and offers to connect it again.

## Certificates

- Release builds trust the system's certificate authorities only; the network security configuration adds no user-installed CA. Debug builds also allow cleartext to the development hosts.
- A server whose certificate the system does not trust can be trusted for its own host: the sign-in screen shows the certificate, and once the person accepts it, `UserTrustStore` keeps that leaf certificate in `noBackupFilesDir/tls/`, for that host only and only while it is valid. `AlohaTrustManager` asks the system first and the store second.
- A server that asks for a client certificate gets one the person picks from the system KeyChain (`KeyChain.choosePrivateKeyAlias`); the alias is remembered per host, and `ClientCertificateKeyManager` presents it to that host only.

## Signing out and deleting

Signing out (`AccountSignOut`, then `AccountRemoval.signOut`) removes everything on the device first, so a server that cannot be reached never keeps an account on the phone:

1. The push registration is withdrawn, with five seconds to do it.
2. The token, the app password and the account row go, and the next account becomes active.
3. The account's cache, settings, unsent posts and their copies, widget content and raised notifications go.
4. Then the Nextcloud app password is revoked, and the OAuth token with the client it was issued to (`POST /oauth/revoke`). The app's registration with the server is kept for the next sign-in.

Deleting the account on the server is separate: Settings, Delete account. On Nextcloud Social, once the Nextcloud is connected, the handle is typed out and `POST /api/v1/account/delete` is sent with the app password; elsewhere the server's own website does it. The account is then signed out as above.
