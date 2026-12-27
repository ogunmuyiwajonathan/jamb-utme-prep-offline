# Stages

## Active
- Stage: v1.1.3 fixes batch — fast flashcards, AI Coach vision + teacher persona, offline-first explanations, AI error/limit states, Settings + topic filtering, exam submit guard, recent scores cap 10 + Clear All
- Goal: Ship v1.1.3 (versionCode 5) with the user-approved batch: faster flashcard motion (flip/swipe/snap-back); AI never auto-shows explanations (button-only, offline explanation first, honest fallback); AI Coach accepts photos + playful Naija-teacher persona (text-only AI for text, vision AI only for real images); image compression; rate limiting (1.2 s spacing, 30 s 429 cooldown); "I am offline" / "This AI has reached its limit…" / "Try Again" states; Settings back arrow + subject selection/deselection fix (English + 3 electives, Save enabled only at 4); Topic Study/Practice show only the saved 4 subjects and non-empty topics; exam submit loading/duplicate-guard/timer stop; recent UTME scores capped at 10 with Clear All; grading idempotent.
- Files in play: `app/build.gradle.kts`, `app/src/main/java/com/example/MainActivity.kt`, `app/src/main/java/com/example/data/ai/AiTutorRepository.kt`, `app/src/main/java/com/example/data/local/Daos.kt`, `app/src/main/java/com/example/data/remote/MultiProviderAiService.kt`, `app/src/main/java/com/example/data/repository/StudyRepository.kt`, `app/src/main/java/com/example/ui/screens/AiCoachScreen.kt`, `CbtExamScreen.kt`, `MistakeBankScreen.kt`, `PracticeHubScreen.kt`, `RapidFlashcardScreen.kt`, `RevisionFlashcardScreen.kt`, `SettingsScreen.kt`, `TopicDrillScreen.kt`, `TopicStudyScreen.kt`, `app/src/main/java/com/example/ui/viewmodel/AiCoachViewModel.kt`, `ExamViewModel.kt`, `MainViewModel.kt`, `TopicDrillViewModel.kt`, `TopicStudyViewModel.kt`, `app/src/test/java/com/example/AiCoachFallbackTest.kt`, `TopicDrillFallbackTest.kt`, `STAGE.md`
- Evidence: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --console=plain --offline` → BUILD SUCCESSFUL; XML: 16 suites, 148 tests, 0 failures, 0 errors, 0 skipped. `.\gradlew.bat :app:assembleRelease :app:lintVitalRelease :app:testDebugUnitTest --console=plain --offline` → BUILD SUCCESSFUL in 5m 33s. APK `app/build/outputs/apk/release/app-release.apk` 30,983,671 bytes, sha256 C259D496D16D9124E69D6E6803975211860D9D7E5E6325097CEEDABCB745D1F3, badging versionCode 5 / versionName 1.1.3. Commits pushed: 02be4fc + e98976c (free subject select/deselect, Save Choice + Course Requirement Helper removed) on `main`; tag v1.1.3; GitHub release v1.1.3 with asset NaijaPrep-v1.1.3.apk (30,983,671 bytes); `releases/latest` resolves to v1.1.3 and the download URL returns 200 with matching size. APK copied to `C:\Users\User\Documents\NaijaPrep-v1.1.3.apk`. Portfolio updated and pushed (50b8f2d): badge/badge link v1.1.3, copy updated, tsc OK. Phone R58NC1G3TQN installed v1.1.3 over data (Success): Settings shows "Current version: 1.1.3" + Back button; subject chips: tapped Government → deselected and Offline Question Bank Summary dropped it immediately; tapped Physics → added immediately; 4th elective tap shows "You can pick up to 3 electives"; Mistake Bank shows offline "Why A is the correct answer" without AI; Topic AI subject selector lists only saved subjects.
- Next step: finish phone checks interrupted when WhatsApp came foreground: persistence after leaving/re-entering Settings, Back arrow navigation (one Back tap landed on WhatsApp home; only tapped WhatsApp "Chats" tab, harmless), Topic Study/Practice-by-Topic list, submit dialog, recent scores cap 10 + Clear All.
- Blockers: None.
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
| 8 | v1.1.3 fixes batch + release (fast flashcards, AI Coach vision/persona, offline-first explanations, free subject selection, topic filtering, submit guard, scores cap 10) | done | 2026-12-27 |

## Unresolved

- Fine Art questions: decided NOT to add (owner, 2026-12-27). No Fine Art in ALOC, JAMB Pro or bundled pack; Vantelum/Myschool/Skolra are all-rights-reserved. Do not revisit.
- On-device verification of Settings persistence/back arrow, Topic Study lists, submit dialog and recent-scores cap was not completed (phone left WhatsApp foreground mid-run).
- Mistake Bank "Correct answer" line shows raw HTML for option text (e.g. `<p style=...>&nbsp;To</p>`) — pre-existing formatting issue, not fixed in v1.1.3.
- Security audit (`secure-app.md` dry-run read-only pass) over v1.1.3 changes not yet run.
- Phase 3 "smart action buttons" (Explain Why Option X Is Wrong / Step-by-Step / Similar Question) and "highlight-to-ask" from the earlier brief are not yet implemented; AI cache-first is.
- Highlight-to-ask requires a custom Compose `TextToolbar`, which may not be supported by the pinned Compose BOM (2024.09.00) — verify before promising it.
- Missing-diagram detector tightening, and excluding genuinely diagram-dependent questions that have no image, is still pending.
- Task 1 / Task 2 review advisories logged as tech debt: non-atomic cleanup deletes, superseded DAO queries, SQL-only count flows, image-only maths rows intentionally excluded.
- 2026 has no bundled questions, so "Auto (Random Mix 2016–2026)" and the hardcoded 2016–2026 exam-year picker still need fixing.
