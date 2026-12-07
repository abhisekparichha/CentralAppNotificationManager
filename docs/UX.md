# User Journeys

Companion to [PLAN.md](PLAN.md) (features in §4, design language in §6b) and [BRIEF.md](BRIEF.md).
Wireframes for every screen named here live on the design canvas — see [§ Wireframes](#wireframes) at the end.

Each journey states the **trigger**, the **steps**, what counts as **success**, and where the user is most likely to **drop out**. The drop-out column matters more than the happy path: this app asks for frightening permissions and runs in the background, so most failures are abandonment and silent breakage, not bugs.

---

## The two people this is for

**A. "My phone won't shut up."** Wants relief today. Doesn't care how it works. Will abandon anything that takes more than a minute before it does something useful. Needs the muting journey (J3) to pay off immediately.

**B. "Why does this app need to read my notifications?"** Technically literate, actively suspicious, and right to be. Will read the permission screen properly and may well check the manifest. Needs the trust journey (J10) to be real, not reassuring noise.

The app has to satisfy both without making either feel the design was meant for the other. A does not want a privacy lecture; B does not want to be told "we care about your privacy" with no way to verify it.

---

## J1 · First run

**Trigger:** fresh install.
**Screens:** First launch → (optionally) Asking for access.

1. The app opens to a readable screen that **asks for nothing**. Three plainly-labelled things it can do, each with its own *Set up*.
2. Below them, before any permission is mentioned: no internet permission, no ads, no account, open source.
3. The user taps *Set up* on whichever one they actually came for.

**Success:** the user picks a feature and reaches the permission screen understanding why.
**Drop-out risk:** a permission dialog on launch. This is the single most common reason a utility like this gets uninstalled in the first thirty seconds. Hence: nothing is requested until a feature is chosen.
**Deliberate omission:** no carousel, no account, no "welcome" animation, no tour.

---

## J2 · Granting notification access

**Trigger:** the user tapped *Set up* on muting.
**Screens:** Asking for access → Android's own settings → Home.

1. A sheet states what it **reads** (which app, and when), what it **keeps** (app name and time, 30 days — *not* the text), and where it **goes** (nowhere, there is no internet permission).
2. A note says the next screen is Android's, not ours, that it can be switched off any time, and that the rest of the app works without it.
3. *Open Android settings* → the system list → back to Home.

**Success:** access granted, and the user could repeat back what the app can see.
**Drop-out risk:** this is the hard moment. Notification access is the same capability notification-stealing malware uses, so a vague screen here reads as evasive. The mitigation is specificity — naming what is *not* kept is more convincing than any assurance about what is.
**If declined:** *Not now* returns to First launch with nothing lost. Screen time and quiet hours remain available. The app must never re-ask unprompted.

---

## J3 · Muting a category

**Trigger:** "shopping apps are driving me mad".
**Screens:** Apps → Category.

1. **Apps** lists categories, each with app count, today's notification count, and one switch.
2. The user switches off *Shopping & grocery*. Done — that is the whole journey, two taps from launch.
3. Opening the category shows all 11 apps now following it, with a line explaining that, and an override per app.

**Success:** a measurable drop in interruptions on day one.
**Design notes:** the switch is in the same position at every level, so it is learned once. Messaging and Calling show as *always allowed*, which teaches the protection rule without a settings page explaining it.
**Drop-out risk:** finding that a notification the user wanted got muted. Covered by J6.

---

## J4 · Discovering the noisy apps

**Trigger:** a Home card, roughly a week in — the app needs 3+ days of data before it will claim anything.
**Screens:** Home → Noisy apps.

1. Home shows *Noisy apps · 5 · 142 notifications today, you opened 6%*.
2. The list is ranked, with the top app expanded: **38 a day · opened 4% · 91% promotional · 34% after 22:00**.
3. Three one-tap actions: *Mute all 5*, *Digest only*, *Promos only*.
4. At the bottom, apps that send a lot but are **deliberately excluded**: "WhatsApp 96/day and Phone 12/day are messaging and calling apps, so they are never treated as noisy."

**Success:** the user mutes something they would never have thought to look for, and trusts the judgement because the reasoning is shown as plain figures.
**Why no score:** "Noise score 87/100" would be an invented number the user cannot check. Four real figures are more persuasive and more honest.
**Why the exclusions are visible:** showing that WhatsApp was considered and excluded is what makes the whole feature credible. Silently leaving it out looks like an oversight.
**Drop-out risk:** one wrong call destroys confidence in the feature. Hence J5.

---

## J5 · Rescuing a wrongly-flagged app

**Trigger:** an app the user cares about appears in Noisy.
**Screens:** Noisy apps.

1. The user expands it and sees why.
2. They disagree, and tap *Keep, not noisy*.
3. It leaves the list permanently and never returns, whatever the figures say.

**Success:** one tap, no dialog, no "are you sure", no re-litigating it next week.
**Design note:** the override is adjacent to the evidence, so disagreeing is as easy as agreeing. An app that argues with the user here loses on both counts.

---

## J6 · "Did I miss something?"

**Trigger:** anxiety. The one feeling that makes people switch muting off entirely.
**Screens:** Home → Held.

1. *38 notifications muted today. Nothing was lost.*
2. Grouped by app, with times and an *Open* link to the source app.
3. A note explains that only app name and time are kept, and offers to start storing the text.

**Success:** the user confirms nothing important was missed, and keeps muting on.
**The honest trade-off, stated in the UI:** the app cannot show what a muted notification said unless it stores the text, and it does not store text by default. Rather than quietly storing it, the screen names the trade-off and lets the user choose. This is the clearest example of the privacy stance costing a feature — and of saying so instead of hiding it.

---

## J7 · Setting up quiet hours

**Trigger:** "stop waking me up."
**Screens:** Quiet time.

1. Pick a preset (*Bedtime*), adjust the times and days.
2. Choose what still gets through: calls and alarms are always allowed and cannot be switched off; messaging and banking default to on.
3. Optional: grey screen while active, and a summary when it ends.
4. Afterwards it reports honestly: *"Last night you used your phone for 42 minutes during bedtime. Mostly Instagram, 31 minutes."*

**Success:** an undisturbed night with no missed alarm and no missed call.
**Design note:** calls and alarms are shown as fixed rather than defaulted-on. A user who fears missing an emergency call needs to see that the app *cannot* block it.

---

## J8 · Being nudged mid-scroll

**Trigger:** 15+ minutes continuous in a feed app. The only journey the user did not start.
**Screens:** Doom-scroll nudge.

1. **Gentle:** an ordinary notification — *"15 minutes on Instagram. Still what you meant to be doing?"*
2. **Firmer**, if the session continues: a card over the app with the real figures (28 minutes, longest stretch today, 6 opens in half an hour, 1h 18m of a 1h limit) and *I'm done* / *5 more minutes* / *Not now*.
3. **Friction**, on a quick reopen: a brief pause screen.

**Success:** the user closes the app and does not resent being asked.
**Drop-out risk:** this is the feature most likely to get the app uninstalled. It interrupts, unprompted, during something enjoyable. Guards: it only fires in apps the user marked as feeds; *Not now* is always available; thresholds are adjustable; and every response is logged so the thresholds adapt. No streaks, no badges, no guilt language — gamifying attention is the pattern this app exists to oppose.
**Tone:** a question, never a verdict. "Still what you meant to be doing?" and not "You've wasted 28 minutes."

---

## J9 · Checking where the time went

**Trigger:** curiosity, usually weekly.
**Screens:** Insights.

1. Today's total against the usual, and a week of bars.
2. Time by category.
3. **Notifications against time spent** — the insight nothing built into the phone offers: *"Myntra interrupted you 38 times for 4 minutes of your attention."*
4. Daily limits, with current use against them.

**Success:** the user learns something that changes a setting. Insights that lead nowhere are decoration.
**Design note:** every chart carries a sentence stating its point. A chart the user has to interpret unaided has not finished its job.

---

## J10 · Auditing the app

**Trigger:** suspicion — person B, on day one or after reading about some other app's data practices.
**Screens:** Home → What this app can see → Log.

1. **What this app can see** lists each permission with what it *lets the app do*, what it *reads*, what it *keeps* and for how long, plus *Switch off*.
2. **Log** is a plain reverse-chronological record: *"16:04 · Muted a Myntra notification · Kept: app name, time"*. It includes the unglamorous entries — retention deletions, the nightly scoring run, and *"Tried to reach the internet — never. There is no internet permission to use."*
3. From there: export everything, or delete everything.

**Success:** the user satisfies themselves by **checking**, not by being reassured.
**Design note:** the log is deliberately plain — a log, not an infographic. A styled "privacy dashboard" reads as marketing; a boring list reads as a record. Offering *Switch off* next to every permission is the strongest available signal of good faith, which is why this screen sits on Home rather than three levels into Settings.

---

## J11 · Recovery after the phone kills the app

**Trigger:** an OEM battery optimiser silently revokes notification access or kills the service. The most likely real-world failure, and on some devices close to inevitable.
**Screens:** Home — monitoring stopped.

1. Home leads with it: *"Muting stopped working. Your phone switched off notification access, probably to save battery. Nothing has been muted since 09:14 yesterday."*
2. Two actions: *Turn it back on*, and *Stop this happening* (battery exemption and per-manufacturer guidance).
3. Affected figures are marked **Partial data** with the gap named: *"Notification counts are missing for 31 hours. Screen time is unaffected."* Noisy scoring says it is paused rather than showing a stale verdict.

**Success:** the user finds out from the app, not by noticing their phone got noisy again.
**Why this is a first-class screen:** silent failure is worse than visible failure. An app that shows a confident chart over a 31-hour hole has done something worse than stop working — it has lied. Naming the gap costs a little polish and buys the thing the whole app depends on.

---

## J12 · Leaving

**Trigger:** uninstall.

The user uninstalls. Everything goes with it, because there is no server copy and no account. Nothing to close, nothing to cancel, no retention email — there is no internet permission to send one with.

**Success:** leaving is as unobstructed as arriving. An app about reclaiming attention that made itself hard to leave would be self-refuting.

---

## What is deliberately absent

| Not built | Why |
|---|---|
| Account, login, cloud sync | Nothing to sync; an account would be a reason to collect data |
| Onboarding carousel | The user came to mute something, not to read |
| Streaks, badges, scores out of 100 | Gamifying attention is the problem, not the fix |
| Floating action button | No primary creative action to put in one |
| Social or sharing features | Screen time is nobody else's business |
| Upsell banners or interstitials | Paid extras, if any, are one plain row in Settings |
| Notifications we weren't asked for | The app must not become one of the problems it measures |

---

## Wireframes

Fourteen screens on a design canvas, laid out in the four groups above: **[Notification Manager Wireframes](https://claude.ai/artifact/6hTmPwUSsFaPehax55zve3)**

The bottom bar and buttons are live links, so pressing *Play* on any artboard walks the flow. Covered: First launch · Asking for access · Home · Home with monitoring stopped · Apps by category · Category detail · Noisy apps · Held · Insights · Quiet time · Doom-scroll nudge · What this app can see · Log · Settings.

The canvas is private until shared from its Share menu.

### Before production UI

Mock and test these three first (PLAN.md §6b f), because they decide the rest:
**Home**, **Apps**, and **Noisy apps with its reasoning**.

Test them on a phone with 80+ real apps installed and a week of real notification volume, not seeded demo data. Density is where this kind of UI fails, and seeded data never reproduces it.
