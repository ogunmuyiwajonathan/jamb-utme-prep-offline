# NaijaPrep — Handoff for Android Studio / Gemini

## What the app is
Offline-first native Android JAMB UTME prep app (8 bundled subjects, no login/sync). Kotlin + Jetpack Compose (Material 3), MVVM, Room + DataStore, OkHttp (AI + updater only), WorkManager. Package `com.example`, app id `com.aistudio.naijaprep.jambqx`. minSdk 24 / target 36 / compile 36, Kotlin 2.2.10, AGP 9.1.1, Gradle 9.3.1, Compose BOM 2024.09.00. Version 1.1.1 (versionCode 3).

## Build / verification (run these, read the output, then claim success)
```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease :app:lintVitalRelease
.\gradlew.bat :app:testDebugUnitTest
```
Release builds are debug-signed through `signingConfigs.getByName("debug")` so GitHub release APKs install over a sideloaded debug build and can update themselves. Unit tests are green at last run (14 suites, 126 tests; 0 failures).
No LSP is used by OpenCode — verify with the Gradle tasks above. Previous green proof: `:app:assembleDebug` and `:app:assembleRelease` → `BUILD SUCCESSFUL`.

## Commit history (most recent first)
- v1.1.1 — offline-only bundled pack for all 8 subjects (11,454 questions, 200 cells, 2001–2025; ALOC API/sync/token removed), onboarding subject picker (English + 3 of 7 electives), separate English / other-subject counts in Custom + Practice, AI Study Coach local chat history + Quiz me compose mode, startup speed pass, Topic AI scroll/keyboard fix, formula sheet single-line tabs, grid legend fix, smart reminders + updater polish (SHA-256, launch/resume check, install permission); versionName 1.1.1 / versionCode 3
- release v1.1.0 — debug-signed GitHub release, README/download docs, versionCode 2
- `e659beb` — keep bundled English 2013/2014 cells through ALOC cleanup
- `5b87bac` — add ALOC English 2013/2014 cells and top up 2020/2021 from v1 API
- `74cd935` — stack revision/repeat buttons and selected subject chips
- `af605cd` — import and keep legacy bundled biology questions (2003–2012)
- `50d0f63` — fall back to defaults when DataStore is unreadable
- `769987c` — top up English 2021 from ALOC v1
- `69674a0` — wait for profile before onboarding; wire coach and search routes
- `6f2dcba` — AI study coach with student data context and question search

## GitHub release
- Public repo: `https://github.com/ogunmuyiwajonathan/jamb-utme-prep-offline` (default branch `main`; local working branch `clean-main`).
- Releases use tag `v<versionName>` and one `.apk` asset (`NaijaPrep-v<versionName>.apk`); the updater reads `/releases/latest`. Release body carries a `**SHA-256:** `<hex>`` line for the updater's checksum verification.
- The release APK is signed with the standard Android debug keystore (same signature as the test phone's existing install); replacing that signature would break in-place updates.
- Never push local `main` / `main-old` branches: old history contains leaked ALOC/Gemini keys.

## Architecture map
| Area | Files |
|---|---|
| Entry/nav | `MainActivity.kt` (single Activity, `NavHost`, object graph built in `NaijaPrepApp`) |
| Data layer | `data/local/` — `Entities.kt`, `Daos.kt`, `NaijaPrepDatabase.kt` (Room **v6**, migrations 1→2…5→6), `UserPreferencesRepository.kt`, `BundledAlocImporter.kt` |
| Repository | `data/repository/StudyRepository.kt` — single façade for exams, mistakes, bookmarks, AI cache, sprint, plan, topic lessons |
| Models | `data/model/` — `JambModels.kt`, `JambTopicTaxonomy.kt` (official JAMB 2027 topics), `TopicStudyGuide.kt`, `FormulaSheets.kt`, `RevisionFlashcards.kt` |
| Network | `data/remote/` — `AlocApiService.kt` (offline JSON parser + subject slug resolver only, no HTTP client), `MultiProviderAiService.kt` (Gemini/OpenRouter text + vision) |
| AI | `data/ai/AiTutorRepository.kt` — cache-first explain, smart focus, deep-dive topic lessons; `CoachChatStore.kt` — local multi-conversation chat history; `CoachQuiz.kt` — quiz request parsing, subject/topic targeting, quiz cards; `DrillNoticeStore.kt` |
| Reminders | `data/reminder/` — `StudyReminderWorker`, `StudyReminderScheduler`, `StudyReminderActionReceiver`, `StudyReminderNotifier`, `ReminderMath` (custom HH:mm times, follow-ups, fixed 21:00–07:00 quiet-hours toggle, configurable 6–168h inactivity nudge, persisted armed-alarm set) |
| Updater | `data/update/AppUpdateRepository.kt`, `ui/components/UpdateOverlayDialog.kt`, `ui/components/FloatingUpdateButton.kt` — GitHub Releases with SHA-256 verification, throttled launch/resume check, unknown-app source permission handling |
| Screens | `ui/screens/` — `CbtExamScreen`, `PracticeHubScreen`, `TopicDrillScreen`, `TopicStudyScreen`, `RevisionFlashcardScreen`, `PerformanceDashboardScreen`, `SettingsScreen`, `OnboardingScreen`, `NovelReaderScreen`, `MistakeBankScreen`, `RapidFlashcardScreen`, `AiCoachScreen`, `ExamSetupScreen`, `ModeSetupScreen` |
| Components | `ui/components/` — `FormulaSheetSheet`, `ZoomableDiagramDialog`, `ProgressShareCard`, `QuestionGrid`, `ExamTopBar`, `PerformanceCharts`, `CoachQuizCard`, `FloatingCoachButton`, AI banner |
| Theming | `ui/theme/Color.kt`, `Theme.kt`, `Type.kt` — **do not overwrite**: all new UI reuses `MaterialTheme.colorScheme` and `NaijaPrepThemeTokens.semantic` |

## Features by area
- **CBT exam**: 4 subjects, 60 English + 40 per elective, 120 min, calculator, keyboard shortcuts, question grid, `/400` result, admission cut-off card, personal target comparison.
- **Study modes**: untimed Practice Mode with instant check; Topic Drill; Mistake Bank; repeat-offender drill; daily 10-question sprint.
- **Syllabus library**: official JAMB topic taxonomy for English/Maths/Physics/Chemistry/Biology; offline notes/formulas/traps; 3 tabs — Learn, Deep-Dive AI (Room-cached), Practice past questions.
- **Progress**: Stats dashboard with score trend, subject proficiency, exam pace from stored timing; 16-week plan with DataStore weekly checklists; streak + reminders.
- **Offline pack**: `app/src/main/assets/alocpack/` — **11,454 bundled ALOC rows across 200 year-subject cells, all 8 subjects, 2001–2025** (biology 1,218 · chemistry 1,399 · CRK 1,371 · english 2,248 · government 1,311 · literature 1,166 · mathematics 1,339 · physics 1,402) plus 578 question-diagram images. `BundledAlocImporter` parses them offline through the v1 JSON parser (no network, no token); the retired-novel filter removes retired novels for non-exempted years while the exempted 2013 English year keeps *The Potter's Wheel* questions; blank-option rows are quarantined from counts/search but stay in storage. English 2013+ are exempted from cleanup via `AlocSyllabusPolicy.BUNDLED_ENGLISH_MIN_YEAR = 2013`. The outdated-question cleanup scan is skipped unless `aloc_cleanup_signature` (`cleanup-v1|<year>|<importVersion>`) changes.
- **Subjects**: `JambSubject` has 8 entries (English, Mathematics, Physics, Chemistry, Biology, CRK, Government, Literature). UTME combination = Use of English (locked) + any 3 of the 7 electives; practice picker allows any subjects.
- **Custom / Practice counts**: separate `Use of English` count and `Questions per other subject` count with live total; Practice does not overwrite the saved 4-subject combination.
- **AI Coach**: local multi-conversation chat history (`CoachChatStore`, SharedPreferences `naijaprep_coach_chat`: conversations JSON + active id + mirrored `coach_turns_json`; auto-title, rename, delete, 40 chats / 60 turns cap) and **Quiz me compose mode** (tap Quiz me → focus chat input + cancel icon, typed subject/topic becomes the quiz via `CoachQuiz.resolveQuizTarget`).
- **AI**: Gemini text + fallback `gemma-3-27b-it`; OpenRouter vision for diagram questions with `openrouter/free` retry on 429/503; cache-first explanations with "Saved Offline" badge.
- **Share**: `ProgressShareCard` renders a PNG to `cacheDir` and shares through `FileProvider` (`@xml/file_paths.xml`).
- **Updater**: public GitHub Releases (`/releases/latest`); the APK's SHA-256 is taken from the asset `digest` or a release-body `SHA-256:`/`sha-256=`/`SHA256:` line, downloaded to a versioned `.part` file, and only installed after the checksum matches (mismatch or missing digest → friendly error, bad file deleted). Retry/remembered targets only supply a checksum/version when their APK URL matches the requested URL. Automatic checks are throttled (15 min) and skipped while an update is Downloading/ReadyToInstall; manual check is forced. On Android 8.0+ the install flow handles the "Install unknown apps" permission via `ACTION_MANAGE_UNKNOWN_APP_SOURCES`.

## ALOC pack (offline only)
- The online ALOC sync, token storage, download scripts and `scripts/.aloc_token` were **removed** in v1.1.1 — the app ships the bundled pack only; there is no sync or token UI.
- Pack files: `app/src/main/assets/alocpack/<subject>/<year>.json` + `manifest.json` (200 cells, 11,454 rows) + `images/` (578 diagrams). Regenerate with your own ALOC tooling if ever needed; do not commit keys.

## Known gotchas / decisions
- **Room v6** adds `cached_topic_lessons`; never use `fallbackToDestructiveMigration()` — it wipes the downloaded ALOC cache.
- Updater: `checkForUpdate(force)` — automatic (throttled, 15 min, skipped while Downloading/ReadyToInstall) vs manual (forced). The APK is only installed after its SHA-256 matches; downloads go to a versioned `.part` file that is renamed only after verification, and `.part` files are deleted on cancel/error.
- Compose BOM 2024.09.00: `SelectionContainer(onSelection=…)` is **not** composable-safe — the highlight-to-ask attempt was reverted. Use a different approach if revisiting.
- WorkManager + Android 13: `POST_NOTIFICATIONS` declared; permission requested after onboarding and from Settings; master switch default ON.
- Daily reminders are `AlarmManager` alarms (not WorkManager); the armed minute-of-day set is persisted in SharedPreferences `study_reminder_alarms` so cancelling/rescheduling clears removed custom times, and `StudyReminderActionReceiver` drops stale/disabled `ACTION_REMINDER` broadcasts without notifying or re-arming. WorkManager only runs the inactivity check.
- Spaced repetition for mistakes uses SM-2 fields on `mistake_entries`; topic mastery is separate (80% on a topic drill) in DataStore.
- Exam-date/countdown feature was **explicitly removed** per user request — do not re-add.
- Startup: `MainViewModel.hubState` combines DataStore-backed "fast" flows (which set `profileLoaded = true`) separately from Room-backed "slow" flows (placeholder `HubUiState()` via `onStart`) so the splash doesn't wait for every dashboard query; `AppUpdateRepository.client` is created lazily; cleanup scan gated by `aloc_cleanup_signature`.
- `TopicDrillScreen` and `FormulaSheetSheet` LazyColumns must NOT use `imeNestedScroll()` (it dragged the keyboard back up when scrolling); `FormulaSheetSheet` uses `ScrollableTabRow` with single-line tab labels; `QuestionGrid` legend shows Answered + Flagged only.
- Instrumentation tests: none; JVM Robolectric tests in `app/src/test/java/com/example/` (14 suites, 126 tests).
- Test call sites in `ExampleRobolectricTest.kt` construct `StudyRepository` directly and may need the newer DAO params if tests are enabled.

## Outstanding / next ideas
- `gemini.md` is this file — keep it updated when behaviour changes.
- Verify the new Topic Study 3-tab UI and flip-card/share additions with a final `assembleDebug` after they are wired.
- Optional: true PDF export instead of PNG share; camera OCR for question capture; full-text novel reader from a licensed source (do not copy text out of the JAMB Pro APK).
