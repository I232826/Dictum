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
  PR has to be yours.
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
7. **Understand commands in all system languages** (`ce6c34e`). A design change to how Dicio
   picks the language, so it needs an issue and the maintainer's opinion before any code.
8. **Parakeet speech input and the sherpa-onnx wake word** (`5cf3be8`, `eeca58e`, ~1700 lines).
   Large new dependency and models. Only after a discussion; #492 and #473 touch the same area.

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

The quickest wins: test dicio-numbers#18 and #478 and leave review comments (no code from us),
and send fix 1 (Enter double submit) as a first, tiny PR. That shows the maintainer a human
behind the contributions before anything big arrives. Then ask on Matrix about the alarm skill.
