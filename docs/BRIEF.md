# Central App Notification Manager: Project Brief

**What:** An Android app (Kotlin and Jetpack Compose) that puts the user in control of notifications and screen time from one place. It runs entirely on the phone and never uses the internet.

**Core features**
1. **Categorized apps.** Installed apps are sorted automatically into groups: Banking, Shopping & Grocery, Social, Messaging, Calling, Email, Entertainment, Games and more. The user can move any app to another group.
2. **Notification control.** Allow, block or digest notifications for all apps, a whole category or a single app. Blocked notifications are kept in an inbox, not lost. Calls, alarms and bank OTPs are always allowed.
3. **Noisy Apps.** A smart category that updates itself. It learns which apps send the most notifications that the user ignores (high volume, few opened, promotional, late at night) and offers one-tap muting or a digest. Messengers, calling apps and other apps built around notifications are never included.
4. **Quiet time.** Schedules such as Bedtime and Work focus silence everything except allowed apps, then deliver a summary afterwards.
5. **Screen time and doom-scroll nudges.** Usage per app and per category, unlock counts, and notifications compared with time spent. Long sessions in feed apps trigger escalating nudges: a notification, then a card on top of the app, then a short pause screen.

**How it works:** Android doesn't let one app change another app's notification settings. Instead, the app uses three special permissions the user grants:
- *Notification access* to see and dismiss notifications as they arrive
- *Usage access* for screen time
- *Do Not Disturb access* to keep quiet time silent

**Timeline:** A first usable version (categories, blocking, Noisy Apps, basic screen time) in about 7.5 weeks. Quiet time, nudges and Play Store release preparation come after that.

**Key risks:** Some phone makers stop background apps. A blocked notification can still make a brief sound. Google Play restricts some of the permissions involved. Each risk has a planned fix in the full plan.

Full plan: [PLAN.md](PLAN.md)
