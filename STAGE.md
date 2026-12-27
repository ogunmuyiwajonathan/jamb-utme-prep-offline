# Stages

## Active
- Stage: v1.2.0 owner test pass + follow-ups
- Goal: Owner finishes testing v1.2.0 on phone (install from `C:\Users\User\Documents\NaijaPrep-v1.2.0.apk` or pull the GitHub release asset); fix anything reported.
- Files in play: per report.
- Evidence: v1.2.0 shipped 2026-12-27 — commits `4c4ea51` (features, 26 files +1065/-154), `c2f9d3e` (stage docs), `e147ffe` (snappier page transitions: NavHost fadeIn 120ms / fadeOut 90ms); branch `clean-main` pushed to `origin/main`; tag `v1.2.0` pushed; GitHub release https://github.com/ogunmuyiwajonathan/jamb-utme-prep-offline/releases/tag/v1.2.0 with asset `NaijaPrep-v1.2.0.apk` (31,000,055 bytes, sha256 284BA1BBFB16566F349D5ED736EA19C70FC8E14ECD03AEA0CB8F7DC173709FD3); APK copied to `C:\Users\User\Documents\NaijaPrep-v1.2.0.apk`; phone R58NC1G3TQN was disconnected at release time so the phone has the earlier v1.2.0 build without nav tweak (rebuild installed before = sha256 F11F…3B86). Portfolio updated to v1.2.0 and pushed (`b7fe4d2`, build OK, APK link = `releases/latest/download/NaijaPrep-v1.2.0.apk` HTTP 200).
- Next step: address owner test reports on the freshly installed v1.2.0 build.
- Evidence (install): 2026-12-27 phone R58NC1G3TQN reconnected → `adb uninstall com.aistudio.naijaprep.jambqx` Success → `adb install -r NaijaPrep-v1.2.0.apk` (sha256 284BA1…9FD3) Success → versionName 1.2.0/versionCode 6, MainActivity resumed, no crash, first-run onboarding shown (app data cleared by uninstall).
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
| 9 | v1.2.0 fixes batch + release (one-transaction exam grading + WAL, real diagram vision + sanitized AI errors, AI math symbols, flashcard flip-back, faster page switching) | done | 2026-12-27 |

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
