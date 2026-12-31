# 02 — Server API contract

## On Android

This is the Apple app's specification, carried over as the product contract for Android. Where it names an Apple mechanism, read its Android counterpart from the table below; where it states a server fact, the facts below, verified against a live Nextcloud Social 0.26.97 instance, and where a row names a later version against 0.26.126 (AlohaSocial/social `cdd847797`, on 2026-10-06), win. Rows naming 0.26.222 to 0.26.278 are read from the server's code and its `docs/API.md` at `origin/master` on 2026-10-21, and rows naming 0.26.279 to 0.26.299 the same way from AlohaSocial/social `main` at `2eb023b11` on 2026-11-15, and rows naming builds after 0.26.299 the same way at `6fb80deee` on 2026-11-16, and rows naming 0.26.300 the same way at `3252ab2c9` on 2026-12-06, and rows naming 0.26.302 the same way at `9c47ea5bc` on 2026-12-13, where versions are those of the first release commit containing each change; none of them from a live instance, except where a row states its own live check.

| Topic | Android |
|---|---|
| Unread count | Before 0.26.276 v2 `notifications/unread_count` counted the groups among the newest 50 notifications and ignored the marker; from then on it counts the groups past it and takes `types[]`, `exclude_types[]`, `account_id` and `grouped_types[]`. v1 counted past the marker all along, so the poll asks v1 below 0.26.276. |
| Credentials | A Social OAuth token, or a Nextcloud app password over HTTP Basic with `OCS-APIRequest: true`; the second also reaches the held posts and account deletion, and before 0.26.220 memories, statistics, channels, the exports and the authorized apps, which take either from then on. |
| Caching | Nextcloud Social answers `ETag` and `304` on the head of the home timeline, v1 `notifications/unread_count`, the instance, custom emoji, lists, followed tags and trends, and since 0.26.276 also on v2 `notifications/unread_count`, `conversations/unread_count` and `notifications/policy`; the HTTP cache revalidates them. |
| Boosts | `reblog` is always `null`; a boost is not visible as a boost. |
| Media | `POST /api/v2/media` answers 200 synchronously; `focus` is stored; `hls_url` and video `meta` are empty without ffmpeg on the server. Since 0.26.123 `image_size_limit` and `video_size_limit` are capped at what PHP accepts, which the composer's pre-flight checks against, and a refused upload says why: a `422` for a file too large (naming the limit) or an interrupted upload, which the attachment card shows; a `500` naming a server problem, retried like any server error. |
| Pagination | `Link` headers point at the app path even through the root rules; `limit=0` answers 400. `min_id` answers with the posts immediately above the anchor and `since_id` with the newest above it, as on Mastodon, so a refresh asks with `since_id` and a full page leaves a gap between it and the cache. |
| New accounts | Before 0.26.104 (seen on 0.26.97), `verify_credentials`, `accounts/lookup` and the first post answered 500 until the avatar cache job ran. On 0.26.119 an account created moments before answers `verify_credentials` and its first post with 200 (`accounts/lookup` not checked again). Sign-in still falls back to `/oauth/userinfo` on a 5xx, for older servers. Before 0.26.277 a Nextcloud user without a Social account cannot authorize an app at all: the authorize page needs the account to exist. From 0.26.277 the authorize page asks such a user for a handle and sets the account up before the consent, inside the sign-in tab. |
| Pictures | Before 0.26.119 a local account had `avatar: ""` and its Nextcloud avatar as `header`; 0.26.119 stopped that fallback without repairing what it had stored. Since 0.26.125 a repair step clears those headers, the avatar is the same on every route, the header placeholder is `img/header-missing.png`, and every Account carries `avatar_default` and `header_default` ([AlohaSocial/social#2487](https://github.com/AlohaSocial/social/issues/2487)). The app reads a banner the Account marks with `header_default: true`, and Mastodon's `headers/…/missing.png` (Mastodon has no such field), as no header, and Edit profile offers no removal of an `avatar_default` avatar. |
| Search and edits | Since 0.26.122 `api/v2/search` honours `account_id` and `offset`, so a profile's posts are searchable on Nextcloud Social as elsewhere; `/api/v2/instance` announces `api_versions.aloha_social: 1`. Since 0.26.121 each version in `statuses/{id}/history` carries its media, which the history sheet lists by description. |
| Events | On builds after 0.26.278 a status for an ActivityStreams `Event` (Mobilizon, Gancio, or one made on Social) carries `event: {name, start_time, end_time, location, status?}`, and no other status has the field. The times are UTC (`2026-11-02T18:00:00Z`) or null, an end not after the start is sent as null, `location` is a plain string (venue name and address joined), empty where none was given, and `status` is `confirmed`, `tentative` or `cancelled` where the organiser said so (absent otherwise; an unknown value is dropped). The app shows, under the post and only once its content warning is open, the name, Cancelled (a cancelled event stays a post) or Tentative, where it stands (Happening now, Started where no end was given, Ended), the time in the reader's zone and the venue; Add to calendar, the device calendar's own insert screen (`CalendarContract`, no permission), while it is neither cancelled nor over; and Event page, the post's `url` where it is a web address. From 0.26.280 an event with `joinMode: external` also carries `participation_url`, the organiser's own sign-up page (a link, no federated RSVP); while the event is neither cancelled nor over the app offers it as Take part, where it is a web address, on the card and as the row's screen-reader action. `GET /statuses/{nid}/calendar` (an `.ics`) and `POST …/calendar/import` (web session only) are not used; posting events (`event[…]` on `POST`/`PUT /statuses`) is not built. |
| Long-form | From 0.26.280 a status for an imported ActivityStreams `Article` or `Page` with a non-empty `name` carries `article: {title, type}`: `title` plain text of at most 500 characters (whitespace collapsed), `type` `Article` or `Page`; no other status has the field, and an edit replaces or removes it with the new revision. The server also prepends the title to `content` as `<h2>` unless the content already opens with a heading or paragraph saying it. The app reads the field into `Status.article` (a blank title is absent; the cache keeps it with the rest of the status), draws the title as the post's heading above the text in timeline rows and the thread's focused post, and leaves out the first `<h1>`–`<h6>` or `<p>` of the content where its text (tags and entities resolved, whitespace collapsed) is the title, or starts with it where the title was cut to 500 characters; nothing else is removed, and the content stays whole for filters, search, quotes and notifications. The title is hidden behind a content warning with the rest of the body; a screen reader hears it after the author and time, and the card is a heading to jump between. |
| Places and reactions | Before 0.26.221, `place_*` is never stored and reactions come only from `/statuses/{id}/reactions`. From 0.26.221 every status carries its reactions, place and tagged people wherever it is served, so the single post takes its reactions from the status and asks the route only of older servers (`ServerCapabilities.reactionsOnStatus`, by the version nodeinfo reports). |
| Delivery report | On 0.26.300 `GET /api/v1/statuses/{nid}/delivery` answers, for the author alone (anyone else gets the 404 of a missing post), where the post got to: `delivered`, `sending`, `waiting`, `failing` and `abandoned` counts, `total`, `retention` in seconds (seven days) and `instances`, one `{host, state, tries, last}` per server. A zero total means nothing is on record, not that nobody was meant to get it. The menu of the reader's own post opens it on Aloha Social as Where it was delivered. |
| Tagged people | On 0.26.300 `POST /api/v1.1/compose/tag` takes `status_id` and `accounts[]`, the whole list the photo should name (anybody left out is untagged), from the author alone; a post without a picture or more than 20 names is a 422, a name the server cannot resolve is dropped, and it answers `{tagged_people: [Account, …]}`. Each name becomes a `Mention` sent out as an `Update`, without widening who sees the post. The app sends the whole list on every save and keeps the answer on the stored post, so its With line is right at once. |
| Quote controls | On 0.26.300 `PUT /api/v1/statuses/{nid}/interaction_policy` with `quote_approval_policy` (`public`, `followers`, `nobody`) alone sets who may quote the author's post from then on, leaves who may reply as it was, and answers with the post. `POST /api/v1/statuses/{nid}/quotes/{quoting}/revoke` takes one quote of the author's post back: a remote quoting server is sent a `Reject` of the accepted request and shows the quote as revoked, a local quote is withdrawn, a Bluesky one is detached through the postgate; a post that does not quote it, or is not the caller's, is a 404. The app offers both from the post menu on Aloha Social and keeps a revoked quote as `revoked`. |
| Featured accounts | `POST /api/v1/accounts/{id}/pin` and `/unpin` feature an account on the reader's profile, as on Mastodon, and `GET /api/v1/endorsements` (limit 40, at most 80, newest first) lists the reader's own. The app offers Feature on my profile on a followed account's profile and Featured people on the reader's own. |
| Places | Since 0.26.221 a status carries `place {id, name, country, lat, lon}` (place search spells the longitude `long`). On 0.26.300 `GET /api/v1/places/search?q=` matches names that begin with `q` (at most 20), `GET /api/v1/places/{id}/statuses` pages the public posts taken there by `max_id` (replies left out, an unknown place a 404), and `POST /statuses` takes `place_id`, or `place_name` and `place_country` to make one. The composer tags the opening post through a search, or with the name typed as a new place; the place under a post opens its posts. |
| Link timeline | On 0.26.300 `GET /api/v1/timelines/link?url=` pages the public posts that carry exactly that link; an unknown link is an empty timeline. A trending link opens it on Aloha Social, with the page one tap further. |
| Follow graph | On 0.26.300 `GET /api/v1/follow_graph` asks the servers of up to 20 accounts the reader follows whom they follow, rate-limited to 10 in five minutes and kept half an hour; it answers `{suggestions, asked, needs}`, each suggestion `{account, followed_by, via}`, with `via` a list of handles. `GET /api/v1/follow_graph/status` answers the same shape with no suggestions, from this server alone and not rate-limited: `needs` above 0 says how many more follows the walk wants. The app asks the status when the screen opens and walks only when the reader asks. |
| Quotes count | Since 0.26.201 a status and Aloha Social's `status_counts` carry `quotes_count`. The thread's quotes button shows it, and is left out when it is 0. |
| Shorts | Since 0.26.222 the home, public, tag, list and account timelines and the interests feed (`/api/v1/timelines/interests`) take `only_short`: one attachment, a video of at most `limits.short_max_duration` seconds (180) and no wider than `limits.short_max_aspect_ratio` (1), read from its `meta`; `/api/v2/config` says `features.shorts: true`. |
| Profiles | Since 0.26.237 `accounts/{id}/statuses` applies `exclude_replies` (ignored before), takes `tagged`, and lists the account's boosts unless `exclude_reblogs=true`. |
| Counts | Since 0.26.241 an account's `followers_count`, `following_count` and `statuses_count` are real for every reader; a status's counts are 0 for a reader who hides numbers (`/api/v1/social/counts`, hidden by default). Before, a hiding reader saw 0 followers. |
| Reply hiding | From 0.26.278 to 0.26.300 (probed, then read from source, `FeedDisplayService`): `GET`/`PATCH /api/v1/social/feed_preferences` (scopes `read:filters`/`write:filters` or `read`/`write`) hold `{"hide_replies": bool}`, a per-account switch, off by default, that leaves replies out of the home, public (local and federated) and hashtag timelines. After 0.26.300 (stated with the server change, not yet checked live or read from source) the switch is gone: for a signed-in reader those timelines always keep replies inside their conversations, never as cards of their own, the GET answers `"hide_replies": true` always, and a PATCH with `hide_replies` is accepted and changes nothing. The app neither shows nor sends the switch. |
| Interests | After 0.26.278 the server alone decides the interests, from what the reader reads and the hashtags they follow: adding, moving, pinning and removing a tag (`POST /api/v1/interests`, `…/{tag}/move`, `…/pin`, `…/unpin`, `DELETE …/{tag}`) are gone and answer 404, `pinned` is always false and `source` is `followed` or `learned`. The app shows them read-only on every server, with learning, pausing and forgetting them all. `settings.instancePaused` (in the source since `43bb007a8`, checked live on 0.26.280) is the administrator's pause for everyone: the screen then says so above the learning switches and leaves out the "Still learning" note; both switches stay, as the reader's saved choices that apply once learning resumes (the server keeps its own pause apart from the reader's). |
| Edited media | Since 0.26.279 `PUT /statuses/{id}` reads `media_ids`: present, it replaces the attachments in that order, and an empty list takes them all off; left out, they stay. Every id must be the author's own upload; one that is not, a repeat, or more than the post may carry answers 422 `{error}`. Before, `media_ids` was ignored and an edit could not change which media a post carries, so there the composer locks the media while editing (`ServerCapabilities.editsMedia`). The app sends edits as JSON, the only way to say an empty list. On 0.26.279 a post an edit named media for serves them with an empty `id` from then on (checked on the dev instance, form and JSON alike), so a later edit naming them is refused; the app leaves `media_ids` out of an edit that keeps the media as they were. |
| Content warnings | `PUT /statuses/{id}` keeps a warning whose `spoiler_text` is left out, as Mastodon does; after 0.26.278 an empty `spoiler_text` takes it off, where before it was kept too. An edit always sends `spoiler_text`, empty without a warning. |
| Filling | After 0.26.278 (probed by the headers themselves, not the version), a timeline, list, interests, tag or account page whose remote counts are still due, or whose posts are being read from elsewhere, answers `X-Social-Filling: 1`; `ApiClient` reports it on every page (`Paginated.filling`). A refresh that gets it reads the same page once more two seconds later (`TimelineRepository.refill`), waiting for a fetch of the timeline in flight. It merges as the first read did: over rows its new posts are held behind the pill; a cold page merges cold again, replacing the first read's rows (a post read from elsewhere takes its nid from when it was published, so it may land anywhere in the page), and is skipped once the rows are no longer that read's alone; a timeline that had no rows takes its end and cursor from the second read. Never a third time, and not for a timeline whose order is the server's (interests, bookmarks). An account's statuses also answer `X-Social-Profile-Filling: 1` while a remote ActivityPub account's older outbox pages are being fetched (a `max_id` page that came back short) or a Bluesky author feed needs more AppView pages; such a page with no `next` is read again after two seconds, at most twice, and still filling after that is not the end of the account's posts, so the next scroll asks again. From 0.26.279 a signed-in reader's remote account page also answers `X-Social-Profile-Sync-State: pending`, `failed` or `idle` (`Paginated.profileSyncFailed`, `PageOutcome.Loaded.profileSync`); the profile reads each pending tab afresh every two seconds, at most ten times, until the reader pages further down in it (`followProfileSync`). |
| Status counts | After 0.26.278 `GET /statuses/{id}` asks the post's origin for its counts before answering when they are older than five seconds (a three-second budget, else queued, with `X-Social-Filling`); `force_counts=true` skips the five seconds, `refresh_counts=false` (undocumented) neither asks nor queues. The thread and the watch page send `force_counts=true` (the person opened the post); the parent read for a reply and a post fetched for Continue watching send `refresh_counts=false`. The server counts a view on every read of the route either way. Other servers ignore both. |
| Videos | Since 0.26.278 every video post carries `video_card` (`title`, `duration`, `thumbnail`, `views`, `live`, `category`, `published`; `views` is the server's own count for its uploads, `thumbnail` null where the preview is the video itself), `POST /statuses/{id}/view` counts a view after about five seconds of playback, and a status from `videos/continue` or `GET /statuses/{id}` carries the reader's `watch_progress` (`position`, `duration`, `updated_at`). |
| Starter packs | Since 0.26.269 packs also come from the collections curators publish on Mastodon, with `source`, `curator`, `url`, `topic`, `language` and `unresolved`; `curator` is `user@host`, a Bluesky handle, or the bare DID where the handle is missing or invalid, which the app does not show. Following a pack answers `followed`, the handles actually followed (already followed ones included); since 0.26.272 moderation can shorten it. `GET /starter_packs/{slug}` resolves `accounts`, Mastodon `Account` entities with ids, only from what the server holds and fetches nobody: the other handles are `unresolved` and queued, while following the pack fetches them; that route answers a reader 10 times a minute. |
| Statistics | Since 0.26.266 statistics add quotes (`engagement.quotes`, `quotes_per_post`, per post), the servers engagement came from (`engagement_sources`), starter-pack joins (`audience.starter_pack_joins`) and the networks a post reached (`reach.networks`, `[{network, posts}]`); `audience.instances` (`[{host, count}]`) lists the servers the followers are on, a Bluesky follower's PDS among them. The app shows the last three in a "Reach" card, left out where they are absent or 0. |
| Tokens | An access token stops working a set time after it was issued (since 0.26.145), not after its last use: 365 days by default (`token_max_days`). From 0.26.299 `/oauth/token` also answers `refresh_token` and `expires_in` and takes `grant_type=refresh_token`; every refresh rotates both, a token issued by a refresh lasts 24 hours by default (`refreshed_token_hours`), and presenting a spent refresh token revokes the whole authorization. An administrator who sets a lifetime to 0 makes it unlimited, and `expires_in` is then left out. An authorization unused for 90 days by default (`token_idle_days`) is removed with its push subscription, and a password change signs every app out and deletes the account's push subscriptions; a stream sees a revoked token within a minute and every stream closes after 24 hours. Admin scopes need the account's password on the consent page. |
| Hidden collections | From 0.26.299 `update_credentials` takes `hide_collections` and an account fetched on its own reports it; to anyone else its `followers` and `following` answer `[]` and `familiar_followers` nothing, while the counts stay. |
| Events | From 0.26.279 `POST /statuses` takes `event {name, start_time, end_time, location}` as JSON or form fields and answers 422 to one without a title or start or with a poll; an edit that leaves `event` out keeps it. From 0.26.280 a status's `event` carries `status` and `participation_url`. |
| Review holds | From 0.26.294 every route goes through review, `scheduled_at` included; a hold answers 422 `{error, held_for_review: true, reason, held_post}`. `POST /api/v1/post` is gone. |
| Edits and media | 0.26.279 to 0.26.298 stored an edited post's attachments with an empty `id` and type `unknown`; 0.26.299 serves new edits whole but does not repair those rows. |
| Small avatars and counts | From 0.26.296 every Account carries `avatar_small`, at most 128 px for a cached remote avatar, else the same address as `avatar`. From 0.26.284 `GET /api/v1/social/status_counts?ids[]=` (at most 20) answers fresh counts without recording a view, with `X-Social-Filling: 1` while a read is pending; from 0.26.279 `/context` pages through remote reply collections and says `X-Social-Thread-Filling: 1` while it does. From 0.26.288 `user_count` counts accounts, and an administrator can hide the counts, which then read 0. |
| Interests | From 0.26.285 learning from actions is off for a reader who never chose (`settings.learning`). |
| Sign-up | Through 0.26.299 `/api/v1/instance` and `/api/v2/instance` said the sign-up was closed whatever it was. After 0.26.299 `registrations` (v1), `registrations.enabled` (v2) and NodeInfo's `openRegistrations` say whether Aloha Social's own sign-up is on and has room, `approval_required` whether an administrator approves each account, `invites_enabled` whether an invitation link can be used, and v2 `registrations.url` is the absolute address of `/signup` while it is open (null otherwise). `/signup?return=<authorization request>` takes only this server's own `/oauth/authorize` with a `client_id`; once the account exists, the page logs it in through core's login form and continues the authorization, the confirmation email carries a six-digit code to type in the same tab, and every welcome email (after the link, the code or approval) has a Log in button that continues it. `POST /api/v1/accounts` answers 403 with where to sign up instead: the client API never creates an account. `/signup` also takes `invite`. The app's Create an account uses `registrations.url` with `return` and `invite` ([03-auth-and-accounts.md](03-auth-and-accounts.md)). |
| For You | Every `/api/v1/recommendations/*` route answers 404 (`ItemNotFoundException`) while the administrator has For you off: since 0.26.302 that is the `interests` switch (on by default), before it the separate `rec_v4_enabled` (off by default). Since 0.26.302 `/api/v1/timelines/interests` serves the same ranked feed, paged by the `cursor` its `Link` header carries; a `max_id` without one answers an empty page. The activity-learning consent stays off until the reader turns it on. The interests screen asks `GET …/preferences` after the interests themselves load, each time it opens; an answer adds a "Learn from what I do" switch below the hashtag-learning ones, for the separate activity-learning consent (`learning_mode` `on` shows on, `off` and `paused` show off), and a 404 or a failure leaves the screen as before. Changing it sends `PUT …/learning` with `if_revision` and `mode` `on` or `off`; any refusal, a stale revision's 409 among them, says so and reads the preferences again, since the client keeps no 409 body (`ApiError.Server` holds the `error` text). The app has no For You feed, so the timeline, feedback, context, signals, reset and export routes stay unused. |
| Web-server rules | Show the server's own `contrib/webserver` files; the snippet described here is outdated. |
| Client | Plain OkHttp with kotlinx.serialization, one `ApiClient` per account base. Decoding is lenient (ids, URLs, booleans and dates in any of the shapes servers send) and lossy (a malformed row in a list is dropped and recorded, the rest of the page stays). |
| Errors | `ApiError` adds three cases to §6: `UntrustedCertificate` (the chain, for the person to decide), `ForeignCursor` (a `Link` cursor on another origin than the API base, never followed) and `UnsafePath` (a path segment from server data that would resolve as `.` or `..`, never sent). 404 and 410 are both `NotFound`. Since 0.26.276 a refusal that carries advice names it in `code` beside the English `error`, with fields such as `limit`, `max` or `field` (`featured-tags-full`, `shorts-full`, `banner-too-large`, the `handle-*` and migration codes). |
| Rate limiting | A read answered 429 with a `Retry-After` of five seconds or less (or none) is retried once, after the per-host limiter has waited it out; a write never is. |
| TLS | System CAs, plus certificates a person trusted for one host, kept in app-private storage and never system-wide. A client certificate is picked from the system KeyChain per host and presented to that host only. |
| Video routes | `/media/playlist/{nid}` takes the **document** row id, which is the attachment's `id`, not the status's. Before 0.26.278 a federated video's `video.captions` were addresses at its origin, not proxied, which the app leaves out; from then on each is the reader's own `/media/captions/{nid}/{index}.vtt` (WebVTT), which answers 404 to a viewer who may not see the post. The player sends no token, so captions are offered on public and unlisted posts only. A caption that fails to load is not fatal (Media3 retries it, then plays on without it). |
| Link cards | `card.image` is the linked page's `og:image` at its own address; the server's `LinkPreviewService` keeps no copy. |
| Stories | Every route the client calls exists with the fields above; the v1.2 routes take `sid`, `self-expire` a numeric id. A story's `media` is the same attachment as a post's, served by the reader's server. A reply (`comment`) is kept beside the story for its poster, not delivered as a direct message. |

### Finding the API base and signing in

The probe for the API base and the OAuth sign-in are in [03-auth-and-accounts.md](03-auth-and-accounts.md).

### Capabilities on Android

§4 applies with these differences. A route counts as present on 2xx, 401 or 403 and absent on 404. Pixelfed's `/api/v2/config` `features`, which Nextcloud Social serves publicly, is taken at its word for stories and collections. The Nextcloud theme comes from the public `theming` capability at the Nextcloud root, not the API base, so no app password is needed. On every launch each account's API base is asked for its instance: a base that stopped answering is probed for anew, and capabilities are detected again when the base moved or they are older than a day.

---

Everything below this line was verified against Nextcloud Social `master`
(app version 0.26.97, September 2026; 0.26.108 where a section says so) — its `docs/API.md`,
`docs/Mastodon-Compatibility.md` and its controller route attributes — and
against the Mastodon 4.3 client API. The table above says where a live instance
confirmed a row; its rows naming 0.26.222 to 0.26.278 were read from the server's
code and `docs/API.md` on 2026-10-21, its rows naming 0.26.279 to 0.26.299 on
2026-11-15, and its rows naming later builds on 2026-11-16, as stated above. Only
rows that state their own live check differ.

## 1. What Nextcloud Social serves

Nextcloud Social announces `Mastodon 4.3.0` compatibility
(`version: "4.2.0 (compatible; Nextcloud Social <v>)"` on v1, and
`api_versions: {"mastodon": 3}`). Of Mastodon's 145 documented client routes,
**three** are genuinely unserved:

| Missing | Consequence for this app |
|---|---|
| `/api/v1/streaming` | No WebSocket up to 0.26.278. Builds after 0.26.278 serve Mastodon's streams (WebSocket and SSE) from a daemon the admin runs (`occ social:mastodon:stream`) behind root proxy rules; `GET /api/v1/streaming/health` answers only when it runs. Since 0.26.251 `urls.streaming_api` (v1) and `configuration.urls.streaming` (v2) are `wss://<host>` whether the daemon runs or not, so the address alone does not say a stream is there. **Probe the health route; else poll.** |
| `/api/v1/push/*` (Web Push) | Not served up to 0.26.278, with `vapid_key` `""`. Builds after 0.26.278 deliver Web Push: a `push`-scoped bearer token, a public HTTPS endpoint (else 422), the alerts of Mastodon plus `quote` and `quoted_update`, sent from a background job. A non-empty `vapid_key` is how the server says so. **Otherwise poll + local notifications.** |
| `/api/v1/emails/confirmations` | Sign-up is not this app's job anyway. |

Everything else Mastodon documents is implemented and does real work. The one
remaining stub in the whole surface is `/api/saved_searches/list.json`, a
Twitter-era route that always answers `[]`. Do not call it.

## 2. Nextcloud Social extensions worth using

These are the reason the app is Nextcloud-first. Each must sit behind a
capability flag (§4).

### Timeline narrowing — the basis of the media modes

`GET /api/v1/timelines/{timeline}/` accepts, beyond Mastodon's parameters:

| Parameter | Meaning |
|---|---|
| `only_media` | Posts carrying any attachment. **Powers Photos mode before 0.26.279, and Audio.** |
| `media_type` | From 0.26.279 (`1b652977e`, read from source): `image`, `video`, `audio`, or `visual` for photos, videos and animated images together, PeerTube `Video` objects included; implies `only_media` and narrows before paging. `video` is `only_video`. On every timeline route and an account's statuses. **Powers Photos mode (`image`) and a profile's Media chip (`visual`, so audio and documents stay out); never sent to another server's timeline.** |
| `only_video` | Posts carrying a `video` attachment, *or* that arrived as a PeerTube `Video`. Narrower than `only_media` and wins when both are sent. **Powers Video mode, and Shorts before 0.26.222.** |
| `only_short` | Posts whose only attachment is a `video` of at most `limits.short_max_duration` seconds (180) and no wider than `limits.short_max_aspect_ratio` (1.0), both from `/api/v2/config`; a video whose length or shape the server has not measured is not one. Narrower than `only_video` and wins over it. From 0.26.222, announced by `/api/v2/config` `features.shorts`. **Powers Shorts mode.** |
| `only_news` | Posts that arrived as an ActivityPub `Article`/`Page`, or whose text links outward. Not a subset of `only_media`. **Powers News mode.** |

`{timeline}` is one of `home`, `account`, `public`, `direct`, `favourites`
(case-insensitive). Anything else is a **422**. The same parameters work
on `/api/v1/timelines/tag/{hashtag}` and `/api/v1/timelines/list/{id}`.

On servers without these, the modes fall back to fetching the ordinary timeline
and filtering client-side, over-fetching to fill a page. See
[06-media-modes.md](06-media-modes.md) §2.

### Video

| Route | Use |
|---|---|
| `hls_url` on `MediaAttachment` | Non-Mastodon key. Master playlist for a **local** video's transcoding ladder, when the admin enabled `video_ladder`. `null` otherwise. Prefer it over `url` when present; fall back to `url` if it fails to load. |
| `GET /media/hls/{uuid}/master.m3u8` | What `hls_url` points at. Served as `application/vnd.apple.mpegurl`. **404 when no ladder** — that 404 is the signal to play `url` instead. |
| `GET /media/playlist/{nid}` | HLS playlist for a **federated** PeerTube video, rewritten so every segment is proxied back through the Nextcloud. Use for remote video; never point `AVPlayer` at the origin directly. |
| `GET /media/stream/{nid}` | Range-capable passthrough of a federated non-HLS video. |
| `POST /api/v1/statuses/{nid}/watched` | Body `position`, `duration` in seconds. Report playback position. Never federated, never shown to anyone else. A video past 95 % is forgotten, not bookmarked. Rate limit 600/min. Answers `{"stored": bool}` on builds after 0.26.278 (`[]` before); on `false` the app tells the place again on its next report instead of waiting out the five-second gap. |
| `DELETE /api/v1/statuses/{nid}/watched` | Remove from continue-watching. |
| `GET /api/v1/videos/continue` | `limit` (20, max 40). The reader's continue-watching row. Excludes anything under 10 s watched and anything finished. Nextcloud Social answers each entry as the post itself, with the place in `watch_progress`; up to 0.26.278 without its `account`, so the app fetched every post again, and with it on later builds, which the app takes as it is. |

`GET /media/{uuid}` honours `Range` and always sends `Accept-Ranges: bytes`, so
seeking works on plain files too. The resized copy of a video is its poster
frame, served as `image/jpeg`.

### Photos

Pixelfed's own surface is served at both `/api/v1.1/…` and `/api/pixelfed/v1/…`
(identical implementations). Useful pieces:

| Route | Use |
|---|---|
| `GET /api/v1/collections`, `/{id}`, `/{id}/items` | Collections. Read and write. |
| `GET /api/v1/accounts/{id}/collections` | An account's collections. |
| `GET /api/v1.1/discover/posts/trending`, `/hashtags`, `/network/trending` | Discover's Photos and Videos tabs. Backed by the same `TrendService` as the Mastodon trend routes, so results cannot disagree. |
| `GET /api/v1.1/discover/accounts/popular` | People to follow in Photos mode. |
| `GET /api/v1/places/search`, `/places/{id}`, `/places/{id}/statuses` | Geotagged posts. Optional. |

### Stories

Pixelfed-shaped, one image or video that expires after a day. Every route needs
a viewer; "not yours to see" and "there are none" are both **404**.

| Route | Use |
|---|---|
| `GET /api/v1/stories/carousel` | Own stories then followed accounts', oldest first, each with `seen`. |
| `GET /api/v1/stories/self` | Own stories; `view_count` filled only here and in the carousel. |
| `GET /api/v1/accounts/{account_id}/stories` | One account's. |
| `POST /api/v1/stories` | `media_id` (required), `caption` (≤500), `duration` (clamped 3–30 s). Max 40 live. |
| `POST /api/v1/stories/{id}/seen` | Idempotent; call as the carousel advances. |
| `DELETE /api/v1/stories/{id}` | Remove early. |

**Known asymmetry:** Pixelfed only fans stories out to instances it has
identified as Pixelfed, so stories *from* Pixelfed accounts do not arrive at a
Nextcloud Social instance. Stories will mostly be local and from other Social
instances. Do not present an empty carousel as an error.

### Media from Nextcloud Files

`POST /api/v1/media/from-file` — body `path` (relative to the viewer's own user
folder) and `description`. Attaches a file already on the Nextcloud without a
round trip through the device. Bytes are copied, not referenced. A traversal or
a folder is a **422**. This is a genuine Nextcloud-only advantage and is in the
composer. See [07-composer.md](07-composer.md) §6.

### Reading preference for sensitive media

| Route | Use |
|---|---|
| `GET /api/v1/preferences` | `reading:expand:media` is real here, with PeerTube's three NSFW policies under Mastodon's names: `show_all` (display), `default` (blur, blurhash showing, one press away), `hide_all` (not drawn at all — opening the post is what it takes). Also `posting:default:visibility`, `:sensitive`, `:language`. |
| `PUT /api/v1/preferences` | **Nextcloud extension.** Body `expand_media` (`expandMedia` up to 0.24.1, the released versions, so the app sends both) ∈ `show_all` \| `default` \| `hide_all` \| `''`. `''` means "follow the instance default" and is distinct from picking today's default. Anything else is a **422**. Answers the effective policy, the `choice`, and the `instance` default. |
| `GET`/`PATCH /api/v1/social/break_reminder` | **Aloha Social extension**, from the server's break reminder change of 2026-12-14 (read from the shared contract, not yet checked live): the person's own break reminder, `{"minutes": N}`, 0 for off, 30 until they choose; `PATCH` takes the same JSON body, 0 to 1440, anything else a 422, and answers what it kept. `GET /api/v1/preferences` carries it as `wellbeing:break_reminder_minutes`. 404 on other servers, where the app keeps the length on the device. |
| `GET /api/v1/social/feed_preferences` | **Aloha Social extension**, after 0.26.278, probed (404 before): `{"hide_replies": bool}`, see *Reply hiding* above; the app ignores that field. From 0.26.279 (read from source, `FeedDisplayService`) also `"thread_sort"`, read-only: `oldest` (the default), `newest`, `most-likes` or `random`, the reader's Bluesky `threadViewPref`, by which `/statuses/{id}/context` orders the replies to each post (`random` differs on every read). The thread asks it once per account (`ThreadRepository.threadOrder`), of Nextcloud Social only. |

The app must read this before showing any timeline and must honour all three
states. `reading:expand:spoilers` is always `false` here — a content warning is
not the same thing as sensitive media.

### Reactions, quotes, interaction policy

| Route | Use |
|---|---|
| `POST /api/v1/statuses/{nid}/react`, `/unreact`, `GET /reactions` | Emoji reactions (`EmojiReact`). A Misskey/Pleroma extension; Mastodon itself has none. Show the reaction row only when capability-detected. Before 0.26.280 Nextcloud Social takes Unicode emoji only; from 0.26.280 also `:shortcode:` for a custom emoji it publishes, whose reactions then carry its local `url` (a remote one stays a label without `url`). There the add-reaction menu offers the server's picker-visible custom emoji (`/api/v1/custom_emojis`, asked once per thread opened) after the Unicode ones. |
| `GET /api/v1/statuses/{nid}/quotes` | Quote posts of a status. |
| `PUT /api/v1/statuses/{nid}/interaction_policy` | Who may reply/boost/quote. |

### Other extensions used

`GET /api/v1/starter_packs`, `/{slug}` · `GET /api/v1/directories`,
`/directories/search` (other servers' directories) · `GET /api/v1/channels` ·
`GET /api/v1/memories/on_this_day` · `GET /api/v1/annual_reports` ·
`GET /api/v1/follow_graph` · `GET /api/v1/gifs`, `POST /api/v1/media/from-gif`.

All optional, all capability-gated, all after the media modes.

### The Bluesky bridge

Read from the server's code and the Apple app's shapes, not tried on a live
bridge (the dev instance has Bluesky off). Every route below takes the
Nextcloud session (the app password with `OCS-APIRequest: true`), and the app
offers them only on Nextcloud Social with the Nextcloud connection.

- **Whether it is there** — `GET /api/v1/social/bluesky/feeds` is the probe
  (`Bluesky.probe`): 404 means the server has Bluesky off, 403 with
  `code: account-not-set-up` that the reader's account is not set up (its
  `setup_url` is opened), 401 that the Nextcloud connection is needed; any
  other answer means Bluesky is there.
- **The reader's presence** — `GET /bluesky/identity` (404: not published),
  `POST /bluesky/state` (`active`), `POST /bluesky/publish-blocks`,
  `POST/DELETE /bluesky/handle` (a handle on the reader's own domain; a 403,
  password confirmation, opens the Social settings on the web),
  `POST /bluesky/follow-from` (`account`; 422 `import-in-progress` while one
  runs).
- **Feeds** — `GET/POST/DELETE /bluesky/feeds`, `GET /bluesky/feeds/suggested`;
  a feed reads as a timeline at `GET /api/v1/timelines/bluesky?feed=<at://…>`,
  in the server's order. It names no next page: the app goes further down with
  `max_id` the id of the page's last post, and a page with no posts is the end.
- **Discovery** — `GET /bluesky/trends`, `GET /bluesky/suggestions`,
  `GET /bluesky/starter-pack?pack=<bsky.app address or at://…>`, and
  `POST /bluesky/starter-pack/follow` with the pack and its members' DIDs,
  sent 25 at a time; the answers' `followed` and `failed` are added up.
- **Shared mute and block lists** — `GET/POST/DELETE
  /api/v1/social/moderation_lists` (`url` and `kind`, `mute` or `block`, to
  take one on, `uri` to let it go). Tried on the dev instance: the session
  passes the route's CSRF check with the OCS header.
- **An account's handle** — `account.bluesky` on an account where the server
  sends it, otherwise `GET /api/v1/account/{username}/info` for a local
  account, unauthenticated.

### PeerTube route translation

Nextcloud Social also translates a read-only slice of PeerTube's own API
(`/api/v1/videos`, `/api/v1/video-channels`, `/api/v1/config`,
`/api/v1/users/me`, `/api/v1/search/videos`, `/api/v1/videos/{id}/comment-threads`).

**Aloha Social does not use these.** They exist so that existing PeerTube
clients work. This app already has richer data through the Mastodon routes, and
mixing two id spaces (PeerTube's numeric ids are the post `nid`, but its
entity shapes differ) buys nothing. Documented here so nobody adds them later
thinking they are needed.

## 3. Hard limits to respect

| Limit | Value on Nextcloud Social | Where to read it |
|---|---|---|
| Status length | 5000 characters | `configuration.statuses.max_characters` |
| Attachments per status | server-stated | `configuration.statuses.max_media_attachments` |
| URL cost | server-stated | `configuration.statuses.characters_reserved_per_url` |
| Image upload | 10 MB default | `configuration.media_attachments.image_size_limit` |
| Video upload | 2048 MB default | `configuration.media_attachments.video_size_limit` |
| Allowed MIME types | server-stated | `configuration.media_attachments.supported_mime_types` |
| Poll options / length / expiry | server-stated | `configuration.polls.*` |
| Page size | default 20, **capped at 50** | — |
| Blocks/mutes page size | default 40 | — |

Never hardcode any of these. Read them from `/api/v2/instance`, fall back to
`/api/v1/instance`, and fall back to Mastodon's documented defaults only if
both fail. The composer's character counter, the media picker's limits, and the
upload pre-flight all read from this one source.

## 4. Capability detection

`ServerCapabilities` is computed once per account at sign-in, refreshed on app
launch and every 24 h, and persisted. Never inferred from a hostname.

```swift
struct ServerCapabilities: Sendable, Codable, Equatable {
    var apiBase: URL                 // resolved; see 03 §2
    var softwareName: String         // from nodeinfo; "nextcloud social", "mastodon",...
    var softwareVersion: String
    var mastodonAPIVersion: Int?     // api_versions.mastodon

    // Transport
    var streamingURL: URL?           // instance.urls.streaming_api, nil when {}
    var webPushVAPIDKey: String?     // nil when ""

    // Mastodon 4.x surfaces
    var groupedNotifications: Bool   // /api/v2/notifications
    var notificationPolicy: Bool
    var filtersV2: Bool
    var editHistory: Bool
    var translation: Bool            // configuration.translation.enabled
    var translationLanguages: [String: [String]]

    // Nextcloud Social extensions
    var onlyMediaFilter: Bool
    var onlyVideoFilter: Bool
    var onlyNewsFilter: Bool
    var hlsLadder: Bool              // any attachment seen with hls_url != nil
    var watchPositions: Bool         // /api/v1/videos/continue
    var stories: Bool
    var collections: Bool
    var emojiReactions: Bool
    var quotePosts: Bool
    var mediaFromNextcloudFiles: Bool
    var preferencesWrite: Bool       // PUT /api/v1/preferences

    // Server-stated limits
    var limits: ServerLimits
}
```

Detection order, all of it tolerant of failure:

1. `GET /.well-known/nodeinfo/2.1`, falling back to `2.0`, for
   `software.name` / `software.version`. This is served at the **domain root**
   on Nextcloud Social even when the API is not. Social names itself
   `aloha-social` from 0.26.280 and `nextcloud-social` before (`Nextcloud
   Social` on old releases); all three are Nextcloud Social to the app.
2. `GET {apiBase}/api/v2/instance`, falling back to `/api/v1/instance`. Gives
   limits, `urls`, `configuration`, `api_versions`, `vapid_key`.
3. Cheap `HEAD`/`GET` probes with `limit=1` for the extension routes that have
   no announcement: `/api/v1/videos/continue`, `/api/v1/stories/carousel`,
   `/api/v1/collections`. 200 → available; 404 → absent; 401 → available but
   unauthorised (treat as available).
4. `only_media` / `only_video` / `only_news` are probed by requesting
   `/api/v1/timelines/public?limit=1&only_video=true` and checking for a **422**
   (Mastodon accepts unknown query parameters silently, so absence of 422 is
   not proof — additionally gate on `softwareName == "nextcloud social"` for
   `only_video` and `only_news`, which are this app's own). `only_short` is
   not probed: `/api/v2/config` `features.shorts` announces it.
5. `hlsLadder`, `emojiReactions` and `quotePosts` are latched on first sighting
   of the relevant field in a decoded entity, and persisted.

**Rule: a capability that cannot be determined is treated as absent.** The app
must be fully usable with every flag false.

## 5. Pagination

Cursor-based. `limit`, `max_id`, `min_id`, `since_id`. Default 20, cap 50.

The `Link` header is the only cursor the app reads:

```
Link: <…/api/v1/timelines/home?limit=20&max_id=41>; rel="next",
      <…/api/v1/timelines/home?limit=20&min_id=60>; rel="prev"
```

- `next` is sent only while a further page may exist. **A page shorter than
  `limit` is the last one.**
- `prev` is sent whenever the page is not empty.
- On Nextcloud Social after 0.26.278 an account's page with no `next` is not
  the end while it carries `X-Social-Profile-Filling: 1` (see Filling above).
- Every filter the caller sent survives into both links — so following `next`
  preserves `only_video` and friends automatically. **Follow the URL; do not
  rebuild it.**

Routes that send no `Link` header and must be paged manually or not at all:
`/api/v1/blocks`, `/api/v1/mutes` (no cursor at all), `/api/v1/scheduled_statuses`,
and any remote follower collection.

`/api/v1/followed_tags` pages on the followed-tag row id, not a status id.

`/api/v1/notifications` drops entries whose sub-type has no Mastodon name, so a
page can be shorter than `limit` while more remain — the server accounts for
this and still sends `next`. Trust the header, not the count.

## 6. Errors

```swift
enum APIError: Error, Sendable {
    case unauthorised           // 401 — token revoked or missing
    case forbidden              // 403 — scope or permission
    case notFound               // 404
    case unprocessable(String)  // 422 — validation; message is user-facing
    case rateLimited(retryAfter: TimeInterval?)   // 429
    case server(status: Int, body: String?)       // 5xx
    case decoding(underlying: Error, context: String)
    case transport(URLError)
    case cancelled
}
```

Mastodon-shaped errors are `{"error": "...", "error_description": "..."}`.
Nextcloud Social's Custom Local API uses a different envelope
(`{"result": …, "status": 1}`) — the app touches only two of those routes
(`/api/v1/global/accounts/search`, `/api/v1/global/tags/search`) and must
decode them separately. Prefer `/api/v2/search` and
`/api/v1/accounts/search` for everything; the global ones are for finding
people on *other* servers.

**401 handling:** a revoked token returns
`{"error": "the access_token was revoked"}`. On 401 the app marks the account
as needing re-authentication, stops all polling for it, keeps its cached data,
and shows a non-destructive "Sign in again" banner. It must never silently
delete the account or its cache.

**422 handling:** the message is written for a human and is shown verbatim,
prefixed by what the app was trying to do.

**Rate limiting:** `/api/oembed`, `/api/v1/instance/peers`,
`/api/v1/instance/activity`, media uploads, `/media/playlist/*`, OAuth token and
revoke are all rate-limited, some per anonymous caller. On 429 back off with
`Retry-After` if present, otherwise exponential with jitter, and never retry a
write automatically.

## 7. Endpoint inventory used by the app

Grouped by the feature that needs it. `{base}` is the resolved API base.

**Session** — `POST /api/v1/apps` · `GET /oauth/authorize` · `POST /oauth/token` ·
`POST /oauth/revoke` · `GET /.well-known/oauth-authorization-server` ·
`GET /api/v1/apps/verify_credentials` · `GET /api/v1/accounts/verify_credentials`

**Instance** — `GET /api/v2/instance` · `GET /api/v1/instance/` ·
`/instance/rules` · `/instance/extended_description` · `/instance/privacy_policy` ·
`/instance/terms_of_service` · `/instance/translation_languages` ·
`GET /api/v1/custom_emojis` · `GET /api/v1/preferences` · `PUT /api/v1/preferences` ·
`GET /api/v1/instance/peers` · `/instance/activity` · `/instance/domain_blocks`
(all three public, and all three may legitimately answer with nothing)

**Timelines** — `GET /api/v1/timelines/{home|public|direct|favourites}/` ·
`/timelines/tag/{hashtag}` · `/timelines/list/{id}` · `/timelines/link` ·
`GET /api/v1/favourites/` · `GET /api/v1/bookmarks` · `GET /api/v1/conversations` ·
`POST /api/v1/conversations/{id}/read` · `DELETE /api/v1/conversations/{id}` ·
`POST /api/v1/conversations/read_all` · `GET /api/v1/conversations/unread_count`

**Statuses** — `GET /api/v1/statuses/{id}` · `/context` · `/history` ·
`/source` · `/favourited_by` · `/reblogged_by` · `/quotes` · `/reactions` · `/delivery` ·
`PUT /api/v1/statuses/{id}/interaction_policy` · `POST /api/v1/statuses/{id}/quotes/{quoting}/revoke` ·
`POST /api/v1.1/compose/tag` · `/compose/tag/untagme` ·
`POST /api/v1/statuses` · `PUT /api/v1/statuses/{id}` ·
`DELETE /api/v1/statuses/{id}` · `POST /api/v1/statuses/{id}/{favourite|unfavourite|reblog|unreblog|bookmark|unbookmark|pin|unpin|mute|unmute}` ·
`POST /api/v1/statuses/{id}/translate` · `/react` · `/unreact` ·
`POST /api/v1/polls/{id}/votes` · `GET /api/v1/polls/{id}`

**Scheduled** — `GET/PUT/DELETE /api/v1/scheduled_statuses[/{id}]`

**Accounts** — `GET /api/v1/accounts/{id}` · `/statuses` · `/followers` ·
`/following` · `/featured_tags` · `/lists` · `GET /api/v1/accounts/relationships` ·
`/accounts/lookup` · `/accounts/search` · `/accounts/familiar_followers` ·
`POST /api/v1/accounts/{id}/{follow|unfollow|block|unblock|mute|unmute|note|pin|unpin|remove_from_followers}` ·
`PATCH /api/v1/accounts/update_credentials` ·
`GET/POST/DELETE /api/v1/follow_requests…` · `GET /api/v1/blocks` · `/mutes` ·
`GET/POST/DELETE /api/v1/domain_blocks` · `GET /api/v1/endorsements`

**Notifications** — `GET /api/v2/notifications` · `/{group_key}` ·
`/{group_key}/accounts` · `POST /api/v2/notifications/{group_key}/dismiss` ·
`GET /api/v2/notifications/unread_count` · v1 equivalents as fallback ·
`GET/PATCH /api/v2/notifications/policy` (v1 fallback) ·
`GET /api/v1/notifications/requests…` · `GET/POST /api/v1/markers`

Nextcloud Social has notification types of its own (`story:react`,
`story:comment`, `tagged`, `bluesky:…`) and, from 0.26.251, leaves them out of a
page asked for with a token unless `types[]` names them, on v1, v2 and the v2
`unread_count` alike (v1 `unread_count` counts every type; the stream sends
every type). Of these the app shows `bluesky:starterpack_joined` (since
0.26.171): someone joined Bluesky with the reader's starter pack; `account` is
who, `status` is null, nothing else is carried, and it never groups. It also
shows `bluesky:repost_liked` and `bluesky:repost_reposted` (someone liked or
reposted the reader's repost, `status` the repost) and `bluesky:verified` and
`bluesky:unverified` (a verifier verified the reader or took it back). So on
Nextcloud Social a request for every kind names each kind the app shows in
`types[]`, the v2 unread count too; an older server ignores a type it does not
know. Elsewhere no `types[]` is sent. Nextcloud Social's Web Push has no title
for it and sends none; the app raises it from its poll.

**Link previews** — `GET /api/v1/statuses/{id}/card`, on the **detail screen
only**. The card is inlined in the status entity everywhere else; asking makes
the server build and cache one for a post that had none, so a timeline that
asked per row would be a request storm for a decoration. `{}` for a post with
no link is Mastodon's answer, not an error.

**Search & discovery** — `GET /api/v2/search` · `GET /api/v1/trends/{tags|statuses|links}` ·
`GET /api/v2/suggestions` · `DELETE /api/v1/suggestions/{id}` ·
`GET /api/v1/directory` (the instance's own profile directory, ordered `active`
or `new`; its `local` parameter is accepted by the server and ignored, so it is
not sent) · `GET /api/v1/tags/{hashtag}` · `/follow` · `/unfollow` ·
`GET /api/v1/followed_tags` · `GET/POST/DELETE /api/v1/featured_tags…` ·
`GET /api/v1/follow_graph` · `/follow_graph/status`

**Places** *(Aloha Social)* — `GET /api/v1/places/search` · `GET /api/v1/places/{id}/statuses`

**Lists** — `GET/POST/PUT/DELETE /api/v1/lists[/{id}]` ·
`GET/POST/DELETE /api/v1/lists/{id}/accounts`

**Filters** — `GET/POST/PUT/DELETE /api/v2/filters[/{id}]` and its keywords and
statuses sub-resources

**Media** — `POST /api/v2/media` (fallback `/api/v1/media`) ·
`PUT /api/v1/media/{id}` · `GET /api/v1/media/{id}` ·
`POST /api/v1/media/from-file` *(Nextcloud)*

**Video** *(Nextcloud)* — `POST/DELETE /api/v1/statuses/{id}/watched` ·
`GET /api/v1/videos/continue` · `GET /media/hls/{uuid}/master.m3u8` ·
`GET /media/playlist/{nid}`

**Stories** *(Nextcloud)* — `GET /api/v1/stories/carousel` · `/self` ·
`GET /api/v1/accounts/{id}/stories` · `POST /api/v1/stories` ·
`POST /api/v1/stories/{id}/seen` · `DELETE /api/v1/stories/{id}` ·
`POST /api/v1.1/stories/self-expire/{id}` ·
`GET /api/v1.2/stories/{carousel|viewers|reactions|mention-autocomplete}` ·
`POST /api/v1.2/stories/{react|comment}` — the v1.2 routes are Pixelfed's and
name the story in a **`sid` parameter**, never in the path

**Collections** *(Nextcloud)* — `GET/POST/PUT/DELETE /api/v1/collections[/{id}]` ·
`GET/POST /api/v1/collections/{id}/items`

**Safety** — `POST /api/v1/reports` · `GET /api/v1/announcements` ·
`POST /api/v1/announcements/{id}/dismiss` ·
`PUT/DELETE /api/v1/announcements/{id}/reactions/{name}`

**Your year** — `GET /api/v1/annual_reports` · `/{year}` · `/{year}/state` ·
`POST /api/v1/annual_reports/{year}/{generate|read}`

**Account deletion** *(Nextcloud session, not a bearer token)* —
`POST /api/v1/account/delete`, sent with the Nextcloud **app password** as HTTP
Basic. See [03-auth-and-accounts.md](03-auth-and-accounts.md), Signing out and deleting.

**Direct messages** — `GET /api/v1.1/direct/compose/mutuals`, the people a
message can be started with. The rest of Pixelfed's `direct/thread` family —
`GET /thread`, `POST /thread/send`, `DELETE /thread/message` — is deliberately
**not** used: it is a second representation of the same direct statuses the
Messages screen already reads, writes and deletes through Mastodon's own routes,
and two code paths over one set of posts is how the two drift.

### Served, and deliberately not called

- `GET /api/oembed` — for *other websites* embedding a post, not for a client.
  It serves local public posts only and answers `type: link` with an author and
  a provider, which is strictly less than `/api/v1/statuses/{id}` already gives.
- `GET /api/saved_searches/list.json` — returns a hardcoded `[]`. Recent
  searches are kept on the device, which is the feature it looks like.
- `POST /api/v1/statuses/{id}/dislike`, `/undislike` — PeerTube's thumbs-down,
  through the same action route as favourite, answering with the status; 422
  on a post that is no video. Up to 0.26.278 `disliked` read false on every
  status, so a dislike could not be seen or taken back after the next read; the
  watch page offers the toggle only on later builds
  (`ServerCapabilities.dislikes`) and shows the count on every build.

**Moderation** *(Nextcloud administrator only, checked per route)* —
`GET /api/v1/admin/reports[/{id}]` ·
`POST /api/v1/admin/reports/{id}/{resolve|reopen|assign_to_self|unassign}` ·
`GET /api/v1/admin/accounts[/{id}]` ·
`POST /api/v1/admin/accounts/{id}/{action|unsilence|unsuspend|unsensitive}` ·
`DELETE /api/v1/admin/accounts/{id}` (the account's posts, offered on a
suspended account) · `PUT /api/v1/admin/reports/{id}` (`category` only) ·
`GET /api/v1/admin/tags` (the decisions; the rejected ones list as kept off the
trends, and letting one trend again is the trend `approve`) ·
`POST /api/v1/admin/{measures|dimensions|retention}` (the Activity tab, shown
for `VIEW_DASHBOARD`: five instance-wide measures over 30 days, `servers` and
`software_versions`, six monthly cohorts; `active_users` sums each day's
posters, so the tab shows it as a day's average) ·
`GET /api/v1/admin/trends/{tags|statuses|links}` ·
`POST /api/v1/admin/trends/{kind}/{id}/{approve|reject}` ·
`GET/POST /api/v1/admin/{domain_blocks|domain_allows|ip_blocks|email_domain_blocks}` ·
`DELETE /api/v1/admin/{…}/{id}`. A domain block is `suspend` or `silence`
(Mastodon's `noop` is a 422); an IP block goes out as `no_access`, the only
severity the server honours, and a range wider than the server allows or one
holding the caller's own address is refused. Every Social moderator may use the
admin API (`AdminApiControllerBase::initAdmin`). `PUT /api/v1/admin/tags/{id}`
is served and not called: it records the same decision as the trend routes.

**Moving and importing** —
`GET /api/v1/migration/imports` · `DELETE /api/v1/migration/imports/{id}` (a
finished import only; a running one is a 404, and nothing cancels one) ·
`POST /api/v1/migration/{follows|blocks|mutes|lists|bookmarks|domain_blocks}`
(multipart `file`; **202** `{"import": job}`, 409 `import-running` while one of
that kind runs, 413 `file-too-large`) · `GET /api/v1/migration/export/{kind}`,
`bookmarks` and `domain_blocks` among the kinds · `GET/POST/DELETE
/api/v1/migration/aliases` · `GET /api/v1/migration/announcement` (`handle`,
`url`, `text`; the app read an `address` before) · `GET /api/v1/migration/move` ·
`POST /api/v1/migration/move-in/inspect` · `POST /api/v1/migration/move-in`
(202 `{"import": job}` of kind `move_in`). Aliases, the announcement and the
move status take the Nextcloud session alone. `POST` and `DELETE
/api/v1/migration/move` carry `#[PasswordConfirmationRequired]`, which an app
password does not satisfy (403 "Password confirmation is required", tried on a
live instance), so moving away and undoing a move open the server's migration
page in the browser, as does finishing an authorized move, whose callback lands
in the browser session.
