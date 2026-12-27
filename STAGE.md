# Stages

## Active
- Stage: v1.1.3 fixes batch — fast flashcards, AI Coach vision + teacher persona, offline-first explanations, AI error/limit states, Settings + topic filtering, exam submit guard, recent scores cap 10 + Clear All
- Goal: Ship v1.1.3 (versionCode 5) with the user-approved batch: faster flashcard motion (flip/swipe/snap-back); AI never auto-shows explanations (button-only, offline explanation first, honest fallback); AI Coach accepts photos + playful Naija-teacher persona (text-only AI for text, vision AI only for real images); image compression; rate limiting (1.2 s spacing, 30 s 429 cooldown); "I am offline" / "This AI has reached its limit…" / "Try Again" states; Settings back arrow + subject selection/deselection fix (English + 3 electives, Save enabled only at 4); Topic Study/Practice show only the saved 4 subjects and non-empty topics; exam submit loading/duplicate-guard/timer stop; recent UTME scores capped at 10 with Clear All; grading idempotent.
- Files in play: `app/build.gradle.kts`, `app/src/main/java/com/example/MainActivity.kt`, `app/src/main/java/com/example/data/ai/AiTutorRepository.kt`, `app/src/main/java/com/example/data/local/Daos.kt`, `app/src/main/java/com/example/data/remote/MultiProviderAiService.kt`, `app/src/main/java/com/example/data/repository/StudyRepository.kt`, `app/src/main/java/com/example/ui/screens/AiCoachScreen.kt`, `CbtExamScreen.kt`, `MistakeBankScreen.kt`, `PracticeHubScreen.kt`, `RapidFlashcardScreen.kt`, `RevisionFlashcardScreen.kt`, `SettingsScreen.kt`, `TopicDrillScreen.kt`, `TopicStudyScreen.kt`, `app/src/main/java/com/example/ui/viewmodel/AiCoachViewModel.kt`, `ExamViewModel.kt`, `MainViewModel.kt`, `TopicDrillViewModel.kt`, `TopicStudyViewModel.kt`, `app/src/test/java/com/example/AiCoachFallbackTest.kt`, `TopicDrillFallbackTest.kt`, `STAGE.md`
- Evidence: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --console=plain --offline` → BUILD SUCCESSFUL in 3m 39s; XML: 16 suites, 148 tests, 0 failures, 0 errors, 0 skipped (4 pre-existing deprecation warnings). Tests updated: `AiCoachFallbackTest` (vision key excluded from text attempts; "I am offline" / "reached its limit" messages), `TopicDrillFallbackTest` (Unified repo now fails clearly instead of returning a fake drill). Release build (assembleRelease + lintVitalRelease), commit, install on phone and device smoke test: see Next step / Unresolved.
- Next step: finish release build `.\gradlew.bat :app:assembleRelease :app:lintVitalRelease --console=plain --offline`, verify APK on phone `R58NC1G3TQN` (install over v1.1.2, data kept), update evidence, commit locally (no push requested).
- Blockers: Phone `R58NC1G3TQN` was not attached at last `adb devices` check.
- Last update: 2026-12-27

## History

| # | Stage | Status | Finished |
|---|-------|--------|----------|
| 1 | ALOC 10-year offline pack + spacious CBT layout + topic practice + dual AI | done | 2026-12-02 |
| 2 | Biology legacy pack + cleanup | done | 2026-12-02 |
| 3 | Study/exam-readiness upgrade (Room v5, dashboard, formula sheets, AI cache, zoom, cut-off) | done | 2026-12-03 |
| 4 | First-launch student onboarding + profile integration | done | 2026-12-22 |
| 5 | Smart reminders + small fixes + updater polish (v1.1.1 prep) | done | 2026-12-23 |
| 6 | Offline-only 8-subject pack + AI Coach history/Quiz me + startup speed + UI fixes + v1.1.1 release | done | 2026-12-26 |
| 7 | v1.1.2 release — retired-novel cleanup + incomplete-question guard + data foundation | done | 2026-12-27 |

## Unresolved

- Release APK for v1.1.3 not yet built/installed/smoke-tested on phone (device not attached at last check).
- v1.1.3 changes are uncommitted in the working tree and not pushed (user said: no push).
- Security audit (`secure-app.md` dry-run read-only pass) over v1.1.3 changes not yet run.
- Phase 3 "smart action buttons" (Explain Why Option X Is Wrong / Step-by-Step / Similar Question) and "highlight-to-ask" from the earlier brief are not yet implemented; AI cache-first is.
- Highlight-to-ask requires a custom Compose `TextToolbar`, which may not be supported by the pinned Compose BOM (2024.09.00) — verify before promising it.
- Missing-diagram detector tightening, and excluding genuinely diagram-dependent questions that have no image, is still pending.
- Task 1 / Task 2 review advisories logged as tech debt: non-atomic cleanup deletes, superseded DAO queries, SQL-only count flows, image-only maths rows intentionally excluded.
- 2026 has no bundled questions, so "Auto (Random Mix 2016–2026)" and the hardcoded 2016–2026 exam-year picker still need fixing.
