# NaijaPrep — Complete Feature Inventory

This document catalogs every feature currently implemented in **NaijaPrep**, organized by screen and core subsystem.

---

## 1. Practice Hub (`Practice` Tab)
- **Hero Status Banner:** Displays app branding, total cached offline questions across all subjects, unmastered mistake count, and an interactive ALOC sync status pill (`ALOC Synced` / `Get ALOC Pack`).
- **Daily Study Streak Counter:** Live card showing your consecutive-day study streak (`X-Day Study Streak`), all-time best streak, and whether today's practice session is complete (`Today Done` vs `1 Session Today`). Persisted locally in DataStore Preferences.
- **Resume Active Exam Banner:** Appears automatically if an exam was paused or exited mid-session, displaying remaining time with **Resume** and **Discard** actions.
- **4-Subject Combination Summary:** Shows your active 4 UTME subjects (default: *Use of English, Physics, Chemistry, Mathematics*) and cached question counts per subject, with a shortcut to change subjects in Settings.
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
- **Color-Coded Question Navigation Grid:** Numbered boxes showing **Green** (Answered), **Amber** (Flagged), **White** (Unanswered), and highlighted active ring; placed side-by-side on wide screens/tablets and below the question on phones.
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
- **Subject & Topic Picker:** Choose any of the 13 JAMB subjects and type any syllabus topic (e.g., *Organic Chemistry*, *Concord in English*), or tap suggested syllabus topic chips.
- **Built-In *The Lekki Headmaster (JAMB Novel)* Preset:** Dedicated quick-tap chip under English that grounds the live AI Tutor prompt (and a 10-question built-in offline bank) strictly on *The Lekki Headmaster* by Kabir Alabi Garba (characters, Stardom Schools Lekki setting, plot, and Japa vs. patriotism themes).
- **10-Question Drill Generation:** Calls your active AI provider (or offline study drill fallback if no key is configured) to create 10 JAMB-standard MCQs with answers and step-by-step explanations.
- **Offline Drill Library:** Automatically saves every generated topic drill in Room so you can retake any saved topic mini-quiz (`12 mins`) anytime without internet access.

---

## 6. Settings, Offline Sync, Theme & Multi-Provider AI (`Settings` Tab)
- **Appearance & Theme Switcher:** Choose **System**, **Light**, or **Dark** mode in Settings (persisted in DataStore Preferences), plus a 1-tap theme toggle icon directly on the **Practice Hub** hero banner with automatic edge-to-edge system bar contrast.
- **Multi-Provider AI Tutor Configuration (DataStore, Zero Login):**
  - **AI Provider Selector:** Dropdown supporting **Gemini (Google AI Studio)**, **Groq**, **OpenRouter**, and **Custom OpenAI-Compatible** endpoints.
  - **Masked API Key Field:** Paste and store your personal API key locally on-device with a Show/Hide toggle.
  - **Editable Model Name:** Auto-populates smart defaults (`gemini-2.5-flash`, `llama-3.3-70b-versatile`, `google/gemini-2.5-flash`, `gpt-4o-mini`) while letting you customize any model ID.
  - **Custom Endpoint URL:** Editable base URL field when `Custom OpenAI-Compatible` is selected.
  - **Save AI Config & Test API Key:** Persists settings to DataStore Preferences and tests the live REST endpoint immediately with latency and model verification feedback.
- **Resumable ALOC Past Questions Downloader (Pinned 2015–2024 Syllabus Window):**
  - **Fixed 10-Year Window:** `AlocSyllabusPolicy` pins the window to 2015–2024 (with overrides for bundled English 2013–2014 and legacy Biology 2003–2012), queries newest years first via `&year=`, and auto-cleans stored ALOC questions outside the allowed window.
  - **Outdated English Novel Filter:** Automatically skips and purges English past questions referencing retired JAMB novels (*Sweet Sixteen*, *The Life Changer*, *In Dependence*, *Forcados High School*, *The Potter's Wheel*); bundled English 2013/2014 survive the year-cleanup floor but matching novel items are still filtered.
  - **Smart Credit Cap & Key-Swap Resume:** Caps each sync tap at **6 calls per subject** (rotating through older years across taps) and preserves a DataStore checkpoint if a key hits HTTP 429/401/403 so swapping to another ALOC `AccessToken` resumes right where you stopped (with an optional **Restart** button).
  - **Sync Summary:** Reports exact newly added recent questions, filtered outdated items, and purged legacy entries.
- **4-Subject Combination Customizer:** Pick any 4 of the 13 supported JAMB subjects (enforces exact 4-subject selection) with live per-subject offline question counts.

---

## 7. Adaptive UI, Accessibility & Offline Storage
- **Adaptive Responsive Navigation:** Bottom `NavigationBar` on phones and left-hand `NavigationRail` on tablets/foldables, plus dual-pane exam layout at `>= 780.dp`.
- **Full Light & Dark Semantic Palette (`NaijaPrepThemeTokens.semantic`):** Accessible green, amber, crimson, and selected-blue status surfaces across CBT options, Question Grid, Mistake Bank pills, Rapid Flashcards, and Performance Charts in both light and dark modes.
- **Persistence Stack:** Room SQLite (`questions`, `mistakes`, `exam_history`, `active_exam`) + Jetpack DataStore Preferences (`selected_subjects`, `aloc_access_token`, `preferred_exam_mode`, `theme_mode`, `pomodoro_focus_enabled`, `study_streak_*`, `ai_*`).
- **Pre-Bundled Starter Pack & Fonts:** 46 starter questions across English, Physics, Chemistry, and Mathematics plus local `Outfit`, `Plus Jakarta Sans`, and `JetBrains Mono` typography.
