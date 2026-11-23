# Central App Notification Manager — High-Level Plan (Android)

## 1. Goals

1. **Categorized app list.** Sort installed apps into groups such as Banking & Finance, Shopping & Grocery, Social Media, Messaging and Entertainment.
2. **Notification control at three levels.** Turn notifications on or off for **all apps**, a **whole category** or a **single app**.
3. **Quiet time and screen-time monitoring.** Run scheduled quiet hours, show screen time per app and per category, and **nudge the user** when they are doom-scrolling.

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
Banking & Finance · Shopping & Grocery · Food Delivery · Social Media · Messaging · Entertainment & Video · Games · News · Productivity & Work · Travel & Maps · Health · Utilities · Other

**Classifier pipeline** (the first match wins):
1. **User override.** The user moved the app themselves. This always wins.
2. **Bundled curated map.** A JSON file mapping `packageName → category` for the top ~1,000 apps, with lists per region (for example `com.phonepe.app`, `net.one97.paytm`, `com.sbi.lotusintouch` → Banking; `com.flipkart.android`, `com.grofers.customerapp`, `com.zeptoconsumerapp` → Shopping; `com.whatsapp`, `org.telegram.messenger`, `org.thoughtcrime.securesms` → Messaging; `com.instagram.android`, `com.zhiliaoapp.musically` → Social). It ships with app updates.
3. **Capability signals.** These come from `<queries>`-declared intents: handles `upi://` → Banking & Finance; handles `smsto:` / `ACTION_SENDTO` → Messaging.
4. **`ApplicationInfo.category`.** SOCIAL → Social, VIDEO/AUDIO → Entertainment, GAME → Games, NEWS → News, MAPS → Travel, PRODUCTIVITY → Productivity.
5. **Package-name keywords.** `bank|pay|upi|wallet|finance` → Banking; `shop|mart|cart|store|grocery` → Shopping; `chat|messenger` → Messaging.
6. Fallback: **Other.** This shows an "Uncategorized: review" prompt.

The app listens for `ACTION_PACKAGE_ADDED/REMOVED` and classifies new installs automatically. It then posts an optional prompt: "Zepto was added to Shopping & Grocery. Mute it?"

### 4.2 Notification control

**Rule model.** Each level is a tri-state of `ALLOW | BLOCK | INHERIT`.

```
Global master switch  (ALLOW / BLOCK / "Quiet time active")
   └── Category rule  (ALLOW / BLOCK / INHERIT)
         └── App rule (ALLOW / BLOCK / INHERIT)
```

- **Resolution:** the most specific explicit rule wins (App > Category > Global). **Exception:** the *Global block-all* switch overrides everything except the **"Always allow" list**. That list holds calls, alarms, banking or OTP alerts and messages from starred contacts, and the user can edit it.
- **Enforcement** (`NotificationListenerService.onNotificationPosted`):
  1. Skip ongoing, foreground-service and our own notifications.
  2. Resolve the rule for `sbn.packageName`, with the active quiet-time schedule layered on top.
  3. If the result is BLOCK: `cancelNotification(sbn.key)` and save a `HeldNotification` (package, title, timestamp, and text when it is available).
  4. Increment the per-app notification counters used by the stats screens.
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
Category(id, name, icon, color, notifMode, sortOrder, isFeed)
AppEntry(packageName PK, label, categoryId, source[USER|CURATED|CAPABILITY|SYSTEM|KEYWORD], notifMode, dailyLimitMin)
GlobalState(masterMode, alwaysAllow: Set<pkg>)          -- DataStore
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
| **M2** Notification engine | NLS, rule resolver (unit-tested), master/category/app toggles, held inbox, always-allow list, system-settings deep link | 2 wk |
| **M3** Screen time | UsageStats ingestion, sessions, dashboards per category and app, notification-vs-usage stats | 2 wk |
| **M4** Quiet time | Schedules, AutomaticZenRule integration, digest, quick tile, quiet-time usage report | 1.5 wk |
| **M5** Doom-scroll nudges | Foreground tracking service, heuristics, notification + overlay nudges, limits, nudge analytics | 2 wk |
| **M6** Hardening and release | OEM testing (Pixel, Samsung, Xiaomi, OnePlus, Vivo), battery profiling, accessibility (TalkBack), Play data-safety form, FGS `specialUse` declaration, closed beta | 2 wk |
| **Later** | Tier 2 accessibility scroll detection, home-screen widgets, Wear OS tile, backup/restore of rules, optional curated-map updates | — |

The MVP is **M0–M2 + M3-lite**: categories, three-level blocking and basic screen time, in about 6 weeks.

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
| Overlap with built-in Digital Wellbeing | Our differentiators: category-level notification control, held inbox and digest, notification-vs-usage insight, escalating nudges |

---

## 9. Testing strategy

- **Unit:** rule resolver (all combinations of precedence), classifier pipeline, session pairing from raw usage events, doom-scroll heuristic with fake clocks.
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
