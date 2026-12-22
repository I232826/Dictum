# Fork notice

This is a **modified version of [Dicio](https://github.com/DicioTeam/dicio-android)**
(upstream base: commit `3d1c154`, version 4.2), a free and open source voice assistant by
Stypox and the Dicio contributors.

Like upstream, this fork is licensed under the **GNU General Public License v3** (see
[LICENSE](LICENSE)). The upstream copyright notices are kept unchanged.

## Changes from upstream (GPL-3.0 §5a)

- 2026-12-17: new install identity (`forkApplicationId` / `forkAppName` in `gradle.properties`) so
  the fork installs next to the original Dicio. Kotlin packages still use `org.stypox.dicio` to
  keep upstream merges simple.
- 2026-12-21: working name **Dictum** (`forkAppName`) and app ID `local.dictum`
  (`forkApplicationId`, was `local.offlineassistant`). Android sees this as a new app: settings,
  notes, alarms and downloaded models of the old ID are not carried over.
- 2026-12-21: own launcher icon: a "D" shaped like a speech bubble with a full stop, plum
  `#4A0F3F`, off-white `#FFF1F6`, lime `#D9EE1F`. Vector adaptive-icon layers in
  `res/drawable/ic_launcher_*.xml` (with a monochrome layer for themed icons), round PNGs for
  Android 7 and older. The popup shortcut (`ic_stt_popup`) got the matching voice-bars icon, and
  the side menu header shows the new mark. Dicio's icon files are removed.
- 2026-12-21: app texts say **Dictum** instead of Dicio in every language (settings, notifications,
  errors, wake-word service). Still "Dicio" where it means upstream: the GPL credit, the About
  entries that link to Dicio's repository and contributing guide, and the "Hey Dicio" wake-word
  model. Theme colours are now plum and lime from the icon instead of Dicio's green
  (`ui/theme/Color.kt`, generated with Google's material-color-utilities, tonal-spot style, all
  contrast levels); the About screen shows the Dictum icon.
- 2026-12-17: new fallback skill **AI handoff**
  (`app/src/main/kotlin/org/stypox/dicio/skills/fallback/ai_handoff/`). When no skill matches, it
  asks "I can't do that. Open <AI app>?" and, on yes, opens the first installed AI app from
  `AiTargets` (Claude, DuckDuckGo). No user text is passed to the other app. If the language has
  no yes/no grammar, it falls back to Dicio's text fallback. (Since changed to a choice, see
  below.)
- 2026-12-17: fix (also affects upstream): typed input submitted twice on a hardware Enter key
  (KeyDown + KeyUp), which raced two evaluations and crashed with a NullPointerException.
  Now submits on KeyDown only (`ui/nav/AppBar.kt`). Worth sending upstream.
- 2026-12-17: new speech input **Parakeet Ultra** (`io/input/parakeet/ParakeetInputDevice.kt`), the
  default instead of Vosk. sherpa-onnx runs Moondream's Parakeet Ultra (int8, 25 languages, language
  detected automatically); Silero VAD ends the utterance after 0.6 s of silence. The ~670 MB model
  is downloaded once from sherpa-onnx's Hugging Face mirror, pinned to a revision and checked
  against SHA-256. The sherpa-onnx AAR is fetched by `app/build.gradle.kts` (SHA-256 pinned) and
  not committed.
- 2026-12-17: **multilingual commands**. Besides the app language, every skill is also built for each
  other language in the phone's system language list that Dicio has sentences for
  (`LocaleManager.additionalLanguages`). Input is scored against all of them and the best match wins,
  with the app language winning ties. The answer, number/time formatting, follow-up questions and
  the TTS voice then use the language that matched (`di/LanguageSkillContext.kt`,
  `eval/LocalizedSkill.kt`). Tested on a phone set to German + English (UK).
- 2026-12-17: **German numbers**. dicio-numbers upstream only knows English and Italian, so Dicio's
  German calculator (and other German number parsing) was switched off. The build now uses the open
  upstream PR [Stypox/dicio-numbers#18](https://github.com/Stypox/dicio-numbers/pull/18) (German
  parser and formatter, GPL-3.0), pinned to commit `2a5111e` of `yannikism/dicio-numbers`
  (`settings.gradle.kts`, `gradle/libs.versions.toml`). Reviewed before pinning: no network, file or
  process access. Its 47 German tests pass. Switch back to upstream once the PR is merged.
- 2026-12-17: **timers in the Clock app** (`skills/timer/ClockTimers.kt`, `ClockTimerOutput.kt`). Timers
  are set with `AlarmClock.ACTION_SET_TIMER`, so the Clock app rings, shows the notification and lets
  you pause, add time, edit and stop them, even when Dicio is closed. Dicio shows a new bubble
  (progress ring, live countdown, end time, "Open in Clock"). "Show my timers" opens the Clock's
  timer list. "Stop the timer" presses the Stop button of the Clock's ringing-timer notification
  (needs notification access, because AOSP Clock ignores `DISMISS_TIMER`). Without access it sends
  `DISMISS_TIMER` and opens the timer list. If no Clock app is installed, Dicio's own timers are used.
  More German stop phrases ("mach den Timer aus", "Timer stoppen", ...).
- 2026-12-17: **wake word via sherpa-onnx keyword spotting** (`io/wake/sherpa/`), the new default
  instead of openWakeWord's "Hey Dicio". Any English phrase works without training (setting "Wake
  phrase", default "Hey Dicio", since changed to "Hey Computer", see below; several phrases separated by commas). The 6 MB GigaSpeech KWS model
  is bundled in `assets/sherpa/kws` (see its README; the `-mobile` archive crashes, sherpa-onnx#4443).
  sherpa-onnx needs keywords as SentencePiece pieces, so `UnigramTokenizer` segments phrases with the
  model's unigram vocabulary; it reproduces the model's reference keywords exactly. Tested on a Pixel 7.
- 2026-12-17: **search view** (`skills/search/SearchOutput.kt`): results show site icon, domain, a
  2-line title and a 3-line snippet, the first 3 results with "Show more", and a "Search in browser"
  button. When DuckDuckGo refuses the app's own request (captcha), the bubble shows DuckDuckGo's real
  lite page in an embedded panel instead, and a captcha there is for the user to solve. When
  nothing is found, Dicio says so and offers the browser button. German texts for the AI handoff.
- 2026-12-17: **hands-free search browser** (`skills/search/SearchBrowser.kt`,
  `BrowserControlSkill.kt`, sentences `browser_control.yml` de/en). The panel is one shared WebView
  that always sits in the newest bubble (older bubbles show a one-line note), so voice commands keep
  page, scroll position and history. Results open inside the panel. Commands (only while the panel is
  open): scroll down/up, top/bottom, next page, "open the third result" (also for the app's own
  result list), back/forward, zoom in/out, "open in browser" (current page, or the search on the
  full duckduckgo.com) and close. Successful commands stay silent and reopen the microphone, as do
  search results, so commands can follow each other without the wake word. Dark mode follows
  Dicio's theme (WebView algorithmic darkening, Android 13+). JavaScript and DOM storage are on
  inside the panel, like in a normal browser. Tested on a Pixel 7 with typed commands.
- 2026-12-17: **press what you see** (`BrowserClickSkill.kt`, `PageClickables.kt`): about every
  second the panel reads the buttons and links that are visible and not covered (also inside open
  shadow roots and same-origin iframes; accessible names count, so an "✕" labelled "Schließen"
  works). Saying a label presses it with a real tap: "5" or "fünf" for a button "5", "Ablehnen",
  or with a command word "klick auf …", "drück …", "… drücken", "tap …" (then approximate text is
  enough). "klick" alone lists what can be pressed. A visible button wins over "open the second
  result". Tested on a Pixel 7: cookie banner (Ablehnen), Wikipedia donation banner (Schließen) and
  a test popup with buttons 1–5.
- 2026-12-17: **credits and licences on the About screen** (`ui/about/AboutCredits.kt`): a note that
  this is a modified version of Dicio (GPL-3.0), and entries for Parakeet Ultra (Moondream / NVIDIA,
  CC BY 4.0, with the licence link and a note on the ONNX int8 conversion), Silero VAD (MIT), the KWS
  model and sherpa-onnx (Apache-2.0) and ONNX Runtime (MIT). Tapping one shows the details and the
  full licence text, shipped in `assets/licenses/`.
- 2026-12-17: **calculator shows divisions** (`skills/calculator/CalculatorSkill.kt`): the number
  parsers read "zweihundert geteilt durch acht" / "two hundred divided by eight" as one fraction, so
  the bubble showed only "25 =". Division words are now split off before numbers are parsed, so it
  shows "200 ÷ 8 = 25" (also chained: "100 ÷ 2 ÷ 10 = 5"). Dividing by zero says "Durch null kann man
  nicht teilen" instead of crashing.
- 2026-12-17: **timer bubble follows the Clock app** (`skills/timer/ClockTimerState.kt`,
  `ClockTimerOutput.kt`). With notification access, the bubble reads AOSP Clock's timer
  notification about once a second: the end time comes from the countdown in its layout (rebuilt
  with `RemoteViews.apply`), pause and "several timers" from the action icons (language-neutral).
  Pause ("In der Uhr-App pausiert"), resume, "+1 min", ringing and reset/delete ("Gestoppt") now
  show in the bubble, and "Endet um" moves along. A bubble only follows a timer whose end time
  matches its own (or is whole minutes later). Reads happen only while Dicio is in front, because
  the Clock hides its notifications while it is open, and "gone" needs 4 s in a row; a wrong
  "Gestoppt" corrects itself within 30 s. Tested on a Pixel 7 (GrapheneOS, AOSP Clock): pause,
  resume, +1 min, delete, ringing.
- 2026-12-17: fix: a skill that throws while scoring is skipped (logged as "failed to score") instead
  of failing the whole answer (`eval/SkillRanker.kt`). Found via the German number parser (PR #18),
  which divides by zero on "… durch null" while the timer skill looks for a duration; the English
  parser checks for a zero denominator, the German one doesn't. Worth reporting on that PR.
- 2026-12-17: **AI handoff asks Claude or browser** (`skills/fallback/ai_handoff/`, sentences
  `util_ai_or_browser.yml` de/en): "I can't do that. Ask Claude or search in the browser?", with
  the microphone open and two buttons. "Claude"/"AI" opens the AI app as before (still without
  any user text), "browser"/"search it" searches the whole request on DuckDuckGo like the search
  skill (results or the hands-free panel), "no"/"neither" just says okay. Without an AI app it
  asks "Search in the browser?" (yes/no); in languages without the choice sentences it asks
  yes/no about the AI app. The DuckDuckGo locale lookup moved to `duckDuckGoLocale()` in
  `SearchSkill.kt` so both can use it.
- 2026-12-17: **wake phrase sensitivity and new default phrase** (`io/wake/sherpa/SherpaKwsDevice.kt`,
  setting "Wake phrase sensitivity", `wake_sensitivity` in `user_settings.proto`). Slider 1 to 10:
  keyword score `1.0 + 0.1 × s`, threshold `0.40 − 0.03 × s`, so 5 equals the sherpa-onnx defaults
  (1.5 / 0.25). The default is 7 (1.7 / 0.19), easier than before. The default phrase is now
  "Hey Computer": "Dicio" is no English word and the English-only GigaSpeech model heard it poorly,
  while "computer" is one of its most frequent words. Phrases saved in the setting stay as they are.
  The wake-method summary, setup text and notification (en/de) no longer promise "Hey Dicio".
- 2026-12-20: **hands-free browser fixes**. (1) A search with no result asks "what should I search?"
  and adds a catch-all follow-up skill; search results then kept the follow-up alive
  (`InteractionPlan.Continue`), so every later sentence ("klick auf den ersten Link") was searched
  word for word, in the language of that first search. Finished searches now end the follow-up
  (`FinishSubInteraction`, `SearchOutput.kt`). Worth reporting upstream. (2) "erster Link",
  "der zweite Treffer", "first link", "click on the third link" open results (sentences without a
  verb, "click"/"drück"/"tipp", ordinal-word fallback in `BrowserControlSkill.parseIndex`).
  (3) The list also scrolls for follow-up answers inside one interaction
  (`ui/home/InteractionComponents.kt`), and the panel brings itself fully into view when it moves
  or a page loads (`SearchBrowserPanel`). (4) Default "maximum silence before speech" 4 instead
  of 2: Parakeet now waits 12 s instead of 6 s for an answer or the next command.
- 2026-12-20: **Metrolist skill** (`skills/metrolist/`, sentences `metrolist.yml` de/en, settings
  `skill_settings_metrolist.proto`), built from the planning thread's scaffold with the field names
  corrected from Metrolist's `RemoteApi.kt`. Uses Metrolist's local remote API
  (`http://127.0.0.1:8765/api/v1`, bearer token from Metrolist > Integrations > Remote API):
  "spiel <Song/Künstler>" searches (`search_songs`) and plays the best match with the other
  results queued after it; "spiel die Playlist <Name>" (also "gemischt") plays a library
  playlist, matched loosely by name; "was läuft gerade?" (`now_playing`); pause / resume / next /
  previous when "Metrolist" is said (plain "pause" / "nächstes Lied" stay with the media skill,
  whose media keys reach Metrolist too). If the API doesn't answer, Metrolist is opened (its
  server only runs while it is open) and polled for up to 8 s. Only built when Metrolist
  (`com.metrolist.music`) is installed. The token is shown as "Token gespeichert" in the settings
  (new `displayValue` of `StringSetting`). Cleartext HTTP is allowed for 127.0.0.1/localhost only
  (`res/xml/network_security_config.xml`).
- 2026-12-20: **Less lag.** The debug build is no longer debuggable (`isDebuggable` only with
  `-PforkDebuggable=true`): debuggable apps run without most ART optimizations; on the Pixel 7
  janky frames went from 25 % to 0.2 %. The Parakeet model (~650 MB RAM) is now released 60 s after
  the app goes to the background, or at once on `onTrimMemory` (MainActivity); before, it stayed
  loaded until the activity was destroyed. App RAM in background: 1 GB → 260 MB. Downside: the
  first voice input after returning reloads the model (a few seconds).
- 2026-12-20: **Short music commands** (media skill, `media.yml` de/en): "Musik/Lied pause|stopp|aus",
  "Musik an|weiter", "Musik skip|vorwärts|nächstes", "Musik zurück|rückwärts", and on their own
  "skip", "vorwärts", "nächstes (Lied)", "pause". English: "music pause|skip|next|back|play",
  "skip", "next", "pause". They send media keys, so they work with any player. A bare "zurück"
  stays with the browser.
- 2026-12-20: **Notes skill** (`skills/notes/`, sentences `notes.yml` de/en, settings
  `skill_settings_notes.proto`), built from the planning thread's scaffold. Markdown files in
  `Documents/Notizen` by default (an app may create its own files there without permission since
  Android 11), or in a folder chosen in the skill settings (SAF, new dependency
  `androidx.documentfile`): `inbox.md`
  ("notiere …", "merk dir …", one timestamped line each), one checklist `<Name>.md` per list
  ("setz Milch auf die Einkaufsliste", "was steht auf der Einkaufsliste", "streich Milch von der
  Einkaufsliste"), `trash.md` for removed items, "zeig meine Notizen" (lists with open items and
  the last 5 notes), "mach das rückgängig" (last change, in memory only). Names are matched loosely
  (`NameMatcher`: Einkaufsliste = Einkaufs Liste = Einkauf, typos); when unsure it asks yes/no, and
  an unknown list is created only after a yes. "lies/zeig X" only counts when it says "Liste", so
  "zeig mir das Wetter" stays with its skill. Unit test `NameMatcherTest`.
- **Alarms and reminders** (`skills/alarm/`): "weck mich morgen um 7", "stell einen Wecker auf halb
  acht", "erinnere mich um 18 Uhr an den Müll", "stell einen Wecker" + "Für wann?". Clock times are
  rung by this app, not the Clock app (`AlarmScheduler` with `setAlarmClock`, `AlarmRingService`
  plays the alarm sound and vibrates, `AlarmRingActivity` full screen above the lock screen), so
  the Clock app's alarm list doesn't fill up: an alarm is removed once turned off, deleted, or after
  10 minutes of ringing. The card counts down like the timer's, with "Löschen", and "Schlummern"
  (10 min) / "Aus" while ringing; the notification has the same buttons. "Wecker aus" / "lösch den
  Wecker" turns off the ringing alarm, else deletes the next one; "schlummern" snoozes. Relative
  times ("in 20 Minuten") become a Clock timer instead. Alarms are stored in `files/alarms.json`
  and rescheduled after a reboot or update. Unit test `AlarmSkillTest`.
  Repeating alarms (`AlarmRepeat`): "werktags", "täglich", "am Wochenende", "jeden Montag",
  "montags und donnerstags", "every day", "on weekdays", "every Monday". A plain "am Montag" is a
  one-off. "Aus" moves a repeating alarm on to its next day; "Löschen" removes it altogether.
  "zeig meine Wecker" / "welche Wecker habe ich" lists all alarms, the next first, each with a
  delete button. Unit test `AlarmRepeatTest`.
- **Assistant popup** (`stt_popup/`, `AssistActivity`): the speech popup from the menu or the
  launcher shortcut now works as an assistant: what is said is run as a command as soon as it is
  recognized (typed or edited text with the play button). Short answers (media, timers, alarms,
  time, calculator, weather, ...) are shown in the popup and spoken; it closes 1.5 s after speaking,
  or stays and listens when the skill asks back ("Für wann?"), with the field emptied for the reply. Answers that need more room open
  the app (`PopupAnswerPolicy`: search results, note lists and overview, the alarm list, lyrics,
  errors, missing permissions). The setting "Assistent als Popup" makes the assist gesture, the
  headset button and the wake word open this popup instead of the app: the assist intents now go to
  `AssistActivity`, which forwards to the popup or to `MainActivity`. The speech model is released
  a minute after the popup closes. After the wake word, listening starts at once in any case, so
  the command runs even when the popup can't be shown; the popup joins that session. If that session
  ends in silence (often before the popup is visible), the popup starts listening again once, so
  it is ready for speech without a tap. While another
  app is in front, Android only lets the popup open with "Über anderen Apps einblenden" (the
  settings show a button for it when it is missing); without it, the notification opens it. When another app asks for speech input, the popup is unchanged
  (Done returns the text to that app). Enter on the keyboard runs the typed command (or acts like Done
  for another app) instead of adding a line break.
- 2026-12-21: after the wake word, the wake phrase is removed from what the STT heard
  (`io/wake/WakePhraseFilter.kt`): with the speech model already loaded, listening starts at once
  and often still caught "Hey Computer", which then ran as a command and got "I can't do that". If
  only the wake phrase was heard, it listens once more for the command.
- 2026-12-21: German/English check of all fork commands (Metrolist, notes, alarms and reminders,
  search browser control, "KI oder Browser?", the added media and timer phrases): every sentence
  exists in both languages, and the word lists in code (repeat rules, click words, ordinals,
  articles) cover both. Filled gaps: German name and summary of the Parakeet input; "hak X auf der
  Liste ab"; English "write down ...", "when is my next alarm", plain "resume"/"continue",
  "delete the timer" and "timer off".
- 2026-12-21: German sentences for the joke, flashlight and notify skills (`de/joke.yml`,
  `de/flashlight.yml`, `de/notify.yml`). Without them the three skills didn't exist in German.
- 2026-12-21: **Notifications** (`skills/notify/`, `NotificationFilter.kt`): by default only
  messages are read (category message/email/call, messaging style, or a known messenger/mail
  app), newest first, at most 5 spoken; ongoing notifications and duplicate group summaries are
  skipped. New: "lies die Nachrichten von Anna / meine WhatsApp Nachrichten vor", "was hat Ben
  geschrieben" (app or sender, matched loosely), "lies die letzte Nachricht vor", "lies alle
  Benachrichtigungen vor" (unfiltered); the same in English, short Italian versions. Messaging
  notifications read the last 3 messages of the chat. Styled titles/texts are no longer lost
  (`getCharSequence` instead of `getString`), and notification contents are no longer logged.
- 2026-12-21: **Voices** (`io/speech/AndroidTtsSpeechDevice.kt`, `TtsVoiceSetup.kt`). An engine
  without a voice for the app language (GrapheneOS Speech Services is English only) used to switch
  speech off completely. Now every installed TTS engine is bound and each answer is spoken by the
  first one with a voice for its language (default engine first), e.g. English by GrapheneOS and
  German by SherpaTTS, without changing the system default. Settings → "Stimmen einrichten" shows
  which answer languages have a voice and guides through installing SherpaTTS
  (`org.woheller69.ttsengine`, F-Droid, offline Piper voices), downloading the voice in it, and
  optionally choosing it for the whole phone; it rechecks when coming back and rebinds the
  engines. Without a voice the answer is shown as a toast, with a one-time hint to the setup.
  The manifest declares a `<queries>` entry for `TTS_SERVICE`, so the engines are visible.
  "Stimme herunterladen" opens SherpaTTS' main screen: its INSTALL_TTS_DATA activity is an empty
  stub (white screen). Tested on the Pixel 7 with SherpaTTS 3.5 and the German Piper voice:
  German answers are spoken by SherpaTTS, English ones by GrapheneOS Speech Services.
- 2026-12-21: times and units are spoken naturally (`io/speech/SpokenText.kt`, TTS only, the
  screen keeps the written form): "19:48 Uhr" → "19 Uhr 48", "7:00" → "7 Uhr"; English
  "7:05 AM" → "7 oh 5 AM", "19:00" → "19 hundred"; °C and km/h spelled out in both languages.
- 2026-12-22: **Home Assistant** skill (`skills/home_assistant/`). It recognizes smart home
  sentences in German and English (switch on/off, open/close, lock, dim/set, status questions,
  and "Home Assistant, ..." / "smart home ..." followed by anything) and sends the whole sentence
  to Home Assistant's Assist (`POST /api/conversation/process` with the app language), which finds
  devices, areas and aliases itself, including Matter devices it manages; Dictum speaks its
  answer. Settings: address (`192.168.1.10:8123` gets `http://`) and a long-lived access token,
  shown masked. Without both the skill never matches. It doesn't take other skills' sentences:
  a bare "Licht an" stays the flashlight, open/close needs something that opens (door, gate,
  blinds, window, ...), so "öffne WhatsApp" still opens the app; alarm, timer, music, app and
  note words are never sent. Plain HTTP is now allowed for all hosts
  (`network_security_config.xml`), since local Home Assistant installs usually run on
  `http://...:8123`; the app's own addresses are all HTTPS. Upstream has no such skill (a
  community PR with manual entity mapping was closed). Tested on the Pixel 7 by typing against a
  fake Home Assistant via `adb reverse` (request text and language, spoken answer, "nicht
  erreichbar" when it is down, "Licht an/aus" still the flashlight); not yet against a real one.
- 2026-12-22: Home Assistant **commands and devices**. Skill settings → "Befehle und Geräte" and
  the voice command "Welche Geräte kennt Home Assistant?" / "Which devices can Home Assistant
  control?" show what can be said and every entity exposed to Assist, by area, with its kind,
  state, aliases and example sentences (`HomeAssistantWebSocket.kt`, `HomeAssistantRegistry.kt`,
  `HomeAssistantExamples.kt`). It reads Home Assistant's WebSocket API: `get_states`, the
  entity / device / area registries, `homeassistant/expose_entity/list` (needs an admin user;
  otherwise the default exposed domains are shown, with a note) and the aliases via
  `config/entity_registry/get_entries`. The device names are also loaded in the background once
  configured, so "aktiviere Kino" (a known scene) or "öffne die Markise" (a known cover) reach
  Home Assistant without a scene or door word. New sentences: scenes ("aktiviere die Szene
  Kino", "activate the scene ..."). Tested on the Pixel 7 against a fake Home Assistant with a
  minimal WebSocket server (list, dialog, known-name commands); not yet against a real one.

## To do

- Assistant popup: auto-run, the play button, Enter and a follow-up question (timer, 2026-12-21)
  tested on the Pixel 7. Not tested yet: answers shown in the popup, opening the app for
  lists/search, the setting with the assist gesture and the wake word (Dictum must be the default assistant app in Android's settings
  for the assist gesture). Assist routing with the setting off was checked with `adb am start`;
  the assist gesture opening the popup worked on the phone. Not tested yet: the wake word with the
  popup (in the background, with and without the overlay permission, and on the lock screen).
  While Dicio itself is open, the wake word answers in the app, not in the popup.
- Translations of the AI-handoff texts other than English and German.
- Multilingual: error messages and the fallback (AI handoff) still answer in the app language. The
  on-screen texts of some skills come from Compose `stringResource()` and stay in the app language.
  TTS: tested on the Pixel 7 with two engines (German via SherpaTTS, English via GrapheneOS
  Speech Services). Not tested: switching voices inside one engine that has both languages.
- A setting to choose the extra languages, instead of always using the system language list.
- Timers: the bubble only follows AOSP Clock and needs notification access; otherwise (and with
  Google Clock) it counts down on its own as before. With several timers running, the notification
  shows only the one that ends first, so a bubble follows its timer only while that is the one:
  pausing one of several timers is not shown. The voice stop also only knows AOSP Clock's
  notification (`com.android.deskclock`, ID `Int.MAX_VALUE - 3`).
- Notes: tested on the Pixel 7 by typing (note, add with "ja" to create, add to "Einkaufs Liste",
  read, strike, undo, overview, unknown list, "Meinst du Brot?" + "nein", English note). Files in
  the default folder belong to this app: if another app (Markor) replaces a file instead of editing
  it in place, this app may not be able to read it any more; then choose the folder in the
  settings.
- Alarms: tested on the Pixel 7 by typing (clock time rings, "Aus" on the notification, "Für
  wann?" + "in einer Minute" gives a Clock timer, "werktags um 6", "täglich um ..." rang and moved
  on to the next day after "Aus", "zeig meine Wecker"). Not tested yet: snooze, the full-screen
  screen on the lock screen, voice "schlummern", rescheduling after a reboot.
- Metrolist: tested on the Pixel 7 with Metrolist 14.2.0 (now playing, pause/resume, next,
  song search + play, playlist by name, unknown playlist lists yours). Searching needs
  internet, since Metrolist asks YouTube Music.
- Wake word: false wake-ups over a whole day are untested, also at the new default sensitivity 7. Known sherpa-onnx bug #3990: about 1 in 10 phrases spoken after
  silence is missed. Only English phrases (no German KWS model exists).
- Search: DuckDuckGo's HTML endpoint answered every test search from the phone with a captcha, so in
  practice the embedded panel is what shows; the native results list is untested on real results.
  Browser voice commands were tested typed, not spoken; Parakeet's spelling of "runter"/"zoom rein"
  may need more sentence variants. The open panel survives leaving the conversation (closing the
  app), so "scroll down" later still controls the old page until "close browser".
- Pressing by voice can't see into cross-origin iframes (some cookie banners load that way) or
  canvas-drawn pages. Without a command word a label must match exactly, so long labels need
  "klick auf …". Number words were tested typed ("drei", "zwei", "eins"); "fünf" with umlaut only
  from real speech.
- Joke and flashlight in German: tested on the Pixel 7 by typing ("kennst du einen guten Witz",
  "Taschenlampe einschalten", "mach die Taschenlampe aus"); "Erzähle ..." with umlaut only by unit
  test. Notifications (messages filter, by app/person, latest, all) are unit-tested only, not on
  the phone yet.
- Build per-ABI APKs: the universal debug APK is 113 MB because of sherpa-onnx's native libs.

## Licensing checklist

| Component | License | What it means here |
|---|---|---|
| Dicio app code | GPL-3.0 | Fork must stay GPL-3.0. Anyone who gets an APK must be able to get the full source. Mark changes (this file). |
| dicio-numbers, dicio-sentences-compiler (fetched by git at build time) | GPL-3.0 | Same as above. dicio-numbers comes from `yannikism/dicio-numbers` (upstream PR #18), also GPL-3.0. |
| Vosk small models (en-us, de; downloaded at runtime) | Apache-2.0 | Fine. Some other Vosk models are LGPL or CC-BY-NC-SA: check before adding a language. |
| sherpa-onnx (AAR, fetched at build time, bundled in the APK) | Apache-2.0 | Fine. Its onnxruntime is MIT. |
| Parakeet Ultra model (Moondream, based on NVIDIA parakeet-tdt-0.6b-v3; downloaded at runtime) | CC-BY-4.0 | Fine. Credit required: done on the About screen (creators, licence link, note on changes). |
| Silero VAD model (`assets/sherpa/silero_vad.onnx`, bundled) | MIT | Fine. Copyright notice and licence shown on the About screen. |
| sherpa-onnx KWS model, GigaSpeech 3.3M (`assets/sherpa/kws`, bundled) | Apache-2.0 | Fine. Default wake word ("Hey Computer" as a typed phrase), so the openWakeWord "Hey Dicio" model is no longer needed. |
| openWakeWord code | Apache-2.0 | Fine. |
| openWakeWord pre-trained wake-word models | CC-BY-NC-SA-4.0 | Non-commercial only. Don't ship them in a paid or commercial build. |
| openWakeWord `melspectrogram` / `embedding_model` `.tflite` (downloaded at runtime) | Not stated clearly | Fine for personal use. Check before any commercial distribution. |
| "Hey Dicio" wake-word model (downloaded from Dicio releases) | Not stated | Also says "Dicio". Train your own wake word before publishing the fork. |
| "Dicio" name and logo | No trademark statement found | Courtesy and to avoid confusion: a public release should use its own name and icon. Done: name Dictum, own launcher icon (only the "Hey Dicio" wake-word model above still says Dicio). |

## Before distributing an APK

1. ~~Pick a final name, application ID and launcher icon.~~ Done: Dictum, `local.dictum`, own icon
   (2026-12-21). Release builds have no debug suffix: first signed release 1.0.0 (versionCode 1,
   `local.dictum`, certificate CN=anyrat) on GitHub Releases, 2026-12-21. The release key stays
   with the maintainer, outside the repo.
2. ~~Publish the source and link it from the app's about screen.~~ Done: public repo
   [I232826/Dictum](https://github.com/I232826/Dictum), linked from About (source, issues,
   contributing) and from the crash report (2026-12-21).
3. If openWakeWord stays selectable, re-check its models as described above (the default wake word
   is now the Apache-2.0 sherpa-onnx one).

## Building

Needs **both JDK 21 and JDK 17**: Dicio's build plugins use a Java 21 toolchain, and
dicio-numbers asks for a Java 17 one. Gradle 9.1 itself can run on newer Java.

```bash
JAVA_HOME=/path/to/jdk21 ./gradlew assembleDebug \
  -Porg.gradle.java.installations.paths=/path/to/jdk21,/path/to/jdk17
```

The debug APK lands in `app/build/outputs/apk/debug/`. Its ID gets the git branch as a suffix,
for example `local.dictum.forkscaffold`.

## Syncing with upstream

```bash
git fetch upstream
git merge upstream/main
```
