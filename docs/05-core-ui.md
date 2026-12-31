# 05 — Core UI

## On Android

This is the Apple app's specification, carried over as the product contract for Android. Where it names an Apple mechanism, read its Android counterpart from the table below; where it states a server fact, the facts below, verified against a live Nextcloud Social 0.26.97 instance, win.

| Topic | Android |
|---|---|
| Onboarding | Before the first account a welcome (`WelcomeScreen`): “A calmer and better social network”, “A client for the social web”, what a server is, and three choices. I have an account leads to the server's address; Find a server with free accounts to the Aloha Directory's list ([03-auth-and-accounts.md](03-auth-and-accounts.md)); Run your own server opens aloha.social's documentation in the browser. The terms, once per version, with Accept and Decline (Decline leaves the app), come after the first two; once signed in, the optional modes (News, Audio) offered once in a sheet on Home. Adding a further account goes straight to the server's address. |
| Navigation | `NavigationSuiteScaffold` (`Destinations.kt`), as the Apple app has it. A phone's bar holds My Feed, three modes and Discover, five at most as Material 3 allows; Activities and Direct messages stand at the top right of every feed, each with its unread count. News or Audio, once on, takes the place of the one of Photos, Videos or Shorts chosen in Settings. A rail or drawer holds every place in the web's order: My Feed, Photos, Videos, Shorts, News and Audio where on, Activities, Direct messages, Discover; a window wide enough for a rail but too short for all of them keeps the bar's five. Profile is reached through the account avatar. Audio's mini player sits between the screens and the navigation. |
| Colour | The server's theming colour seeds a Material 3 scheme (tonal spot); Android dynamic colour is an opt-in; boost, favorite and bookmark stay fixed (`SemanticContrastTest`). |
| Themes | Mode × contrast × Black instead of seven named themes; no Dim. |
| Accessibility | TalkBack semantics, 48 dp targets, 200 % font with non-linear scaling. |
| Account sheet | The sheet behind the account avatar lists, in the web's order, My profile, Follow requests, Blocked and muted, Your lists, Collections (where the server keeps them), Followed hashtags, Interests (on Aloha Social), Filtered words, Announcements, About this server and Settings, then focus mode, the accounts, Add an account and Sign out. Activities, Direct messages and Discover are main places, so it does not list them. While announcements are unread, My Feed says how many above its timeline. |
| Discover and search | One place (`SearchRoute`, `ExploreRoute`), as on the iPhone (§7). |
| Follow requests | A page of its own (`FollowRequestsRoute`), from the account sheet: who asked, with Accept and Decline, a profile a tap away. An answer takes the row away at once, and a refused one puts it back where it was. |
| Own profile | As on the web, the reader's own profile adds the tabs Saved (Favorites and Bookmarks behind a switch), Drafts (the drafts and posts waiting to go out, the scheduled posts, and on Nextcloud Social the archived posts) and, on Nextcloud Social, Statistics, after its other tabs. Each is drawn by the feature that keeps it (`OwnProfileTabs`, `ListSection`) in the profile's one list. The composer's Drafts, and the drafts a notification or shortcut opens, are that Drafts tab; a draft opened from it after the composer takes the composer's place. The account sheet, Settings and the composer's menu no longer list the other places. The web's Waiting for review has no counterpart: the app keeps no list of posts held for a moderator. |
| App icon | One adaptive icon, the mark from AlohaSocial/Logos on its sand, with a one-colour layer for themed icons; no icon variants. The splash screen shows the same mark on sand, or on the deep sea at night. |
| Keyboard, windows, shortcuts | The keyboard keys, "Open in new window", drag and drop, the foldable watch page, launcher shortcuts, Direct Share and "Open in Aloha" are in [09-platform-integrations.md](09-platform-integrations.md). |
| Translation | A post's menu offers Translate when the post names a language the reader does not read (the app's language, else the system's languages) and the server translates, from that language into the reader's first when it lists the pairs it can do. The server's translation takes the post's place in every screen until "Show original"; the line under it names the service when the server does. A server without a translation service answers 503 with a sentence of its own, shown as it is, unless the device can translate instead: from Android 12, where the system has an on-device translation service (on Pixels, Android System Intelligence), the post's text is translated on the device and sent nowhere, "Translated on this device". A language not yet downloaded is offered through the system's translation settings ("Get language"). No translation library ships in the app, in either flavor. |
| Intelligence (§9) | No such section: Translate is in a post's menu, and nothing else is built. See [10-intelligence.md](10-intelligence.md). |
| Your year (§9) | A section of its own in Settings, not under an account. |
| Deleting the account | Settings → Delete account. On Nextcloud Social, once the Nextcloud is connected, after the handle is typed out (the server's own confirmation, never a password); elsewhere the server's website does it. |
| Caught-up line | Home draws "You’re caught up" above the newest post read before this visit, the newer of the position this device stored and the server's home read marker; it stays for the visit while the marker moves on, and a tap returns to the newest posts. Notifications draws the same line between the rows newer than the notifications marker and the rest; a long press on a mention or reply row mutes its conversation. |
| Show the numbers | Settings → Reading → Show the numbers hides every popularity number at once: the counts beside reply, boost, favorite and reactions, a video's views and favorites, the favorites and boosts buttons under an open post, a profile's posts, following and followers, "and 34 others" in a grouped notification, the year's followers. Poll results, unread counts and limits always show. It is each account's own. Aloha Social keeps it for the person (`GET` and `PATCH /api/v1/social/counts` with `hide`), hides the numbers unless told otherwise and sends 0 for them meanwhile, so the app follows it (`ServerCounts`, `core/data`): it reads the setting of the account in use on launch, after sign-in, on each switch of account and each return to the app, and a read that fails keeps what was known. It writes only when the person moves the switch, for the account in use, which the row names where several are signed in; a change the server could not be told is kept with the account and sent on the next of those occasions, or once a network is back, and one the server refuses goes back. Any other server has no such setting: the choice stays on this device, and the numbers are hidden until it is made, as in the Apple app. Focus mode hides them on this device alone and tells no server. |
| Post header | Two lines instead of one: the name with its marks (bot, edited, visibility), then "age · @handle" with the handle always in full, host included. It costs about 16 dp a post; the trade is open for review. The age is "now" under a minute and for a post dated ahead of the phone. |
| Motion | Settings → Reading → Reduce motion, as well as the system's animation scale at 0, makes every animation jump to its end rather than cross-fade. Screens move along a shared x axis, mirrored right to left, and a back gesture shrinks the screen being left (predictive back). |
| Reading extras | Settings → Reading adds a text size (80–150 %, on top of the system font size), "Times instead of ages" ("14:32", "3 Oct"; a tap on any age shows the full date), and "Fold boosts in a row" (off by default): three or more boosts in a row on Home become one row of cards to swipe through. |
| Break reminder | Settings → Reading → Break reminder chooses, per account, after how long of continuous use a calm full-screen notice suggests a break: Off, 15 to 45 minutes, 1 to 2 hours, 30 minutes until chosen. Aloha Social keeps the choice on the server; elsewhere the device does. See [09-platform-integrations.md](09-platform-integrations.md#break-reminder). |
| Loading and empty | First loads show grey rows in the shape of the content rather than a spinner. Empty screens use one layout: a heading, a line that explains, and at most one action. |

---

## 1. Structure

Six modes, one shared chrome.

**iPhone** — `TabView` with a bottom bar, five tabs at most: **My Feed**, up to
three modes, by default **Photos**, **Videos** and **Shorts**, and **Discover**,
which is search too. **Activities** and **Direct messages** stand at the top
right of every feed, each with its unread count. The modes are user-configurable;
News and Audio are off by default and enabled in Settings. A compose button
floats above the tab bar on Home, Photos and News.

**iPad, Mac, Vision Pro** — `NavigationSplitView`, three columns.

- *Sidebar*: the modes, then Activities, Direct messages and Discover; then Lists, My
  interests and Subscriptions. The search field is at the top, as it is on the
  web, and the account drawer is at the bottom.
- *Account drawer*: My profile, Follow requests, Blocked and muted, Your lists,
  Collections, Followed hashtags, About this server, Settings, and the other
  accounts to switch to. Saved posts, drafts and statistics are tabs of My
  profile.
- *Content*: the selected timeline.
- *Detail*: the selected status's thread, or a profile, or a media viewer.

**Mac** additionally: multiple windows (`⌘N` for a new window on the current
route, `⌘⌥N` for a new compose window), a full menu bar, and every navigation
action available as a keyboard shortcut.

Navigation state is a `Codable` `Route` enum per column, which gives state
restoration, Handoff and deep-linking for free.

## 2. Visual identity

Aloha Social has its own look. It is not an Ice Cubes clone.

### Direction

Warm, high-contrast, content-forward. The chrome recedes; media and text do not
compete with it. The iOS/macOS 27 material system is used as intended — floating,
translucent controls layered over content that scrolls beneath them, with the
concentric corner radii the platform provides rather than hand-picked numbers.
No custom blur stacks, no reimplemented navigation bars.

### Colour

- Semantic roles only in view code: `Aloha.background`, `.surface`,
  `.surfaceRaised`, `.separator`, `.label`, `.secondaryLabel`, `.tertiaryLabel`,
  `.accent`, `.accentMuted`, `.destructive`, `.boost`, `.favourite`,
  `.bookmark`, `.mention`, `.hashtag`.
- Every role defined for light and dark, and for increased-contrast variants of
  both. Asset catalog colour sets with all four appearances; never a literal
  colour in a view.
- The accent is a warm coral-to-amber; boost is green, favorite is amber,
  bookmark is violet — kept distinct at the smallest size a badge is drawn and
  distinguishable under the common colour-vision deficiencies, verified by the
  contrast test (`SemanticContrastTest`, see [12-conventions-quality.md](12-conventions-quality.md)).
- **Themes**: a small set of built-in themes (System, Warm Light, Warm Dark,
  High Contrast Light, High Contrast Dark, Dim, Black) plus a custom theme with
  a user-chosen accent. Themes change colour roles only, never layout or type
  scale.

### Typography

- System font throughout, with a rounded design for numerals and counts and a
  serif option for status body text as a reading preference.
- Type scale bound to Dynamic Type at every size, including the accessibility
  sizes. No fixed point sizes anywhere.
- User-adjustable body-text size offset (−2…+4 steps) and line spacing, applied
  on top of Dynamic Type.

### Motion

Every animation respects `accessibilityReduceMotion`, which replaces slides and
scales with cross-fades and disables the Shorts auto-advance animation. Haptics
respect the system setting and have a separate app toggle.

### The accent colour

**The server's, not a preference.** Read from Nextcloud's own `theming`
capability — `GET /ocs/v2.php/cloud/capabilities` at the Nextcloud root, which
is public and which the Social API does not duplicate. An administrator who has
themed their Nextcloud has already chosen the colour their people know that
server by; asking again in here gets two answers to one question.

A plain Mastodon, and a Nextcloud with the Theming app off, leave the app's own
warm accent in place.

The colour is taken as an intention rather than used raw. Nextcloud publishes
the primary darkened for a light background and lightened for a dark one, and
the app picks the right one per scheme — then checks it against *its* ground,
which is not the one Nextcloud computed against, and walks the lightness until
it reaches 4.5:1. The hue and saturation are held, because those are what make
it their colour. Nextcloud's own default blue needs this: it is 4.0:1 on the
app's light ground. A colour that still cannot be rescued is declined and the
app's accent stays, because an unreadable accent is worse than one that is not
quite theirs.

`onAccent` follows the same rule, measured against the *adjusted* colour, and
prefers the server's `color-text` only where that passes too. Boost green,
favorite amber and bookmark violet never move: they carry meaning.

The **app icon** is still a choice (`AlohaIconVariant`), because an icon is
about finding the app on a crowded Home Screen rather than about the server.

## 3. Timeline

The most-used screen. It must be fast and it must never lie about ordering.

### Home's feeds

Home is the reader's pinned feeds, a page each, swiped between. The bar's title
names the feed shown and lists the others, a dot on those with news; Edit feeds
reorders them by a handle (or a screen reader's Move up and Move down), renames
them with an icon of their own, removes them with a swipe, and adds a list, a
hashtag query (any, all or none of several tags, local only), the posts that
notified the reader, or another server's own public posts, read from it
directly. Before anything is pinned, Home holds what the server serves.

From Home's menu, and from the caught-up line on its own feed, the **catch-up
page** shows what arrived since the reader last read, here or on another
device, on one page: sorted by time, replies or boosts, narrowed to one person
or to posts, boosts, replies or media; "Caught up" at the end moves the read
marker to the newest.

### The row

```
┌───────────────────────────────────────────────┐
│ ⟳ Boosted by Alice                            │  ← context line, only when present
│ ┌──┐  Display Name  @handle@host  ·  2h  ···  │
│ │AV│  ┌─────────────────────────────────────┐ │
│ └──┘  │ Content warning: election talk      │ │  ← only when spoiler_text
│       ├─────────────────────────────────────┤ │
│       │ Body text, parsed rich text, with   │ │
│       │ mentions and #hashtags routed       │ │
│       │ in-app and custom emoji inline.     │ │
│       └─────────────────────────────────────┘ │
│       ┌─────────────────────────────────────┐ │
│       │        media / poll / card          │ │
│       └─────────────────────────────────────┘ │
│       ↩ 3     ⟳ 12     ★ 40     🔖     ···    │
└───────────────────────────────────────────────┘
```

Rules:

- **A post of one to three emoji**, whitespace aside and nothing else in it
  (flags, keycaps, skin tones, ZWJ and tag sequences, and the post's own
  custom emoji, which scale with the text), is drawn at 2.5 times the body
  size, in the timeline and in threads, for posts from every server.
- **A picture drawn wider than its preview**, in pixels, loads the original
  `url` where `meta.original` and `meta.small` give both widths, the original
  is the wider one and at most 2560 px wide, and it is neither a GIF nor a
  gifv; Aloha Social 0.26.299 scales previews to at most 800 px a side (read
  from source, `CacheDocumentService::RESIZED_WIDTH`). The media viewer is unchanged.
- **The context line** carries boost attribution, reply attribution ("Replying
  to @bob"), pin markers, and filter warnings. One line, never two.
- **Handles show the host** when it differs from the reading account's host.
- **Content warnings collapse the body and the media**, both, and the
  disclosure state is per-status and remembered for the session only.
- **Sensitive media** obeys the account's `reading:expand:media` preference:
  `show_all` renders it, `default` blurs it with the blurhash and one tap
  reveals, `hide_all` does not draw it at all and requires opening the status.
- **Counts** are hidden when zero, and the whole action row is a single
  accessibility element group with per-action actions.
- **Long-press** on a row opens a context menu with every action including
  Share, Copy Link, Open in Browser, Translate, Report, Mute Conversation, and
  (own posts) Edit, Delete, Delete & Redraft, Pin.
- **Swipe actions** are configurable: leading pair and trailing pair, each
  chosen from reply / boost / favorite / bookmark / share / none. Both are
  none until chosen: a boost or a favorite shows to everyone, and a sideways
  drag by mistake should not make one. With no swipe on posts, a sideways
  swipe moves between Home's feeds.

### Performance requirements

- `List` with `.id`-stable rows, no `ForEach` over recomputed arrays.
- Rich text parsed off the main actor and cached by content hash; a row that
  scrolls into view with an uncached parse renders plain text for one frame
  and upgrades — never blocks.
- Images requested at the exact target size; blurhash placeholder painted
  immediately; no layout shift when the real image arrives (aspect ratio comes
  from `meta.original.aspect`, or from the blurhash's own dimensions, or a
  4:3 default).
- An avatar drawn at 48 dp or less (rows, notifications, lists of people,
  completions) is the Account's `avatar_small`, where the server sends one
  (Nextcloud Social from 0.26.296, read from source: a thumbnail of at most
  128 px of a remote account's cached avatar, else the same URL as `avatar`);
  the profile header draws `avatar`. Either is cached by its URL.
- Prefetch the next 10 rows' media; cancel on scroll direction change.
- Target: 120 Hz sustained on ProMotion devices, no frame over 8 ms.

### Loading and refresh

- Paints from cache instantly. Refresh is implicit on appear (if older than
  60 s) and explicit on pull.
- New content arriving above the current scroll position **never moves it**.
  Instead a floating "N new posts" pill appears; tapping it scrolls to top and
  inserts. This is a hard requirement.
- "Load more" gap rows as described in [04-data-model.md](04-data-model.md).
- Infinite scroll pages on `next` from the `Link` header, triggered 10 rows from
  the end, one request in flight at a time. The timeline ends where a page names
  no `next`, not where a page is shorter than `limit`.
- A refresh Nextcloud Social answers with `X-Social-Filling` (counts still being
  fetched, or posts read from elsewhere) reads the same page once more two
  seconds later; over rows being read, new posts it brings wait behind the pill,
  and on a timeline that was empty they show at once. Never more than once.
- **Remember position across launches** per timeline, restored only if the
  cached entry is still present.

### Keyboard

On **macOS** the timeline takes the web app's keys, with the web app's guard:
they fire only while the list itself has keyboard focus, so a letter typed into
a search field or the composer is a letter.

macOS only, because `.focusable()` is what delivers the keys, and on iOS it also
makes the whole list a single focusable, activatable element — enough to change
hit-testing and to put a container in the accessibility tree that VoiceOver must
then be driven through. The `⌘` shortcuts work everywhere.

`J`/`K` move a focus ring through the posts and scroll it into view; `L` or `F`
favorites the one in focus, `B` boosts it, `R` replies, `O` or `Return` opens it;
`?` shows the list of them. `⌘N`, `⌘F` and `⌘⏎` work anywhere. The list is
generated from one table, so a shortcut cannot be documented without existing or
exist undocumented.

## 4. Thread view

- Reads the post with `force_counts=true`, so Nextcloud Social asks its origin
  for current counts even right after a timeline did.
- Reads once more, once per open and three seconds later as Social's web app
  does, what Nextcloud Social says it is still filling in (read from source,
  aloha/main 0.26.299): `X-Social-Thread-Filling: 1` on `/context` (the replies,
  read from where they live; from 0.26.279 it pages through remote reply
  collections) has the conversation read again, merged as a refresh is, so new
  replies wait behind "Show" and the list stays where it is.
  `X-Social-Filling: 1` on the post (its counts) has, from 0.26.284, the counts
  of the post and of the replies shown below it, at most 20, asked of
  `GET /api/v1/social/status_counts?ids[]=…`, which counts no view, and set on
  the stored posts; a count the reader just changed keeps the reader's value.
  Before 0.26.284 and on other servers nothing more is asked.
- Fetches `/api/v1/statuses/{id}/context` and renders ancestors above, the
  focused status enlarged in the middle, and descendants below as an indented
  tree, in the order the server sent them and never re-sorted. From 0.26.279
  (read from source, `StreamThreads::getDescendants`; `thread_sort` checked
  live) Nextcloud Social orders the replies by the reader's Bluesky thread
  setting; where that is not the oldest first, a line above the replies
  says so ("Newest replies first", "Most favorited replies first", "Replies in
  random order"). Lines are keyed by post id, so a `random` order that changes
  on a refresh moves no reply's identity.
- The focused status scrolls to a stable position on open, with ancestors
  already laid out above it — no jump.
- Indentation is capped at 5 levels with a thread line; deeper replies collapse
  behind "Show N more replies".
- Edit history (`/history`) is available from the status's menu when
  `edited_at` is non-nil, shown as a diff between versions.
- Favorited-by / boosted-by / quotes / reactions lists are pushed views.

## 5. Profile

- Header image, avatar, display name with custom emoji, handle, bot badge,
  join date, fields table with verified-link checkmarks, note (rich text),
  follower/following/post counts, and the relationship state.
- Relationship controls: Follow / Unfollow / Cancel request, a **bell** for
  post notifications, a **hide boosts** switch (Nextcloud Social honours
  `reblogs` on `POST /accounts/{id}/follow` and enforces it in the timeline
  query, not by filtering a page), Add to list, Mention, Direct message,
  Block, Mute (with duration and "also mute notifications"), Report, Block
  domain, Add note.
- Tabs, as the web app has them: Posts (with chips for Posts and Posts & replies) ·
  Photos · Videos · Tagged (Nextcloud Social) · Collections (where the server has
  them), and on the reader's own profile Saved · Drafts · Statistics. Photos asks
  for the account's photos (`media_type=image`, Nextcloud Social 0.26.279 on) and
  narrows them on the device elsewhere. Nextcloud Social before 0.26.237 ignores
  `exclude_replies`, so Posts leaves replies to other accounts out on the device
  (a thread of the account's own stays), paging on to fill the page. Tagged lists
  the photos others tagged the account in (`api/v1.1/accounts/{id}/tagged`,
  paged by `max_id`); on the reader's own profile each has Remove me
  (`api/v1.1/compose/tag/untagme`), as on the web.
- As on the web, there is no Featured tab: the pinned posts head the Posts tab
  (a few until View all), and the featured hashtags are chips in the header. A
  featured hashtag opens the account's own posts with it
  (`accounts/{id}/statuses?tagged=`), titled "#tag by @handle"; on Nextcloud
  Social before 0.26.237, which ignores `tagged`, it opens the hashtag's
  timeline instead.
- There is no Stories tab either: where the account has shorts up (a server
  with stories), its avatar is ringed and plays them, as the Apple app's does.
  The web app shows them nowhere on a profile.
- Every profile opens on Posts with all its tabs. An account's
  `profile_layout`, which chose a first tab and hid others, is no longer read,
  as the web app no longer honours it.
- Scrolling an account's posts does not stop where Nextcloud Social is still
  reading older ones from the account's server or Bluesky
  (`X-Social-Profile-Filling`): the page is read again after two seconds, at
  most twice, and the next scroll asks again while the server still says so.
- A remote account's profile says when Nextcloud Social (0.26.279 on) is
  still reading its posts from the account's server, and when that read
  failed, showing only the posts the reader's server already has
  (`X-Social-Profile-Sync-State: pending` or `failed`). While pending, each
  tab opened is read afresh every two seconds, at most ten times, whichever
  tab is shown, and no longer once the reader pages further down in it. An
  attachment whose media the server has not cached yet comes with an empty
  `url` and draws its blurhash.
- Followers: Nextcloud Social before 0.26.241 sends 0 followers to a reader who
  hides the numbers, so there a 0 shows as "Followers" without a number.
- An account that hides its followers and following (`hide_collections: true`
  on the account fetched by id; Nextcloud Social 0.26.299 on, read from
  source, and Mastodon) answers an empty list to anyone else, the counts
  staying. Its empty Followers or Following list says the account hides it
  rather than "Nothing here yet"; the reader's own lists are never hidden.
- Own profile additionally: Edit profile (`PATCH /accounts/update_credentials`
  — name, avatar, header, note, fields, bot, locked, discoverable, and
  `source[privacy]`, and `hide_collections` where the credentials report it,
  in `source` or at the top: a server that never sends it gets no switch).
  **A Nextcloud with an external identity backend (LDAP,
  SAML) answers 422 for name and avatar**; the UI must show that as "Your
  server manages your name and picture" rather than as a failure.

## 6. Notifications

- Prefers `GET /api/v2/notifications` (grouped) where
  `capabilities.groupedNotifications`; falls back to v1.
- Groups render as one row: "Alice, Bob and 34 others favorited your post",
  with a stacked avatar row. Tapping the count opens
  `/api/v2/notifications/{group_key}/accounts`.
- Mentions never group. Polls, edits and moderation decisions never group.
- Filter chips across the top: All · Mentions · Favorites · Boosts · Follows ·
  Polls · Edits. Backed by `types`/`exclude_types`. Each choice keeps its
  list as last loaded, so turning back to it shows it at once while it
  refreshes; after the whole list loads, each chip's kind is fetched once in
  the background, so even a first tap shows its list without waiting.
- Unread count from `/api/v2/notifications/unread_count` (groups, not rows) or
  the v1 route, both capped at 99 by the server.
- The read marker is `POST /api/v1/markers` with `notifications[last_read_id]`.
  **Markers never move backwards** — the server enforces it and so must the
  client, so two devices do not un-read each other.
- **Notification policy** (`/api/v2/notifications/policy`, v1 fallback): a
  settings screen with the five decisions (`for_not_following`,
  `for_not_followers`, `for_new_accounts`, `for_private_mentions`,
  `for_limited_accounts`), each `accept` / `filter` / `drop`. Note that on
  Nextcloud Social **`drop` behaves as `filter`** — the UI says so in a footnote
  rather than pretending otherwise.
- **Requests inbox** (`/api/v1/notifications/requests`): one row per held
  sender with their count and latest post, with Accept / Dismiss, and bulk
  accept/dismiss for a screenful. Unknown senders must be easy to clear.

## 7. Search and Discover

One screen, the search field on top. While the field is at rest, Discover's
tabs show under it, in the web's order: People, Starter packs, Photos, Videos,
Hashtags. The field in use and still empty shows the recent searches and the
trending posts; once typed in, the results. Back, or Discover tapped again,
leaves a search for the tabs.

- **Search** — `/api/v2/search` with `type` narrowing, `resolve=true` when the
  query looks like a URL or a handle. While a query is typed, rows above the
  results say what it could be: an address to open (in the browser when it
  names neither a post nor a person), a person to go to (looked up directly,
  fetched from their server only when that fails), a hashtag's posts, or the
  posts or accounts matching it. Results in three sections: People,
  Hashtags, Posts. Recent searches stored locally and clearable.
  `/api/v1/accounts/search` is used for the composer's `@` autocomplete, since
  no other route substitutes for it.
- **People** — who the people the reader follows follow (Aloha Social),
  suggested accounts (`/api/v2/suggestions`, dismissible via
  `DELETE /suggestions/{id}`), who is popular here, and last the directory
  (`/api/v1/directory`), paged.
- **Photos** and **Videos** — trending posts with a picture or a video, as
  squares: the Pixelfed routes where the server has them
  ([06-media-modes.md](06-media-modes.md) §5), else those among
  `/trends/statuses`. A photo opens its post, a video its watch page.
- **Hashtags** — trending hashtags (`/trends/tags`, with the period selector the
  server supports: `1h`, `12h`, `1d`, `3d`, `10d`), then trending links
  (`/trends/links`). Trending posts (`/trends/statuses`) are under the empty
  search field.
  Each trending hashtag with more than a day of history draws it as a
  sparkline. Nextcloud Social's `Tag.history` carries a single bucket and
  `accounts` is always `0` — the UI draws no sparkline from one point and
  claims no participant count. Show uses only. Reading's Trends switch, and
  focus mode, leave Discover its people and starter packs alone.
- **Starter packs** (`/api/v1/starter_packs`, on Aloha Social), each followed whole
  after a confirmation (`POST /starter_packs/{slug}/follow`). A pack read in
  from another server names its curator in its row, and the confirmation links
  to the pack on its own server (https only). The follow answers `followed`,
  the handles actually followed: an empty one, like a failed request, leaves
  the pack unfollowed and says so; an answer without it counts as followed.
  Tapping a pack opens it in a sheet (`GET /starter_packs/{slug}`): its name
  and curator line at once, then its members, each marked Following or
  Requested from `/api/v1/accounts/relationships` (batched through
  `FollowedAuthors`, as the web app does) or with a Follow of their own, the
  same follow a profile makes. The handles the server could not reach yet are
  listed as not reachable, with a retry. The sheet's Follow all, Follow the
  rest once some are followed, is the same pack follow, after which the
  members' relationships are asked again, since `followed` names handles, not
  ids; once everyone is followed it says so instead.
- **Other servers' directories** (`/api/v1/directories`, `/directories/search`)
  appear as an extra section where the capability is present.
- **The directory** — this instance's own, the accounts here that opted in,
  ordered by most recently active or most recently joined. Nobody appears
  without opting in, and the footer says so.
- **The follow constellation.** The same walk the suggestion list uses
  (`/api/v1/follow_graph`), drawn instead of listed: you in the middle,
  everybody the walk found on rings around you, each star sized by how many of
  your follows follow them. Tapping one opens who it came through and a Follow
  button. Laid out deterministically — golden-angle placement rather than a
  physics simulation — because the same graph has to draw the same way twice, or
  dragging it becomes a way of losing somebody you had just spotted. Capped at
  24 stars, past which the rings overlap into a smudge. A per-device switch, off
  by default: the list answers "who should I follow", the constellation answers
  "who is around me", and the web app offers both for that reason.

### Messages

A new message opens on **mutual follows** (`/api/v1.1/direct/compose/mutuals`)
rather than an empty search field: most messages go to somebody already
followed, and making a person search for them first is a step that answers its
own question. Search is still there underneath, and the section simply does not
appear on a server without the route.

A conversation can be deleted and the whole list marked read. Deleting takes the
conversation off the list and leaves the messages alone on both sides — a later
message brings it back — which the row says, because "delete" reads stronger
than what it does.

## 8. Lists, hashtags, bookmarks, favorites, conversations

- **Lists**: CRUD, membership management, per-list `replies_policy` and
  `exclusive` where supported. A list's timeline is
  `/api/v1/timelines/list/{id}` and accepts the same media filters, so a
  "Photos from this list" view is free.
- **Followed hashtags**: `/api/v1/followed_tags`, with follow/unfollow from any
  hashtag chip. Note hashtags normalise to lowercase, no `#`, ≤127 characters —
  `#NextCloud` and `nextcloud` are one tag. Something that normalises to nothing
  is a 422, which the UI reports as "That isn't a hashtag".
- **Tag groups**: a local-only feature — several hashtags viewed as one
  timeline, merged client-side from parallel requests, deduplicated by status
  id, ordered by `created_at`.
- **Bookmarks** and **Favorites**: plain timelines.
- **Conversations** (`/api/v1/conversations`): a chat-shaped view of direct
  messages, one row per conversation with the last message and unread state;
  opening it shows the thread and a reply field pre-filled with the
  participants and visibility locked to direct. Mark read via
  `POST /conversations/{id}/read`.

## 9. Settings

Grouped, searchable (on platforms with settings search).

**Focus mode**, in the account sheet and as a Quick Settings tile, turns the
calm set on together: the numbers off, boosts folded, trends hidden and
notifications held for the digest. Off, each goes back to what it was before, unless the reader changed it while focus was on.
The numbers are only held back on this device: no account's own setting changes.

- **Accounts** — list, add, reorder, sign out, per-account settings.
- **Appearance** — theme, accent, text size offset, line spacing, serif body,
  avatar shape (circle/rounded square), compact/comfortable/spacious density,
  show/hide counts, hide the app badge.
- **Modes** — which modes appear, in what order, on which platforms.
- **Timeline** — default timeline on launch, restore position, show boosts,
  show replies, swipe actions, tap-to-open behaviour, "N new posts" pill on/off.
- **Media** — autoplay video (on by default, and on every network — there is no
  Wi-Fi-only state; see [06-media-modes.md](06-media-modes.md) §4), loop shorts, start muted,
  sensitive-media policy (writes `PUT /api/v1/preferences` where supported,
  otherwise local-only), image quality on cellular, download quality.
- **Composer** — default visibility, default language, default sensitive,
  always show content-warning field, confirm before posting, thread numbering.
- **Notifications** — per-type local notification toggles, polling frequency,
  quiet hours, the server-side policy screen, the requests inbox.
- **Intelligence** — the on-device AI toggles. See
  [10-intelligence.md](10-intelligence.md).
- **Filters** — v2 filter management: a filter is a title, the contexts it
  applies in, warn or hide, an optional expiry and the words that match. **v2
  only**: a filter of three words is three ids in v1 and one in v2, and an
  editor that mixed the two would delete the wrong row. Keywords are edited in
  place with Rails' `keywords_attributes[n][…]`, which is the shape both
  Mastodon and Nextcloud Social take; a removed one is sent with `_destroy`
  rather than left out, because the server leaves what it is not told about
  alone. Saving refreshes the local store too, so a new filter takes effect over
  cached content immediately. An expiry kept as it is, run out or not, is not
  sent at all, for the same reason; and a filter that blurs keeps blurring when
  it is edited, though only such a filter is offered blurring.
- **Sound & touch** — a tick on a favorite, a breath of air on a post, a two-note
  chime for a direct message, and a tap in the hand. Device-local, never sent to
  the server. Sound is off until it is turned on; touch follows Reduce Motion.
- **Moderation** — the moderator's screens, where the account's role on its
  server allows moderating. See
  [11-safety-privacy-appstore.md](11-safety-privacy-appstore.md) §7.
- **Privacy & Safety** — blocked accounts, muted accounts, blocked domains,
  data & storage, clear cache.
- **Your year** — the annual report, under Your account. Mastodon's
  `#Wrapstodon` over `/api/v1/annual_reports`: an archetype in a sentence, a
  month-by-month chart of posts and arrivals, the hashtags, and the three posts
  that travelled furthest. Nextcloud Social serves this and its own web client
  has no page for it, so the app is the first place it can be read. `generate`
  is still called before reading — this server answers instantly with nothing to
  do, and a server that does need it will act on it.
- **About** — version, licences, source link, the keyboard shortcuts, the
  server's privacy policy and terms (`/instance/privacy_policy`,
  `/instance/terms_of_service`, both of which 404 where the administrator has
  published none — the row is then hidden, not shown broken), and **About this
  server**: the weekly activity series, the instances it has heard of, and the
  servers it refuses where the administrator publishes that list
  (`/instance/activity`, `/instance/peers`, `/instance/domain_blocks`). Each of
  the three can legitimately answer with nothing, so each section hides itself
  rather than showing a broken row.

## 10. Empty, error and offline states

Every list has three non-default states and each is designed, not a spinner:

- **Empty** — an illustration-free, one-line explanation and, where possible, a
  primary action ("Follow some people", "Find your first server").
- **Error** — what failed, in plain language, with Retry. Never a status code
  alone. A 422's message is shown verbatim after a lead-in.
- **Offline** — cached content plus a persistent inline strip, not a blocking
  overlay. Actions taken offline queue and say so.
