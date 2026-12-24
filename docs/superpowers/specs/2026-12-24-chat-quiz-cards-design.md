# Chat Quiz Cards in AI Study Coach — Design

Date: 2026-12-24
Status: Approved (user approved the design; this doc records the agreed scope before code)

## Goal
Let a student practise JAMB-style multiple-choice questions directly inside the AI Coach chat.
Questions come from the on-device past-question bank first, with AI generation only as a
fallback. The feature is chat-only: it writes nothing to mistakes, streaks, exam history,
performance stats or any other practice table.

## UX

### Triggers
- A quick **Quiz me** chip (`coach_quiz_me`) in a slim row above the coach input bar, so it is
  usable even after messages exist. The empty state also lists **Quiz me** as a suggestion.
- Natural typing is parsed by a pure function `parseCoachQuizRequest(text)` in `CoachQuiz.kt`:
  - New quiz (generic): "quiz me", "test me", "ask me a question", "give me a question",
    "start quiz".
  - New quiz with topic: "give me a question on/about/in/for/from <topic>", "quiz me on <topic>",
    "test me on <topic>", "ask me a question about <topic>".
  - Continue round: "next question", "another question" (also "give me another question",
    "one more question").
  - Ordinary study questions ("explain photosynthesis", "what is a mole?") are never hijacked.
- Sending any normal chat question keeps working mid-quiz.

### Quiz round flow
1. A student bubble is added ("Quiz me", "Quiz me on Chemistry: Electrolysis", "Next question",
   or the typed text) plus an assistant placeholder "Finding a question…" (loading spinner).
   `isReplying` is true while loading, so the existing send guard prevents duplicate requests.
2. Target resolution:
   - Explicit topic from the request → search all subjects (`subjectSlug = null`).
   - Generic request → `StudentContext.weakestTopics.first()` (`Subject display · topic`),
     parsed around `·`; else first syllabus topic for the first selected subject via
     `JambTopicTaxonomy.topicsFor`.
   - Next question → same `roundId`, topic and subject as the current round.
3. Bank first: `StudyRepository.searchQuestions(query = topic, subjectSlug, limit = 40)`,
   filtered to usable cues (all four options non-blank, correctOption a–d, non-blank
   `baseExplanation`, `imageUrl` blank — image questions are skipped), excluding bank ids
   already asked in this round, picked deterministically (sorted by id, first match).
4. AI fallback: `AiTutorRepository.generateCoachQuizQuestion(subjectHint, topic)` →
   `MultiProviderAiService.generateQuizQuestion(config, subjectHint, topic)` using the existing
   private `generateText(config, prompt, expectJson = true)` fallback chain. Prompt asks for
   exactly one original JAMB UTME-standard question on the topic as a JSON object
   (`subject`, `topic`, `question`, `optionA..optionD`, `correctOption`, `explanation`).
   Response is fence-stripped and strictly validated (non-blank question, 4 non-blank distinct
   options, correctOption a–d, non-blank explanation, HTML sanitized); one validation retry,
   then a plain failure. No provider names, HTTP codes, URLs, keys or raw bodies reach the user.
5. Failure UX: the existing error banner with **Retry** is used. The placeholder is removed,
   the student bubble stays, and Retry repeats the same next/quiz request from saved context.
   Messages are plain and honest: unconfigured users are told live AI is not set up (no key
   advice for configured users); bank miss + AI failure gives
   "I couldn't find a past question for that topic, and I couldn't create one right now.
   Check your connection, then tap Retry."

### Answering
- Assistant message renders `CoachQuizCard` (assistant text may be empty; the card persists on
  its own). Tapping an option before answering locks the card:
  - Chosen correct: primary/primaryContainer + check icon + "Your answer — correct".
  - Chosen wrong: errorContainer/onErrorContainer + close icon + "Your answer — incorrect".
  - The correct option is always revealed with a check icon + "Correct answer".
  - Explanation is revealed, plus a round score line "Round score: 2/3 correct" computed from
    answered quiz messages sharing the same `roundId`.
  - Actions: **Next question** (`coach_quiz_next`, primary) and **Explain more**
    (`coach_quiz_explain`, text button). The card is disabled while `isReplying`.
- "Next question" continues the same round/topic/subject, excluding every bank id already asked
  in the round; falls back to AI, then the error/Retry path.
- "Explain more" adds the student bubble "Explain more about this question" and sends a prompt
  containing the question, all four options, the correct answer, the student's selected answer
  and the existing explanation through the existing coach streaming path. The reply streams and
  persists as a normal assistant message. Quiz-only messages never produce blank CoachTurn
  entries in bounded history.
- A new quiz (chip/typed request) starts a new `roundId` and a fresh score.
- Test tags: `coach_quiz_card`, `coach_quiz_option_a`..`_d`, `coach_quiz_next`,
  `coach_quiz_explain`, `coach_quiz_me`; existing coach tags are unchanged.

## Data model (`data/ai/CoachQuiz.kt`)
- `CoachQuizQuestion(id, questionText, options[4], correctOption, explanation, subjectSlug,
  subjectLabel, topic, sourceLabel, bankQuestionId?, isAiGenerated)` with `isCorrect(letter)`,
  `optionText(letter)` and JSON helpers.
- Source labels: bank → `From JAMB <year> · <subject display>` (blank year →
  `From past questions · ...`); AI → `AI-generated · <subject display>`. Topic shown separately.
- Per-message state in `CoachMessage`: `quiz`, `selectedOption`, `roundId` (+ transient
  `isQuizLoading`).
- Pure helpers: `parseCoachQuizRequest`, `bankQuestionToCoachQuiz`, `pickBankQuizQuestion`,
  `htmlToPlainText`/`sanitizeQuizHtml`, `parseCoachQuizQuestionJson`, `computeQuizRoundScore`,
  `roundScoreLine`, `resolveQuizTarget`.
- Question/explanation HTML is converted to readable plain text (entities decoded, sup/sub
  converted, tags stripped) so raw HTML never shows in chat.

## Persistence
- `StoredCoachTurn` gains `quiz`, `selectedOption`, `roundId`; `CoachChatStore` JSON stores them
  under `quiz`, `selectedOption`, `roundId`. Legacy JSON (fromStudent/text/id only) still loads.
- Turns persist when text is non-blank OR quiz != null. Max 60 turns; strings are capped.
- A malformed/invalid `quiz` object is ignored (turn kept if text non-blank, otherwise skipped);
  never a crash.
- Restore maps quiz + selected answer + roundId so answered cards and scores survive leaving the
  screen and app restarts; score is recomputed from messages on first composition.
- Existing restore race handling (`restoreJob`, `persistMutex`, `historyEpoch`) is preserved;
  saves happen after quiz added, answer selected, next question, explain-more bubble and clear.
- `clearChat` clears messages, active round and store; the next quiz starts cleanly.

## Accessibility and UI quality
- `CoachQuizCard` uses MaterialTheme color tokens only (surfaceContainerLow, outlineVariant,
  primaryContainer/onPrimaryContainer, errorContainer/onErrorContainer, onSurface,
  onSurfaceVariant) — no hardcoded colors.
- Options are full-width rows with min 48dp height, A–D letter badges and wrapping text; state
  is never color-only (icons + text labels + semantics state description / role).
- Question and explanation sit in a `SelectionContainer` for copy; transitions are short fades
  and expands.
- Max content width stays consistent with coach bubbles within the 680dp list; the screen keeps
  relying on MainActivity's root IME handling (no new imePadding).
- Loading placeholder "Finding a question…" is explicit; controls are disabled while loading.

## Out of scope (intentionally)
- No writes to practice stats: no streak, mistake bank, exam history, accuracy, bookmarks or
  performance dashboard updates. Quiz rounds live only in coach chat history.
- No image questions in chat cards (skipped; AI fallback supplies a text-only question).
- No new dependencies, no schema/DAO/Repository changes, no MainActivity changes
  (`AiCoachViewModel.Factory(repository, appContext)` and existing `onSuggestion` already route
  chip/next/explain actions).
- No changes to other session's v1.1.1 files.

## Test plan (`CoachQuizTest.kt` + updates to existing coach tests)
- Parser: generic, with topic (on/about/in/for/from), next/another, ordinary study question,
  empty input, long text not hijacked.
- Bank mapping: HTML cleanup, source labels, option/correct mapping, skipping image and
  unusable questions, excluding seen ids, deterministic pick.
- AI JSON: parse valid, strip markdown fences/extra text, reject blank question, missing/blank/
  duplicate options, invalid correctOption, blank explanation, sanitize HTML, slug mapping,
  fallback to hinted subject/topic.
- Store: quiz round-trip with selected/roundId, legacy JSON compatibility, corrupt quiz object
  handling, blank-text quiz turn kept, max 60 turns, instrumented save/load caps.
- Scoring + correctness: pure helpers for option correctness and round score line.
- ViewModel/persistence: restore maps quiz/selectedOption/roundId; answer selection locks and
  persists; clear resets round; quiz action tokens handled.
- Existing `AiCoachFallbackTest` / `AiCoachHistoryTest` keep passing without weaker assertions.
- Verify with `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --console=plain` and
  report XML totals.
