# Privacy Policy — Notification Manager

**Last updated:** December 28, 2026  
**Package:** `io.github.abhisekparichha.canm`  
**Source code:** https://github.com/abhisekparichha/CentralAppNotificationManager  
**License:** GPL-3.0-only

## Summary

Notification Manager runs **100% on your device**. It has **no internet permission** (`android.permission.INTERNET` is not declared in the app manifest), no servers, no accounts, no ads, no analytics, and no crash-reporting SDKs. No data can leave your phone.

## What permissions are used and why

Every permission is optional and requested only when you choose the feature that needs it:

- **Notification access (`BIND_NOTIFICATION_LISTENER_SERVICE`)** — Lets the app act as an independent filter over incoming push notifications (Allow, Digest, or Mute), keep a local Held Notifications inbox, and calculate noisy-app counts.
- **Usage access (`PACKAGE_USAGE_STATS`)** — Optional. Reads app open/close times and unlock counts to display local screen-time totals in Insights.
- **Do Not Disturb access (`ACCESS_NOTIFICATION_POLICY`)** — Optional. Manages one named quiet rule (`Notification Manager quiet`) during pauses so muted alerts stay silent while calls, alarms, SMS/OTPs, and conversations still come through.
- **Post notifications (`POST_NOTIFICATIONS`)** — Used only to deliver batched digest summaries or reminders you turn on.

We never request SMS content (`READ_SMS`), contacts (`READ_CONTACTS`), location, camera, microphone, or `QUERY_ALL_PACKAGES`.

## What is stored on your device

All local data is stored in an encrypted SQLite database (SQLCipher with a key protected by Android Keystore) and excluded from cloud backups (`android:allowBackup="false"`).

- **Default (metadata only):** app package name, notification channel, category, timestamps, and how the alert was removed (opened/dismissed). **Notification titles and message text are NOT saved by default.**
- **Optional opt-in:** if you explicitly enable *"Save held message text"*, held notification text is kept locally and automatically deleted when read or after **7 days**.
- **Automatic retention limits:** notification event logs are deleted after **30 days**, usage sessions after **90 days**, privacy logs after **90 days**, and daily totals after **365 days**.

## Data sharing & deletion

- **Sharing:** None. There is no internet access, so nothing is transmitted to us or any third party.
- **Deletion:** Use **What this app can see → Delete all data** inside the app to wipe all local records immediately, or uninstall the app.
- **Transparency:** The in-app **Privacy log** records every muted alert, digest hold, retention cleanup, and noise check in plain text.

## Contact

Questions or security reports can be opened on the public GitHub issue tracker:  
https://github.com/abhisekparichha/CentralAppNotificationManager/issues
