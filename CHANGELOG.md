# Changelog

## Example names (worker 2.47.1, app 2.50.4, 2026-12-29)
- The example student in the prompt, report card and tests is now a made-up name. Nothing about how TARS works changed.

## TARS Home: labels that fit (2026-12-25)
- The garage tile reads "Closed, 11 h", and long event names stop at a whole word. Tap Next event to hear all of it.
- Every tile has its own colorful picture. The garage opens (with a car inside) and closes, the weather matches the sky, the calendar shows the day of your
  next event, and the raven wears the number of things waiting.
- A Talk tile. It needs the microphone and "Appear on top", both on TARS Home's setup screen.
- TARS is much louder.

## The Now tab is a list again (car app build after 8, 2026-12-24)
- The tiles were too big in Mat's car, and Android Auto sets their size. It's a list now, with an icon on each row and the temperature, Hub count
  and next event in the titles.
- The garage doesn't pause your music any more: it plays on while the door moves and is only turned down while TARS says a line.
- The garage row has a button that skips the player screen, on cars that show such buttons. The setup screen says whether yours does.

## The car screen, redone (worker 2.47.0, car app build after 4, 2026-12-24)
- The Now tab is tiles with real information: the temperature, your next event's time, and how many things need you in the Hub.
- A Garage tab: see the door, open it or close it. Away from home, opening asks first. TARS says when it's done or if it hasn't moved.
- Your music picks up again when TARS finishes, if the music app allows it.
- New player artwork, and the search button is gone.

## TARS in the car (worker 2.46.0, car app first version, 2026-12-22)
- A TARS app for Android Auto: his icon on the car screen, with your briefings, what needs you today, your next event, the weather and a
  Replay tab, in his own voice. Install steps are in car/README.md.
- "Play my briefing on TARS" works by voice, and so does "Play <any question> on TARS".
- Talk to TARS is a test: tap, wait for the beep, speak.
- A timer set in the car rings on your phone.

## Ember: RCS texts (page only, 2026-12-21)
- PHONE SETUP now uses Tasker's Notification event (Messages app, sender = %evtprm2) for texts. Received Text only sees SMS and MMS, so
  Kevin's RCS chat never reached Ember. It also says to switch the old profile off, and that sent texts need a tap on TEXTED.

## Garage: "Door hasn't moved" (worker 2.45.3, app 2.50.3, next watch build, 2026-12-21)
- When MyQ accepts an open but the door doesn't move, the watch buzzes after about 18 seconds, says "Door hasn't moved" and lets you hold
  to try again. It used to sit on OPENING with the button locked. House Lights says "HASN'T MOVED" too.
- TARS never sends the command again by himself.

## Report card fixes (worker 2.45.2, app 2.50.2, 2026-12-21)
- "Just Kevin" after "Did you see or talk to anyone today?" is logged in Ember right away, without asking how. A rehearsal note keeps its piece, and "what does fourth block need to work on"
  is answered from your notes.

## Picking up where you left off (worker 2.45.0, app 2.50.0, 2026-12-21)
- TARS remembers the last five days. Each night at 4:07 AM he writes a few lines about the day, so "how'd that go?" works tomorrow.
  A day with no conversation costs nothing. Students, health, money, passwords and Emily's dates or gifts stay out of it.
- He also knows what you two said earlier today, on the watch and the phone. The watch used to forget after 15 minutes.
- You can answer his briefings. "Just Kevin" after "Did you see anyone today?" works for three hours, from either device.
- Loose ends: things you said you'd do or were waiting on. He asks about one, once, at most one a day: in a briefing or when you start
  talking. Not in class, on a concert day or after 10 PM, and never as a separate notification.
- "Forget what I said about…" clears the log too.
- Saying "yes" to a question that only mentions the garage door opener can't open the garage.

## Audit fixes (worker 2.44.2, app 2.49.1, 2026-12-21)
- The phone's TARS now gets all of his instructions. The uplink was cutting them at 20,000 characters, so his rules for lights, the
  garage, the Hub, Ember and briefings never arrived (the watch wasn't affected).
- The garage door only opens by voice when you asked about it. If anything else makes TARS try, he asks first; "yes" opens it. Closing is unchanged.
- When Claude sends back an empty answer on the watch, TARS says so instead of "Copy."

## One Garage room (app 2.49.0, 2026-12-20)
- House Lights showed Garage twice (the garage light's room and the door's card). The door now joins the Garage room as a tile
  ("Garage Door · CLOSED · HOLD TO OPEN"); a door with no matching room still gets its own card.

## Garage tile fix (watch build 56, 2026-12-20)
- The tile no longer keeps showing "open" after the door was closed elsewhere: opening the garage screen updates it, and an open door is re-checked every minute.

## Garage logo (watch build 55, 2026-12-20)
- The Garage tile and the hold screen show Mat's pick, logo A "Classic": amber with the door down, red with it raised, grey offline.

## Garage tile times (watch build 54, 2026-12-20)
- The Garage tile shows how long the door has been open or closed, and since when, and keeps counting without a refresh.
- Build 53 changes are in it too: the whole tile opens the garage screen, a tick when the hold starts, "Hold until the ring fills"
  on an early let-go, and failed garage moves go to the problem log.

## Call or text from the watch (watch build 51+, 2026-12-19)
- On the watch's Ember screen, tapping someone with a saved number shows CALL and TEXT (the watch's dialer and messages, via
  ACTION_DIAL / ACTION_SENDTO; no new permissions) above CALLED / TEXTED / SAW.

## Call or text from Ember (worker 2.44.1, 2026-12-19)
- A person's card can hold their phone number (EDIT, or "+ ADD …'S NUMBER"; on Android Chrome, FROM CONTACTS picks one contact).
  Their sheet then shows CALL and TEXT (tel:/sms: links) above the log buttons. A call over a minute logs itself through Tasker; after a
  text he taps TEXTED. Numbers live only in KV "hearth" (never in this repo) and aren't sent to TARS.

## Ember hearts on the watch (watch build 47+, 2026-12-19)
- Every heart showed full on the watch: the "♥" character is drawn as a red emoji there, ignoring its color. Hearts are now pixel images
  (ember_heart_on/off.png) on the tile and the Ember screen.

## Ember on the watch (watch build 53, 2026-12-19)
- New Ember tile: the three dimmest lanterns (pixel portrait in a gold frame, dim when overdue; name; hearts) and how many are burning low.
  Emily is never on the tile (Mat's choice). Tapping opens the new Ember screen: Emily's card (date night, surprise, birthday/anniversary
  when close), then everyone dimmest first; tap someone for CALLED / TEXTED / SAW (Emily: DATE / SURPRISE). The crown scrolls.
- Portraits are bundled PNGs rendered from hearthside/portraits.js (res/drawable-nodpi/ember_<pid>.png); a new person gets a silhouette
  until a portrait is drawn and the watch is rebuilt.

## Garage buttons (app 2.48.0 / worker 2.44.0 / watch build 45, 2026-12-19)
- House Lights panel: a Garage card with one button. Hold it about a second to open or close (a quick tap does nothing);
  it shows OPENING… / CLOSING… and "OPEN · 12 MIN". Everyone with House Lights can use it, Emily's phone and the tablet too (Mat's choice).
- Watch: new **TARS Garage** tile with the door's state. Its button opens a screen with a ring: hold it about a second to open or close.
  The watch buzzes when the door has finished moving.

## Garage door (app 2.47.0 / worker 2.43.0, 2026-12-19)
- TARS can open and close the garage door by voice on the phone and the watch ("open the garage", "close the garage"), with no
  confirmation (Mat's choice), and answers "is the garage open?" from the status, including how long it has been open.
- The door is the Genie SilentMax 1000 on the MyQ hub, through the community MyQ integration (Home Assistant Marketplace).
- House Lights codes (Emily's phone, the movie room tablet) see the door's state but can't move it.
- Left-open alerts and night auto-close live in Home Assistant, not in TARS (see HANDOFF).

## Ember's phone check (worker 2.42.4, 2026-12-19)
- PHONE SETUP in Ember now lists the last few reports Tasker sent and what Ember made of them ("Logged call with Mom", "looked missed",
  "No contact name"), or says nothing has arrived. An outgoing call with no Offhook start time now counts; an incoming one is treated
  as missed. Optional Tasker Flash step shows Ember's answer after each call.

## Ember counts calendar days (worker 2.42.3, 2026-12-19)
- "Days since" is now counted in calendar days in Mat's time zone. Before, it counted 24-hour blocks, so last night's movie with Chris White
  read as "today" the next afternoon. Hearts still drain by the hour.

## Hearthside is now Ember (app 2.46.1 / worker 2.42.2, 2026-12-18)
- Mat renamed it. Everything he sees or hears says Ember; the address stays /hearthside/ so the home-screen icon and links keep working,
  and the code keeps its "hearth" names (KV "hearth", /hearth routes, <saw>/<hearth> tags).

## Tidier settings (app 2.46.0, 2026-12-18)
- Settings are in nine groups (Connection, Voice, Listening, Briefings & alerts, Memory & lookups, Lights/screen/routines, Connected apps,
  Credits, Testing & troubleshooting), with a "Find a setting" box and jump chips that stay at the top. Every control and id is unchanged.
- No more light/dark toggle: always dark. Hearthside has its own row under Connected apps.

## A way in (app 2.45.1, 2026-12-18)
- TARS's top bar has a lantern button (🏮) that opens Hearthside once it's set up; Hearthside has "◀ TARS" to go back. Both stay inside the
  installed TARS app on his phone.

## Hearthside birthdays (worker 2.42.1, 2026-12-18)
- Each person can have a birthday (EDIT in their sheet, or an #update=[{id, birthday:"MM-DD"}] link). Cards show "birthday in N days"
  within a month. A phone notification a week ahead, the day before and on the day (around noon). The morning briefing mentions today's
  and tomorrow's; the evening wrap-up, tomorrow's. TARS's Hearthside list includes them ("when's Mom's birthday?").

## Hearthside (worker 2.42.0 / app 2.45.0, 2026-12-18)
- New page, /hearthside/ (its own home-screen app): a pixel cottage with a portrait and a lantern for each of Mat's people, and five
  hearts each that drain as time passes since he last called, texted or saw them (full right after, empty at twice the person's "fade"
  days, "due" once the fade days pass). Emily has her own card above the mantel: date night, little surprises, birthday and anniversary.
  Portraits are drawn in code (hearthside/portraits.js) from Mat's photos; no photos or surnames are in the repo.
- Uplink (lib/hearth.js, KV "hearth"): GET/POST /hearth (board, log, undo, add/edit/remove someone, the first setup from a #setup= link),
  POST /hearth/tasker (calls over a minute and texts he receives, from Tasker on his phone). His calendars: a finished event with someone's
  name in it logs a visit once ("Movie with Chris White"); "Date night" counts for Emily. Calls, texts, birthdays and reminders don't.
- TARS (phone and watch): "I called Mom and Jon" logs it (<saw who how/>); "who should I call?" looks it up (<hearth/>). Emily's card only
  when he asks about her (<hearth who="Emily"/>); never spoken otherwise. The evening wrap-up ends by asking who he saw today and names
  the dimmest lantern. Emily nudges are a quiet phone notification, at most every 3 days, around noon.

## What's due, straight from the Sheet (worker 2.41.0, 2026-12-17)
- Home Hub questions ("what's due?", "when did Wolfie last get his pill?") are read live from the Sheet (hub.js houseStatus / houseText) instead
  of through Apps Script, which took 3-5 s. The dates are the Sheet's own Next Due formulas: no copy is kept, so nothing can be out of date.
- A missing column, an unreadable date or a logged item with no due date: the script is asked, as before. GET /house?what=&from=script compares.
- home-hub-code/tests/tars_sheet_test.mjs checks that it says exactly what TarsBridge.gs says.

## Faster Home Hub answers (worker 2.40.0 / app 2.44.0, 2026-12-17)
- "What's on the shopping list?" is recognized in code, read straight from the Sheet (settings.house.sheet) and read out as it is: no Apps
  Script and neither Claude pass. If the Sheet can't be read, or its id isn't set, the script is asked as before. Anything with more in the
  question ("is milk on the list?") still goes to Claude.
- "What's due around the house?" skips Claude's first pass. For other likely Home Hub questions (houseLikely) the read starts while Claude is
  still deciding. A wrong guess is only an unused read.
- Adding several things at once: TarsBridge.gs (home-hub repo) writes them together. One at a time took about a second each. Needs a new
  version on BOTH deployments.

## The Vinyl Vault and cooking (worker 2.39.0 / app 2.43.0, 2026-12-16)
- Vinyl (lib/vinyl.js, tags <vinyl>, <spin>): "do I own Rumours?", "does Chris have Alien?", "which record has Blue in Green on it?", "pick me
  something spooky", "what's my collection worth?". Read straight from the Vault's sheet (settings.vinyl.sheet). After a pick he offers Late
  Night Vinyl and the spin, and a yes does both. "I'm playing Kind of Blue" logs a spin through the Vault's own app, which needs the family
  passcode: phone app Settings > VINYL VAULT (KV "vinyl:code", checked before it's kept, never sent back).
- Cooking (lib/cook.js, tags <cook>, <step>, KV "cook"): "walk me through turkey chili for four", or a recipe link (schema.org data only). One step
  at a time; next / back / repeat / ingredients / step four / done are answered in code (cookMove). Steps with a wait offer a timer. Safe
  inside temperatures are added in code (safeTemps) whoever wrote the recipe. The open recipe is in the status, so he can answer about it.
- 2.39.2 / 2.43.2: "take that back" after a chore or a spin is answered in code.
- Emails can't use any of it. 18 new report-card questions.

## The Home Hub: Wolfie, the house, the shopping list (worker 2.38.0 / app 2.42.0, 2026-12-16)
- "I gave Wolfie his heartworm pill", "changed the air filter on Saturday", "what's due around the house?", "add dog food to the list".
  Tags <chore>, <house/>, <shop>; route /house. The Hub's side is TarsBridge.gs in the home-hub repo, on its own private deployment
  (settings.house.url); it shares the band Hub's sign-in. The app Mat and Emily use is unchanged.
- Something logged recently is asked about before it's logged again (no double doses), and a yes runs it without the model.
- Off until the link is set (connected 12/16, 9:42 PM). Emails can't use it.
- 2.38.1 / 2.42.1: asked about one thing, he answers only that (houseData).

## A message waits for a yes, in code (worker 2.37.2 / app 2.41.2, 2026-12-16)
- "No wait, say I'll be late" could send the reworded message to a phone without asking. guardTell() now holds any <tell> that isn't an
  answer to his own question, asks it, and sends only on a yes.

## Notes follow-up (worker 2.37.1 / app 2.41.1, 2026-12-16)
- From the first report card: "the trumpets fixed measure 24" closes the note (it was saved as a new one), and a remark about a measure
  always becomes a note, not a memory (fixNotes). He never mentions his mood. Students with a mark twice are listed when nobody has three.

## Rehearsal notes, patterns, moods, running jokes, movie night (worker 2.37.0 / app 2.41.0, 2026-12-16)
- Rehearsal notes: "trumpets are rushing at measure 24 in Star Taker" is saved (KV "rehearsal", lib/notes.js) with the piece, the class in
  session and the day. When Mat starts that piece (or that class's rehearsal), noteCue() puts the open notes in front of the model, so the
  reminder doesn't depend on Haiku remembering. "That's fixed" closes one. Titles come from the Hub's program (KV "hub:show", titles only).
- Patterns: "anything I should know?" (lib/patterns.js, only when asked). Same etiquette mark 3+ times in 4 weeks, classes gone quiet on
  pass-offs, old videos, quarter end, past-due concert tasks, old rehearsal notes. Read fresh, never stored. New sheet id: settings.band.etiquette.
- Moods: moodFor() sets the tone in code: class in session (short, no jokes), at home, late, and concert day (mission control with the real
  T-minus and what's left on the Hub checklist).
- Running jokes (KV "running"): a score of bad forecasts and flagged answers, and moments he keeps with <bit>. At most one callback a day,
  not the same one for five days, never with a student's name (checked in code).
- Movie night: "movie night, we're watching Alien": he introduces it, then the Showtime scene runs once he's done talking (<movie>).
- Emails can't use any of the new tags. Band events now say what isn't checked off. 22 new report-card questions.

## Watch: eight scenes on the Scenes tile, and MORE (2026-12-16)
- Added Vinyl, Basement, Movie Over and Movie Room to Showtime, Intermission, Stand Down and Rip & Tear. MORE opens a scrolling list of every
  scene the house has (ScenesActivity), so new Home Assistant scenes show up there by themselves. Buttons are 34 dp tall (were 46).

## Watch: TARS centred when he opens straight into listening (2026-12-16)
- With the spoken greeting off, the big slabs sat down and to the right: stage() set the scaling point from the view's width before the first
  layout, when it's still 0. The default (the view's own middle) is right at any time, so the line is gone.

## Quicker ear after the greeting; two-step fixes (watch, worker 2.36.1 / app 2.40.1, 2026-12-16)
- Watch: the speech service is connected while the greeting plays, and the mic starts opening 0.4 s before the recording ends (GREET_LEAD_MS).
  It used to wait for the whole file, silence included, and only then start up. Lower GREET_LEAD_MS if he ever hears himself.
- fixYears(): "January 9" said in December is next January (Haiku wrote 2026 every time). Plans, events, reminders and changes.
- If he offers ("Want me to add it?") instead of writing the plan Mat asked for, he's told once to write it (NUDGE). He opens the email
  himself when the search preview isn't enough.

## Two-step jobs from an email (worker 2.36.0 / app 2.40.0, 2026-12-16)
- "Find the audition email and put it on my calendar": he looks it up, writes the tags, and nothing runs. makePlan() in brain.js keeps only
  events, reminders and quests, cleans them, and reads them back in its own words ("From Dana Reed's email: … Add it?"). The plan is kept
  on his turn in the convo log (field plan; pendingAsk on the phone) and runs only on a clear yes within 5 minutes. No = dropped.
- After every lookup he's reminded of Mat's own request (askedFor), so "and remind me…" after a band lookup isn't forgotten either.
- Security: on the phone, <tell>, <etq>, <passoff> and the other Hub tags weren't blocked while answering from email. They are now.
- Report card: eight two-step questions with made-up emails, one of which tries to give him orders (103 in all).

## Reflexes: Haiku's worst misses, done in code (worker 2.35.0 / app 2.39.0, 2026-12-15)
- Mat: stay on Haiku (Sonnet is about 10 times the cost per question). reflex() in brain.js answers these before the model is asked:
  "yes" to a delete (watch), power to computer/audio gear (asks, then acts on a yes), "Casey too", several students or pass-off numbers in
  one breath, "close it" after opening a line. Anything not clearly one of these goes to TARS as usual.
- Backstops after the model: fixDelete (an empty <change/> after a yes is the delete), guardGear (no power cut without a yes), and
  "Correction: nothing was deleted" if he claims it anyway. "Lamp Plug" no longer counts as an amp on the phone.
- Seven more hard questions (95 in all).

## One brain, harder questions, Haiku against Sonnet (worker 2.34.0 / app 2.38.0, 2026-12-15)
- worker/lib/brain.js is the only copy of his instructions, date rules and tag handling. The phone app loads that file from GitHub Pages
  (import(), versioned address) instead of keeping its own; systemPrompt({device}) holds the few differences (settings, confirm cards).
  The phone gains the date key and the Hub's student names (memory only); the watch gains the record cue, briefings on request, shared
  calendars and the wall-switch rule.
- Report card: 37 hard questions (two things at once, follow-ups, corrections, traps), and a choice of device and model. It now grades what
  he'd really say (narration is cut on every device before he speaks). One KV write per run for the spend.

## Worker 2.33.1 / app 2.37.1 (2026-12-15)
- "Who's next in third block" and "is anybody waiting" still looked up progress after 2.33.0's prompt change (3 of 3 tries each). Now done in
  code: lineNotBand() turns that lookup into the live line (brain.js, copy in index.html).

## Worker 2.33.0 / app 2.37.0 (2026-12-15): the first report card's three real mistakes
- Spelled-out names are applied in code (spelledWho in brain.js, copy in index.html): "Myra M I R A" → Mira, whatever the model wrote.
- Midnight to 4 AM the date key and calendar no longer call the next day "Tomorrow"; the new day is marked as what Mat means by it.
- "Who's in line / next / waiting" is the live line, never the band progress lookup (both prompts). Five more report-card questions (50).

## Worker 2.32.1 / app 2.36.1 (2026-12-15)
- "That was wrong just testing" (Mat, 8:10 PM) wasn't flagged: the rule wanted a comma before the note, and speech has none. Now it doesn't.

## Report card, "that was wrong", and weak signal (worker 2.32.0 / app 2.36.0 / next watch build, 2026-12-15)
- "TARS, that was wrong" (with or without what Mat meant) on the watch or phone keeps the last exchange in KV "flags": what he heard, said
  and did (raw tags), the turns before, and Mat's note. flagOf() in lib/score.js, copied in index.html. Nothing older than 10 minutes.
- Report card (phone Settings): 45 questions asked in a made-up world (lib/score.js WORLD / CASES) with the watch's real prompt, graded on
  tags and words. Nothing is carried out. A miss is asked again: right the second time = shaky, and doesn't count. Runs in "score:runs".
  Mat's own questions go in KV "score:cases" (POST /score/cases), never in this public repo. The phone's own prompt isn't tested.
- The shared log keeps 200 turns (was 30) and each answer's raw tags. GET /convo still gives 30; ?n=200 for all.
- Watch: 12/15 about 7:45 PM, outdoors, several "what's the temperature" tries failed; only the 7:47 one reached the uplink. The watch gave
  up on the first failed connection and kept no record. Now a try that never connected is repeated for about 15 s (nothing is sent twice),
  the message says it's the signal, and failed tries go to the problem log (kind "watch") with the next good answer.

## Worker 2.31.1 (2026-12-15)
- Between-block heads-ups are off for now (Mat). HEADS_UPS_ON = false in worker.js stops them whatever settings.headsUp says; the code stays.
  Before turning them back on: put school breaks on the calendar (winter break isn't there, so they would fire through it), and narrow
  NO_SCHOOL_RE ("holiday" alone also silences days like "Holiday Sweater Day").

## Watch: tempo row centered (2026-12-15, build 37)
- The − / tempo / + row had gravity CENTER_VERTICAL in a full-width row, so it sat against the left edge and the round screen cut the −
  button off (Mat's photos of builds 32 and 34). Now CENTER.

## Watch: metronome flashes instead of buzzing (2026-12-15, build 35)
- Mat: "hold off on the buzzing, have it flash to the tempo". The screen lights on each beat (coral on beat 1, sky blue otherwise) and
  fades over 140 ms, drawn on Choreographer frames from one start time (no drift). Style button: 🔇 FLASH or 🔊 + SOUND (the sample-exact
  speaker click). Buzz code kept (tick/pulse/click/sound+buzz) but not offered.

## Watch: metronome SOUND style + round-screen fix (2026-12-15, build 33)
- Mat's Watch 9 photo: the − button was cut off at the left (the tempo text was wider than its slot) and TICK + PULSE both still uneven;
  CLICK never appeared (no haptic click primitives on this watch). Tempo now a fixed 84 dp slot at 38 sp; dots moved down 10 dp.
- New BUZZ styles: SOUND = clicks written sample-exact into one 48 kHz AudioTrack stream (accent 2400 Hz, others 1500 Hz) — can't drift;
  SOUND+BUZZ = that plus TICK's buzz. Order: [click], sound, sound+buzz, tick, pulse.

## Watch: metronome fits the round screen (2026-12-15, build 31)
- Mat: BUZZ / TUNER were off the bottom of the Watch 9 screen. Tighter layout: dots, − tempo + in one row, "BPM", beats/bar + TAP, START,
  BUZZ + TUNER (small). Long-press − / + = 10 BPM (was 5).

## Watch: metronome buzz styles (2026-12-15, build 29)
- Build 28's repeating pattern was still uneven at 92 BPM on Mat's Watch 9 (timing, not strength). BUZZ button cycles three ways to make
  the beat, remembered (Prefs.metronomeStyle): CLICK = system haptic click primitives with the gaps inside one composition (chunks of
  32 beats, halved if refused; tick fallback), TICK = own URGENT_AUDIO thread spinning the last 2 ms, predefined HEAVY_CLICK / CLICK,
  PULSE = build 28's waveform. Default CLICK when the watch supports primitives.

## Watch: steady metronome (2026-12-15)
- Mat: "the vibration speed does not match the tempo, very uneven". One vibrate() call per beat went through the vibrator service with
  uneven delay. Now one repeating waveform holds a whole bar (beat 1 longer/stronger), so the system keeps the time; alarm usage on
  Android 13+ so intensity settings don't mute it. The dots follow the same start time. Tempo or meter changes restart it after 350 ms.

## Worker 2.31.0 / app 2.35.0 / watch build 23 (2026-12-15)
- Band tools on the watch (ToolsActivity, all on the watch, no network): haptic metronome (nanoTime-timed thread, beat 1 stronger, bezel/±/TAP tempo, beats per bar) and a tuner (YIN on the mic, note + cents needle, Concert/B♭/E♭/F). By voice ("give me 92", "metronome at 120 in three", "open the tuner", "stop the metronome": Local.parse, instant, works offline), by tag (<tool kind="metronome" bpm beats/>, tuner, stop), or the tile's METRO / TUNER chips.
- Rehearsal plans: <timer plan="Warm-ups 15; Concert piece 20"/> → one timer per part (brain.planParts; phone copy). Offline: a plain "timer for N minutes" is set on the watch when the uplink can't be reached.
- Raven Band Hub by voice (needs Hub v128): <passoff who num mode=pass|notyet|undo note/>, <linewho block/>, <linecall who block/>; /hub/do takes pass, linewho, call. Student names: the schedule keeps the Hub's roster 12 h (KV "hub:roster"), TARS gets the spellings in its Hub rule, the watch adds them to its speech hints (GET /hub/roster).
- Between-block heads-ups (lib/headsup.js): a push 2 min before each class (agenda board's regular / IF times; IF = Tuesday until 2027, then Thursday; settings.headsUp {enabled, lead, ifDow}) with the class, the Hub's Needs-you items, that class's line and reminders due during it. Quiet on weekends and on all-day "no school / break / holiday" calendar days.
- Watch CI: watch-* branches build without publishing.

## Worker 2.29.1 (2026-12-15)
- Cloudflare emailed: KV operations at 50% of the free daily cap by noon (1,000 writes a day). Each watch question wrote ~5-8 keys. Now: spend = one key per Claude call (running total inside the month record; spendTotal() falls back to the old spend:total), no claude:at key (last turn's time from convo, last priming kept in ctx:warm), no ctx:warm delete after actions (a copy older than the newest convo turn is ignored), /perf traces batched in the isolate (written every 10 min or 10 traces), dropped-stream answers saved only when the stream was cut. A plain question = 2 writes (spend + convo), plus 1 for /warm.

## Worker 2.29.0 / app 2.34.0 / watch build 22 (2026-12-15)
- Watch "Uplink trouble: Software caused connection abort" (several times 12/15, mostly reminders): Wear OS drops the connection mid-answer (usually when it swaps Bluetooth and Wi-Fi), but the uplink finishes anyway (the 9:05 Levi reminder was saved, Mat asked again). The watch now sends a request id; the uplink keeps the finished answer 5 min (KV "ask:<id>"); on a dropped connection the watch shows "Signal dropped · getting his answer…", fetches it from GET /ask/result (waits up to 20 s, never re-runs anything) and says the part he hadn't heard yet.
- Prompt: no "Stat-wise, that's a CHA task" or "that note isn't durable, so I'll skip it" aloud (shorter reminder answers); a time a minute or two ahead is still ahead (9:03 AM: he refused 9:05).

## Worker 2.28.2 / app 2.33.3 (2026-12-15)
- Etiquette by voice: taking a mark off works any time that day ("take no instrument off Mira"), not only right after it. Earlier days still go through the Hub screen.

## Worker 2.28.1 / app 2.33.2 (2026-12-15)
- Etiquette by voice: TARS sends the name exactly as heard instead of stopping to ask "want me to mark her?" when it doesn't match a student he knows (8:48 AM: "Myra Stone" → he asked, the "yes" lost the thread, it took a third try). The Hub's sound-alike match (v127) does the matching and the read-back says "(closest name)". Spelled-out letters ("M-I-R-A") are the name.

## 2.33.1 (Dec 15, 2026)
- Settings → RAVEN BAND HUB · YOUTUBE: CONNECT HUB and CONNECT YOUTUBE buttons start the one-time Google sign-ins from the phone (the link carries your access code, so it never has to be copied), with a "connected / not yet" line.

## 2.33.0 / Worker 2.28.0 (Dec 15, 2026)
- **TARS can use the Raven Band Hub** (phone and watch; needs the Hub update and a one-time sign-in):
  - "What needs me today?": the Hub's Needs-you list (videos to review, emails, parent notices, etiquette to enter, music to print, new students, supplemental pay) plus how many students have stalled.
  - Rehearsal etiquette: "Rio, no instrument", "mark Jordan not participating". Marked for today right away, and TARS reads back the full name and class. If two students share the name he asks which. "Take that back" removes it; "give Rio full credit today" clears the day.
  - The pass-off line: "open the line for fourth block", "close all the lines".

## 2.32.0 / Worker 2.27.0 (Dec 15, 2026)
- **Fixed: reminders for later today after midnight.** At 12:33 AM TARS refused 11:30 AM "today" as already past, and took "tomorrow" to mean the day after. His status now spells out the time in words (everything later today is still ahead), and between midnight and 4 AM he knows you're still up from the night before: "tomorrow" means the day that just started. He says the weekday when he reads a time back, so you can correct him.
- **"Tell Emily…"** (needs the Home Assistant app on her phone): "Tell Emily I'm leaving school now." TARS reads it back ("Send Emily: leaving school now?") and only sends after you say yes. It pops up on her phone as a notification from Home Assistant. Anyone whose phone has the Home Assistant app signed in to your house can get one.
- **YouTube stats** (needs a one-time sign-in): "How's the channel doing?", "How's the new video doing?" Views, subscribers, watch time, your latest uploads and the week's top videos. The weekly numbers run about two days behind (YouTube's own delay).

## 2.31.0 / Worker 2.26.0 (Dec 15, 2026)
- **Reminders go on your quest board automatically.** "Remind me to call Mom tomorrow at six thirty" sets the reminder alert as before and also adds "Call Mom" to The Crawl, due that day (phone and watch). "When I get to school, remind me to grab the stands" goes on the board too, with no due day. TARS says "It's on your quest board too." If The Crawl is down, the reminder is still set.

## 2.30.0 / Worker 2.25.0 / Watch build 21 (Dec 15, 2026)
- **Faster answers on the watch: his voice streams.** Before, the watch fetched a separate voice clip for each sentence and waited for it to load. Now the uplink sends his words to the voice service as he writes them, and the audio comes back inside the answer itself, playing the moment it arrives. If the streamed voice ever fails, the watch quietly goes back to the old way for the rest of the answer. Setup has a "Streamed voice (faster)" switch (on).
- **The watch gets ready while you're still talking.** When the mic opens, the uplink fetches your calendar, weather, the house and the rest, and keeps it for 30 seconds, so TARS can start thinking the moment your words arrive. If you haven't talked to him in a few minutes it also wakes Claude back up. Anything he changes (lights, timers, calendar) clears that saved copy, so he never answers from stale info.
- **He starts talking at the first comma** (phone and watch): a long first sentence like "Your first chair flute in 7th grade, is Ava…" starts speaking at the comma instead of waiting for the period. Never for anything that sounds like him narrating.
- **"Checking." on lookups (watch).** Band, email and quest-board questions play a short "Checking." / "One moment." / "Pulling that up." right away instead of dead silence (the phone already did this).
- Response-speed panel: streamed vs. by-sentence voice shown separately, and the two unnamed band-lookup lines now have names.

## 2.29.0 / Worker 2.24.0 (Dec 14, 2026)
- **Finish quests by voice.** "Mark walk Wolfie done", "I finished the lesson plans": TARS marks it, and The Crawl completes it the normal way (XP, loot, streak, next repeat) as soon as it's open on screen, or the next time you open it. If two quests could match, he asks which.
- **Rip and Tear safety net** (in Home Assistant): if Rip and Tear is still going 10 minutes in, or the chaos stopped but your lights were never put back, Stand Down runs.

## 2.28.0 / Worker 2.23.0 (Dec 14, 2026)
- **Place reminders.** "Remind me to grab the music stands when I get to school", "when I leave school…", "when I get home…": they go off on your phone when you arrive or leave (from Home Assistant's location). Listed with your timers; "drop the stands reminder" removes one. Unused ones expire after three weeks.
- **Your quest board in the briefings.** The morning briefing mentions what's overdue or due today in The Crawl, and the evening wrap-up what's due tomorrow (skipping everyday habits like brushing teeth).
- **TARS tells you when something breaks.** Every 15 minutes he checks Google Calendar, Home Assistant, the band sheets and The Crawl. If one fails twice in a row you get a phone notification (7 AM–10 PM; overnight problems are reported at 7 if still down), and another when it's back.

## 2.27.0 / Worker 2.22.0 (Dec 14, 2026)
- **Change and delete calendar items from the watch.** "Move my spelling bee reminder to three", "push the dentist to Friday": done right away and read back. To delete, TARS asks which one first and deletes after you say yes.
- **Moving or deleting a reminder now moves or removes its alert** too (phone and watch). Before, a moved reminder still buzzed at the old time.
- **Less "Copy that."** It was written into his personality as his way of taking orders; now it's rare, and a "Copy that" tacked onto the end of an answer is dropped.

## Worker 2.21.0 (Dec 14, 2026)
- **No more slow first band question.** The first band question after a quiet spell took about 12 seconds while Google reloaded your band spreadsheets. From 6 AM to 10 PM, TARS now reads one cell of each band sheet every four minutes, so Google keeps them loaded. Nothing is stored; band data is still read fresh for every question.

## 2.26.0 / Worker 2.20.0 / Watch build 20 (Dec 14, 2026)
- **Misheard band questions.** The watch heard "first chair flute" as "first share flute", and TARS said he didn't have the roster. He now knows speech recognition mishears band words, looks up anything that could be about the band, and never claims he doesn't have the roster.
- **Watch: the speech recognizer expects your words** ("first chair", "pass-off", instrument names, blocks, "quest board", scene names), so mishearings like that are less likely.

## 2.25.0 / Worker 2.19.0 (Dec 14, 2026)
- **Faster band and quest answers.** After reading your band sheets or quest board, TARS sometimes searched the web to "double-check", which made some answers take 11+ seconds instead of about 1. He no longer searches after a lookup (the data is the answer), and his answer is now spoken sentence by sentence as he writes it instead of all at once at the end.
- The narration filter also catches "I need band data, so I'll pull it now."

## Watch build 19 (Dec 14, 2026)
- **Timer ring in the app.** While a timer runs, an amber ring around the edge of the TARS screen drains smoothly as time runs out (the pill stays too).
- **The tile's ring now moves.** The watch works the ring and the minutes out from its own clock, so they count down live instead of waiting for Wear OS to redraw the tile.

## 2.24.0 / Worker 2.18.0 (Dec 14, 2026)
- **No more thinking out loud.** TARS sometimes said his plan before answering ("That's the same question as before, so I'll check the band data again") or where an answer came from ("the status says…", "no search needed"). He's told not to, and any sentence like that is now dropped before it's spoken or shown.
- **The quest board shows all your quests.** The Crawl packs each quest into one field; TARS was only reading the quests he'd added himself. He now reads every quest, and adds new ones in exactly the format The Crawl uses.

## Watch build 18 (Dec 14, 2026)
- **TARS takes center stage while you talk.** Listening and thinking, the slabs grow big in the middle of the screen with your words under them; when his reply appears they shrink back to the top (now a little lower, where the round screen is wider). The flashing yellow LISTENING button is gone: the button is a quiet grey DONE while listening and STOP while thinking; TALK is the only amber button.
- **Lowering your wrist no longer cuts him off.** A dark screen used to cancel the answer; now he finishes and you hear it with your wrist down. If the screen goes dark while he's still listening, he goes with what he heard. And Google's white speech screen can no longer pop up on its own when you raise your wrist.
- **New TARS tile.** TARS's slabs with his amber strip, "TARS" along the top edge, a TALK pill and your next event. While a timer runs, the tile turns into a countdown: an amber ring that drains around the edge, minutes left, and when it ends.

## 2.23.0 / Worker 2.17.0 (Dec 14, 2026)
- **He reads your quest board.** "What's on my quest board today?", "Anything overdue?", "What's due this week?": TARS reads The Crawl fresh and answers: overdue, due today, no due day, the next 7 days. Phone and watch. He still can't finish, change or delete quests; that happens in The Crawl.

## 2.22.0 / Worker 2.16.0 (Dec 14, 2026)
- **Quests in The Crawl by voice.** "Add mow the lawn to my quests", "put grade the seventh grade tests on my to-do list for Thursday": TARS puts the quest straight onto your board in The Crawl, with a due day if you name one, a time estimate, and the stat it trains. Works on the phone and the watch (no watch update needed). Open copies of The Crawl show it right away. If it doesn't go in, he corrects himself.
- Setup, once: add The Crawl's service-account key to the uplink as the secret CRAWL_SA, then Settings › The Crawl › your Google email › LINK.
- He can't read, finish or delete quests; that stays in The Crawl.

## Watch build 17 (Dec 14, 2026)
- The curved status line along the top edge is gone: it ran together and got cut off on the round screen. The status is a plain line under the slabs again, as in build 14 (white while he's listening). The animated slabs, TALK states and cues are unchanged.

## 2.21.0 / Worker 2.15.0 / Watch build 16 (Dec 13, 2026)
- **He checks the lights.** After switching lights by voice, TARS reads them back from Home Assistant (about 3 seconds at most). If one didn't change, he corrects himself once he's done talking: "Correction: Desk Lamp didn't answer. The rest are off." Phone and watch. The panel's own buttons aren't slowed down by this.
- **Watch: sound and buzz cues.** Listening: two rising notes and a tick. Heard you: two falling notes and a click. Something failed (didn't catch that, no uplink, a light that didn't answer, no voice): two low notes and a double buzz. New setting "Sounds when listening, heard, or failed" (on); the buzzes always happen.
- **Watch: animated slabs.** The header slabs now show what he's doing: still with a slow amber breath when idle, stretching with your voice while listening, a ripple while thinking, swinging outer slabs while he talks. The status line bends along the top edge, and TALK turns into LISTENING (pulsing), WAIT (dimmed; a tap still stops him) and STOP.

## 2.20.0 / Worker 2.14.0 / Watch build 15 (Dec 13, 2026)
- **Response speed, measured.** The phone and the watch now time every spoken turn: how long until your words are recognised, until his first sentence is ready, and until his voice actually starts. The uplink times its own part too (gathering context, Claude's first words, lookups, doing actions). Each turn goes to the uplink, which keeps the last 100.
- Phone: **Settings › Response speed › SHOW TIMES** shows the typical and slow time for each step, per device. START OVER clears them. Typed questions aren't timed.
- Nothing about how TARS answers has changed yet: this is to find what to speed up.

## Watch build 14 (Dec 13, 2026)
- New setting **"Say a greeting when opened"** (off by default; long-press TALK → setup): he says the greeting out loud, then listens. Each greeting's voice is saved on the watch the first time, so after that it starts instantly. Tap TALK during the greeting to skip it and talk.

## 2.19.3 / Worker 2.13.2 (Dec 13, 2026)
- Band questions about a grade ("first chair trumpet in seventh grade") look at both of that grade's blocks; TARS had been narrowing it to one block on his own and finding nobody.

## 2.19.2 / Worker 2.13.1 / Watch build 13 (Dec 13, 2026)
- **Timer countdown.** Watch: an amber pill above TALK ("⏱ PASTA 4:32", "+1" if more are running); long-press it to cancel; it also shows timers set on the phone. Phone: a pill per timer above TALK with ✕ to cancel. Both flash TIME'S UP for a few seconds when one ends.
- Fixed: on the watch, when TARS said something before looking up band data ("I'll pull it now"), his actual answer was shown but not spoken. Anything after a lookup is now always spoken, and he's told not to announce lookups.

## 2.19.1 (Dec 13, 2026)
- Fixed: a band question on the phone ("first chair trumpet in 7th grade") failed with "Claude error 400", and every reply after it did too. The band data turn added an empty part to the conversation; it's now sent as one text part, and empty parts are dropped before anything goes to the uplink.

## 2.19.0 / Worker 2.13.0 / Watch build 12 (Dec 13, 2026)
- **TARS speaks first.** The uplink's cron now runs every minute:
  - **Time to leave:** for a timed calendar event with a place, a notification when it's time to go (drive time from where your phone is, OpenStreetMap + OSRM, padded 15%, plus 10 minutes to spare, adjustable).
  - **Email alerts:** new unread mail matching a Gmail search (default: school email from sccpss.com and shipping/delivery notices), checked every 10 minutes. Editable in Settings.
  - **Evening wrap-up** is on (8:30 PM, Sunday–Thursday): tomorrow's first event, weather, reminders, anything to prep.
  - **Welcome home:** a short note when your phone arrives home (not 11 PM–5 AM, at most every 3 hours).
  - **Greetings:** he opens with a random line ("What's on your mind, Mat?") on the phone and the watch.
- **Timers and reminders.** "Set a ten-minute timer" works on the phone and the watch; "how long's left?" and "cancel the pasta timer" too. Phone timers come as a notification on the dot (your watch shows it); watch timers ring on the watch (exact alarm, long buzz, alarm sound). Reminders at a clock time now also buzz you when due, on top of going on the calendar.
- **Memory that builds itself** on the watch too (the phone already did): TARS notes durable things you mention; "what do you know about me?" sums them up.
- **Routines by voice.** "Every weeknight at nine thirty, run Late Night Vinyl", "porch light on fifteen minutes before sunset", "when I get home, turn on the living room lamp". TARS reads the plan back, you say yes, and it's saved in Home Assistant as "TARS: <name>". "What routines do I have?", "delete the weeknight vinyl routine".
- **Location.** Your phone's Home Assistant app says whether you're home, at school (new School zone) or out; at school TARS keeps it short and leaves the house alone.
- **Conversation flow.** Watch: listens for 5 seconds after every answer (closes quietly if you say nothing). Phone: already did (Conversation mode). Both: **Interrupt by talking (beta, off by default)** in settings.
- **Raven Band data.** "Who's behind on pass-offs in 3rd block?", "Who's stalled?", "Any video pass-offs waiting?", "Who's first chair trumpet in 7th grade?", "When's the next concert?" Read-only from your Band Ninja and Raven Band Hub sheets, fresh each time, never stored. Needs Google reconnected with Sheets access (see SETUP.md).

## Worker 2.12.0 / Watch build 11 (Dec 13, 2026)
- **Rip and Tear from the watch with the Movie Room TV off plays the song on the watch**, and Stand Down runs by itself when the song ends (before, the lights flashed red until someone stopped them). Works from the Scenes tile and from asking TARS. Stand Down from the tile or TARS stops the song early; so does the "Stand Down" button on its notification.
- Worker: `/home {scene, song: true}` returns `local: {url, name, standDown}` when the TV is off; `/ask` from `device: "watch"` puts the same on the scene action (`song`), and marks Stand Down actions `standDown: true`.

## 2.18.0 / Worker 2.11.0 / Watch build 9 (Dec 13, 2026)
- **One TARS across phone and watch.** Humor, honesty and discretion live on the uplink (`/persona`): change them on the phone (or ask TARS to) and the watch uses them too. Recent turns from both go to a shared log (`/convo`, last 30, 15-minute window): ask on the watch, follow up on the phone (watch turns show in the phone log marked ⌚), or the other way round.
- **Streaming answers on the watch** (`/ask` with `stream: true`, NDJSON): each sentence's voice starts as soon as he's written it (first sentence about 1.3 s vs 2.2 s for the whole answer). Calendar read-backs and errors come in the `done` line's `tail`.
- **Watch:** listens right away when opened from the app list or the Home double-press (setting "Listen when opened"); listens again when he ends on a question ("Listen again after a question"); new **TARS Scenes** tile (Showtime, Intermission, Stand Down, Rip and Tear; a routine's song goes to the Movie Room TV); shows "Update available: build N" when GitHub has a newer build.
- **Worker:** `/home` with `{ scene, song: true }` also casts a routine's song (or stops it for Stand Down).

## Watch app (build 5) / Worker 2.10.1 (Dec 13, 2026)
- Watch: listens in the app (button turns red, words show as you talk) instead of opening Google's white listening screen; falls back to it only if the in-app listener fails.
- Watch: his voice streams (GET `/tts?text=…`), so he starts talking about as soon as the audio begins instead of after the whole clip downloads. Warns when media volume is at zero.
- Watch: every build is now signed with the same key (`watch/app/debug.keystore`), so updates install over the old app.
- Worker: `/tts` also answers GET (`text` and optional `voice` in the URL; access code in the header as usual).

## Watch app 1.0 (Dec 13, 2026)
- New: **TARS for Galaxy Watch** (`watch/`). Tap TALK, the TARS tile, or a TARS watch-face complication, speak, and he answers on screen and in his voice through `/ask` and `/tts`. GitHub builds the APK on every change (`watch-latest` release). Install steps in `watch/README.md`.

## Worker 2.10.0 (Dec 13, 2026)
- **`POST /ask`: TARS on the uplink**, for the Galaxy Watch app (and anything else that can't run the page). Send `{ text, history, persona }`; get back `{ text, joke, actions }`. The worker builds the status (weather, calendar under weekday headings, date key, memory, lights) and runs Claude with web search, then does the tags itself: lights, scenes (a routine's song goes to the Movie Room TV if it's on), undo, calendar adds and reminders (read back in the reply), remember/forget, and Gmail lookups (read-only; no actions while answering from email). The House Lights code can't use it.
- `/tts` uses TARS's voice when no voice is sent (`TARS_VOICE` overrides).

## Worker 2.9.10 (Dec 7, 2026)
- **Fixed: the briefing put events on the wrong days.** The calendar reached the briefing as bare dates ("2026-12-12") and the writing model worked out weekdays itself, often wrongly (the Wednesday concert became "Friday"; a Saturday birthday became "today"). Events now come grouped under headings with the weekday already worked out ("Today, Monday, December 7", "Wednesday, December 9"), plus a date key so saved notes like "Dustin's birthday is December 12th" land on the right weekday.

## 2.17.9 (Dec 5, 2026)
- **House Lights opens straight to the controls** (Mat asked). Once a House Lights device has its uplink URL and code, the TAP TO START screen is skipped and the lights load right away. First-time setup still shows it. Full TARS keeps TAP TO POWER ON, which it needs to unlock audio.

## Worker 2.9.9 (Dec 5, 2026)
- **Lights fade on and off when TARS or the panel switches them** (Mat asked). The default fade is now 2 s (was 1.5). Bulbs that can fade (Kasa) and are off, when given a set brightness, now come on at 1% with no fade and then fade up, so they don't flash at their old brightness first. Govee and Tuya lights still switch instantly (they can't fade).

## 2.17.8 / worker 2.9.8 (Dec 5, 2026)
- **"I didn't actually search for this"** after Mat asked for news. The prompt told him to say "Checking." before searching; with low effort he sometimes said it, then answered (or apologized) without calling the tool. The prompt now says: call web_search first, before any words, answer only from what it returns, never claim a search that didn't happen.
- If Anthropic refuses the search tool, the worker now logs why ("search") and tells TARS in that reply that search is down, instead of leaving him with a prompt that says he can search.
- New log entries: "search-skipped" (he talked about checking/searching but ran none), "search-paused" (API paused the turn before an answer; the page also says to ask again).

## 2.17.7 (Dec 5, 2026)
- **"TARS online" still silent in the car on 2.17.6** (call ended, Android Auto). It now plays as a plain media file, the same way TEST SOUND's first beep does (that beep always came through), on a player unlocked in the power-on tap. The power-on tap still starts and immediately stops his usual voice player, but no longer leaves it running into the boot line. This one line skips the robot filter.

## 2.17.6 (Dec 5, 2026)
- **"TARS online" was silent in the car (Android Auto)** while answers played fine. 2.17.5 skipped starting the media player in the power-on tap when the audio engine was still starting, so the car's Bluetooth link only woke when the line began and the line was lost. The tap now waits a few milliseconds for the engine, makes the stream and starts the player right then, and the boot line waits until the player has been running about 1.5 s.
- Note: during a Claude voice call, Android Auto treats the car as on a phone call and mutes other apps, including TARS.

## 2.17.5 (Dec 5, 2026)
- **No voice on some launches, second try:** the 2.16.2 watchdog couldn't catch it (a silent stream still "plays", so the player's clock moves). Likely cause: the media stream was made while the audio engine was still starting up on a fresh launch, and Chrome on Android can leave such a stream silent all session (a refresh worked because the engine was already running). Now TARS talks straight to the speaker until the engine is running, then makes the stream. Not confirmed on the phone yet; if it still happens, turn off "voice through the media player" in settings (sure fix, loses the car-audio routing).

## 2.17.4 (Dec 4, 2026)
- The one-word reply is now the routine's own name: "Rip and tear." (Mat's pick).

## 2.17.3 (Dec 4, 2026)
- Routines with a song (Rip and Tear): TARS says one word ("Engaged.") whatever the model wrote, drops the rest of the reply, and ends the conversation so he stops listening and talking over the music. Prompt asks for the scene tag first and one word.

## v2.17.2 — 2026-12-04
- **Outlets stay on in group commands.** Just saying "Basement Default" made TARS send one tag turning off a long list of lights *and* the PC/mixing board and DAW outlets, alongside the scene. Now any outlet in a multi-light tag is dropped (logged as "Left alone") whatever the model sends; an outlet is only switched when it's the only thing named.
- Prompt: TARS can't create or edit scenes, so "create / make / set / start <scene>" means run it, with the scene tag alone, and no extra light tag unless Mat asks for one.

## worker v2.9.7 — 2026-12-03
- **Cloudflare KV limit warning fixed.** Every light refresh (every 8 s per open panel) listed the routine songs with a KV *list*, and the free plan allows 1,000 lists a day, so one open panel used the whole day's allowance in about 2¼ hours. The song list is now kept as one index key plus a 10-minute in-memory copy (a list only runs if the index is missing; uploads and deletes rewrite it). The "changed by hand" time is reused for 20 s per worker instance, and repeated writes from one slider drag are merged (at most one write per 10 s).

## v2.17.1 — 2026-12-03 (worker v2.9.6)
- **Scene pills light up right away.** Tapping a scene (or asking for one) now highlights its pill straight away and keeps it lit until Home Assistant confirms it (up to 20 s). Before, the first reports after a tap still named the old scene, because the Showtime/Intermission helpers finish a few seconds later, so the pill fell back to the old one and only caught up on a later poll (up to a minute while the panel was dimmed).
- Worker: `script.monstrum_scene` (the basement Monstrum light show, run by the music automation) is hidden from the scene buttons and never counts as the active scene.

## v2.17.0 — 2026-12-03 (worker v2.9.5)
- Projector text while a routine song plays on the Movie Room TV: the routine's name by default (was the file name), your own words in Settings → Routine sounds, or none. The "LIVE" badge is gone (the song is sent as a normal track with a progress bar).

## worker v2.9.4 — 2026-12-03
- Choosing another scene stops a routine song that's playing on the Movie Room TV (only TARS's own songs, never a movie). In Home Assistant, any scene now ends Rip and Tear (chaos off, Godzilla's effect off, Stand Down snapshot cleared).
- Helper scripts (`…_smooth`, `…_chaos`, `end_…`) are hidden from the scene buttons.

## v2.16.2 — 2026-12-03
- **No voice on some launches (Android):** his voice runs through a media player (for car audio), and on some launches the player "played" without sound until a refresh. The player now starts inside the power-on tap, and if its clock isn't moving shortly after he starts talking, his voice switches straight to the speaker for the rest of that session. Each switch is logged ("media route silent…") so the cause can be traced.

## worker v2.9.3 — 2026-12-03
- The Lower Movie Screen Lights have no white LEDs and went dark in white mode. A white (kelvin) request from TARS or the panel now goes to them as the matching RGB color (`RGB_ONLY_LIGHTS` to change the list).

## worker v2.9.2 — 2026-12-03
- A scene with a helper script named `script.<scene>_smooth` in Home Assistant runs that script instead (Intermission uses it to fade Kasa bulbs up from off without a flash). The helpers aren't shown as buttons.

## v2.16.1 — 2026-12-03
- Scene buttons: Intermission now sits between It's Showtime and Movie Over (panel and House Lights).

## worker v2.9.1 — 2026-12-03
- Fixed: routine songs are cast to `media_player.movie_room_tv`, the 4K Streamer's real entity ID in Home Assistant (it was looking for `media_player.4k_streamer`, so songs always fell back to the phone).

## v2.16.0 — 2026-12-03 (worker v2.9)
- **Routine songs on the movie room speakers.** When the 4K Streamer is on, Rip and Tear's song is cast to it and comes out of the surround system over HDMI (the receiver must be on). When the streamer is off, it plays on the device that started the routine, as before. Setting: "Play routine songs on the movie room speakers when the 4K Streamer is on" (on by default).
- The streamer fetches the song from a signed link (`/media/cast`, good for 3 hours, no access code in it).
- Stand Down, from any device, stops the song on the streamer only if it's one of TARS's links, so it never stops a movie. When the song is cast, the lights go back after the song's length plus 4 seconds.
- The settings PLAY test button always plays on this device.

## v2.15.2 — 2026-12-03
- **Fixed: with the wake word on, the TALK button stopped working on Android.** Android won't open a second mic session until the first has fully closed, and the wake listener was still holding the mic when TALK tried to open its own. TALK now waits for it to let go (it shows LISTEN right away), and the wake listener waits too.
- The wake listener now starts 2 seconds after TARS stops talking, once his voice playback has released the audio, so it isn't starting while the phone is still in playback mode.

## v2.15.1 — 2026-12-03
- Wake word troubleshooting: under the "Wake word" setting, a status line now shows whether it's listening, waiting (and why), how many times it has started, the last thing it heard, and any error. Errors (never what it heard) also go to the problem log.
- If the phone refuses to open the mic without a tap, the setting no longer turns itself off; the status line says so instead.

## v2.15.0 — 2026-12-03 (worker v2.8)
- **Active scene highlighted:** the scene or routine that ran last gets a bright outline and "· ON" until someone changes a light by hand through TARS, the panel or undo (or after 12 hours). Changes made from Google Home or the wall aren't seen, so the highlight can stay on after those.
- **COMPACT button:** folds every room except your featured one down to a single line (name, how many are on, power button). Tap a room's name to open it. EXPAND opens them all again. Each device remembers its choice.
- **Offline bulbs** now say "WALL SWITCH OFF?" instead of "OFFLINE", since that's the usual reason. Voice commands say so too.
- **Simpler House Lights:** Emily's version no longer shows the Outlets card or Rip and Tear (STAND DOWN still appears if you've run it). Voice commands there can't reach them either.

## v2.14.0 — 2026-12-03
- **House Lights voice commands:** a SPEAK button at the top of House Lights. Tap it and say things like "turn off the movie room", "couch lights blue", "dim the ceiling to 30", "make the floor lamp warm", "it's showtime" or "undo". It answers on screen and out loud in the phone's own voice. No TARS and no API cost; it runs on the phone.
- It won't switch the computer or audio outlets by voice (those still need a tap on screen), and it says so if a bulb is offline or it didn't catch which light you meant.
- Google Cloud: the Gmail API is now enabled for TARS's project. Gmail still needs your one-time reconnect (SETUP.md).

## v2.13.1 — 2026-12-03
- TARS now recognizes his name when your phone hears it as **Taurus**, **cars** or **Charles** (on top of tires, stars, tours…), including after "hey" for the wake word. "Cars" and "Charles" only count when you're clearly talking to him ("Charles, turn on the lights"), so "Cars are expensive" or "Charles is coming over" stay as they are.

## v2.13.0 — 2026-12-03 (worker v2.7)
- **Gmail, read-only:** TARS can search your personal Gmail and read a message when you ask ("Did my Amazon order ship?", "What did the dentist's office email me?"). He answers in a sentence or two and doesn't read codes, passwords or links aloud.
- He can't send, delete or change anything in your email.
- **Email can't make him act:** while he's answering from email, the app ignores anything that would change lights, the calendar, memory or settings, so a sketchy email can't steer him.
- Needs a one-time reconnect of Google with Gmail allowed (see SETUP.md). Until then, nothing changes.

## v2.12.1 — 2026-12-03 (worker v2.6)
- **Memory saves no longer get lost.** Cloudflare's storage only takes about one write per second to TARS's memory, so when he saved several things from one reply, the extras could fail. Saves now wait their turn (a little over a second apart), a refused save is retried twice, and the uplink itself waits and retries if it's told it's going too fast.

## v2.12.0 — 2026-12-03
- **Conversation mode** (on by default): tap once and keep talking. After TARS answers, he listens again on his own. The conversation ends when you stay quiet, say something like "that's all" or "thanks", tap HUSH while he's talking, or type.
- **Wake word** (off by default; turn it on in Settings): say "Hey TARS" and he starts listening, or say it all in one breath ("Hey TARS, turn on the deck lights"). It only works while his page is open and the screen is on, and it pauses while he's listening or talking. The mic button glows softly while he's waiting for it.

## v2.11.0 — 2026-12-03
- **Humor cue light:** a round amber lamp on TARS's right center slab, stamped "CUE", like the one he offers Cooper in the film. It lights up when he's joking and goes out about a second after he finishes talking. In panel mode a small dot next to "TARS" under the mic lights up instead.
- TARS decides when he's joking. He marks only actual jokes, and at humor 0 the light never comes on.

## v2.10.1 — 2026-12-03
- TARS now always says the event or reminder out loud once Google has it ("Dentist, Thursday at 3 PM. It's on the calendar." / "Reminder set. Call Mom, tomorrow at 6:30 PM."). Before, he only confirmed if his reply happened to include a sentence, and he said it before the add had actually gone through.

## v2.10.0 — 2026-12-03
- **Calendar adds happen right away:** when you ask TARS to add an event or set a reminder, he adds it straight away and confirms out loud. No more ADD/CANCEL card to tap.
- The log keeps a small receipt for each one, with an **UNDO** button that takes it back off the calendar. Open the log by tapping TARS's left screen.
- If Google refuses it, TARS says so, the log opens on the error, and **TRY AGAIN** retries.
- Moving or deleting an event still asks for a tap on screen.

## v2.9.1 — 2026-12-03 (worker v2.5)
- **Fades:** lights that can fade (the six Kasa lamps) now glide on, off and between levels over 1.5 seconds when TARS, the panel or House Lights changes them, including scenes and undo. Tuya and Govee lights can't fade, so they still switch instantly. Dragging a tile uses a quick 0.4-second fade so the lamp keeps up with your finger.

## v2.9.0 — 2026-12-03
- **Car audio and Bluetooth:** TARS's voice now plays through the phone's media player, the same way YouTube does, so it should follow Android Auto and Bluetooth speakers instead of staying on the speaker that was active when he powered on. The player only runs while he's thinking or talking, so it doesn't hold up your music the rest of the time.
- If a speaker or the car connects or drops while TARS is open, his audio re-attaches to the new output.
- **TEST SOUND** in settings plays two beeps: a plain one, then one through TARS's voice path. If you hear only the first, his voice path is what's failing on that output.
- New setting: "Play his voice through the phone's media player" (on by default). Turn it off to go back to the old direct output.

## v2.8.0 — 2026-12-03
- **TARS's stance:** all four slabs now hang from one top line, and the outer two splay out a little at the feet like the film model standing, instead of floating at odd heights.
- **Metal finish:** brushed steel with a bright curved highlight, fine grain, soft cloudy reflections and a diagonal sheen, cut into blocks by seams, with ribbed bands near the head and foot and a tile grid on the outer slabs.
- **Two blank screens** low on the center slabs (dark glass, nothing shown), like the reference.

## v2.7.1 — 2026-12-03
- Light panel and House Lights: scene buttons in a set order: It's Showtime, Movie Over, Basement Default, Late Night Vinyl, Rip and Tear. New scenes go after them, A to Z.

## v2.7.0 — 2026-12-03 (worker v2.4)
- **House Lights:** a lights-only version of the panel for Emily's phone and the movie room tablet. It has its own name and light-bulb icon on the Home screen, opens straight to the lights, and has no TARS, mic, calendar, memory or voice. Scenes, routines with their songs, Stand Down, undo and the outlet protections all work the same.
- It uses its own code (LIGHTS_CODE on the uplink), which only reaches the lights. Change it in Cloudflare any time to cut those devices off without touching yours.
- Set up a device: open artificialfear.github.io/tars/?panel=1&lights=1, tap to start, enter the uplink URL and the House Lights code, then Add to Home screen.

## v2.6.1 — 2026-12-02
- Light panel: wider tiles in the smaller room cards (three across instead of four), so names like "Batman Bookshelf" aren't cut short.

## v2.6.0 — 2026-12-02 (worker v2.3)
- **New light panel look**, more compact and easier to read across the room:
  - Each light is one tile. Tap it to switch it on or off; drag sideways across it to dim (the fill is the brightness, tinted with the color the light is showing now). Arrow keys dim too.
  - Colors and warm/cool white open from the palette button on a tile, one light at a time, instead of showing every swatch for every light.
  - One power button per room (turns the room off if anything's on, on if everything's off). Outlets still stay out of it.
  - Your room stays on top and full width; the other rooms sit in two tighter columns.
  - Scene and routine buttons are bigger and warmer, with an icon each, so they stand out.
  - STAND DOWN only appears (top right, in red) while a routine's song is playing or there are lights waiting to be put back.
  - On the tablet the TARS figure is replaced by the mic button and his status, so the lights get the room; the black hole sits behind the mic. In portrait and on phones the mic is pinned to the bottom. The type box is hidden in panel mode.
- Lights in a room's card drop the room from their name ("Movie Room Ceiling" shows as "Ceiling").
- TARS's own helper scenes (the undo snapshot and the Rip and Tear restore) no longer show up as scenes for him or on the panel.

## v2.5.1 — 2026-12-02
- **Record cue:** "TARS, I'm putting on a record" (or "spin one up", "record time", "vinyl night") runs the Late Night Vinyl scene in the basement, and TARS keeps it to a couple of words.

## v2.5.0 — 2026-12-02
- **Undo:** "TARS, undo that" (or "change it back") puts the lights back the way they were before his last light change, color and brightness included. The light panel has an ↶ UNDO button too. One step back; scenes and routines use Stand Down instead.

## v2.4.0 — 2026-12-02 (worker v2.2)
- **Routines with music:** say "Rip and Tear" and every light in the Basement, Movie Room and Studio goes red at full brightness while your song plays on the device you asked from (phone or the panel tablet). Say "stand down", tap STAND DOWN, or let the song finish, and the lights go back to how they were. The music ducks while TARS listens or talks.
- Routines are Home Assistant scripts; any script shows up in TARS and on the panel (♪ marks one with a song). Add or replace a routine's song in Settings → ROUTINE SOUNDS (kept privately on your uplink, up to 20 MB).

## v2.3.2 — 2026-12-02
- Light panel on a phone: no TARS figure, one column that fits the screen (no zooming out). Tablets keep TARS beside the controls.

## v2.3.1 — 2026-12-02
- 💡 button at the top switches the light panel on and off on any device; Settings has an OPEN LIGHT PANEL button too.

## v2.3.0 — 2026-12-02
- **Panel mode** for a wall tablet (made for the Galaxy tablet in the movie room): TARS on one side, the house on the other. Big scene buttons, a card per room (your room first and full width) with on/off switches, brightness sliders, colors and warm/cool white, and ALL ON / ALL OFF per room. Outlets sit in their own card and stay out of ALL ON / ALL OFF; computer and audio outlets need a second tap to turn off. The screen stays on, dims to a clock after a few idle minutes, and a tap wakes it. Turn it on in Settings ("Panel mode on this device") or open the app with ?panel=1.

## v2.2.0 — 2026-12-02 (worker v2.2)
- **Lights:** TARS can switch your lights through Home Assistant: one light, a whole room, or everything; brightness, colors, and warm or cool white where a light supports it. "What's on?" works too. Light changes happen right away, no confirm card. New lights added in Home Assistant show up automatically.
- **Scenes:** scenes built in Home Assistant (like "It's Showtime") run when you say their name.
- Equipment outlets (computer, mixing board, arcade) are never switched as part of a room or "all the lights"; a light that's offline because its wall switch is off is handled through the switch.

## v2.0.3 — 2026-12-02
- Smaller print in the left (log) panel so about twice as many lines fit; it shows the last 12 messages. Tap the panel for the full-size log.

## v2.0.2 — 2026-12-02
- Notifications show a TARS silhouette (four slabs, walking pose) in the status bar instead of a white square. Android draws that small icon as a single-color cutout, so it needs a transparent background.

## v2.0.1 — 2026-12-02
- No Fish Audio low-credit warning while the worker uses a "-free" Fish model (it doesn't use credit); Settings → Credits says so instead.

## v2.0.0 — 2026-12-02 (worker v2.0)
- **Memory:** say "remember that…" and TARS keeps it across conversations and devices; "forget…" removes it. See and delete notes in Settings → Memory.
- **Morning briefing:** a phone notification at 6:15 on weekdays with the weather, your day, and anything coming up; tap it to hear it. "Brief me" works any time. Optional evening preview of tomorrow. Turn notifications on in Settings → Notifications.
- **Calendar changes:** "move my dentist to four", "cancel Thursday's rehearsal", and "put dinner at Mom's on the family calendar", each with a confirm card.
- **Streaming voice:** each reply is spoken as one continuous take, so no more changes in tone between sentences, and it starts sooner. Falls back to the old way automatically if streaming fails.
- **Credit warnings:** TARS tracks what he spends and checks your Fish Audio balance; low or expiring credit shows up at power-on and as a notification. Settings → Credits shows this month's usage.
- **Problem log:** failures are recorded on the uplink so they can be diagnosed later from anywhere (Settings → SHOW PROBLEM LOG).
- **Auto-deploy:** the uplink now deploys from GitHub automatically.

## v1.13.0 — 2026-12-02 (worker v1.9)
- Steadier voice: the worker asks Fish Audio for a less varied delivery (temperature 0.45, top_p 0.6) and loudness-normalized clips.
- Every clip is levelled to the same loudness on the phone before it plays.
- Fewer voice "takes" per answer: the first sentence still plays right away, then the rest is grouped into longer clips (about 200 characters each).
- TARS's saved lines (boot line, fillers, confirmations) are re-recorded automatically whenever the voice, voice model or voice settings change, so they match his live voice.

## v1.12.1 — 2026-12-02
- TARS now looks two weeks ahead on the calendar (was eight days), so "next weekend" questions work. Family calendar is live (GCAL_EXTRA set on the worker).

## v1.12.0 — 2026-12-02 (worker v1.8)
- TARS reads the Family Google calendar alongside Mat's own. Family events are tagged [Family] so TARS can say whose they are.
- Worker: new optional text variable GCAL_EXTRA ("Family=<calendar id>", comma-separated for more), read through the existing Google sign-in.

## v1.11.1 — 2026-12-02
- Found the real cause of "Working on it" with no answer: TARS's model (Haiku 5.5) does hidden thinking that counts against the reply length limit, so answers that needed a web search ran out of room right after "Checking." The app now asks for twice the room (the current worker allows up to 800 tokens).
- Worker v1.7 (needs a redeploy): turns hidden thinking off and allows 1,024–1,500 tokens, so the full limit goes to the spoken answer. It automatically falls back if the model refuses those settings.

## v1.11.0 — 2026-12-02
- If TARS's voice service (Fish Audio) fails, the Mission Log now says why in plain words, once (for example, out of credits), and TARS reads the answer with the phone's built-in voice instead of going silent after "Working on it."
- Voice requests give up after 20 seconds, and replies give up after 45 seconds of silence from the uplink, with a message in the log, instead of hanging forever.
- Your phone hears "TARS" as "tires," "tars" or "stars." Those get corrected when you're clearly addressing him ("Hey tires…", "…thanks, tires"), and TARS is told to expect the mix-up. "New tires for my car" is left alone.

## v1.10.1 — 2026-12-02
- TARS is a lighter metallic grey in the dark theme, with a faint brushed-metal sheen.

## v1.10.0 — 2026-12-02
- Walking pose: TARS's outer slabs now sit behind the two flat center slabs. The left one is stepped up; the right one swings its foot out.

## v1.9.2 — 2026-12-02
- Fixed answers getting lost on phones. Phones stop listening on their own when you pause, so the "tap again to stop" tap was landing after the question was already sent and cancelled the answer. Taps in the first few seconds after listening ends are now ignored while TARS is working on a reply.
- After a "Stand by" filler line, the panel now stays on THINK until the real answer arrives, instead of dropping back to STANDBY.

## v1.9.1 — 2026-12-02
- Orange sideways "TARS" lettering with braille dots (T-A-R-S) on the panel below the Mission Log.

## v1.9.0 — 2026-12-02
- Tap the right (Settings) panel to open full-screen settings with big bars and − / + buttons. TARS confirms the new value out loud (once, after you stop tapping). Close with CLOSE, Escape, or a tap outside.
- The small settings bars are now display-only gauges, so a tap anywhere on the panel opens the big view.

## v1.8.1 — 2026-12-01
- Phones: TARS is sized to fit the screen, and the talk button now sits next to the type box in one row pinned to the bottom, so you never have to scroll to talk.

## v1.8.0 — 2026-12-01
- TARS is taller (four slab body) and the two LCDs now sit inside his two center panels: Mission Log on the left, Settings on the right.
- The left panel shows the latest lines; tap it to open the full Mission Log (it also opens automatically when there's an Add/Cancel card to confirm). Escape or CLOSE to dismiss.
- Status (STANDBY/LISTEN/THINK/SPEAK) sits in the log panel header; the voice waveform sits under the settings bars.
- Fixed a double space that could appear when web-search answers were joined.

## v1.7.0 — 2026-12-01
- TARS's face now has two green LCD panels: Mission Log on the left, Settings on the right (drag the LED bars to adjust). The status screen with the voice waveform sits below them.
- New pixel-terminal font (VT323, bundled). On phones the panels stack vertically.

## v1.6.1 — 2026-12-01
- Works with both the old and the new uplink, so TARS keeps talking until the new uplink is deployed. Caching turns on automatically once it is.

## v1.6.0 — 2026-12-01
- Cheaper conversations: TARS's fixed instructions and earlier messages are now reused (prompt caching), and weather/calendar are only re-sent when they change.

## v1.5.0 — 2026-12-01
- TARS can add events and reminders to your Google Calendar. He shows an Add/Cancel card first, so nothing lands without your OK. Reminders buzz your phone at the time.
- One-time Google sign-in setup: see SETUP.md.

## v1.4.0 — 2026-12-01
- Animated black hole behind TARS: a starfield, a swirling accretion disk, and light bent over the top of the shadow. Drawn live in code (original artwork, no image files).
- Toggle in Settings. Shown in dark theme only. Pauses when the app is in the background, and holds still if your device asks for reduced motion.

## v1.3.0 — 2026-12-01
- TARS can search the web for news, scores, hours, prices, and anything happening today (up to 2 searches per question). The screen shows SEARCHING while he looks, and the log marks answers that used search.
- Search can be switched off in Settings.

## v1.2.0 — 2026-12-01
- TARS knows the weather: current conditions, the next 12 hours, and a 4-day forecast. Savannah by default, or your phone's location (Settings).
- TARS can read your Google Calendar for the next 8 days (after you link it; see SETUP.md).
- The uplink test now shows whether the calendar is linked.

## v1.1.0 — 2026-12-01
- TARS can be installed as an app (Android: Chrome menu > Install app / Add to Home screen). Has its own icon and opens full screen.

## v1.0.2 — 2026-12-01
- Holding Space to talk no longer scrolls the page.

## v1.0.1 — 2026-12-01
- Removed the echo from the robot speaker filter. It now only shapes the tone (thinner, boxier) with no delay or ring.

## v1.0.0 — 2026-12-01
- First version: talk to TARS by voice (push-to-talk or hold Space) or by typing.
- TARS answers in the Fish Audio voice, sentence by sentence as the reply arrives.
- Humor, honesty and discretion dials, adjustable by slider or by voice ("set humor to sixty").
- Optional robot speaker filter.
- Instant voice library for fixed lines, stored in your browser.
- Dark/light theme, works on phone and desktop.
