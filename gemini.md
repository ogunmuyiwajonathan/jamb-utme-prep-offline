# NaijaPrep — Handoff for Android Studio / Gemini

## What the app is
Offline-first native Android JAMB UTME prep app. Kotlin + Jetpack Compose (Material 3), MVVM, Room + DataStore, Retrofit/OkHttp, WorkManager. Package `com.example`, app id `com.aistudio.naijaprep.jambqx`. minSdk 24 / target 36 / compile 36, Kotlin 2.2.10, AGP 9.1.1, Gradle 9.3.1, Compose BOM 2024.09.00.

## Build / verification (run these, read the output, then claim success)
```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```
No LSP is used by OpenCode — verify with the Gradle tasks above. Previous green proof: `:app:assembleDebug` → `BUILD SUCCESSFUL`.

## Commit history (most recent first)
- `b436dea` — JAMB syllabus library, 16-week plan, smart reminders (exam countdown removed)
- `fafc9ac` — exam pace, topic mastery, repeat drills, nudges, reader comfort
- `1daf2e3` — smart AI action buttons with distinct prompt focus
- `c23fcd2` — first-launch onboarding + personalised home and result
- `9028f2d` — Room v5 dashboard, formula sheets, AI cache, zoom, cut-off card
- `deb5ff5` — biology legacy pack + cleanup
- `8e9d4d0` — spacious CBT layout, topic practice, dual AI, offline ALOC pack

## Architecture map
| Area | Files |
|---|---|
| Entry/nav | `MainActivity.kt` (single Activity, `NavHost`, object graph built in `NaijaPrepApp`) |
| Data layer | `data/local/` — `Entities.kt`, `Daos.kt`, `NaijaPrepDatabase.kt` (Room **v6**, migrations 1→2…5→6), `UserPreferencesRepository.kt`, `BundledAlocImporter.kt` |
| Repository | `data/repository/StudyRepository.kt` — single façade for exams, mistakes, bookmarks, AI cache, sprint, plan, topic lessons |
| Models | `data/model/` — `JambModels.kt`, `JambTopicTaxonomy.kt` (official JAMB 2027 topics), `TopicStudyGuide.kt`, `FormulaSheets.kt`, `RevisionFlashcards.kt` |
| Network | `data/remote/` — `AlocApiService.kt` (v2 + v1 adapter), `MultiProviderAiService.kt` (Gemini/OpenRouter text + vision) |
| AI | `data/ai/AiTutorRepository.kt` — cache-first explain, smart focus, deep-dive topic lessons |
| Reminders | `data/reminder/StudyReminderWorker.kt` — WorkManager daily worker, smart skip, deep link `navigate_to=daily_sprint` |
| Screens | `ui/screens/` — `CbtExamScreen`, `PracticeHubScreen`, `TopicDrillScreen`, `TopicStudyScreen`, `RevisionFlashcardScreen`, `PerformanceDashboardScreen`, `SettingsScreen`, `OnboardingScreen`, `NovelReaderScreen`, `MistakeBankScreen`, `RapidFlashcardScreen` |
| Components | `ui/components/` — `FormulaSheetSheet`, `ZoomableDiagramDialog`, `ProgressShareCard`, `QuestionGrid`, `ExamTopBar`, `PerformanceCharts`, AI banner |
| Theming | `ui/theme/Color.kt`, `Theme.kt`, `Type.kt` — **do not overwrite**: all new UI reuses `MaterialTheme.colorScheme` and `NaijaPrepThemeTokens.semantic` |

## Features by area
- **CBT exam**: 4 subjects, 60 English + 40 per elective, 120 min, calculator, keyboard shortcuts, question grid, `/400` result, admission cut-off card, personal target comparison.
- **Study modes**: untimed Practice Mode with instant check; Topic Drill; Mistake Bank; repeat-offender drill; daily 10-question sprint.
- **Syllabus library**: official JAMB topic taxonomy for English/Maths/Physics/Chemistry/Biology; offline notes/formulas/traps; 3 tabs — Learn, Deep-Dive AI (Room-cached), Practice past questions.
- **Progress**: Stats dashboard with score trend, subject proficiency, exam pace from stored timing; 16-week plan with DataStore weekly checklists; streak + reminders.
- **Offline pack**: `app/src/main/assets/alocpack/` — 1,954+ real ALOC questions, 5 subjects, manifest-driven one-time import by `BundledAlocImporter`.
- **AI**: Gemini text + fallback `gemma-3-27b-it`; OpenRouter vision for diagram questions with `openrouter/free` retry on 429/503; cache-first explanations with "Saved Offline" badge.
- **Share**: `ProgressShareCard` renders a PNG to `cacheDir` and shares through `FileProvider` (`@xml/file_paths.xml`).

## ALOC keys / pack regeneration
- Keys live only in **gitignored** `scripts/.aloc_token` (9 keys, one per line). Never commit them.
- Production v2 (`questions.aloc.com.ng/api/v2/m`) rejects these keys; they work on dev/v1 (`dev.aloc.com.ng/api/v1`, header `X-API-Key`).
- Regenerate: `python scripts/download_aloc_pack.py --api v1` (resumes, skips existing files, merges manifest). Biology legacy: `--biology-legacy` (2001–2014).
- Full pack: 38+ cells, ~1,954 questions, 0 failures at last run. Rate limits handled by 65 s cooldown + permanent key retirement.

## Known gotchas / decisions
- **Room v6** adds `cached_topic_lessons`; never use `fallbackToDestructiveMigration()` — it wipes the downloaded ALOC cache.
- Compose BOM 2024.09.00: `SelectionContainer(onSelection=…)` is **not** composable-safe — the highlight-to-ask attempt was reverted. Use a different approach if revisiting.
- WorkManager + Android 13: `POST_NOTIFICATIONS` declared; permission requested after onboarding and from Settings; master switch default ON.
- Spaced repetition for mistakes uses SM-2 fields on `mistake_entries`; topic mastery is separate (80% on a topic drill) in DataStore.
- Exam-date/countdown feature was **explicitly removed** per user request — do not re-add.
- `buildConfigField("String","ALOC_ACCESS_TOKEN","\"\"")` with secrets-plugin ignore list — avoids invalid empty Java generation.
- Test call sites in `ExampleRobolectricTest.kt` construct `StudyRepository` directly and may need the newer DAO params if tests are enabled.

## Outstanding / next ideas
- `gemini.md` is this file — keep it updated when behaviour changes.
- Verify the new Topic Study 3-tab UI and flip-card/share additions with a final `assembleDebug` after they are wired.
- Optional: true PDF export instead of PNG share; camera OCR for question capture; full-text novel reader from a licensed source (do not copy text out of the JAMB Pro APK).
