# ALOC Rolling 10-Year Sync, Resumable Key-Swap & *The Lekki Headmaster* Upgrade

Upgrades **NaijaPrep**'s ALOC offline question downloader, Room question bank hygiene, and English AI Weak-Topic Drill workflow so past questions stay automatically bounded to a rolling 10-year window, outdated JAMB English novels are automatically excluded, *The Lekki Headmaster* is built in as a 1-tap AI drill preset, and users can swap ALOC tokens anytime mid-download without losing progress.

---

### User Review & Critical Decisions

> [!IMPORTANT] All key design decisions for this upgrade have been confirmed:
> - **Confirmed Decision 1 (Key-Swap Resume):** Auto-save a sync progress checkpoint so swapping to a new ALOC token after hitting an API limit resumes directly from the paused `(subject, year)` instead of starting over.
> - **Confirmed Decision 2 (Automatic Cleanup):** Automatically purge stored ALOC questions older than `minYear` and any English questions referencing outdated JAMB novels during sync, startup, and exam setup.
> - **Confirmed Decision 3 (Credit-Capped Year Pacing):** Cap each download tap at **6 calls per subject** (within the 5–8 call budget), fetching newest years first (`currentYear` down to `minYear`) and rotating through remaining years on the next tap.

---

### 1. Overview & Core Concept

- **What It Does**: Keeps the offline UTME question bank fresh year after year without manual code edits. Every sync dynamically computes `minYear = currentYear - 10`, prioritizes the newest exam years within a safe 5–8 call budget per subject, filters out legacy JAMB Use of English novels, allows mid-sync ALOC key replacement with zero lost progress, and adds a 1-tap **The Lekki Headmaster (JAMB Novel)** preset to the English Weak-Topic AI Drill generator.
- **Target Audience**: UTME candidates using free-tier ALOC keys with strict request caps who need clean, current-syllabus English literature questions and predictable offline pack growth.
- **Key Value**: Zero wasted ALOC credits on outdated decades or retired novels, automatic year roll-over in 2027 and beyond, seamless key rotation, and targeted practice on *The Lekki Headmaster*.

---

### 2. User Experience & Visual Design

- **Key User Flows**:
  1. **Resumable ALOC Sync & Key Swapping (Settings Tab)**:
     - The ALOC Past Questions card displays the active rolling window badge (e.g., `2016–2026 Window • 6 calls/subject`), any paused checkpoint (`Paused at Physics (2022) — swap token & tap Resume`), and a token input field editable at any time.
     - Tapping **Download Offline Pack** (or **Resume Sync** when paused) fetches up to 6 recent years per selected subject newest-first, updates a live progress indicator showing subject + year being fetched, and finishes with a clear breakdown of recent questions added, outdated items filtered, and calls used.
     - If an ALOC key hits its credit/rate limit (`HTTP 429` or `401/403`), sync stops gracefully, saves the exact paused `(subject, year)` cursor plus all questions already downloaded, and instructs the user to paste another ALOC key and tap **Resume Sync**—continuing from that exact point. A subtle secondary **Reset Cursor** button lets users restart a fresh cycle when desired.
  2. **Automatic Old-Year & Old-Novel Cleanup (Background + Practice)**:
     - Old ALOC questions (`year < minYear`) and outdated English novel items (*Sweet Sixteen*, *The Life Changer*, *In Dependence*, *The Last Days at Forcados High School*, *The Potter's Wheel*) are automatically excluded at parse time and removed from local storage on startup and sync.
  3. **The Lekki Headmaster AI Drill Preset (Topic AI Tab)**:
     - Selecting **Use of English** displays **The Lekki Headmaster (JAMB Novel)** as the leading quick-tap chip, pre-filling the topic field and generating 10 JAMB-style comprehension, character, plot, and theme MCQs grounded in Kabir Alabi Garba's *The Lekki Headmaster*.

- **Visual Identity & Theme**:
  - Follows **NaijaPrep**'s existing Classic Exam Green light mode and low-glare deep forest dark mode using semantic `NaijaPrepThemeTokens.semantic` surfaces (`answeredContainer`, `flaggedContainer`, `wrongContainer`) and Material 3 typography (`Outfit` headings, `Plus Jakarta Sans` body, `JetBrains Mono` counters/years).
  - Resumed/paused ALOC banners use `flaggedContainer` / `flaggedContent` amber styling for mid-cycle checkpoints and `answeredContainer` / `answeredContent` green styling for completed sync summaries.

---

### 3. Key Product Decisions & Trade-Offs

- **Decision 1: Persistent Checkpoint Cursor vs. In-Memory Progress**
  - *Chosen Approach*: Persist the ALOC sync cursor (`targetYearList`, current `subjectIndex`, `yearIndex`, and last updated `windowMinYear`) in DataStore Preferences, separate from the ALOC token string.
  - *Why*: Swapping the ALOC key when a limit is hit (or closing the app) never loses position. The cursor advances only after a year batch succeeds and automatically rotates across the 10-year window on subsequent taps.
  - *Alternatives Considered*: Keeping a multi-key list UI or restarting from the first subject on every failure—rejected because the user asked to edit/swap their single ALOC key anytime and resume without restarting.

- **Decision 2: Device Clock Rolling Window with API-Level Safe Fallback**
  - *Chosen Approach*: Compute `minYear = currentYear - 10` dynamically using `LocalDate.now().year` on Android 8.0+ (API 26+) with a calendar fallback on Android 7.x (minSdk 24), passing `&year=` to ALOC per call and validating parsed `examyear >= minYear`.
  - *Why*: Honors the `minSdk = 24` compatibility floor while using `LocalDate.now().year - 10` cleanly without requiring Gradle desugaring changes.
  - *Alternatives Considered*: Calling `LocalDate.now()` unguarded—risks runtime crashes on API 24–25 devices.

- **Decision 3: Multi-Signal Outdated Novel Syllabus Filter**
  - *Chosen Approach*: Filter English ALOC questions against known retired UTME novel titles and distinctive title/character phrases across question text, section header, options, and explanation before saving and during Room cleanup.
  - *Why*: ALOC past questions often reference character names or novel titles inside passage/question stems without explicit metadata tags.

---

### 4. Technical Architecture & Data Strategy *(Technical Reference)*

- **Architecture & Data Flow**:
```
┌───────────────────────────────────────────────────────────────────────────┐
│                            Settings & Topic AI UI                         │
│  • ALOC Token Editor + Resume Sync / Reset Cursor + Year-Window Summary   │
│  • Use of English Preset Chip: "The Lekki Headmaster (JAMB Novel)"        │
└───────────────────────────────┬───────────────────────┬───────────────────┘
                                │                       │
                                ▼                       ▼
┌───────────────────────────────────────┐   ┌───────────────────────────────┐
│            StudyRepository            │   │    UnifiedAiTutorRepository   │
│  • Rolling Window (currentYear - 10)  │   │  • Lekki Headmaster Context   │
│  • 6-Call/Subject Smart Credit Cap    │   │    Prompt & Offline Fallback  │
│  • Checkpoint Save / Resume / Rotate  │   └───────────────┬───────────────┘
│  • Old-Year & Old-Novel Room Cleanup  │                   │
└───────────┬───────────────┬───────────┘                   ▼
            │               │               ┌───────────────────────────────┐
            ▼               ▼               │    MultiProviderAiService     │
┌───────────────────┐ ┌─────────────────┐   │  • Gemini / Groq / OpenRouter │
│ UserPreferences   │ │  AlocApiClient  │   │  • Custom OpenAI-Compatible   │
│ (DataStore)       │ │  & Syllabus     │   └───────────────────────────────┘
│ • ALOC Token      │ │  Novel Filter   │
│ • Sync Checkpoint │ │  (?year=...)    │
└───────────────────┘ └────────┬────────┘
                               │
                               ▼
                    ┌───────────────────┐
                    │   Room Database   │
                    │  (QuestionDao)    │
                    │  • Filtered ALOC  │
                    │  • Purged Legacy  │
                    └───────────────────┘
```

- **State & Persistence Mapping**:
  - **Sync Checkpoint State**: Tracks ordered years (`currentYear` down to `minYear`), active `(subjectIndex, yearIndex)`, whether a run is paused mid-cycle due to token exhaustion, and cumulative recent questions added. Changing the ALOC token leaves the cursor intact; tapping **Reset Cursor** clears only the cursor so the next download starts fresh from `currentYear`.
  - **Credit Cap Loop**: On each download tap, iterates from the checkpoint position up to **6 API calls per subject** (stopping early if all remaining years in the cycle are covered, or pausing immediately on `429` / `401` / `403` while saving partial progress to Room and preserving the next `(subject, year)` in DataStore).
  - **Syllabus & Window Hygiene**: Purges stored `ALOC` questions whose numeric year is `< minYear` (while keeping `STARTER` and `AI_DRILL` packs intact) and removes `english` `ALOC` items matching retired novel markers.
  - **Novel AI Drill Context**: Detects `"Lekki Headmaster"` drills to enrich AI prompts and offline fallback banks with accurate characters (*Bepo / Mr. Adewale Adebepo*, *Seri*, *Mrs. Ibidun Gloss*, *Mr. Audu*), settings (*Stardom Schools, Lekki*), and themes (*Japa syndrome vs. patriotism, integrity, leadership, dignity of teaching*).
