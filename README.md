<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="NaijaPrep logo" width="120" />

# NaijaPrep — Offline JAMB UTME Prep

**Study 4 subjects. Practise real past questions. No login, no ads, no data needed.**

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

### The five subjects
`Use of English` · `Mathematics` · `Physics` · `Chemistry` · `Biology`

Your combination is **Use of English + any 3** of the other four.

---

## Download

**[Get the latest APK](https://github.com/ogunmuyiwajonathan/jamb-utme-prep-offline/releases/latest)** — Android 7.0+ (API 24).

- **v1.1.0**: 50 bundled ALOC year-subject cells, including English 2013/2014 and expanded 2020/2021 coverage (2,100+ questions on device).
- The release APK is signed with the Android debug keystore so it can install over an existing sideloaded debug build and update in place through the in-app updater. Use your own release keystore before distributing through an app store.
- After downloading on your phone, allow your browser to install unknown apps when prompted.

---

## Highlights

### Exam mode
- 180 questions: 60 English + 40 per elective, **120 minutes**, scored **/400**
- Subject tabs with live answered counters, countdown, calculator, flag-for-review
- Numbered question grid (green = answered, amber = flagged, outline = unanswered)
- Keyboard shortcuts: `A/B/C/D`, `N`/`P`, arrows, `F` to flag
- Result screen with per-subject breakdown, weak topics, and admission cut-off readiness

### Study system
- **Full UTME mock**, **Custom exam**, **Instant-feedback Study Mode**, **Topic drills**
- **Practice by Topic** from the official JAMB syllabus with exam-year badges (`JAMB 2019`)
- **Topic Study Guide** with three tabs: offline notes, AI deep-dive lesson (cached in Room), and filtered past questions
- **Mistake Bank**, **Repeat Questions** (missed 2+ times), **Bookmarks**, and rapid swipe flashcards
- **Daily 10-question sprint** + streak, WorkManager reminders with smart skip
- **16-week study plan** with 4 monthly milestones and weekly checklists
- **3-minute revision flip-cards** from formulas, laws, reagents and idioms

### Offline pack
- **2,100+ real ALOC past questions** bundled in `app/src/main/assets/alocpack/` across **50 year-subject cells** — English 2013–2022, Biology 2003–2012, and Chemistry/Mathematics/Physics 2015–2024
- Manifest-driven one-time import into Room; the retired-novel filter applies to English, and English 2013/2014 are kept by the cleanup floor (`BUNDLED_ENGLISH_MIN_YEAR = 2013`)
- No network needed after install; a live ALOC sync can add newer questions when you supply your own token

### AI tutor (BYOK)
- **Gemini** for text (`gemini-3.5-flash-lite` → `gemma-3-27b-it` fallback)
- **OpenRouter Vision** for diagram questions (`google/gemma-4-31b-it:free`, retry with `openrouter/free`)
- Cache-first explanations with a **Saved Offline** badge and Regenerate
- Keys are stored locally; **no key is hardcoded in the source**

### Updates
- Silent check of the public GitHub Releases API on cold start
- Draggable, hideable floating update pill on Home/Practice Hub
- Spacious update modal with animated circular progress and automatic installer handoff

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

To generate/update the offline question pack:
```powershell
python scripts/download_aloc_pack.py --api v1
```
ALOC tokens are read from the **gitignored** `scripts/.aloc_token`, never from source.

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

Architecture: single Activity + Compose Navigation, MVVM with StateFlow, Room (v6) + DataStore, Retrofit/OkHttp, WorkManager. No DI framework is used; the object graph is built in `MainActivity.kt`.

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
