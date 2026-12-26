# Stages

## Active
- Stage: v1.1.2 release — retired-novel cleanup, incomplete-question guard, data foundation (Room v7 flags/reports, study plan/sprint math, filtered search, practice/mock builders)
- Goal: Ship v1.1.2 (versionCode 4): retire every pre-Lekki JAMB English novel (2013 Potter's Wheel, 2015/16 Forcados, 2017 In Dependence, 2019/20 Sweet Sixteen, 2022 Life Changer, 2013/14 The Successors) while keeping 2025 The Lekki Headmaster; hide incomplete questions (blank visible stem, blank option, invalid answer key) on every student path via the parser, cleanup-v3 and the shared eligibility helper; land the data foundation batch (Room v7 flags/reports, study plan/sprint math, filtered search, practice/mock builders); release APK published on GitHub, installed over v1.1.1, copied to Documents.
- Files in play: `app/build.gradle.kts`, `app/schemas/com.example.data.local.NaijaPrepDatabase/7.json`, `app/src/main/java/com/example/MainActivity.kt`, `app/src/main/java/com/example/data/ai/CoachQuiz.kt`, `app/src/main/java/com/example/data/local/Daos.kt`, `app/src/main/java/com/example/data/local/Entities.kt`, `app/src/main/java/com/example/data/local/NaijaPrepDatabase.kt`, `app/src/main/java/com/example/data/local/UserPreferencesRepository.kt`, `app/src/main/java/com/example/data/model/SearchModels.kt`, `app/src/main/java/com/example/data/model/StudyPlanMath.kt`, `app/src/main/java/com/example/data/remote/AlocApiService.kt`, `app/src/main/java/com/example/data/repository/StudyRepository.kt`, `app/src/test/java/com/example/DataLayerBatchTest.kt`, `app/src/test/java/com/example/ExampleRobolectricTest.kt`, `app/src/test/java/com/example/RetiredNovelAndIncompleteQuestionTest.kt`, `app/src/test/java/com/example/StartupPerformanceTest.kt`, `STAGE.md`
- Evidence: Commits since v1.1.1: `d98765d` + `e68231e` (Task 1), `c963430` + `a3574f4` (Task 2), `bf7d0a0` (version bump). `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleRelease :app:lintVitalRelease --console=plain --offline` → BUILD SUCCESSFUL in 7m 21s; XML: 16 suites, 148 tests, 0 failures, 0 errors, 0 skipped. Read-only scan of `app/src/main/assets/alocpack/english/*.json` with the Kotlin patterns: 138 English rows flagged (121 prior + 17 newly caught), 0 false hits (2013 Novel-laureate vocab, 2013 Abuja pottery, 2020 independent-university passage, generic independence passages, all 15×2025 Lekki rows unflagged). APK `app/build/outputs/apk/release/app-release.apk`, 30,967,287 bytes, sha256 `5EBF319E55B15C6045BE4B7CED071DBD5F88126E7E7C75351CF99235CC888F96`; installed over v1.1.1 on phone `R58NC1G3TQN` (`versionCode=4`, `versionName=1.1.2`, user data kept). Device smoke test: home loaded; Daily JAMB Sprint ran (answered 1, flagged 1, submitted → 33/400 review screen, mistakes 174→183, no crash); in-app Search Past Questions "Forcados" → "No questions found", "Lekki" → 3 results (2025); no AndroidRuntime crash. Documents: old `C:\Users\User\Documents\NaijaPrep-v1.1.1.apk` deleted, `NaijaPrep-v1.1.2.apk` copied and hash verified. Release: `main` pushed to origin, tag `v1.1.2` pushed, GitHub release `v1.1.2` (id 497856386) published (not draft); APK asset upload succeeded and verified via GitHub API — asset `NaijaPrep-v1.1.2.apk` (id 943475477), 30,967,287 bytes, state `uploaded`, digest `sha256:5ebf319e55b15c6045be4b7ced071dbd5f88126e7e7c75351cf99235cc888f96`, URL `https://github.com/ogunmuyiwajonathan/jamb-utme-prep-offline/releases/download/v1.1.2/NaijaPrep-v1.1.2.apk`.
- Next step: implement the remaining user-selected batch — offline AI Coach without a key + batch "Explain with AI"; Study Depth screens / 16-week Study Plan UI; home Daily Sprint widget; diagram detector fix + filter/practice; search UI with year/topic pagination; Pomodoro removal from exams; exam-year selector drawn from actual cached years — then run the security audit/verify pass.
- Blockers: None.
- Last update: 2026-12-26

## History

| # | Stage | Status | Finished |
|---|-------|--------|----------|
| 1 | ALOC 10-year offline pack + spacious CBT layout + topic practice + dual AI | done | 2026-12-02 |
| 2 | Biology legacy pack + cleanup | done | 2026-12-02 |
| 3 | Study/exam-readiness upgrade (Room v5, dashboard, formula sheets, AI cache, zoom, cut-off) | done | 2026-12-03 |
| 4 | First-launch student onboarding + profile integration | done | 2026-12-22 |
| 5 | Smart reminders + small fixes + updater polish (v1.1.1 prep) | done | 2026-12-23 |
| 6 | Offline-only 8-subject pack + AI Coach history/Quiz me + startup speed + UI fixes + v1.1.1 release | done | 2026-12-26 |
| 7 | v1.1.2 release — retired-novel cleanup + incomplete-question guard + data foundation | active | — |

## Unresolved

- Phase 3 "smart action buttons" (Explain Why Option X Is Wrong / Step-by-Step / Similar Question) and "highlight-to-ask" from the earlier brief are not yet implemented; AI cache-first is.
- Highlight-to-ask requires a custom Compose `TextToolbar`, which may not be supported by the pinned Compose BOM (2024.09.00) — verify before promising it.
- Missing-diagram detector tightening, and excluding genuinely diagram-dependent questions that have no image, is still pending.
- Task 1 / Task 2 review advisories logged as tech debt: non-atomic cleanup deletes, superseded DAO queries, SQL-only count flows, image-only maths rows intentionally excluded.
- 2026 has no bundled questions, so "Auto (Random Mix 2016–2026)" and the hardcoded 2016–2026 exam-year picker still need fixing.
