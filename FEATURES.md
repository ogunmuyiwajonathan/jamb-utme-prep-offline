# NaijaPrep — Complete Feature Inventory

This document catalogs every feature currently implemented in **NaijaPrep**, organized by screen and core subsystem.

---

## 1. Practice Hub (`Practice` Tab)
- **Hero Status Banner:** Displays app branding, total cached offline questions across all subjects, and unmastered mistake count. No sync or online account — questions come from the bundled offline pack.
- **Daily Study Streak Counter:** Live card showing your consecutive-day study streak (`X-Day Study Streak`), all-time best streak, and whether today's practice session is complete (`Today Done` vs `1 Session Today`). Persisted locally in DataStore Preferences.
- **Resume Active Exam Banner:** Appears automatically if an exam was paused or exited mid-session, displaying remaining time with **Resume** and **Discard** actions.
- **4-Subject Combination Summary:** Shows your active UTME combination — *Use of English + any 3 of the 7 electives* (default: *Use of English, Physics, Chemistry, Mathematics*) — and cached question counts per subject, with a shortcut to change subjects in Settings.
- **Flexible Exam Mode Launcher:** Switch between:
  - `Full UTME (180 Qs)` — 60 English + 40 per elective • 120 mins
  - `Standard 40/Sub (160 Qs)` — 40 per subject • 120 mins
  - `Quick Drill (80 Qs)` — 20 per subject • 60 mins
  - `Sprint Drill (40 Qs)` — 10 per subject • 30 mins
- **Quick Mistake Bank Jump:** One-tap button to review unmastered mistakes when mistakes exist.
- **Recent UTME Scores List:** Displays your latest completed test scores scaled out of `/400`, raw accuracy, and completion timestamp.

---

## 2. Live UTME CBT Exam Engine (`CbtExamScreen`)
- **Official-Style Exam Top Bar:** Displays exam title, live `HH:MM:SS` countdown timer (turns urgent when ≤ 5 minutes remain and auto-submits at `00:00`), **Calc** button, and **Submit** button.
- **Pomodoro Focus Mode Toggle:** Switchable focus bar above the subject tabs that tracks continuous practice up to `30:00` and prompts you to take a 5-minute break (pausing the exam timer during rest, with options to **Start 5-Min Break**, **Skip Break**, or **Resume Early**).
- **4-Subject Switching Tabs:** Smoothly jump between your 4 subjects with live per-subject answered counters (`ENG (12/60)`, `PHY (8/40)`).
- **Rich Question Rendering:** Parses HTML subscripts/superscripts (e.g., chemical formulas `H₂O`, exponents `m/s²`) cleanly via `HtmlTextFormatter`.
- **Answer & Flag Controls:** A/B/C/D interactive option cards, **Flag for Review** toggle, and **Previous** / **Next** navigation buttons.
- **Hardware Keyboard Shortcuts:**
  - `A`, `B`, `C`, `D` — Select option A–D
  - `N` — Next question
  - `P` — Previous question
  - `F` — Flag / unflag current question
- **Color-Coded Question Navigation Grid:** Numbered boxes showing **Green** (Answered), **Amber** (Flagged), white (Unanswered), and highlighted active ring; the legend shows Answered and Flagged. Placed side-by-side on wide screens/tablets and below the question on phones.
- **Popup Calculator (`PopupCalculatorSheet`):** Modal calculator supporting `+`, `-`, `×`, `÷`, `%`, `±`, decimal input, backspace (`DEL`), and clear (`C`).
- **Pre-Submit Summary Dialog:** Warns about unanswered and flagged questions before final grading.
- **UTME `/400` Result Card & Review Mode:** Grades all subjects immediately, scales score out of `/400` with per-subject breakdown (`/100`), allows reviewing every question with correct/wrong highlights, and provides an **Explain with AI** button under each question (automatically saving explanations to Room).

---

## 3. Performance Dashboard (`Stats` Tab)
- **KPI Overview Grid:** Displays Current Study Streak, Best UTME Score (`/400`), Latest Score (`/400`), and Total Completed Sessions.
- **Last 10 Sessions Score Trend Line Chart:** Interactive native Jetpack Compose `Canvas` line chart plotting scores (`0–400`), complete with gradient area fill, a dashed `240/400` UTME target line, and tap-to-inspect point selection showing exact exam title, score, and raw accuracy.
- **Subject Proficiency Bar Chart:** Native Compose `Canvas` vertical bar chart calculating cumulative accuracy (`0–100%`) across all subjects practiced in completed exam breakdowns, color-coded by mastery tier (Strong ≥ 70%, Building 50–69%, Needs Focus < 50%).
- **Per-Subject Breakdown List:** Detailed rows showing exact `correct / attempted` tallies for every practiced subject.

---

## 4. Mistake Bank & Rapid Flashcards (`Mistakes` Tab)
- **Automatic Failure Capture:** Automatically adds missed or skipped questions from any graded exam into Room (`mistakes` table), incrementing repeat-miss counts (`wrongCount`).
- **Subject Filter Chips:** Filter unmastered mistakes by subject (`All` or specific subjects).
- **Inline Study & AI Explanations:** View your last wrong pick vs. the correct answer, expand built-in or AI-generated explanations, and run **Explain with AI** directly inside each card.
- **Mark Mastered & Retake Drills:** Mark individual items mastered or tap **Retake** to launch a CBT quiz targeting only your failed questions (answering correctly in a retake auto-graduates the question out of the unmastered bank).
- **Rapid Flashcard Mode (Tinder-Style Recall Deck):**
  - Launch from **Mistake Bank** (all subjects or filtered subject) or directly from the **Practice Hub**.
  - **3D Q ↔ A Flip:** Tap the card or the center **Answer / Question** button to smoothly flip between the Question + A–D options and the Correct Answer + Step-by-Step Explanation.
  - **Tinder-Style Swipe Gestures:** Drag/swipe **Right (`GOT IT!`)** to mark the card mastered in Room, or swipe **Left (`AGAIN`)** to push the card back to the end of the deck for another pass.
  - **Recall Speed HUD & Undo:** Tracks remaining cards, mastered count, average recall speed (`s/card`), supports one-tap **Undo**, inline **Explain with AI**, and updates your Study Streak when you clear the deck.

---

## 5. AI Weak-Topic Drill Generator (`Topic AI` Tab)
- **Subject & Topic Picker:** Choose any of the 8 bundled JAMB subjects (Use of English, Mathematics, Physics, Chemistry, Biology, CRK, Government, Literature in English) and type any syllabus topic (e.g., *Organic Chemistry*, *Concord in English*), or tap suggested syllabus topic chips. The formula sheet opens beside the topic field without the keyboard popping up when you scroll.
- **Built-In *The Lekki Headmaster (JAMB Novel)* Preset:** Dedicated quick-tap chip under English that grounds the live AI Tutor prompt (and a 10-question built-in offline bank) strictly on *The Lekki Headmaster* by Kabir Alabi Garba (characters, Stardom Schools Lekki setting, plot, and Japa vs. patriotism themes).
- **10-Question Drill Generation:** Calls your active AI provider (or offline study drill fallback if no key is configured) to create 10 JAMB-standard MCQs with answers and step-by-step explanations.
- **Offline Drill Library:** Automatically saves every generated topic drill in Room so you can retake any saved topic mini-quiz (`12 mins`) anytime without internet access.

---

## 6. Settings, Offline Pack, Theme & Multi-Provider AI (`Settings` Tab)
- **Appearance & Theme Switcher:** Choose **System**, **Light**, or **Dark** mode in Settings (persisted in DataStore Preferences), plus a 1-tap theme toggle icon directly on the **Practice Hub** hero banner with automatic edge-to-edge system bar contrast.
- **Multi-Provider AI Tutor Configuration (DataStore, Zero Login):**
  - **AI Provider Selector:** Dropdown supporting **Gemini (Google AI Studio)**, **Groq**, **OpenRouter**, and **Custom OpenAI-Compatible** endpoints.
  - **Masked API Key Field:** Paste and store your personal API key locally on-device with a Show/Hide toggle.
  - **Editable Model Name:** Auto-populates smart defaults (`gemini-2.5-flash`, `llama-3.3-70b-versatile`, `google/gemini-2.5-flash`, `gpt-4o-mini`) while letting you customize any model ID.
  - **Custom Endpoint URL:** Editable base URL field when `Custom OpenAI-Compatible` is selected.
  - **Save AI Config & Test API Key:** Persists settings to DataStore Preferences and tests the live REST endpoint immediately with latency and model verification feedback.
- **Bundled Offline Pack (no sync, no token):**
  - **11,454 past questions across 200 year-subject cells** — all 8 subjects, 2001–2025 — shipped in `app/src/main/assets/alocpack/` and imported once from the manifest into Room.
  - **Fixed 10-Year Cleanup Window:** `AlocSyllabusPolicy` pins the window to the rolling last 10 years (exam-cycle year), with overrides for bundled English 2013–2014 and legacy Biology 2003–2012. The cleanup scan runs only when the import version, exam year, or cleanup policy (`aloc_cleanup_signature`) changes.
  - **Blank-Option Row Quarantine:** Rows with a blank option (spaces or ASCII tab/newline-only) are quarantined — they stay in storage but are excluded from counts, listings, search, bookmark lists/counts, and unmastered mistake aggregates.
  - **Outdated English Novel Filter:** Automatically skips and purges English past questions referencing retired JAMB novels (*Sweet Sixteen*, *The Life Changer*, *In Dependence*, *Forcados High School*, *The Potter's Wheel*) for non-exempted years; the exempted 2013 English year keeps *The Potter's Wheel* questions.
- **4-Subject Combination Customizer:** Pick **Use of English + any 3 of the other 7 subjects** (enforces the exact 4-subject UTME rule) with live per-subject offline question counts. First-launch onboarding collects the same combination.

---

## 7. Adaptive UI, Accessibility & Offline Storage
- **Adaptive Responsive Navigation:** Bottom `NavigationBar` on phones and left-hand `NavigationRail` on tablets/foldables, plus dual-pane exam layout at `>= 780.dp`.
- **Full Light & Dark Semantic Palette (`NaijaPrepThemeTokens.semantic`):** Accessible green, amber, crimson, and selected-blue status surfaces across CBT options, Question Grid, Mistake Bank pills, Rapid Flashcards, and Performance Charts in both light and dark modes.
- **Persistence Stack:** Room SQLite (`questions`, `mistakes`, `exam_history`, `active_exam`) + Jetpack DataStore Preferences (`selected_subjects`, `preferred_exam_mode`, `theme_mode`, `pomodoro_focus_enabled`, `study_streak_*`, `ai_*`, `bundled_aloc_import_version`, `aloc_cleanup_signature`). AI Coach chats are stored locally in SharedPreferences (`naijaprep_coach_chat`).
- **Pre-Bundled Starter Pack & Fonts:** Starter questions across English, Physics, Chemistry, and Mathematics plus local `Outfit`, `Plus Jakarta Sans`, and `JetBrains Mono` typography.

---

## 9. AI Study Coach (`coach` route / floating Coach button)

- **Quiz cards:** Coach can generate multiple-choice quiz cards (bank question first, then AI fallback), with hint, check answer, explain, and next-question actions scored in chat.
- **Local chat history:** Multi-conversation history stored on the phone — **New chat**, **Chat history** list (newest first, auto-titled from the first student message), open any past chat, **rename** (blank resets to auto title), and **delete** with confirmation. Keeps up to 40 chats and 60 turns per chat; legacy single-thread history migrates automatically.
- **Quiz me compose mode:** Tapping **Quiz me** (or typing "Quiz me" / "Test me" / "Ask me a question") focuses the chat box with a **cancel** icon beside it and the placeholder "Quiz me on what? Type a subject or topic…". Whatever the student types is used for the quiz: a subject word ("Chemistry", "CRK", "maths", "Use of English", "Literature in English") targets that subject's weakest/first syllabus topic; a free topic ("Electrolysis") becomes a topic quiz. Cancel exits mode and clears the input.
- **Offline fallback:** When no AI key is configured or the provider fails, the Coach still answers and builds quizzes from the offline bank and study notes.

---

## 8. Smart Reminders
- **Multi-time reminders:** Configurable list of reminder times — toggle presets or type a custom `HH:mm` time (validated, deduplicated and sorted) in Settings, stored in DataStore and armed with `AlarmManager`.
- **Follow-ups:** Optional follow-up chain after a reminder (default every 30 min, max 4), snoozable, and stopped when the next occurrence would land in quiet hours.
- **Quiet hours toggle (21:00–07:00):** Fixed local window that wraps midnight during which reminders, follow-ups, and snooze targets are suppressed or shifted to the window end (enable/disable toggle in Settings; the window bounds are stored but not editable in the UI yet).
- **Inactivity nudge:** A one-time nudge after a configurable inactivity period (6–168h; Settings quick picks 12h/24h/48h/72h, default 24h) tracked via the last-active timestamp. WorkManager runs the periodic check; daily alarms use `AlarmManager`.
- **Actions:** Snooze, done-for-today, follow-up count, and deep links into the app (Home / daily sprint).
- **Stale-alarm cleanup:** Armed minute-of-day values are persisted in a small SharedPreferences set so removing a custom time cancels its alarm on reschedule/cancel; incoming reminder broadcasts for disabled or no-longer-selected times are dropped without notifying or re-arming.

---

## 9. GitHub Releases Updater
- **SHA-256 verification:** The release APK digest is parsed from the asset `digest` field (`sha256:<64 hex>`) or, failing that, from the release body (`SHA-256: <hex>`, `sha-256=<hex>`, `SHA256:<hex>` — case-insensitive). The APK is downloaded to a `.part` temp file, hashed while streaming, and only renamed into place after the checksum matches (case-insensitive). Mismatch or missing digest → friendly error, bad file deleted, never installed unverified. Retry/remembered-target resolution only trusts a digest/version attached to the same requested APK URL.
- **Atomic download:** Versioned file name (e.g. `app-update-1.1.1.apk`) avoids stale APKs from previous versions; `.part` files are removed on cancel/error.
- **Launch/resume checks:** Automatic check on cold start and app resume, throttled (skip if checked within 15 min) and skipped while an update is Downloading/ReadyToInstall; the manual check is always forced.
- **Install permission:** On Android 8.0+ (API 26+) the installer checks `canRequestPackageInstalls()`; if not allowed it opens `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` for the package with a message to allow "Install unknown apps" for NaijaPrep, then tap Install Update again.
