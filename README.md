<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="NaijaPrep logo" width="120" />

# NaijaPrep — Offline JAMB UTME Prep

**Prepare for all 8 UTME subjects. Practise real past questions. No login, no ads, no data needed.**

[![License: MIT](https://img.shields.io/badge/License-MIT-22c55e.svg)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/ogunmuyiwajonathan/jamb-utme-prep-offline)](https://github.com/ogunmuyiwajonathan/jamb-utme-prep-offline/releases/latest)
[![Platform: Android](https://img.shields.io/badge/Platform-Android-3b82f6.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7c3aed.svg)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-0ea5e9.svg)](https://developer.android.com/compose)

</div>

---

## What it is

NaijaPrep is an offline-first native Android app for Nigerian JAMB UTME candidates. It reproduces the real 4-subject CBT exam workflow and adds a full study system around it: real past questions, topic study guides, mistake tracking, flashcards, streaks, a 16-week plan, and an AI tutor that works with your own API keys.

Everything personal stays on your device in Room and DataStore Preferences. There is no account and no backend for your data.

### The eight subjects
`Use of English` · `Mathematics` · `Physics` · `Chemistry` · `Biology` · `Christian Religious Knowledge` · `Government` · `Literature in English`

Your combination is **Use of English + any 3** of the other seven.

---

## Download

**[Get the latest APK](https://github.com/ogunmuyiwajonathan/jamb-utme-prep-offline/releases/latest)** — Android 7.0+ (API 24).

- **v1.1.1**: all 8 UTME subjects bundled offline (11,454 past questions across 200 year-subject cells, 2001–2025) with an onboarding subject picker (Use of English + any 3 electives), separate English / other-subject question counts in Custom exam and Practice, and the online ALOC API/sync/token removed — no account, no sync, offline data only.
- **AI Study Coach**: local chat history (new chat, past chats, rename, delete) and **Quiz me** compose mode — tap Quiz me and the chat box opens with a cancel icon so you can type any subject or topic to be quizzed on.
- Smart reminders (custom HH:mm times, follow-ups, quiet-hours toggle, configurable inactivity period), updater hardened with SHA-256 verification, launch/resume auto check, and unknown-app source permission handling.
- Faster startup: first screen no longer waits for every dashboard database query, the outdated-question cleanup scan is skipped unless the pack/year/policy changes, and the updater's HTTP client is created lazily.
- The release APK is signed with the Android debug keystore so it can install over an existing sideloaded debug build and update in place through the in-app updater. Use your own release keystore before distributing through an app store.
- After downloading on your phone, allow your browser to install unknown apps when prompted.

---

## Highlights

### Exam mode
- 180 questions: 60 English + 40 per elective, **120 minutes**, scored **/400**
- Subject tabs with live answered counters, countdown, calculator, flag-for-review
- Numbered question grid (green = answered, amber = flagged; legend shows Answered and Flagged)
- Keyboard shortcuts: `A/B/C/D`, `N`/`P`, arrows, `F` to flag
- Result screen with per-subject breakdown, weak topics, and admission cut-off readiness

### Study system
- **Full UTME mock**, **Custom exam** (separate Use of English count and per-other-subject count, in exam or practice mode), **Instant-feedback Study Mode**, **Topic drills**
- **Practice by Topic** from the official JAMB syllabus with exam-year badges (`JAMB 2019`)
- **Topic Study Guide** with three tabs: offline notes, AI deep-dive lesson (cached in Room), and filtered past questions
- **Mistake Bank**, **Repeat Questions** (missed 2+ times), **Bookmarks**, and rapid swipe flashcards
- **Daily 10-question sprint** + streak; daily reminder times use `AlarmManager` (custom HH:mm times, follow-up nudges, quiet hours) and `WorkManager` handles the inactivity nudge
- **16-week study plan** with 4 monthly milestones and weekly checklists
- **3-minute revision flip-cards** from formulas, laws, reagents and idioms

### Offline pack
- **11,000+ real ALOC past questions** bundled in `app/src/main/assets/alocpack/` across **200 year-subject cells** — all 8 subjects, 2001–2025
- Manifest-driven one-time import into Room; blank-option rows are quarantined from counts/search, and the retired-novel filter still applies to English while the exempted 2013 English year (incl. *The Potter's Wheel*) is kept (`BUNDLED_ENGLISH_MIN_YEAR = 2013`)
- Fully offline: no network needed after install, and the question pack is imported once from the bundled JSON assets

### AI tutor (BYOK) + Study Coach
- **AI Study Coach** chat with quiz cards: multiple-choice quiz me, hint, check answer, next question, explain
- **Local chat history** stored on the phone: new chat, open past chats, rename, delete
- **Quiz me** compose mode: tapping Quiz me focuses the chat box (with a cancel icon) so you can type any subject or topic — e.g. "Chemistry" or "Electrolysis" — and get quizzed on it
- **Gemini** for text (`gemini-3.5-flash-lite` → `gemma-3-27b-it` fallback)
- **OpenRouter Vision** for diagram questions (`google/gemma-4-31b-it:free`, retry with `openrouter/free`)
- Cache-first explanations with a **Saved Offline** badge and Regenerate
- Keys are stored locally; **no key is hardcoded in the source**

### Updates
- Silent check of the public GitHub Releases API on cold start
- Draggable, hideable floating update pill on Home/Practice Hub
- Spacious update modal with animated circular progress and automatic installer handoff
- SHA-256 verification of the release APK (asset digest or release-body `SHA-256:`); the APK is only renamed into place after the checksum matches
- Throttled automatic check on app launch/resume (skip if checked within 15 min or while an update is Downloading/ReadyToInstall); the manual check is always forced
- On Android 8.0+ the installer asks for "Install unknown apps" permission; otherwise Settings → Apps → NaijaPrep → Install unknown apps is opened for this package

---

## Build & run

**Prerequisites:** Android Studio (Java 21), Android SDK, internet for first Gradle sync.

```powershell
# Debug (install: app/build/outputs/apk/debug/app-debug.apk)
.\gradlew.bat :app:assembleDebug

# Release (debug-signed so GitHub release builds install and self-update:
# app/build/outputs/apk/release/app-release.apk)
.\gradlew.bat :app:assembleRelease :app:lintVitalRelease
```

Open the project folder in Android Studio and Run the `app` configuration on an emulator or device (minSdk 24).

The offline question pack ships as bundled JSON assets under `app/src/main/assets/alocpack/` (see `manifest.json` for the subject × year cell list). No token or network sync is required.

---

## Project layout

| Area | Path |
|---|---|
| UI screens | `app/src/main/java/com/example/ui/screens/` |
| Reusable components | `app/src/main/java/com/example/ui/components/` |
| ViewModels | `app/src/main/java/com/example/ui/viewmodel/` |
| Room + DataStore | `app/src/main/java/com/example/data/local/` |
| Models & syllabus | `app/src/main/java/com/example/data/model/` |
| ALOC + AI services | `app/src/main/java/com/example/data/remote/` |
| Repository façade | `app/src/main/java/com/example/data/repository/` |
| In-app updater | `app/src/main/java/com/example/data/update/` |
| Reminders | `app/src/main/java/com/example/data/reminder/` |
| Offline pack | `app/src/main/assets/alocpack/` |
| Handoff notes | `gemini.md` |

Architecture: single Activity + Compose Navigation, MVVM with StateFlow, Room (v6) + DataStore, OkHttp (AI calls + updater only), WorkManager. No DI framework is used; the object graph is built in `MainActivity.kt`.

---

## Privacy & security

- No account, no analytics SDK, no ads.
- API keys are entered in Settings and stored in DataStore; no keys are committed.
- The release build has R8 minification and resource shrinking enabled.
- The updater only reads public GitHub release metadata and your chosen APK asset.

See `gemini.md` for the full handoff, commit history, and known gotchas.

---

## License

Code: [MIT](LICENSE). The bundled ALOC question data is third-party and is **not** covered by this license; use it subject to ALOC's terms.
