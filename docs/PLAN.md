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

- **Language/UI:** Kotlin, Jetpack Compose, Material 3 (dynamic color)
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

**Categories (editable, and users can add their own):**
Banking & Finance · Shopping & Grocery · Food Delivery · Social Media · Messaging · **Calling** · Email · Entertainment & Video · Games · News · Productivity & Work · Travel & Maps · Health · Utilities · Other

There is also one **smart category**, **🔊 Noisy Apps**. Its members are calculated automatically, and an app in it also stays in its normal category (see §4.6).

**Classifier pipeline** (the first match wins):
1. **User override.** The user moved the app themselves. This always wins.
2. **Bundled curated map.** A JSON file mapping `packageName → category` for the top ~1,000 apps, with lists per region (for example `com.phonepe.app`, `net.one97.paytm`, `com.sbi.lotusintouch` → Banking; `com.flipkart.android`, `com.grofers.customerapp`, `com.zeptoconsumerapp` → Shopping; `com.whatsapp`, `org.telegram.messenger`, `org.thoughtcrime.securesms` → Messaging; `com.instagram.android`, `com.zhiliaoapp.musically` → Social). It ships with app updates.
3. **Capability signals.** These come from `<queries>`-declared intents and roles: handles `upi://` → Banking & Finance; handles `smsto:` / `ACTION_SENDTO`, or is the default SMS app (`Telephony.Sms.getDefaultSmsPackage`) → Messaging; handles `tel:` / `ACTION_DIAL`, or holds the dialer role → Calling; handles `mailto:` → Email.
4. **`ApplicationInfo.category`.** SOCIAL → Social, VIDEO/AUDIO → Entertainment, GAME → Games, NEWS → News, MAPS → Travel, PRODUCTIVITY → Productivity.
5. **Package-name keywords.** `bank|pay|upi|wallet|finance` → Banking; `shop|mart|cart|store|grocery` → Shopping; `chat|messenger` → Messaging.
6. Fallback: **Other.** This shows an "Uncategorized: review" prompt.

The app listens for `ACTION_PACKAGE_ADDED/REMOVED` and classifies new installs automatically. It then posts an optional prompt: "Zepto was added to Shopping & Grocery. Mute it?"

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

## 7. Milestones

| Phase | Scope | Est. |
|---|---|---|
| **M0** Foundation | Gradle multi-module setup, Compose theme, Hilt, Room, CI (lint, unit tests, assembleDebug) | 1 wk |
| **M1** Inventory | Launcher app query, classifier pipeline + curated JSON, category UI, drag to re-categorize, package add/remove receiver | 1.5 wk |
| **M2** Notification engine | NLS, rule resolver (unit-tested), master/category/app toggles, held inbox, always-allow list, system-settings deep link. **Start logging `NotificationEvent` now** so noise data builds up before M3.5. | 2 wk |
| **M3** Screen time | UsageStats ingestion, sessions, dashboards per category and app, notification-vs-usage stats | 2 wk |
| **M3.5** Noise intelligence | Protected-app detection, nightly noise scoring (app + channel), Noisy Apps smart category with hysteresis, DIGEST mode, leaderboard, "why noisy" explanations, weekly insight | 1.5 wk |
| **M4** Quiet time | Schedules, AutomaticZenRule integration, digest, quick tile, quiet-time usage report | 1.5 wk |
| **M5** Doom-scroll nudges | Foreground tracking service, heuristics, notification + overlay nudges, limits, nudge analytics | 2 wk |
| **M6** Hardening and release | OEM testing (Pixel, Samsung, Xiaomi, OnePlus, Vivo), battery profiling, accessibility (TalkBack), Play data-safety form, FGS `specialUse` declaration, closed beta | 2 wk |
| **Later** | Tier 2 accessibility scroll detection, home-screen widgets, Wear OS tile, backup/restore of rules, optional curated-map updates | — |

The MVP is **M0–M2 + M3-lite + M3.5**: categories, three-level blocking, basic screen time and the Noisy Apps category, in about 7.5 weeks.

---

## 8. Key risks and mitigations

| Risk | Mitigation |
|---|---|
| Blocked notification still makes a sound or peeks for a moment | DND rule during block-all or quiet time. Offer "Turn off at system level" for permanently blocked apps. |
| OEM kills the services | Battery-exemption onboarding, per-OEM guidance screens, `requestRebind()`, health-check card |
| Play rejection (accessibility, FGS, sensitive permissions) | Tier 1 without Accessibility. A clear `specialUse` justification. No `QUERY_ALL_PACKAGES`. No network access. A thorough data-safety form. |
| Wrong categories | Curated map + layered heuristics + one-tap user override. "Review uncategorized" flow. |
| Redacted OTP content (Android 15+) | Rules use the package name only. Banking is allow-by-default. |
| Doom-scroll false positives (for example, watching a long video on purpose) | Feed-category scoping, snooze, per-app thresholds, learning from responses |
| A messenger or calling app flagged as noisy | Protection checks at four layers (category, system roles, curated flag, learned conversation share), notifications exempted one by one, and a permanent "Not noisy" override |
| An important app (such as banking) muted because it sends many promos | Channel-level scores suggest muting only promotional channels. Apps that join Noisy are never muted automatically unless the user opts in. |
| Noise data skewed by notification updates (progress bars, live scores) | Count only new alerting posts. Skip updates, `ONLY_ALERT_ONCE`, group summaries and ongoing notifications. |
| Overlap with built-in Digital Wellbeing | Our differentiators: category-level notification control, held inbox and digest, notification-vs-usage insight, escalating nudges |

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
