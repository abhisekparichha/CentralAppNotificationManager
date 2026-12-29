# Google Play Store Submission Guide (`io.github.abhisekparichha.canm`)

## 1. Store Graphics (Ready in `fastlane/metadata/android/en-US/images/`)
- **App Icon (512×512 PNG):** `fastlane/metadata/android/en-US/images/icon.png`
- **Feature Graphic (1024×500 PNG):** `fastlane/metadata/android/en-US/images/featureGraphic.png`
- **Phone Screenshots:** `fastlane/metadata/android/en-US/images/phoneScreenshots/1.png` … `7.png`

## 2. Privacy Policy URL
Use the rendered GitHub URL once pushed to `main`:
`https://github.com/abhisekparichha/CentralAppNotificationManager/blob/main/PRIVACY.md`

## 3. Data Safety Form
- **Does your app collect or share any of the required user data types?** → **No**
- **Is all of the user data collected by your app encrypted in transit?** → N/A (no data collected; app has zero `INTERNET` permission)
- **Do you provide a way for users to request that their data is deleted?** → **Yes** (in-app *Proof, not promises → Delete all data*, plus uninstalling)

## 4. Sensitive Permission Declarations
### Notification Listener (`BIND_NOTIFICATION_LISTENER_SERVICE`)
- **Core functionality:** On-device notification filtering (Allow, Digest, Mute) and Focus pause. Users choose which apps/categories to silence or batch into scheduled summaries while keeping calls, SMS/OTPs, messengers, and banking alerts Always Allowed.

### Usage Access (`PACKAGE_USAGE_STATS`)
- **Core functionality:** Optional screen-time comparison on the Insights tab so users can see how many interruptions an app sends versus how much time they actually spend in it. Works 100% offline on-device.

## 5. App Content Forms
- **Ads:** **No, my app does not contain ads.**
- **Content Rating (IARC):** Utility / Productivity, no violence, no user-generated content, no social/chat, no location sharing.
- **Target Audience:** General / 13+ (or 18+ if you prefer to avoid Families policy review).
- **Testing Gate (Personal Accounts):** Run a closed test with **12+ opted-in testers continuously for 14 days** before applying for Production access.
