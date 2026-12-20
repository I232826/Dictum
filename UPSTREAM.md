# Upstreaming this fork to Dicio

What could go back to [DicioTeam/dicio-android](https://github.com/DicioTeam/dicio-android), in
what order, and what has to happen first. State as of 2026-12-20. Nothing has been posted.

## What upstream expects

- **AI-written code.** Almost all of this fork was written by an AI. The maintainer (Stypox) said
  in #391 that he doesn't want PRs "made entirely with LLMs where a human does not evaluate every
  single decision": both big decisions and small ones like where a function goes, or whether an
  existing util function already does the job. He also asks for PR descriptions written by a
  person and explaining *why*, not a summary of the changes. He closed that PR's review with the
  advice to talk to the maintainers first about medium or big contributions.

  For us this means: before a PR goes up, you read the whole diff, understand every choice, change
  what you would do differently, and write the PR text yourself. I can explain any part, but the
  PR has to be yours. You review every PR before it ships anyway; the notes under "Prepared
  branches" are written to make that review quicker.
- **Talk first.** Medium/big changes should be discussed beforehand in the Matrix room
  [#dicio:matrix.org](https://matrix.to/#/#dicio:matrix.org) or in an issue.
- **Small, focused PRs.** The queue is long. About 30 PRs are open, some since 2023, and little
  has been merged since release 4.2 in October 2026. A small PR has a much better chance than a big
  one.
- Guides: [adding a skill](https://dicio.stypox.org/adding_skill.html),
  [translating](https://dicio.stypox.org/translating.html). There is no CONTRIBUTING file or PR
  template.

## Already in the queue upstream (help these instead of duplicating them)

| Upstream | Overlaps with our | Best move |
|---|---|---|
| dicio-numbers#18: German parser/formatter (open since Sep 2026) | `79b02cb`. German timers, calculator and **alarms** depend on it | Test it on the phone and leave a review comment saying what worked. Everything German with numbers is blocked until it is merged. |
| #478: timers in the system Clock app (open, no reviews) | `cf6764f` (Clock timers) | Test it and comment. Don't send our version. Our timer bubble could be a follow-up later. |
| #444, #494: German sentences for notify, jokes, flashlight | German sentences we have for those skills | Compare with ours; suggest additions in a review if ours cover more. |
| #358: music skill (Spotify) | Metrolist skill, short music commands | Ours is app-specific; see below. |
| #370: AI query skill (closed by its author) | AI handoff | See "Keep in the fork". |
| #376: alarms/timers via intents, #378: cancel skill (both closed by their author, not rejected) | Alarm skill | The alarm slot is free; ask first (see below). |

## Candidates, smallest first

1. **Fix double submit of typed input on hardware Enter** (`ca062d7`, 15 lines). A bug fix, no
   discussion needed.
2. **Calculator: division display, division by zero** (`533e126`, ~90 lines). Bug fix plus a
   small improvement.
3. **Release the speech model in the background** (part of `4d2445d`, the `MainActivity` change
   only). It frees ~650 MB when the app is in the background. The non-debuggable debug build stays
   in the fork. Worth a short issue first, since it changes memory/startup behaviour.
4. **Short media commands** (`d48a38b`, sentences only). "Musik pause", "nächstes Lied", "skip".
   Easy to review; the English part maybe separately from the German one.
5. **Alarm skill** (`c9f6b50`, `58fc445`, ~1600 lines). The biggest value, but also a big PR.
   Ask on Matrix first: Dicio's own alarms vs. handing them to the Clock app like #478 does for
   timers. Ours ring by themselves so they can be snoozed, turned off and listed. Likely has to be
   split: (a) one-off alarms + card, (b) repeating alarms, (c) list. German needs
   dicio-numbers#18; English works without it.
6. **Notes skill** (`9c9ca71`, `64f030e`, ~870 lines). Local Markdown notes and lists. Ask first;
   #371 (Nextcloud notes) shows interest but was abandoned.
7. **Parakeet speech input and the sherpa-onnx wake word** (`5cf3be8`, `eeca58e`, ~1700 lines).
   **High priority**: upstream's own speech input and wake word don't work well enough to use, so
   these two are what makes the app usable. Large new dependency and models, so open an issue or
   ask on Matrix before any code, with numbers (accuracy, latency, model size, RAM) comparing them
   with Vosk / OpenWakeWord. #492 and #473 touch the same area. Likely PRs: (a) sherpa-onnx STT as
   an extra input method next to Vosk, (b) sherpa-onnx keyword spotting as an extra wake word
   method next to OpenWakeWord, each selectable in the settings, not replacing the existing ones.
8. **Understand commands in all system languages** (`ce6c34e`). A design change to how Dicio
   picks the language, so it needs an issue and the maintainer's opinion before any code.

## Prepared branches (small fixes)

In the separate clone `dicio-upstream/` (next to this folder), each branch starts from upstream
`main` at `3d1c154`, which is still upstream's latest commit. They hold only the change itself:
no fork app ID, no `Fork:` comments, no FORK.md. Every branch builds, and upstream's 21 unit tests
pass on each. Not pushed anywhere. Commit author is the same as the fork's (`I232826`); change it
with `git commit --amend --reset-author` if you want another identity. `test/all-small-fixes`
merges all four into one test build (app "Dicio-test/all-small-fixes", installs next to the
other apps); it is only for testing and is not meant to be pushed.

### 1. `upstream/fix-hardware-enter-double-submit` (1 file, +8 −2)

- **What:** typed input is submitted once instead of twice when Enter is pressed on a hardware
  keyboard (or with `adb shell input keyevent 66`).
- **Why:** `Modifier.onKeyEvent` gets both KeyDown and KeyUp for Enter. Both called `onSearch`, so
  two evaluations ran at the same time, raced on `SkillContext.standardMatchHelper`, and one
  crashed with a NullPointerException.
- **Decisions to check:** submit on KeyDown (not KeyUp), and still return `true` for KeyUp so that
  the Enter release isn't passed on to other handlers.
- **Tested:** in the fork on the Pixel 7 for days (all the typed tests use Enter), and on
  2026-12-20 in the upstream test build: each typed input gave exactly one answer card, no crash.

### 2. `upstream/calculator-division` (4 files, +72 −8)

- **What:** divisions are shown as divisions, and dividing by zero gives a message.
- **Why:** the English number parser reads "two hundred divided by eight" as the fraction 25.
  Measured on unchanged upstream vs. this branch (calculator skill run in a unit test):

  | Input | Upstream | Branch |
  |---|---|---|
  | two hundred divided by eight | `25 = 25` | `200 ÷ 8 = 25` |
  | twelve over four | `3 = 3` | `12 ÷ 4 = 3` |
  | seven plus two hundred divided by eight | `7 + 25 = 32` | `7 + 200 ÷ 8 = 32` |
  | eight divided by zero | ArithmeticException, error screen | "You can't divide by zero", still shows `8 ÷ 0 =` |
  | three times four | `3 x 4 = 12` | `3 x 4 = 12` |

- **How:** before numbers are parsed, the input is split into chunks of division words and other
  words (each word is checked with the existing `getOperation`). Only non-division chunks go
  through `extractNumber().parseMixedWithText()`; neighbouring text parts are merged again, so
  "divided" + "by" ends up as "divided by" and the list alternates text/number as before, which
  the rest of `generateOutput` relies on.
- **Decisions to check:** calling `getOperation` once per word (cost: one small recognizer run
  per word; fine for calculator-length inputs); catching only `ArithmeticException` around exp4j;
  `CalculatorOutput` gets an `error` string resource parameter with the old message as default;
  the error card now also shows the interpretation line when there is one. German string added
  too (`values-de`), since upstream German translations are added directly in PRs.
- **Open:** the measurements above came from a throwaway test that reads private fields by
  reflection, so it isn't in the branch. Upstream may want a real test; that would need the
  interpretation to be readable (e.g. an `internal` getter).
- **Tested:** unit-level as above (English); German in the fork on the phone. On 2026-12-20 in the
  upstream test build (app language English): "what is two hundred divided by eight" shows
  `200 ÷ 8 = 25`, "what is eight divided by zero" shows `8 ÷ 0 =` and "You can't divide by zero".
  (Without "what is" the calculator doesn't trigger upstream; that is upstream's own sentence
  set, not this branch.) German only matters upstream once dicio-numbers#18 is merged.

### 3. `upstream/release-stt-in-background` (1 file, +36)

- **What:** the loaded speech model is released when Dicio has been in the background for a
  minute, or right away when Android sends `onTrimMemory(TRIM_MEMORY_BACKGROUND)` or higher.
- **Why:** the model stays in RAM while the app is in the background. With bigger models (Parakeet
  ~650 MB in this fork) the phone got slow; Vosk models are smaller, but they still take RAM for
  nothing. `WakeService` already does the same, but only once the activity is destroyed.
- **Decisions to check:** 60 s delay (so quick app switches don't reload the model); it only
  releases when the state is `SttState.Loaded` (idle). While `Listening` / `WaitingForResult` it
  retries later, because the STT popup and the STT service share the same model. While
  downloading, unzipping or loading it does nothing. Uses `reinitializeToReleaseResources()`, which
  already exists for this.
- **Tested:** the release itself in the fork (Parakeet), where it fixed the lag. The idle check is
  new on this branch and in the fork (`ffebab9`), so part of the phone test is still to do. On 2026-12-20 the main mic button worked in the
  upstream test build (commands ran); the side-menu popup doesn't count, it never runs commands.
  Still open: open the
  popup from another app's microphone button, leave it listening for over a minute, and make sure
  it isn't cut off.

### 4. `upstream/short-media-commands` (2 files, +17 −1)

- **What:** short media commands. English: "music pause", "song next", "track back", "skip",
  "next", "forward", "pause". German: "Musik pause", "Lied vorwärts", "nächstes Lied", "skip", "ein
  Lied zurück", "Musik an", "weiterspielen".
- **Why:** with music playing, people say the short form; the long forms ("pause the music") were
  the only ones that matched.
- **Decisions to check:** bare "zurück" is left out on purpose, since it is too generic; bare
  "stopp", "pause", "next", "skip" are in. Check for clashes with the timer's "stop" and the
  listening skill. In the fork these were tested with Metrolist.
- **Tested:** in the fork on the phone. Sentence files compile on upstream. On 2026-12-20 in the
  upstream test build with Metrolist playing: "music pause" paused it, "resume the music" resumed
  it. Bare "pause", "skip"/"next" and the German forms were not tried in the upstream build.

### Dropped from this round

- "Skip a skill whose scoring throws" (part of `533e126`, in `SkillRanker`): it hides crashes in
  other code instead of fixing them, and `android.util.Log` isn't available in upstream's unit
  tests. Better raised as a question with the maintainer than sent as a fix.

### Found while preparing (more one-liners for later)

- German typo upstream: `eval_no_match` is "Ich habe ea nicht verstanden" ("es").
- German menu label `stt_popup` is "Sprachausgabe zum Text-Popup". "Sprachausgabe" means speech
  *output*; it should be "Spracheingabe" (e.g. "Sprache-zu-Text-Popup").
- The popup from the side menu ("Speech to text popup") only dictates: it shows the recognized text
  with a Share button and never runs a command. Tested 2026-12-20: "music pause" was recognized,
  nothing happened. That is upstream's design, not a bug in our branches, but it surprises users;
  maybe worth an issue ("run as command" button next to Share).
- Upstream's build fails inside a `git worktree`: `app/build.gradle.kts` opens the branch with
  `Git.open(rootDir)`, which needs a `.git` folder. `FileRepositoryBuilder().findGitDir(rootDir)`
  would fix it. Also a detached HEAD gives a broken app ID suffix.

## Keep in the fork

- Own app ID/name, fork notice, FORK.md (`6fa0a0d`).
- AI handoff to Claude (`3dc9abe` and parts of `6fa0a0d`, `48c5341`). Dicio is "privacy by
  design" and on-device; a cloud LLM fallback is a product decision for them, not a quick PR.
- Hands-free search browser (`8893fc7`, `d86739b`, `48dfd25`, `f836c28`). Large and opinionated;
  maybe propose the idea in an issue later.
- Timer bubble (`b5f0793`), since it reads the Clock app's notifications, which is fragile.
- Metrolist skill (`5db3fcf`). Specific to one app; could be offered if upstream wants app-specific
  media skills (see #358, #495 Beeper).
- Credits/licences screen (`3b38062`). Upstream already has an About page (#377, #450).

## How each PR gets made

1. Set your own git name and e-mail first. The fork's commits are by `I232826`.
2. A fresh branch from the current upstream `master`, not from this fork. Take only that change
   over by hand or cherry-pick, without the fork's app ID, `Fork:` comments, and fork-only
   dependencies.
3. Adapt to upstream style: reuse their util functions, follow the adding-skill guide, English
   strings in `values/`, other languages only where the guide says so.
4. Build, run unit tests, test on the phone with an upstream build.
5. You review the diff and write the PR description yourself.
6. Push to your GitHub fork and open the PR. That needs your go-ahead each time.

## Suggested start

1. Review the four prepared branches, then send the Enter fix first, as the smallest one.
2. Test dicio-numbers#18 and #478 and leave review comments (no code from us).
3. Open the discussion about sherpa-onnx STT and wake word on Matrix or in an issue, since that
   is the most important piece and needs the maintainer's agreement before the work.
4. Then the alarm skill.
