# Stages

## Active
- Stage: First-launch student onboarding + profile integration
- Goal: Show onboarding once when `hasCompletedOnboarding == false`; persist name, target score (160–400, default 280), 4-subject combo; allow editing from Settings; show personalised greeting on Home and goal comparison on CBT result. Theme and `assets/alocpack/` untouched.
- Files in play: `data/local/UserPreferencesRepository.kt`, `data/repository/StudyRepository.kt`, `ui/viewmodel/{MainViewModel,ExamViewModel}.kt`, `ui/screens/{OnboardingScreen,PracticeHubScreen,CbtExamScreen,SettingsScreen}.kt`, `MainActivity.kt`
- Evidence: `:app:assembleDebug` running in `assemble_onboarding.log`; earlier boundary committed `9028f2d` with `:app:compileDebugKotlin` EXIT=0.
- Next step: read assemble result; if green, commit onboarding files with explicit paths; then decide whether to implement the remaining smart AI action buttons and highlight-to-ask from the prior brief.
- Blockers: None known.
- Last update: 2026-12-03

## History

| # | Stage | Status | Finished |
|---|-------|--------|----------|
| 1 | ALOC 10-year offline pack + spacious CBT layout + topic practice + dual AI | done | 2026-12-02 |
| 2 | Biology legacy pack + cleanup | done | 2026-12-02 |
| 3 | Study/exam-readiness upgrade (Room v5, dashboard, formula sheets, AI cache, zoom, cut-off) | done | 2026-12-03 |

## Unresolved

- Phase 3 "smart action buttons" (Explain Why Option X Is Wrong / Step-by-Step / Similar Question) and "highlight-to-ask" from the earlier brief are not yet implemented; AI cache-first is.
- Highlight-to-ask requires a custom Compose `TextToolbar`, which may not be supported by the pinned Compose BOM (2024.09.00) — verify before promising it.
