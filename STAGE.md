# Stages

## Active
- Stage: v1.2.0 fixes batch — fast exam submit, real diagram vision for AI, AI math symbols, flashcard flip-back
- Goal: Ship v1.2.0 (versionCode 6), NOT pushed yet (owner tests first): (A) submit grades 180-question exam in one Room transaction (MistakeDao batch getMistakesByIds/upsertMistakes/markMasteredBatch, StudyRepository.persistGradingWrites inside db.withTransaction, SQLite WAL); idempotent repeat submit kept. (B) QuestionImageLoader reads `images/...` assets / data URLs / http into real base64+mime (downsized ≤1024 px, rejects non-image bytes) so vision calls send real inlineData; OpenAI-style vision fallback; text-only explanation with honest note when image can't load; vision exceptions mapped to student-facing messages; shared `Throwable.toStudentFacingAiMessage()` replaces raw `localizedMessage` in Exam/MistakeBank/RapidFlashcard/TopicStudy/TopicDrill/Main viewmodels. (C) `normalizeAiMath` + `formatAiText` convert LaTeX/Markdown to Unicode/<sup>/<sub>/<b> for all AI outputs (exam breakdown, Mistake Bank, Topic Study, flashcards, AI Coach, quiz card); AI prompts forbid LaTeX/Markdown and require Unicode symbols. (E) Flashcard flip-back uses spring (StiffnessMedium, NoBouncy) and `key(questionId)` so the next card never inherits 180° rotation.
- Files in play: `app/build.gradle.kts`, `app/src/main/java/com/example/MainActivity.kt`, `data/local/Daos.kt`, `data/local/NaijaPrepDatabase.kt`, `data/remote/MultiProviderAiService.kt`, `data/remote/QuestionImageLoader.kt` (new), `data/remote/AiFailureMessages.kt` (new), `data/repository/StudyRepository.kt`, `ui/components/HtmlTextFormatter.kt`, `CoachQuizCard.kt`, `ui/screens/AiCoachScreen.kt`, `CbtExamScreen.kt`, `MistakeBankScreen.kt`, `RapidFlashcardScreen.kt`, `TopicStudyScreen.kt`, `ui/viewmodel/ExamViewModel.kt`, `MainViewModel.kt`, `MistakeBankViewModel.kt`, `RapidFlashcardViewModel.kt`, `TopicDrillViewModel.kt`, `TopicStudyViewModel.kt`, tests `HtmlTextFormatterTest.kt`, `GradingBatchTest.kt` (new), `AiFailureMessagesTest.kt` (new), `QuestionImageLoaderTest.kt` (new), `STAGE.md`
- Evidence: `.\gradlew.bat :app:testDebugUnitTest --console=plain` → BUILD SUCCESSFUL; 19 suites, 162 tests, 0 failures, 0 skipped (includes GradingBatchTest 60-question submit + idempotency + retake masteries, QuestionImageLoaderTest loading the real chamber-G diagram asset `images/jambpro_physics_ebaab3256addb049.jpg`, HtmlTextFormatterTest AI math cases). `:app:assembleRelease :app:lintVitalRelease --offline` → BUILD SUCCESSFUL; APK 31,000,055 bytes, sha256 F11F15B7381E535089FF7D28038898CA2942D207D6321116263322B401E13B86, versionCode 6 / versionName 1.2.0, copied to `C:\Users\User\Documents\NaijaPrep-v1.2.0.apk`. Committed locally on clean-main: `4c4ea51` (26 files, +1065/-154) — NOT pushed. Installed on phone R58NC1G3TQN (`adb install -r` Success, versionName 1.2.0); AVG/Norton popped "Suspicious app found: NaijaPrep 2027" (Detection ID 5ccd103e6cc0) on install → CANCEL tapped, app resumed cleanly. On-phone feature checks (submit timing, chamber-G AI diagram answer, trig symbols, flashcard flip-back) still belong to the owner's test pass.
- Next step: wait for owner's on-phone test results; fix anything they report; only push/tag/release v1.2.0 after owner confirms (owner said do not push yet). Security audit dry-run still owed before release.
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
