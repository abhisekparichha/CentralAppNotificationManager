# Central App Notification Manager — High-Level Plan (Android)

## 1. Goals

1. **Categorized app list.** Sort installed apps into groups such as Banking & Finance, Shopping & Grocery, Social Media, Messaging and Entertainment.
2. **Notification control at three levels.** Turn notifications on or off for **all apps**, a **whole category** or a **single app**.
3. **Quiet time and screen-time monitoring.** Run scheduled quiet hours, show screen time per app and per category, and **nudge the user** when they are doom-scrolling.
4. **Noise intelligence.** Learn which apps notify the most and are least useful, and collect them in a self-updating **Noisy Apps** smart category. Apps that exist to notify, such as messengers and calling apps, are always kept out of it (see §4.6).

Everything runs on the device. v1 ships **without the `INTERNET` permission**, so no installed-app list or notification content can leave the phone. That is a strong trust signal for an app that reads every notification.

---

## 2. Research findings: what Android allows

These platform limits drive the architecture.

| Need | What Android provides | Constraint / implication |
|---|---|---|
| Block another app's notifications | **No public API** to change another app's notification settings. A `NotificationListenerService` with *Notification access* receives every posted notification and can `cancelNotification(key)` / `snoozeNotification(key, ms)` it. | Blocking means **removing the notification right after it is posted**. The sound, vibration or heads-up peek can still fire briefly. Ongoing and foreground-service notifications (such as music players or navigation) can't be cancelled. |
| Silence sound during quiet time | `NotificationManager` + **DND access** → `AutomaticZenRule` with a `ZenPolicy`. On Android 15+, `ZenDeviceEffects` can also turn on grayscale, dim the wallpaper and so on. | `ZenPolicy` has no public per-package allowlist. Use DND to cut sound and vibration, and let the listener decide which notifications stay visible. On Android 15+, global `setInterruptionFilter` calls get turned into implicit rules, so we own a named rule instead. |
| A "hard" block that the OS enforces | `Settings.ACTION_APP_NOTIFICATION_SETTINGS` + `EXTRA_APP_PACKAGE` opens the system page for that app. | The user has to flip the switch. Offer it as "Turn off at system level" for apps that are always blocked. |
| Sensitive notifications | Android 15 **redacts OTP / 2FA content** for untrusted listeners ("Sensitive notification content hidden"). | We still get the package and key, which is enough to allow or block. Never rely on notification text for rules. Banking OTPs should be **allowed by default**. |
| List installed apps | Android 11+ filters package visibility. `QUERY_ALL_PACKAGES` needs Play approval for narrow use cases. | Use a `<queries>` element for `ACTION_MAIN` / `CATEGORY_LAUNCHER`, which covers every app with a launcher icon (the ones that matter). Don't request `QUERY_ALL_PACKAGES`. |
| Categorize apps | `ApplicationInfo.category` (API 26+) only covers GAME, AUDIO, VIDEO, IMAGE, SOCIAL, NEWS, MAPS, PRODUCTIVITY and ACCESSIBILITY. Many apps leave it UNDEFINED. | It has **no Banking, Shopping or Messaging** values, so it can't be the only source. Categorization needs several layers (see §4). |
| Screen time | `UsageStatsManager` + *Usage access* (`PACKAGE_USAGE_STATS`). `queryEvents()` gives `ACTIVITY_RESUMED/PAUSED`, `SCREEN_INTERACTIVE`, `KEYGUARD_HIDDEN` (unlocks). | Data is accurate but **pull-based**: there are no real-time callbacks for third-party apps. Real-time detection needs a foreground service that polls while the screen is on. |
| Detect actual scrolling | `AccessibilityService` → `TYPE_VIEW_SCROLLED` events. | **Google Play restricts this.** A wellbeing app isn't an "accessibility tool", so it needs a Play Console declaration, prominent disclosure and consent, and still risks rejection. It should be **optional and later**, not core. |
| Nudge on top of another app | High-priority notification (no extra permission), or a full-screen overlay via `SYSTEM_ALERT_WINDOW` ("Display over other apps"). | Use the overlay only after the user opts in. A notification is the fallback. |
| Staying alive | Listener services are bound by the system. A polling service needs a foreground service type (Android 14+). | Use the `specialUse` FGS type with a Play justification. Aggressive battery killers on Xiaomi, Oppo, Vivo, Samsung and others need an onboarding step (battery-optimization exemption and autostart). Call `NotificationListenerService.requestRebind()` on boot and when the app opens. |

---

## 3. Tech stack

- **Language/UI:** Kotlin, Jetpack Compose, Material 3 (dynamic color). Design language in §6b: restrained and utilitarian, in the spirit of Simple Mobile Tools.
- **Min SDK 26** (for notification channels and `ApplicationInfo.category`). **Target SDK 35/36.**
- **Architecture:** MVVM / unidirectional data flow, Coroutines + Flow, Hilt for dependency injection
- **Storage:** Room (apps, rules, held notifications, usage sessions) and DataStore (settings)
- **Background work:** WorkManager (daily aggregation, schedule changes) and a `specialUse` foreground service (live session tracking)
- **Charts:** Vico (Compose charts)
- **Modules:**
  ```
  :app
  :core:model  :core:data (Room, repos)  :core:platform (wrappers for PackageManager, UsageStats, NLS, DND)
  :feature:apps  :feature:notifications  :feature:wellbeing  :feature:onboarding
  ```

---

## 4. Feature design

### 4.1 App inventory and categorization

**Core categories (capped at 7, grouped by notification behavior rather than Play Store genre):**
1. **People & calls** *(Protected · always allowed)* — Messaging, SMS, Dialer, Video calls
2. **Money & security** *(Protected OTPs · default Allow)* — Banking, UPI, Investments, Authenticators
3. **Email & work** *(Default Allow · quiet-hours friendly)* — Email, Productivity, Calendar & Clock *(alarms remain un-blockable via `CATEGORY_ALARM`)*
4. **Shopping & orders** *(Digest / promo-friendly)* — Shopping, Grocery, Food delivery
5. **Social & media** *(Feed nudge-eligible)* — Social media, Video, Audio, Entertainment
6. **Games** — Games (`CATEGORY_GAME`)
7. **News & daily tools** — News, Travel & maps, Health, Utilities

**Plus:** **`Other`** (hidden unless at least one app is uncategorized) and one **smart category**, **Noisy Apps** (members calculated automatically from behavior; see §4.6).

**Classifier pipeline** (the first match wins):
1. **User override.** The user moved the app themselves. This always wins.
2. **Bundled curated map.** A JSON file mapping `packageName → category` for top regional/global apps with `notificationDriven` flags.
3. **Capability signals.** From `<queries>`-declared intents and roles: handles `tel:` / `ACTION_DIAL` / `smsto:` / `ACTION_SENDTO` or dialer/SMS role → People & calls; handles `upi://` → Money & security; handles `mailto:` or default alarm → Email & work.
4. **`ApplicationInfo.category`.** Maps almost 1:1 into the 7 buckets: `SOCIAL`/`VIDEO`/`AUDIO` → Social & media, `GAME` → Games, `PRODUCTIVITY` → Email & work, `NEWS`/`MAPS`/`IMAGE` → News & daily tools.
5. **Generic package-name keywords.** Strictly generic domain tokens (no brand names).
6. Fallback: **Other.** Shown only when non-empty with a quick 7-choice review picker.

The app listens for `ACTION_PACKAGE_ADDED/REMOVED` and classifies new installs automatically. It then posts an optional prompt: "Zepto was added to Shopping & orders. Mute it?"

### 4.2 Notification control

**Rule model.** Each level can be `ALLOW | BLOCK | DIGEST | INHERIT`. `DIGEST` holds the notification and delivers it later in a batched summary.

```
Global master switch  (ALLOW / BLOCK / "Quiet time active")
   └── Category rule  (ALLOW / BLOCK / DIGEST / INHERIT)
         └── Noisy Apps smart rule (applies only to members; default INHERIT)
               └── App rule (ALLOW / BLOCK / DIGEST / INHERIT)
```

- **Resolution:** the most specific explicit rule wins (App > Noisy Apps > Category > Global). The Noisy Apps rule ranks above the normal category because "this app is spamming me" is a more specific signal than "this is a shopping app". **Exception:** the *Global block-all* switch overrides everything except the **"Always allow" list**. That list holds calls, alarms, banking or OTP alerts and messages from starred contacts, and the user can edit it.
- **Enforcement** (`NotificationListenerService.onNotificationPosted`):
  1. Skip ongoing, foreground-service and our own notifications.
  2. Resolve the rule for `sbn.packageName`, with the active quiet-time schedule layered on top.
  3. If the result is BLOCK: `cancelNotification(sbn.key)` and save a `HeldNotification` (package, title, timestamp, and text when it is available).
  4. Log a `NotificationEvent` for noise intelligence (§4.6). `onNotificationRemoved(sbn, ranking, reason)` later records whether the user **opened** the notification (`REASON_CLICK`) or **dismissed** it (`REASON_CANCEL`).
- **Held notifications / digest.** Blocked notifications aren't lost. They go to an in-app inbox, and an optional **digest** goes out when quiet time ends ("12 held: Shopping 7, Social 5"). Tapping an item opens the source app.
- **UI:**
  - Home has a big master toggle and a category grid. Each card shows app count, the toggle, and today's notification and screen-time totals.
  - The category screen has a toggle per app plus an "inherit" indicator.
  - The app detail screen shows the rule, notification history and a "Turn off at system level" link.
- **"Sound bleed" mitigation.** When quiet time or block-all is active, also turn on our `AutomaticZenRule` so the brief sound or vibration from a blocked app never plays. Allowed apps are then re-surfaced as needed (or the ZenPolicy allows priority conversations and calls).

### 4.3 Quiet time

- **Schedules** (as many as the user wants): name, days, start and end time, and which categories or apps are allowed. Presets: *Bedtime*, *Work focus*, *Family time*.
- Each schedule maps to **one `AutomaticZenRule`** (time-based, `TYPE_BEDTIME` / `TYPE_SCHEDULE_TIME` on Android 15+) **and** a rules overlay in the listener.
- Optional **device effects** (Android 15+): grayscale and dimmed wallpaper during Bedtime.
- **Quiet-time screen usage report:** "You used your phone 42 minutes during Bedtime. Instagram: 31 min."
- Quick tile (`TileService`): "Quiet for 1 h".

### 4.4 Screen-time monitoring

- **Data source:** `UsageStatsManager.queryEvents()`. Pair RESUMED and PAUSED events into `UsageSession(pkg, start, end)` rows. WorkManager syncs them every 15 minutes and at midnight, and the live service syncs them as they happen.
- **Metrics:** total screen time, per app, per **category**, unlock count, first pickup of the day, longest continuous session, late-night use, and **notifications received per app**. That last one comes from our listener and is a useful combination: "Instagram sent 87 notifications → 2 h 10 m".
- **Visuals:** a daily ring per category, a weekly bar chart, and trends against the previous week.
- **Limits:** daily limits per app or category, with a nudge at 80% and a firm overlay at 100% ("Limit reached: 5 more minutes / Close").

### 4.5 Doom-scroll detection and nudges

**Tier 1 (v1, no Accessibility API):** session-based heuristics.
- A `specialUse` foreground service runs only while the screen is interactive. Every ~30 s it polls `queryEvents` to find the foreground app and how long the current session has lasted.
- A **doom-scroll signal** fires when **all** of these are true:
  - the app is in an "infinite feed" category (Social, Entertainment and Video by default, editable);
  - one continuous session is at least **N minutes** (default 15);
  - optionally, a **multiplier** shortens N (late night after 23:00, repeated reopen loops such as more than 5 opens in 30 min, or the daily category limit being near).
- **Escalating nudges:**
  1. **Gentle:** a heads-up notification: "You've been on Instagram for 15 min. Still intentional?"
  2. **Firm:** an overlay card with the session time, and "I'm done" or "5 more min" (snooze).
  3. **Friction:** if the user reopens within X minutes, a 5-second "mindful pause" breathing screen before the app continues.
- Every nudge response (done or snoozed) is logged to measure what works and adapt the thresholds for each user.

**Tier 2 (later, opt-in): accessibility scroll counting.**
- An `AccessibilityService` scoped with `packageNames` to the feed apps counts `TYPE_VIEW_SCROLLED` events per minute. That gives a true "swipes per minute" signal and can tell Reels/Shorts apart from reading DMs.
- Play policy means it needs a declaration and prominent disclosure. Ship it behind a separate build flavor or a well-documented opt-in screen, and keep Tier 1 fully working without it.

### 4.6 Noise intelligence and the Noisy Apps category

**Goal:** find apps that send a lot of notifications the user doesn't act on, and make them easy to mute, without ever touching apps whose whole purpose is to notify.

#### a) What gets measured
The notification listener captures one `NotificationEvent` per **new alerting notification**. These are not counted:
- updates to a notification that already exists (same key, or `FLAG_ONLY_ALERT_ONCE`)
- group summaries (`FLAG_GROUP_SUMMARY`)
- ongoing and foreground-service notifications
- our own notifications

Each event records the package, channel ID, `Notification.category`, whether it is a conversation (`Ranking.isConversation()`, API 30+), when it was posted, whether it was at night, and how it was removed (opened, dismissed, cleared by the app, or timed out).

#### b) Protected ("notification-driven") apps never become noisy
An app is **protected** if any one of these is true:
1. Its category is **Messaging, Calling, Email**, or Clock/Alarms/Calendar.
2. It holds a system role or default: SMS app, dialer, call screening, or the default alarm/clock app.
3. It has a curated `notificationDriven: true` flag (WhatsApp, Telegram, Signal, Google Messages, Phone, Truecaller, Meet/Zoom/Teams, Gmail/Outlook, authenticator apps, emergency and health-alert apps).
4. It's learned: at least **60% of its notifications are calls or conversations** over 7 days (`CATEGORY_CALL`, `CATEGORY_MESSAGE`, `MessagingStyle`, `CallStyle`, or a conversation).

The user can move any app in or out of the protected list. Protected apps still show on the "Top notifiers" leaderboard, marked *"Messaging: excluded from Noisy"*, so the counts stay honest.

**Protection also applies to single notifications.** In apps that aren't protected, a notification is left out of the noise score if it is a call, message, conversation, alarm, reminder or event (`CATEGORY_CALL/MESSAGE/ALARM/REMINDER/EVENT`), or from a starred contact. For example, Instagram DMs don't count as noise, but "X just posted a reel" does. Banking OTP and transaction alerts are kept out the same way, through the always-allow list.

#### c) Noise score (per app, rolling 7 days, recalculated nightly by WorkManager)

| Signal | Meaning | Weight |
|---|---|---|
| **Volume** | Counted notifications per day, normalized against the user's own spread (percentile among installed apps) | 0.35 |
| **Ignore rate** | 1 − open rate (`REASON_CLICK` / total) | 0.30 |
| **Promo share** | Share that is `CATEGORY_PROMO` / `CATEGORY_RECOMMENDATION`, or posted on a channel whose ID looks promotional (`promo`, `offer`, `deal`, `marketing`, `recommend`) | 0.20 |
| **Off-hours share** | Share posted during quiet time or between 22:00 and 07:00 | 0.10 |
| **Burstiness** | Several notifications from the app within 10 minutes | 0.05 |

`noiseScore ∈ [0,1]`. An app is **Noisy** when all of these hold:
- it isn't protected;
- it was observed for at least 3 days;
- it sends at least 5 counted notifications per day;
- its score is at least 0.60.

**Hysteresis** stops apps from flapping in and out of the category. An app leaves Noisy only when its score stays below 0.45 for 7 days. The weights are config constants, so they can be tuned later from opt-in, on-device feedback ("Not noisy" or "Mute" taps).

**Channel-level insight.** Scores are also calculated per `channelId`. That lets the app suggest *"Mute Swiggy → `promotions` only; keep `order_updates`"*, so useful transactional alerts keep coming.

#### d) User experience
- **Home card:** "🔊 Noisy Apps (5) · 142 notifications today · you opened 6%". Tapping it opens a list ranked by score.
- **"Why is this noisy?"** on each app: "23/day · opened 4% · 70% promotional · 40% at night".
- **One-tap actions:** Mute all noisy apps, Digest only (deliver at 13:00 and 20:00), Mute promotional channels only, and per app: "Not noisy, keep" (permanent override) or "Always treat as noisy".
- **Top notifiers leaderboard:** every app ranked by daily notifications, including protected ones, plus a "notifications vs. time spent" comparison.
- **Weekly insight notification** (off by default; you can turn it on): "3 apps became noisy this week. They sent 410 notifications and you opened 12." Apps that join Noisy are **not muted automatically** unless the user turned on *"Auto-digest new noisy apps"*.

---

## 5. Permissions and onboarding

A step-by-step wizard. Each step explains **why** and can be skipped, and the app degrades gracefully.

| # | Permission | Unlocks | Required? |
|---|---|---|---|
| 1 | `POST_NOTIFICATIONS` (13+) | Nudges and digests | Yes |
| 2 | Notification access (NLS) | Blocking, held inbox, notification stats | Core |
| 3 | Usage access | Screen time and doom-scroll detection | Core |
| 4 | Do Not Disturb access | Silent quiet time, sound-bleed fix | Recommended |
| 5 | Display over other apps | Overlay nudges and limits | Optional |
| 6 | Ignore battery optimizations, plus OEM autostart guidance | Reliability | Recommended |
| 7 | Accessibility (Tier 2) | Scroll counting | Optional, later |

A **health check** card on the home screen flags any permission that was revoked or a listener that was unbound.

---

## 6. Data model (Room)

```
Category(id, name, icon, color, notifMode, sortOrder, isFeed, isProtected, isSmart)
AppEntry(packageName PK, label, categoryId, source[USER|CURATED|CAPABILITY|SYSTEM|KEYWORD], notifMode, dailyLimitMin,
         protection[AUTO|PROTECTED|UNPROTECTED], noisyOverride[AUTO|NEVER|ALWAYS])
GlobalState(masterMode, alwaysAllow: Set<pkg>, noisyMode, autoDigestNoisy)   -- DataStore
NotificationEvent(id, pkg, channelId, category, isConversation, isExempt, postedAt, removedAt, removalReason, offHours)  -- 30-day retention
AppNoiseStats(pkg, windowEnd, perDay, openRate, promoShare, offHoursShare, burstiness, score, isNoisy, noisySince)
ChannelNoiseStats(pkg, channelId, perDay, openRate, score)
QuietSchedule(id, name, days, start, end, allowedCategoryIds, allowedPkgs, zenRuleId, deviceEffects)
HeldNotification(id, key, pkg, title, text?, postedAt, released)
NotificationStat(pkg, date, posted, blocked)
UsageSession(id, pkg, start, end)
NudgeEvent(id, pkg, type, shownAt, response, sessionLenSec)
```

---

## 6b. UI and design language

**Reference point: Simple Mobile Tools** (Simple Gallery, Calendar, Dialer). Those apps read as trustworthy because of what they leave out: no illustrations, no onboarding carousel, no gradients, no promotional surfaces, no animation for its own sake. Just a plain list, legible labels and a toggle that does what it says. For an app asking for notification access, that restraint *is* the pitch. An app that looks like a marketing funnel is asking to be distrusted.

Two honest caveats about copying them directly:
1. **Their visual style is dated.** Much of it predates Material 3, and some screens are long undifferentiated checkbox lists. Plainness earns trust; looking abandoned does not. The goal is **restraint with current craft**: Material 3, good type hierarchy and real spacing — not a 2017 look.
2. **This app is data-heavy.** Simple Mobile Tools apps show lists; this one shows counts, trends and explanations. Those need deliberate information design, which Simple Mobile Tools never had to solve.

So: **their restraint, their honesty, their settings-as-plain-list — with Material 3 structure and charts that are actually readable.**

### a) Principles
- **Data is the decoration.** The visual interest comes from the user's own numbers, never from ornament. No hero images, no mascots, no stock illustration.
- **Every screen answers one question.** "What's noisy?" "Where did my time go?" "What is this app allowed to do?" If a screen needs a subtitle to explain its purpose, it's doing two jobs.
- **Plain words over product language.** "Blocked 412 notifications this week", not "Optimized your attention". No invented metrics, no scores out of 100, no grades. Never a number the user can't trace back to something real.
- **Nothing moves unless it means something.** Transitions are short and functional. No celebratory confetti, no streaks, no badges. Gamifying attention is exactly the pattern this app exists to push back on.
- **Dense but calm.** A high information density is fine. Visual noise is not. One accent colour, generous whitespace, and type weight for hierarchy instead of boxes inside boxes.

### b) Visual system
- **Material 3 with dynamic colour** (Material You) on Android 12+, so the app takes the user's own wallpaper palette and feels native rather than branded. A neutral fallback palette below that.
- **Themes:** System / Light / Dark / **Black** (true black for OLED). Simple Mobile Tools' per-element colour customization is a nice touch but a maintenance burden; a theme choice plus an accent picker is enough.
- **One accent colour at a time.** Category colours are the exception, used only as small identifying dots or chips, never as filled card backgrounds — twelve coloured cards is a fruit salad, not a dashboard.
- **Type:** the system font. Numbers get `tabular-nums` so they don't jitter as they update. Three sizes do nearly everything: a large figure, a label, and body text.
- **Surfaces:** flat. Dividers and spacing instead of elevation and shadows. No nested cards.
- **Icons:** Material Symbols outlined, one weight. Real app icons wherever an app is named, since they're the fastest thing to recognize in a list.
- **Charts** (Vico): no gridline clutter, no 3D, no pie charts for more than three slices. Every chart has a plain-language sentence above it stating its point: *"Evenings are your heaviest use."* Axis labels always, legends only when unavoidable, and colour never the only way to tell series apart.
- **Accessibility as a baseline:** WCAG AA contrast in all four themes, 48dp touch targets, full TalkBack labels (a toggle reads "Instagram notifications, blocked"), support for large font scales without clipping, and no meaning carried by colour alone.

### c) Structure
A bottom bar with **four** destinations, because five is where navigation starts feeling like a product suite:

| Tab | Holds |
|---|---|
| **Home** | Master switch, Noisy Apps card, today's totals, active quiet time, health warnings |
| **Apps** | Categories, per-app rules, search |
| **Insights** | Screen time, notification counts, trends, limits |
| **Settings** | Quiet-time schedules, privacy, permissions, about |

- **Home** is a single scrolling column of cards, in priority order: anything broken first (a revoked permission, a stopped listener), then the master switch, then Noisy Apps, then today's summary. No empty-state cards for features the user hasn't set up — those get one dismissible prompt, once.
- **Apps** is a list, not a grid of tiles. Each row is the app icon, name, category chip, today's count, and a three-state control. Grids look tidy in mockups and are slower to scan when you have 80 apps.
- **The toggle is always the same control** in the same position, whether it's on a category or an app, so "how do I turn this off" is learned once.
- **No floating action button.** There's no primary creative action in this app; an FAB would be decoration.
- **Empty states are a sentence, not a scene.** "No notifications held. Blocked notifications will appear here."

### d) Trust made visible in the UI
These are the screens that do the work §8b describes:
- **"What this app can see"** sits on the Home tab as a permanent row, not buried in Settings. Each permission gets a plain-language line, a status, and a *Revoke* button. Showing the user how to switch the app off is the clearest possible signal of good faith.
- **The Privacy Log** is a plain reverse-chronological list: *"14:32 · Blocked a Myntra notification · stored: app name + time."* Deliberately unstyled, so it reads like a log rather than a reassurance graphic. It's also the best screenshot on the store listing.
- **Honest numbers.** Where data is incomplete — monitoring was off, or the app was only just installed — the UI says so (*"Partial data: tracking started Tuesday"*) instead of drawing a confident chart over a gap.
- **"Why is this noisy?"** is an expandable row of real figures, not a score: *"23/day · you opened 4% · 70% promotional · 40% after 22:00."*
- **No upsell surfaces anywhere.** If optional paid extras ever exist, they live in Settings under a plain row. No banners, no interstitials, no badges on the nav bar.
- **No notification from us that the user didn't ask for.** The app shouldn't become one of the problems it measures.

### e) Governance: the lesson from Simple Mobile Tools
Simple Mobile Tools was sold to ZipoApps in late 2023, after which the Play listings gained ads and some free features moved behind subscriptions; the community forked the apps as **Fossify**. The relevant lesson isn't about those parties, it's structural: *"we won't add ads"* is a promise that survives only as long as the current owner. So the trust commitments in §8b should be made hard to reverse:
- **GPL-3** (already the repo's license), which keeps a fork legal and easy if this project ever goes bad.
- **No `INTERNET` permission in the manifest**, so adding ads would require a visible, diffable permission change that every existing user is shown.
- **An explicit commitment in `PRIVACY.md`**: if the project is ever transferred or discontinued, it will be announced in the repo, and the last ad-free, network-free build will be tagged and left available.
- **F-Droid as a second channel**, which keeps an independently built version available regardless of what happens to the Play listing.

### f) What to prototype first
Before any production UI is written, mock three screens, because they decide the rest: **Home**, **Apps** (list with the three-state control) and **Noisy Apps with "why"**. Test them on a phone with 80+ real apps installed and a week of real notification volume, not seeded demo data — density is where this kind of UI usually fails.

---

## 7. Milestones

| Phase | Scope | Est. |
|---|---|---|
| **M0** Foundation | Gradle multi-module setup, Compose theme (M3 + dynamic colour, four themes), Hilt, Room, CI (lint, unit tests, assembleDebug). **Mock the three key screens first (§6b f).** | 1 wk |
| **M1** Inventory | Launcher app query, classifier pipeline + curated JSON, category UI, drag to re-categorize, package add/remove receiver | 1.5 wk |
| **M2** Notification engine | NLS, rule resolver (unit-tested), master/category/app toggles, held inbox, always-allow list, system-settings deep link. **Start logging `NotificationEvent` now** so noise data builds up before M3.5. | 2 wk |
| **M3** Screen time | UsageStats ingestion, sessions, dashboards per category and app, notification-vs-usage stats | 2 wk |
| **M3.5** Noise intelligence | Protected-app detection, nightly noise scoring (app + channel), Noisy Apps smart category with hysteresis, DIGEST mode, leaderboard, "why noisy" explanations, weekly insight | 1.5 wk |
| **M4** Quiet time | Schedules, AutomaticZenRule integration, digest, quick tile, quiet-time usage report | 1.5 wk |
| **M5** Doom-scroll nudges | Foreground tracking service, heuristics, notification + overlay nudges, limits, nudge analytics | 2 wk |
| **M6** Hardening and release | OEM testing (Pixel, Samsung, Xiaomi, OnePlus, Vivo), battery profiling, accessibility (TalkBack), Play data-safety form, FGS `specialUse` declaration, closed beta | 2 wk |
| **M6b** Trust and transparency (§8b) | "What this app can see" screen, Privacy Log, data browser, export and delete-all, retention jobs, DB encryption, CI guard against `INTERNET`/network dependencies, reproducible-build script, `PRIVACY.md` + threat model, F-Droid metadata | 1.5 wk |
| **Later** | Tier 2 accessibility scroll detection, home-screen widgets, Wear OS tile, backup/restore of rules, optional curated-map updates | — |

The MVP is **M0–M2 + M3-lite + M3.5**: categories, three-level blocking, basic screen time and the Noisy Apps category, in about 7.5 weeks.

---

## 8. Key risks and mitigations

| Risk | Mitigation |
|---|---|
| Blocked notification still makes a sound or peeks for a moment | DND rule during block-all or quiet time. Offer "Turn off at system level" for permanently blocked apps. |
| OEM kills the services | Battery-exemption onboarding, per-OEM guidance screens, `requestRebind()`, health-check card |
| Play rejection (accessibility, FGS, sensitive permissions) | Tier 1 without Accessibility. A clear `specialUse` justification. No `QUERY_ALL_PACKAGES`. No network access. A thorough data-safety form. |
| Users or scanners mistake the app for spyware | The whole of §8b: no `INTERNET` permission, metadata-only storage, a live Privacy Log, open source with reproducible builds, F-Droid listing, no SDKs, nothing that trips malware heuristics |
| Wrong categories | Curated map + layered heuristics + one-tap user override. "Review uncategorized" flow. |
| Redacted OTP content (Android 15+) | Rules use the package name only. Banking is allow-by-default. |
| Doom-scroll false positives (for example, watching a long video on purpose) | Feed-category scoping, snooze, per-app thresholds, learning from responses |
| A messenger or calling app flagged as noisy | Protection checks at four layers (category, system roles, curated flag, learned conversation share), notifications exempted one by one, and a permanent "Not noisy" override |
| An important app (such as banking) muted because it sends many promos | Channel-level scores suggest muting only promotional channels. Apps that join Noisy are never muted automatically unless the user opts in. |
| Noise data skewed by notification updates (progress bars, live scores) | Count only new alerting posts. Skip updates, `ONLY_ALERT_ONCE`, group summaries and ongoing notifications. |
| Overlap with built-in Digital Wellbeing | Our differentiators: category-level notification control, held inbox and digest, notification-vs-usage insight, escalating nudges |

---

## 8b. Trust architecture: effective monitoring without being creepy

The app needs three of Android's most sensitive permissions. Notification access in particular is the same capability that notification-stealing malware uses, so users, reviewers and security scanners are right to be suspicious. Trust can't be won with a privacy policy. It has to be **structural**: the app should be unable to misbehave, and that should be easy for anyone to verify.

### a) Make exfiltration impossible, not just forbidden
- **No `INTERNET` permission, and no `ACCESS_NETWORK_STATE`.** This is the single strongest signal. Without it, Android's own sandbox makes a network call impossible. No privacy policy is needed to prove it; anyone can check the manifest.
- **No ads, no analytics, no crash reporting SDK, no attribution SDK.** Zero third-party libraries that talk to a server. The dependency list stays short and auditable: AndroidX, Room, Hilt and a charting library.
- **No cloud sync, no account, no sign-in, no device ID.** There is nothing to log in to, so there is no profile to build.
- **Crash handling stays local.** Crashes write to a local log file that the user can read and choose to share by hand.
- A **CI check fails the build** if `INTERNET` appears in the merged manifest or if a new dependency brings in a networking library (OkHttp, Retrofit, Firebase, gRPC). This keeps the promise true as the code grows.

### b) Store as little as possible, for as short as possible
- **Default: metadata only.** The noise engine needs the app name, channel ID, notification category, a timestamp and whether the notification was opened. It does **not** need the text. By default, **notification title and body are never written to disk.**
- **The held inbox is opt-in and separate.** Keeping a blocked notification readable means keeping its text. That's presented as its own choice: *"Keep the text of blocked notifications so you can read them later?"* If it's off, the inbox shows "Instagram · 2 held · 14:32" with no content. If it's on, held text is deleted when the notification is released or dismissed, and in any case after 7 days.
- **Retention limits with real deletion.** Notification events are kept 30 days, usage sessions 90 days, and aggregated daily totals for a year. A daily job deletes anything older, and the app shows the current row counts.
- **Database encrypted at rest** (SQLCipher, with the key in the Android Keystore), with `allowBackup=false` and no data in cloud backups.
- **Never stored at all:** notification images, attachments, contact details, clipboard, location, SMS content, keystrokes, or screen contents.

### c) Make the app observable to the user
- **A "What this app can see" screen**, reachable from the home screen and not buried in settings. It lists each permission in plain words: what it unlocks, exactly what is read, what is stored and for how long, and a *Revoke* button that deep-links to the system setting.
- **A live Privacy Log.** A reverse-chronological feed of what the app actually did: *"14:32 · Blocked a Myntra notification · stored: app name + time."* This is radical transparency, and it is also the single best answer to "is this thing spying on me?" The user can watch it work.
- **An on-device data browser.** Every table is viewable in the UI, since data the user can read is data they can judge.
- **Export** to a readable JSON or CSV file, and **Delete all data** as one clearly reachable button with a confirmation. Uninstalling also removes everything, because there is no server copy.
- **No dark patterns.** No countdown timers, no "upgrade" interstitials, no nagging for permissions that were declined, and no notifications the user didn't ask for. The weekly insight is off by default.

### d) Be verifiable by outsiders
- **Open source under GPL-3** (already the repo's license), with the full source on GitHub from the first public build.
- **Reproducible builds.** Pinned toolchain, a `verify-build.sh` script and published APK checksums, so anyone can rebuild the released APK and confirm it matches the source.
- **Publish on F-Droid as well as Play.** F-Droid builds from source on its own infrastructure and flags any anti-feature, so inclusion there is an independent audit rather than a self-claim.
- **Keep the app clean for scanners.** No reflection or dynamic code loading, no `DexClassLoader`, no obfuscated strings, no native blobs, no `READ_SMS` / `READ_CONTACTS` / `READ_PHONE_STATE`, no `SYSTEM_ALERT_WINDOW` unless the user turns on overlay nudges, and no Accessibility service in v1. Each of those is a heuristic that antivirus engines and Play's own review treat as a red flag.
- **A `PRIVACY.md` and a public threat model** in the repo, with a short, specific privacy policy — not a template.
- **An invited security review** before 1.0, with the report published whatever it says.

### e) Earn the permissions instead of demanding them
- **No permission is requested on first launch.** The app opens to a working, readable screen that explains what it does.
- **Each permission is asked for when it's first needed**, at the moment the user taps the feature that needs it, with a screen that says what it unlocks and what happens if it's declined.
- **Every permission is optional and the app degrades gracefully.** Without notification access, the app still shows screen time. Without usage access, it still blocks notifications. Nothing is held hostage.
- **Overlay and Accessibility permissions are never bundled** with the core flow. They are separate, later, clearly-labelled opt-ins.
- **A "minimal mode"** for cautious users: screen time only, using just usage access, with the notification listener never enabled.

### f) Business model that doesn't need data
Data-hungry behaviour usually follows a business model that requires it. This app has no server, so it has no server costs, which makes a clean model affordable:
- **Free and complete, with no ads.** Optional one-time purchase or "tip the developer" for cosmetic extras such as themes and icon packs, and optional paid features that need no data, for example widgets or Wear OS support.
- **Never:** ads, selling or sharing data, "anonymized" market research, affiliate links or sponsored "suggested apps". Those are stated as commitments in `PRIVACY.md`, and the absence of the `INTERNET` permission makes them technically impossible rather than merely promised.

### g) Keep monitoring effective despite all of the above
Privacy limits shouldn't make the features weak. They don't, because the signals that matter are structural, not personal:
- **Noise scoring needs counts, not content.** Volume, open rate, channel ID and timing are enough. Reading the text would add almost nothing.
- **Categorization uses the package name and declared intents**, which is why the curated map ships inside the APK instead of being fetched from a server.
- **Doom-scroll detection uses session length and app switching** from usage stats, which is accurate without watching the screen.
- **Reliability is the real risk to effectiveness**, not privacy. The mitigations are the battery-exemption and OEM onboarding, `requestRebind()` on boot, and the health-check card that tells the user when monitoring has silently stopped — which also prevents the worse failure of showing confidently wrong data.

### h) How it looks on the store listing
The listing leads with the guarantees, because for this app category they *are* the feature:
> **No internet permission. No ads. No accounts. No data leaves your phone — it can't.** Open source.

The Play data-safety form will read "no data collected, no data shared", which is unusual enough to stand out, and it is backed by a manifest anyone can inspect. Screenshots include the Privacy Log, so the transparency is visible before install.

---

## 9. Testing strategy

- **Unit:** rule resolver (all combinations of precedence, including the Noisy Apps rule), classifier pipeline, noise score + hysteresis + protected-app exclusion (fixtures: WhatsApp-like conversation stream, promo-heavy shopping app, banking app with OTP + promos), session pairing from raw usage events, doom-scroll heuristic with fake clocks.
- **Instrumented:** NLS cancel flow with a test app that posts notifications, Room migrations, AutomaticZenRule create/update.
- **Manual matrix:** Android 10, 12, 14, 15 and 16 across the main OEM skins, testing reboot, force-stop and permission revocation.

---

## 10. References

- NotificationListenerService: https://developer.android.com/reference/android/service/notification/NotificationListenerService
- AutomaticZenRule: https://developer.android.com/reference/android/app/AutomaticZenRule
- Android 15 modes / ZenDeviceEffects: https://www.androidauthority.com/android-15-bedtime-mode-apis-3440779
- Android 15 sensitive (OTP) notifications: https://androidauthority.com/android-15-sensitive-notifications-3416414
- Package visibility: https://developer.android.com/training/package-visibility/declaring
- QUERY_ALL_PACKAGES policy: https://support.google.com/googleplay/android-developer/answer/10158779
- Play AccessibilityService policy: https://support.google.com/googleplay/android-developer/answer/10964491
