# Central App Notification Manager: Project Brief

**What it is:** An Android app (Kotlin, Jetpack Compose) that puts the user back in charge of their notifications and screen time from one place. Everything happens on the phone. **The app has no internet permission, so no data can leave the device — not by policy, but because Android makes it impossible.**

---

## What it does

1. **Sorts apps into categories.** Banking, Shopping & Grocery, Social, Messaging, Calling, Email, Entertainment, Games and more, worked out automatically. The user can move any app.
2. **Controls notifications at three levels.** Allow, block or batch into a digest, for all apps at once, a whole category, or one app. Blocked notifications are kept, not lost. Calls, alarms and bank OTPs always get through.
3. **Finds the noisy apps by itself.** A self-updating **Noisy Apps** group learns which apps send a lot of notifications the user never opens, especially promotions and late-night pings, and offers one-tap muting. Messengers, calling apps and anything built around notifications are always excluded.
4. **Quiet time.** Schedules such as Bedtime or Work focus silence everything except what the user allows, then deliver a summary afterwards.
5. **Screen time and gentle nudges.** Time per app and per category, unlock counts, and notifications compared with time spent. A long session in a feed app triggers an escalating nudge: a notification, then a card over the app, then a brief pause screen.

---

## Why it can be trusted

The app needs some of Android's most sensitive permissions. Notification access is the same capability notification-stealing malware uses, so suspicion is reasonable and has to be answered with structure, not promises.

**It cannot send data anywhere.**
- No internet permission at all. Anyone can verify this in the app's manifest, and an automated build check keeps it true.
- No ads, no analytics, no crash reporting, no third-party SDKs of any kind.
- No account, no sign-in, no device ID, no cloud sync. There is no profile to build and nothing to log in to.

**It stores very little.**
- By default the text of notifications is **never saved**. The noise detection needs only counts, timings and whether a notification was opened.
- Keeping blocked notifications readable is a separate opt-in choice, and that text is deleted once read or after 7 days.
- Data expires on its own: notification records after 30 days, usage after 90 days. The database is encrypted and excluded from cloud backups.
- Never touched at all: contacts, SMS content, location, clipboard, images or screen contents.

**The user can watch it work.**
- A **"What this app can see"** screen on the home screen, in plain language, with a revoke button for each permission.
- A **live Privacy Log**: *"14:32 · Blocked a Myntra notification · stored: app name + time."* The user can see exactly what the app does, as it happens.
- Every stored row is viewable in the app, exportable as a file, and erasable with one clear button.

**Outsiders can check it.**
- Open source (GPL-3) from the first public build, with reproducible builds and published checksums so anyone can rebuild the APK and confirm it matches.
- Published on F-Droid as well as Play. F-Droid builds from source itself, which makes inclusion an independent audit rather than a self-claim.
- Deliberately clean for security scanners: no obfuscation, no dynamic code loading, no SMS or contacts permissions, no Accessibility service in version 1.
- An invited security review before 1.0, published whatever it finds.

**Permissions are earned, not demanded.**
- Nothing is requested on first launch. Each permission is asked for at the moment the user taps the feature that needs it.
- Every permission is optional and the app still works without it. There is even a minimal mode: screen time only, with the notification listener never switched on.
- No dark patterns, no nagging, no notifications the user didn't ask for.

**No business model that needs data.** With no server there are no server costs, so the app is free and complete with no ads. Optional paid extras (themes, widgets, Wear OS) need no data. Selling or sharing data isn't just promised against — the missing internet permission makes it impossible.

---

## Monitoring still works properly

Privacy limits don't weaken the features, because the useful signals aren't personal ones. Noise scoring needs counts, not message text. Categorization uses the app's package name and what it declares it can do, with the reference list bundled inside the app rather than fetched. Doom-scroll detection uses session lengths from Android's own usage data.

The real threat to accuracy is reliability, not privacy: some phone makers kill background apps. The answer is a guided setup for battery exemptions, automatic recovery after reboot, and a health-check card that tells the user when monitoring has stopped — so the app never shows confidently wrong numbers.

---

## How it works under the hood

Android doesn't let one app change another app's notification settings. Instead the app uses three permissions the user grants explicitly: *notification access* to see and dismiss notifications as they arrive, *usage access* for screen time, and *Do Not Disturb access* to keep quiet time properly silent.

---

## Timeline and risks

A first usable version — categories, three-level blocking, Noisy Apps and basic screen time — in roughly 7.5 weeks. Quiet time, nudges, the transparency features and release preparation follow, for about 11 weeks to a 1.0 beta.

Main risks: phone makers killing background services, a blocked notification still making a brief sound before it is removed, and Play Store restrictions on some permissions. Each has a planned mitigation in the full plan.

**Store listing, in one line:** *No internet permission. No ads. No accounts. Your data can't leave your phone. Open source.*

Full plan: [PLAN.md](PLAN.md) — trust details in §8b.
