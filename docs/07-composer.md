# 07 — Composer

## On Android

This is the Apple app's specification, carried over as the product contract for Android. Where it names an Apple mechanism, read its Android counterpart from the table below; where it states a server fact, the facts below, verified against a live Nextcloud Social 0.26.97 instance, win.

| Topic | Android |
|---|---|
| Opening | The first post's text takes the focus and the keyboard as the composer opens, so writing starts at once. |
| Attaching | One toolbar button, Attach, opens a sheet of large named tiles in place of the spec's row of icons: Gallery, File, Photo, Video, a short of each set length, Paste, and where the server offers them GIF and Nextcloud. |
| Pickers | Photo Picker (`PickVisualMedia`) and the Storage Access Framework; no storage permission. |
| Processing | Media3 `Transformer` for HEIC/MOV conversion and trim; filters are `ColorMatrix` values. |
| Uploads | A WorkManager worker in the foreground with an ongoing progress notification (`ProgressStyle`, with `setProgress` beneath it), updated at most twice a second, with a Cancel action. Each file of each account is one unique upload: a draft reopened while its file is still going out joins that upload, one that finished or was cancelled meanwhile is taken as it is, and one that failed is tried again; otherwise only "Upload again" starts over. A kept draft's uploads go on after the composer closes and stop when the draft is deleted; a post handed to the outbox leaves them to the outbox. A new author uploads the files again, as a media id belongs to the account that uploaded it. Mastodon has no idempotency key and no resumable upload for media, so an upload cut off half way starts over; multipart requests have no call timeout, only the connect and read timeouts. |
| Nextcloud files (§6) | With the Nextcloud connected, the Files browser (`FilesBrowser`, `FilesViewModel`): a breadcrumb, folders first, sorted by name, date or size, back going up a folder, and files picked up to the room the post has left. A file the post cannot take is shown greyed with why: end-to-end encrypted, shared without the right to read it (Nextcloud's `G` permission; `R` is re-sharing), a type the server does not advertise, or over its limit for the kind. The check is the composer's preflight, made as `media/from-file` makes it on a copy it takes as it is, so what an upload would have shrunk or converted is refused. Previews are the server's (`index.php/core/preview` by file id and etag), fetched with the app password from the Nextcloud's own origin only. "Upload here" puts a device file into the folder shown as a background job, then picks it. What is picked goes to `POST /api/v1/media/from-file` by path, so no bytes leave the server. `media/from-file` is a Nextcloud-session route: it goes with the app password, since Social answers a bearer token with 403 from 0.26.215 on (reading the files is more than a client token is granted). Without the connection the picker says attaching needs it and offers to connect; with it, a path can still be typed from the browser's menu. |
| AI alt text (§5) | Not built; see [10-intelligence.md](10-intelligence.md). |
| Server facts | `Idempotency-Key` is honoured for an hour; `scheduled_at` needs five minutes' lead; the place picker stays hidden until the server stores places. |
| Shorts that last a day | An "Only for 24 hours, for my followers" switch where the server has them (the API's stories) and the post is new and alone (no thread, poll, schedule, reply or edit), with at most 500 characters, holding one picture or video, or nothing but its words drawn as a card (the card's own renderer, square). The medium goes through the composer's own preparation and upload; the text is the caption, which is also how a screen reader reads a card. A picture or a card shows for 5, 10 or 15 s, picked under the post; a clip plays to its end (30 s is sent, which the server clamps). Such a short never waits in the outbox. When the account already has as many shorts up as the server allows, Social (0.26.276 on) refuses with the code `shorts-full` and its `limit`, and the composer says so in the reader's language with the number; any other refusal shows the server's words. A short's picture takes stickers, as in the Apple app: eight emoji and words of up to 60 characters, laid over the picture, dragged into place, and moved or removed by a screen reader's custom actions. The server keeps no stickers, so they are drawn into the picture before it is shared, every size measured from the picture's shorter side by the same numbers as the preview, and from the picture as it was before any stickers; an unchanged try uploads nothing again. A picture they cannot be drawn into stops the short. Videos, GIFs and Nextcloud files take none. |
| Held for review | Since Social 0.20.x (read from source, `24c8ea49c`) `POST /statuses` goes through the server's review, and from 0.26.294 (`5239af594`) a scheduled post does too when it is scheduled; one a rule holds answers 422 with `held_for_review: true`, the rule as a code under `reason` (`first_post`, `links`, `mentions`, `repeat`; `video` from 0.21.0) and the held request under `held_post`. The request is kept, so it counts as sent: the composer closes and a toast says the post waits for a moderator. Nothing can answer a post that is not out, so a thread stops there; the posts after the held one stay as the draft in its place (a new thread answering nothing, without the opening post's poll, quote or time, their media kept), and the toast says so. A post written again that is held leaves its original up, since nothing replaces it yet and nothing deletes it once a moderator approves the new one; the toast and the notification tell the writer to delete it then. The outbox treats it the same, never retrying, and tells the writer in a notification whose tap opens that draft. The five rule codes are explained in a sentence of the reader's language after the message; an unknown code adds nothing, and the server's own sentence, English only, is not shown. Any other 422 is refused as before. |

---

## 1. Shape

One composer, presented as a sheet on iPhone, a sheet or a dedicated window on
iPad, and always a separate window on Mac (`⌘N` from anywhere, `⌘⏎` to post).
Not available on tvOS. On watchOS only a reduced reply composer (dictation,
scribble, emoji, canned responses).

```
┌─────────────────────────────────────────────┐
│ Cancel        [avatar ▾ account]      Post  │
├─────────────────────────────────────────────┤
│ ⚠ Content warning                          │  ← shown when enabled
├─────────────────────────────────────────────┤
│ Replying to @bob — "original text…"        │  ← reply context, collapsible
├─────────────────────────────────────────────┤
│ What's happening?                           │
│                                             │
├─────────────────────────────────────────────┤
│ [thumb][thumb][+]           ALT ALT         │  ← media strip
├─────────────────────────────────────────────┤
│ ▣ Poll                                      │  ← when added
├─────────────────────────────────────────────┤
│ 📷 🎞 📊 ⚠ 🌐 😀 ✨ 📎        1 ▾    4 812  │  ← toolbar, thread index, counter
└─────────────────────────────────────────────┘
```

Toolbar, left to right: add media · record video · poll · event · content warning ·
visibility · emoji · Intelligence · attach from Nextcloud. Right: thread
position, character counter.

## 2. Text entry

- `TextEditor` with a custom `NSTextContentStorage`-backed highlighter that
  colours mentions, hashtags and URLs live without re-laying out on every
  keystroke.
- **Autocomplete** triggered by `@`, `#` and `:`:
  - `@` → `GET /api/v1/accounts/search?q=…&resolve=false&limit=8`. This route
    specifically — no client substitutes `/api/v2/search` for it, and Nextcloud
    Social serves it precisely because a composer needs it.
  - `#` → `GET /api/v2/search?type=hashtags` plus local recent tags.
  - `:` → the instance's `/api/v1/custom_emojis`, cached 24 h, grouped by
    `category` where present. Only emojis marked `visible_in_picker` are listed
    — but a hidden shortcode typed by hand still renders, so never reject one.
  - Debounced 250 ms, cancelled on further typing, results cached per query for
    the session.
- **Character counter** reads `configuration.statuses.max_characters` (5000 on
  Nextcloud Social, 500 on stock Mastodon) and
  `characters_reserved_per_url`, and counts a URL as that fixed cost. The
  spoiler text counts against the same budget, as Mastodon does. Over-length
  disables Post and the counter turns destructive.
- Language: defaults from `preferences["posting:default:language"]`, falls back
  to the device language, overridable per post from a picker.

### The three games

`/dice`, `/flip` and `/pick`, a port of Nextcloud Social's
`src/utils/composerCommands.js` and deliberately a faithful one — a post written
here and a post written in the web app must say the same thing.

Each is **replaced by its result before the post is sent**, so what travels is
plain text ("🎲 4", "🪙 heads", "🎯 pizza") and a Mastodon reader sees exactly
what a reader here sees. Nothing is rolled on the server and nothing can be
re-rolled afterwards: the result is part of what was posted. A command is only a
command at the start of a line or after a space, so a link containing `/dice` is
left alone; `/dice` takes an optional number of sides, clamped to 2…1000;
`/pick` runs to the end of its line and takes commas, or " or " when there are
none, up to 20 options, and is not a game with fewer than two. A hint under the
box says which games a post has to play; it never shows a number, because the
roll happens once, at the moment of posting.

### A short post as a card

Up to 120 characters, with nothing attached and no poll, can go out drawn big on
colour — six backgrounds, the first in the writer's own hue. Nextcloud Social's
`ShortComposerDialog.vue` and `textCard.js`.

Drawn to a 1080×1080 picture and uploaded as an ordinary attachment rather than
invented as a new kind of post, so it federates as what it looks like. The words
travel three ways: as the post, as the picture's description, and in the picture
— so nothing is lost on a server that only sees text, and a screen reader gets
the post rather than "image". The same SwiftUI view is both the preview and what
is rendered, so the two cannot drift. **A card that cannot be drawn stops the
post**, as the web's does: quietly becoming a plain post the writer did not
choose is worse than saying so.

## 3. Visibility and content warnings

- Visibility: Public · Unlisted · Followers only · Direct. Default from
  `preferences["posting:default:visibility"]`. A reply **cannot be less
  restrictive than the post it replies to**; the picker clamps and says why. A
  reply to a public post starts out public like it, or narrower where the
  writer's own default is; *Unlisted replies to public posts* in Writing, off
  until chosen, starts those unlisted.
- Direct replies lock to Direct and show the participant list.
- Content warning: a toggle that reveals the `spoiler_text` field; a setting
  makes it always visible. `sensitive` is set automatically when a CW is present
  and can be set independently for media.
- Interaction policy (`PUT /api/v1/statuses/{nid}/interaction_policy`) where
  the capability is present: who may reply, boost, quote. Presented as three
  pickers behind a disclosure, not on the main surface.

## 4. Media

- Up to `configuration.statuses.max_media_attachments`, enforced before the
  picker opens.
- Sources: Photos picker (`PhotosPicker`, limited-library aware), Files, camera
  (photo and video), screen-recorded clips on Mac, drag-and-drop on iPad/Mac,
  paste, and **Nextcloud Files** (§6).
- **Pre-flight against the server's real limits** before upload: MIME type in
  `configuration.media_attachments.supported_mime_types`, size under
  `image_size_limit` (10 MB default) for images and `video_size_limit`
  (2048 MB default) for video. Two different ceilings, because the server reads
  an image whole into memory and copies a video a chunk at a time. Exceeding
  either produces an in-app explanation and an offer to downscale or trim —
  never a server 422 the person has to interpret.
- **HEIC/HEIF and ProRAW are transcoded to JPEG** before upload unless the
  server's supported types include them. Live Photos post as the still.
- Upload via `POST /api/v2/media` (fall back to `/api/v1/media` on 404), one at
  a time with a concurrency cap of 2, on a **background `URLSession`** so an
  upload survives the app being suspended, driving a **Live Activity** on iOS
  showing per-file progress.
- Uploaded media is not public until a post attaches it and that post is public
  or unlisted — the server decides this, and the composer must not imply the
  file is already shared.
- Note the server's mime sniffing runs **after** the declared-type check, so a
  file that lies about its type is refused at upload with a 422. Surface it as
  "That file isn't the type it claims to be."

### Adjustments

The seven Nextcloud Social offers, with the same names and the same numbers as
its `imageFilters.js`: Original, Mono, Noir, Warm, Cool, Vivid, Faded, Sepia.
Deliberately mild — a filter that cannot be undone after upload should not be
the kind that ruins a photograph.

The preview is a shader over the thumbnail already on screen, so flicking
through the row costs nothing; only Save redraws the pixels, through Core Image.
JPEG in, JPEG out at quality 0.92; PNG stays PNG so a screenshot does not gain a
black background where its alpha was; GIF and animated WebP are left alone,
since they would come back as their first frame. Never throws: a filter is a
decoration, and losing somebody's upload because Core Image would not cooperate
is not a trade worth making.

The picture as it was chosen is kept **on disk**, not in memory — ten at this
server's ceiling is a hundred megabytes — so a second filter is applied to the
original rather than stacked on the first. Baking one in is a second upload,
because no route replaces the bytes behind a media id; the description is
carried across and the old attachment is simply dropped for the server's own
media sweep to collect.

### Alt text

- Every attachment shows an **ALT** badge: filled when a description exists,
  outlined when it does not.
- A setting, **on by default**, warns before posting when any attachment lacks a
  description. It warns; it never blocks.
- Editing an alt text after upload uses `PUT /api/v1/media/{id}`.
- Alt text travels as the ActivityPub `name`, both directions — so what is
  written here is what a remote reader gets.
- The AI alt-text generator ([10-intelligence.md](10-intelligence.md)) fills
  the field as an editable draft, clearly marked as generated, never posted
  unreviewed.

### Video and short video

- **Record** from the composer: standard camera for landscape/long video, and a
  dedicated **vertical capture** mode for shorts (portrait-locked, 15/30/60 s
  presets, a hold-to-record button, tap-to-flip).
- **Trim** before upload with an `AVPlayer`-backed scrubber and handle pair,
  exported with `AVAssetExportSession` at a preset chosen from the file size
  ceiling. A video that cannot be brought under the ceiling is refused with the
  ceiling stated.
- Optional client-side downscale presets (Original / 1080p / 720p) shown with
  their resulting file size before upload.
- A short posted from vertical capture gets `#shorts` appended only if the
  person opts in, once, with a remembered choice — never silently.

## 5. Polls, threads, drafts, scheduling

- **Polls**: 2 to `configuration.polls.max_options` options,
  `max_characters_per_option` enforced, multiple choice toggle, hide-totals
  toggle, expiry picker bounded by `min_expiration`/`max_expiration`.
  A poll and media are mutually exclusive, as Mastodon requires.
- **Events**: on Nextcloud Social from 0.26.279 (read from source, `7bf0facf4`;
  nothing announces it, so the version decides), a calendar toggle beside the
  poll makes the opening post an event: a title and a start (both required), an
  optional end after the start and an optional place, picked with the schedule
  picker's day and time dialogs without its five-minute floor. A post is an
  event or has a poll, never both, as the server answers 422 to both. The post
  is held until the title and start are set and the end comes after the start,
  with the reason under the section. It goes out as the form fields
  `event[name]`, `event[start_time]`, `event[end_time]` and
  `event[location]`, times in UTC to the second (the server reads ISO 8601 with
  fractional seconds and an offset, and keeps it in UTC to the second), and
  stays with the draft, the outbox and a scheduled post. An edit sends
  no `event`, which keeps the one the post has; the editor does not load an
  event to change it, and offers none while editing. Delete & Redraft carries the
  event over, its times as posted even when past: the server decides on them.
  Its status (confirmed, tentative, cancelled) goes as `event[status]` from
  0.26.280 (read from source, `f4b4cfdd6`); before, the server drops it, so a
  cancelled event is left out of the redraft, with a note saying so, rather
  than posted as going ahead.
- **Threads**: a segmented composer. Each segment is its own text area with its
  own media, CW and poll. Posting chains them: the first `POST /api/v1/statuses`
  returns an id, each subsequent post sends `in_reply_to_id` of the previous.
  A failure mid-thread stops, keeps what posted, and offers Retry from the
  failed segment — it must never post a duplicate. Optional auto-numbering
  ("1/5") appended at post time, off by default.
- **Drafts**: `DraftRecord` in SwiftData, autosaved every 2 s of inactivity and
  on dismissal. A dismissed non-empty composer offers Save Draft / Discard /
  Keep Editing. Drafts list is reachable from the composer and from Settings.
  Drafts carry their media as **local file references plus any already-uploaded
  `media_id`s** — re-opening a draft does not re-upload what is already on the
  server unless the id has expired.
- **Scheduled posts**: where `POST /api/v1/statuses` accepts `scheduled_at`
  (Nextcloud Social runs a cron for these). A date picker with a minimum of
  +5 minutes. Scheduled posts are managed from a list backed by
  `GET/PUT/DELETE /api/v1/scheduled_statuses` — note this route sends **no
  `Link` header**, so it is fetched whole and not paged.
- **Idempotency**: every `POST /api/v1/statuses` carries an
  `Idempotency-Key` header holding a UUID generated when the composer opened
  and regenerated only when content changes. This is what makes retry-on-timeout
  safe, and it is not optional.

## 6. Attach from Nextcloud Files

Where `capabilities.mediaFromNextcloudFiles`.

`POST /api/v1/media/from-file` with `path` relative to the person's own user
folder and `description`. The bytes are copied server-side, so a picture already
on the Nextcloud never travels to the phone and back — on a 200 MB video over a
mobile connection this is the difference between possible and not.

- Where the person has connected their Nextcloud (Settings → Nextcloud, which
  runs Login Flow v2 and grants an app password), the picker is a real WebDAV
  browser over `/remote.php/dav/files/{loginName}/`: folders, thumbnails from
  Nextcloud's own preview endpoint, and only the file types this server's
  `supported_mime_types` accepts. See
  [03-auth-and-accounts.md](03-auth-and-accounts.md), The Nextcloud underneath.
- The request goes with the app password (`OCS-APIRequest: true`): Social refuses a
  bearer token on this route with 403 from 0.26.215 on. Without the connection,
  the picker says attaching needs it and offers to connect.
- A traversal, a folder, or a missing file is a 422 — surfaced as "That file
  isn't in your Nextcloud files".
- The same MIME filter, size ceiling and resizing apply as to an upload.

## 7. Offline and failure

- Posting offline queues the status in `DraftRecord` with `queuedForSend = true`
  and a visible "Will post when you're back online" state.
- The send queue drains on connectivity return, in order, one at a time, with
  the stored idempotency key.
- A queued post can be edited or cancelled before it sends.
- A send that fails with 422 surfaces the server's message and reopens the
  composer with everything intact; a 422 that holds the post for review is no
  failure (see "Held for review" above).
- A send that fails with 401 pauses the queue for that account and prompts
  re-authentication rather than discarding anything.

## 8. Editing

- `PUT /api/v1/statuses/{id}` with the same fields as JSON, plus
  `media_attributes` for alt-text-only changes. `media_ids` is always the post's
  whole attachment list in order, and an empty list when the writer took every
  attachment off: a form cannot send an empty list, and a left-out `media_ids`
  keeps the attachments as they were. An edit that leaves the media as the post
  had them leaves `media_ids` out (see the edited-media row of
  [02-server-api.md](02-server-api.md)).
- On Nextcloud Social before 0.26.279, which ignores `media_ids` on an edit, the
  media are locked while editing: nothing can be attached, taken off or moved,
  only described, and a line under the edit note says so. Otherwise a picture
  the writer took off would stay published.
- A post edited on Nextcloud Social 0.26.279 to 0.26.298 may serve its media
  with an empty `id`, which 0.26.299 no longer makes but does not repair (read
  from source, `1531f1147`). An edit naming such media is refused with 422, so
  the composer locks the media of such a post on every server as above, their
  descriptions too, says so in a line of its own, and the edit sends neither
  `media_ids` nor `media_attributes`.
- The composer in edit mode fetches `/api/v1/statuses/{id}/source` for the
  original plain text and spoiler — never the rendered HTML.
- Editing shows a note that followers will see the post was edited, and the
  edit appears in `/history`.
- **Delete & Redraft** is a distinct action: it fetches `/source`, opens a fresh
  composer prefilled, and deletes the original only after the new one posts
  successfully. Media with an empty `id` (see above) cannot be named in the new
  post: they are left out, and a line above the text asks the writer to attach
  them again.
