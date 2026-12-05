# NaijaPrep — Product Requirements Document (PRD)

## 1. Overview & Vision
**NaijaPrep** is an offline-first, native Android JAMB UTME Computer-Based Test (CBT) simulator and personal AI study companion built with Kotlin, Jetpack Compose, Material 3, Room, and DataStore Preferences. It reproduces the official Nigerian UTME 4-subject exam workflow while adding an automatic Mistake Bank, a Performance Analytics Dashboard, a Daily Study Streak tracker, ALOC past-question offline caching, and a Bring-Your-Own-Key (BYOK) multi-provider AI Tutor.

**Core Design Philosophy:**
- **Zero-Login Privacy & Reliability:** All exam sessions, downloaded past questions, analytics, streak counts, and personal API tokens stay strictly on-device in Room and DataStore Preferences.
- **Offline-First Study:** Ships with a 46-question curated starter pack and caches thousands of additional past questions locally so students can study anywhere without mobile data.
- **Classic Exam Green & Adaptive Light/Dark Mode:** High-clarity, distraction-free Classic Exam Green light mode paired with a low-glare deep forest dark mode (selectable via **System / Light / Dark** in Settings or 1-tap toggle on the Practice Hub), tailored for long study sessions on both phones and tablets (`NavigationBar` on compact screens, `NavigationRail` + split-pane exam view on wide screens).

---

## 2. Target Audience
- Nigerian secondary school students and UTME candidates preparing for the 4-subject JAMB examination.
- Self-paced learners who need authentic timed CBT pacing, weak-topic drills, and instant step-by-step explanations without recurring subscriptions.

---

## 3. Functional Requirements

### FR-1: 4-Subject UTME Selector & Flexible Exam Engine
- Users choose any **4 JAMB subjects** (default: Use of English, Physics, Chemistry, Mathematics) from 13 supported UTME subjects.
- Supports multiple timed exam configurations:
  - **Full UTME (180 Qs):** 60 English + 40 per elective, 120 minutes.
  - **Standard 40/Sub (160 Qs):** 40 per subject, 120 minutes.
  - **Quick Drill (80 Qs):** 20 per subject, 60 minutes.
  - **Sprint Drill (40 Qs):** 10 per subject, 30 minutes.
  - **Mistake Bank Retake (25 mins)** and **AI Topic Mini-Quiz (12 mins)**.
- Live subject tabs (`ENG`, `PHY`, `CHM`, `MTH`, etc.) with per-subject answered counters.
- Live countdown timer (`HH:MM:SS`) with low-time warning and automatic submission at `00:00`.
- Active session persistence in Room (`ActiveExamEntity`) so users can exit and resume an unfinished exam at any time.
- Confirmation dialog summarizing answered, unanswered, and flagged questions before manual submission.
- Hardware keyboard shortcuts during exams (`A/B/C/D` to pick options, `N` for Next, `P` for Previous, `F` to Flag).
- **Pomodoro Focus Mode Toggle:** Optional focus strip on the exam screen (persisted in DataStore) that tracks continuous practice toward 30 minutes and prompts for a 5-minute break while pausing the UTME exam countdown.

### FR-2: Question Navigation Grid & Popup Scientific/Basic Calculator
- Interactive numbered box grid below/beside the active question:
  - **Green:** Answered
  - **Amber/Yellow:** Flagged for review
  - **White/Outlined:** Unanswered
  - **Current Question:** Distinct active border ring
- Modal bottom-sheet popup calculator (`+`, `-`, `×`, `÷`, `%`, `±`, `√`, `x²`, `.`, `DEL`, `C`) accessible directly from the CBT exam top bar for Physics, Chemistry, and Mathematics calculations.

### FR-3: Automatic Mistake Bank & Rapid Flashcard Mode
- Every incorrectly answered or skipped question upon exam submission is automatically recorded in the Room `mistakes` table (`MistakeEntity`), tracking `wrongCount` and `mastered` status.
- Users can browse all unmastered mistakes, filter by subject, inspect step-by-step AI/base explanations, trigger **Explain with AI**, mark items as mastered, or launch a targeted **Mistake Bank Retake** CBT quiz.
- Answering a previously missed question correctly in a retake automatically marks it mastered.
- **Rapid Flashcard Mode (`RapidFlashcardScreen`):**
  - Launches directly from the Mistake Bank (respecting any active subject filter) or Practice Hub.
  - Presents a stacked, Tinder-style swipeable card deck with a smooth 3D flip toggle between **Question (Front)** and **Correct Answer + Explanation (Back)**.
  - Swiping **Right** (`Got It!`) marks the question mastered in Room and advances; swiping **Left** (`Again`) re-queues the card to the end of the session deck for repeated recall.
  - Includes live recall speed tracking (`s/card`), **Undo**, inline **Explain with AI**, and updates the Daily Study Streak upon deck completion.

### FR-4: Performance Dashboard & Study Streak Tracking
- **Study Streak Counter (`DataStore`):** Tracks consecutive local calendar days with at least one completed practice session, preserving `currentStreak`, `longestStreak`, and a daily completion status badge (`Today Done` vs `1 Session Today`). Displayed on both the main `Practice` hub and the `Stats` dashboard.
- **Performance Dashboard (`Stats` Tab):**
  - Summary KPI cards: Current Streak, Avg UTME (`/400`), and Best Score (`/400`) across completed sessions.
  - **Score Trend Line Chart:** Native Jetpack Compose `Canvas` chart plotting UTME scaled scores (`0–400`) over the last 10 completed practice sessions, complete with a dashed `240/400` target benchmark line and tap-to-inspect session details.
  - **Subject Proficiency Bar Chart:** Native Compose `Canvas` bar chart aggregating per-subject accuracy percentages (`0–100%`) across all completed exam breakdowns.

### FR-5: Real Past Questions Offline Pack (ALOC v2 API & Resumable Key-Swap)
- Settings screen allows pasting and swapping a free ALOC API `AccessToken` (`https://aloc.com.ng`) anytime without losing download progress.
- **Dynamic Rolling 10-Year Window:** Computes `minYear = currentYear - 10` from the device clock (`LocalDate.now().year - 10` on API 26+ with `Calendar` fallback), passes `&year=` for the 10-year window (newest years first), only persists ALOC questions with `examyear >= minYear`, and automatically purges older ALOC years from Room.
- **Current JAMB English Novel Filter:** Automatically skips during ALOC sync and purges from Room/exams any Use of English literature questions referencing retired JAMB novels (*Sweet Sixteen*, *The Life Changer*, *In Dependence*, *The Last Days at Forcados High School*, *The Potter's Wheel*).
- **Smart Credit Cap & Resumable Key-Swap Sync:** Caps each download tap at **6 API calls per subject** (rotating to remaining older years on subsequent taps) and auto-saves a DataStore sync checkpoint `(windowMinYear, roundStartYearIndex, subjectIndex, yearIndex, pausedReason)` if a key hits HTTP 429/401/403 so swapping to a new ALOC key resumes from the exact next subject and year without restarting.

### FR-6: Multi-Provider BYOK AI Tutor & Weak-Topic Drill Generator
- **Settings AI Provider Configuration (Zero-Login, On-Device DataStore):**
  - Provider dropdown supporting **Gemini (Google AI Studio)**, **Groq**, **OpenRouter**, and **Custom OpenAI-Compatible** endpoints.
  - Masked API key input with reveal toggle.
  - Editable Model Name with smart provider defaults (`gemini-2.5-flash`, `llama-3.3-70b-versatile`, `google/gemini-2.5-flash`, `gpt-4o-mini`).
  - Editable Custom Base URL field when using `Custom OpenAI-Compatible`.
  - **Test API Key** button that performs a live REST check and reports verification status and latency.
- **Unified AI Engine (`UnifiedAiTutorRepository` + `MultiProviderAiService`):**
  - **Explain with AI:** Available in post-exam review and Mistake Bank; explains why the correct answer is right, why the student's pick was wrong, and gives a UTME exam tip, caching the explanation in Room for offline review.
  - **AI Weak-Topic Drill Generator (`Topic AI` Tab):** Generates 10 JAMB-standard MCQs on any user-entered syllabus topic (including a dedicated **`The Lekki Headmaster (JAMB Novel)`** quick-tap preset chip under English backed by grounded live prompts and a 10-question offline bank), saves the drill pack locally in Room, and lets the user launch a timed 12-minute mini-quiz anytime offline.
  - **Graceful Fallback:** When no personal API key is saved, built-in offline study notes (`SampleAiTutorRepository`) ensure both features remain usable without blocking the student.

---

## 4. Non-Functional Requirements & Architecture
- **Platform:** Android (`minSdk = 24`, `targetSdk = 36`, `compileSdk = 36`).
- **UI Stack:** 100% Jetpack Compose + Material 3 with `NaijaPrepThemeTokens.semantic` for adaptive **Light / Dark / System** theming, edge-to-edge layout (`enableEdgeToEdge()`), and adaptive compact/expanded layouts via `BoxWithConstraints`.
- **Architecture:** MVVM with `ViewModel`, `StateFlow`, `StudyRepository`, Room (`NaijaPrepDatabase`), DataStore Preferences (`UserPreferencesRepository`), and Retrofit/OkHttp (`AlocApiService`, `MultiProviderAiService`).
- **Typography:** Bundled local Google Fonts (`Outfit`, `Plus Jakarta Sans`, `JetBrains Mono`).
- **Testing:** Fast JVM unit & Robolectric tests (`ExampleUnitTest`, `ExampleRobolectricTest`) runnable via `gradle :app:testDebugUnitTest`.
