# Privacy Policy — Notification Manager

**Effective Date:** December 29, 2026  
**Package Name:** `io.github.abhisekparichha.canm`  
**Source Code:** https://github.com/abhisekparichha/CentralAppNotificationManager  
**License:** GPL-3.0-only

## 1. Zero Data Collection & Zero Network Access
Notification Manager **does not collect, transmit, sell, or share any personal or device data**.

- The app **does not declare `android.permission.INTERNET`** or `android.permission.ACCESS_NETWORK_STATE`. It is technically impossible for the app to send any data off your device.
- There are **no user accounts**, **no analytics**, **no crash-reporting SDKs**, and **no advertisements**.

## 2. On-Device Data & Permissions
All filtering and statistics run **100% locally** inside an encrypted SQLite (SQLCipher) database on your phone:

- **Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`):** Used only when you enable filtering to read the posting app's package name, notification channel, category, and timestamp so the app can Allow, Digest, or Mute alerts. Notification message text is **not saved by default** (and if you opt in, it is deleted once read or after 7 days). Alert metadata is auto-deleted after 30 days.
- **Usage Access (`PACKAGE_USAGE_STATS`):** Optional. Used only if you enable screen-time comparison to count app foreground time and device unlocks (auto-deleted after 90 days).
- **Do Not Disturb Access (`ACCESS_NOTIFICATION_POLICY`):** Optional. Used only during Focus pause / quiet hours so muted alerts do not make a brief sound before being dismissed.
- **Post Notifications (`POST_NOTIFICATIONS`):** Optional. Used only to deliver the scheduled Calm Digest summaries you enable.

## 3. Data Deletion
You can delete all locally stored data at any time from **Proof, not promises → Delete all data** inside the app, or by uninstalling the app.

## 4. Contact
For privacy questions or security reports, open an issue at:  
https://github.com/abhisekparichha/CentralAppNotificationManager/issues
