# Central App Notification Manager

An offline-only Android app (Kotlin, Jetpack Compose, Material 3) that puts you back in charge of your notifications, quiet hours, and screen time from one place.

**No internet permission. No ads. No accounts. Open source (GPL-3).**

## Trust guarantees
- **Network-impossible by manifest:** `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are not declared — enforced by `scripts/check_trust_guards.py` in CI against the merged manifest and dependency catalog.
- **No `QUERY_ALL_PACKAGES`:** Uses `<queries>` for launcher apps and capability intents (`upi://`, `smsto:`, `tel:`, `mailto:`).
- **No v1 `AccessibilityService`:** Tier-1 doom-scroll detection uses `UsageStatsManager` session heuristics only.
- **Metadata-only by default:** Notification title and body text are never persisted unless you explicitly opt in for the Held Inbox (deleted once read or after 7 days).
- **Encrypted local storage:** Room database encrypted with SQLCipher (key wrapped in Android Keystore AES-256-GCM), `allowBackup="false"`, and automatic retention cleanup (30d events / 90d sessions / 365d daily totals).

## Modules
```
:app                    Navigation shell (4 tabs, no FAB), Home, What this app can see, Privacy log, Settings
:core:model             Pure-Kotlin domain models, RuleResolver, AppClassifier, NoiseEngine, UsageSessionPairer, DoomScrollDetector
:core:data              Room + SQLCipher, DataStore, curated_apps.json, RetentionWorker, Hilt DI
:core:platform          AppInventoryProvider, PermissionStatusProvider, CanmNotificationListener, BootReceiver
:core:designsystem      Material 3 dynamic color (System/Light/Dark/Black), flat surfaces, shared 3-state RuleModeControl
:feature:apps           Categories & app list with search and identical 3-state toggle
:feature:notifications  Noisy apps ("why" in plain figures, visible exclusions) & Held inbox
:feature:wellbeing      Screen-time insights & partial-data indicators
:feature:onboarding     First-launch screen (asks for zero permissions) & contextual rationale sheet
```

## Build & verify
```bash
# Run pure-JVM unit tests (rule resolver, classifier, noise engine, usage pairing, doom-scroll)
./gradlew test

# Build debug APK
./gradlew :app:assembleDebug

# Enforce structural privacy guards
python3 scripts/check_trust_guards.py

# Run Android Lint
./gradlew :app:lintDebug
```

## Docs
- [docs/BRIEF.md](docs/BRIEF.md) — Project brief
- [docs/PLAN.md](docs/PLAN.md) — Architecture, platform constraints, trust architecture, roadmap
- [docs/UX.md](docs/UX.md) — User journeys (J1–J12)

## License
GNU General Public License v3.0 — see [LICENSE](LICENSE).
