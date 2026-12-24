# Stages

## Active
- Stage: v1.1.1 release — offline-only 8-subject pack, AI Coach history + Quiz me, startup speed, UI fixes
- Goal: Ship v1.1.1: offline bundled pack for all 8 subjects (11,454 questions, 200 cells, 2001–2025) with online ALOC API/sync/token removed; onboarding picker (English + 3 of 7 electives); separate English / other-subject counts in Custom exam and Practice; AI Study Coach local chat history + Quiz me compose mode; faster startup; Topic AI scroll/keyboard fix, formula sheet single-line tabs, question-grid legend fix; release APK built and published to GitHub with tag `v1.1.1`, installed on the phone, copied to Documents.
- Files in play: `app/src/main/java/com/example/data/ai/*`, `app/src/main/java/com/example/ui/viewmodel/AiCoachViewModel.kt`, `app/src/main/java/com/example/ui/screens/AiCoachScreen.kt`, `app/src/main/java/com/example/data/model/JambModels.kt`, `app/src/main/java/com/example/data/local/BundledAlocImporter.kt`, `app/src/main/java/com/example/data/repository/StudyRepository.kt`, `app/src/main/java/com/example/data/local/UserPreferencesRepository.kt`, `app/src/main/java/com/example/ui/viewmodel/MainViewModel.kt`, `app/src/main/java/com/example/ui/screens/*`, `app/src/main/java/com/example/ui/components/*`, `app/src/main/java/com/example/MainActivity.kt`, `app/src/main/assets/alocpack/**`, tests under `app/src/test/java/com/example/`, `README.md`, `FEATURES.md`, `gemini.md`, `STAGE.md`
- Evidence: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --console=plain --offline` → BUILD SUCCESSFUL; XML: 14 suites, 126 tests, 0 failures, 0 errors, 0 skipped. Device fresh install previously verified 8-subject offline import (all 8 subjects, ~6,500 usable questions) and onboarding. Release build/install/publish evidence recorded below when done.
- Next step: finish `:app:assembleRelease :app:lintVitalRelease`; install release APK on phone (`R58NC1G3TQN`); commit explicit paths; push `clean-main` → `origin main`; create tag `v1.1.1`; publish GitHub release `v1.1.1` with `NaijaPrep-v1.1.1.apk` + SHA-256; copy APK to `C:\Users\User\Documents\NaijaPrep-v1.1.1.apk`; delete `NaijaPrep-v1.1.0.apk`.
- Blockers: None.
- Last update: 2026-12-25

## History

| # | Stage | Status | Finished |
|---|-------|--------|----------|
| 1 | ALOC 10-year offline pack + spacious CBT layout + topic practice + dual AI | done | 2026-12-02 |
| 2 | Biology legacy pack + cleanup | done | 2026-12-02 |
| 3 | Study/exam-readiness upgrade (Room v5, dashboard, formula sheets, AI cache, zoom, cut-off) | done | 2026-12-03 |
| 4 | First-launch student onboarding + profile integration | done | 2026-12-22 |
| 5 | Smart reminders + small fixes + updater polish (v1.1.1 prep) | done | 2026-12-23 |
| 6 | Offline-only 8-subject pack + AI Coach history/Quiz me + startup speed + UI fixes + v1.1.1 release | active | — |

## Unresolved

- Phase 3 "smart action buttons" (Explain Why Option X Is Wrong / Step-by-Step / Similar Question) and "highlight-to-ask" from the earlier brief are not yet implemented; AI cache-first is.
- Highlight-to-ask requires a custom Compose `TextToolbar`, which may not be supported by the pinned Compose BOM (2024.09.00) — verify before promising it.
- In-place in-app update from v1.1.0 to v1.1.1 on a physical phone has not been run manually yet (v1.1.1 APK will be installed via adb).
