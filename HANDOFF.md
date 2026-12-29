# TARS — handoff notes

Voice assistant with a TARS (Interstellar)-style personality. A static page on GitHub Pages plus a Cloudflare Worker that holds the keys.

## Example names (12/29/2026): uplink 2.47.1 · phone 2.50.4
- The example student is now Mira Stone (misheard as "Myra"), checked against the Band Ninja roster. Check any new example name the same way.
- The report card's Band questions use the new name, so rerun it before comparing scores.


## TARS Home, the tile app (12/25/2026): car/home, NOT in Mat's hands yet
- Mat doesn't like the list in the media app and the player popping up. He chose the Google Play route: a separate IOT app on a private internal test track.
  He opens the developer account himself (US$25, ID check). Package com.artificialfear.tars.home: permanent once uploaded.
- 12/25: installed from the internal test and running in his car: 5 small tiles across, all six fit, and the garage opens and closes from them. Labels were cut off past
  about 17 characters, so the tile wording lives in Say (doorTile, weatherTile, eventTile; TILE = 16). Each update needs a new release in Play Console, uploaded by him.
- 12/25, second build: colored tile pictures (car/art/make.py draws them; numbers added in Pictures.kt), a Talk tile (same Listen as the media app), and his voice up
  12 dB with a limiter (Louder.kt, Speaker.GAIN). Not heard in the car yet. The head unit's own guidance volume matters too: his voice plays as guidance.
- 12/25: account open, upload key in the repo secrets (Mat has the file), first signed bundle is build 21 on release home-latest. He's uploading it to Internal testing.
- Unexplained: run 51802533532 failed once in the MEDIA app's garageUnknownPlaceAsksFirstAndClosingNever (door closed, but the player sat idle and never said so).
  Then 8 full repeats passed. If Mat ever hears "Closing" and no ending, look at CarService.follow() and the player's state first.
- Play needs targetSdk 36 for new apps, so car/ moved to AGP 8.9.1, Gradle 8.11.1, Kotlin 2.0.21, compileSdk 36. The media app still targets 34.
- Tile titles must never change: Android Auto counts a grid with new titles as a step and closes the app after five. Live text is the second line.
- Opening is two taps everywhere (tile, then Open), closing is one. setItemSize SMALL needs Car API 8.
- NOT tested: a real car. Since Android 15 an app off the phone's screen can be refused audio focus (Focus insist = true: speaks anyway, and presses pause/play around
  briefings). Talk isn't in this app; the car's own mic (CarAudioRecord) is an option later.

## Car screen, second version (12/24/2026): uplink 2.47.0 · car build after 4 (Mat must install it)
- Mat tested the first version in his car 12/24: tiles, briefing and Talk all work; "Hey Google" doesn't (his phone's problem, he's not worried).
- GET /car (worker.js carTiles): {weather, next, door, away, briefing}, no Claude. away = person.mat not "home" and over NEAR_KM (1) from zone.home; null when
  unknown. The app treats null like away for opening. Home Assistant's location can lag while driving, so "Open anyway" may show in the driveway.
- Garage in Engine.garage(): reads the door again, refuses if already there / away / moving / a command went out under stallMs (20 s) ago, sends once,
  then a second playlist item says how it ended. Clips are replayed as bytes, so Say it again and the system bringing an item back can't move the door.
  "Open the garage" by Talk goes through /ask as on the watch, with no away check.
- Focus.kt replaces ExoPlayer's focus handling (it always takes the speakers for good). NOT tested in his car: music resuming, tiles per row, amber accent.
- Same day, after his photos of build 8: grid tiles were 4 across with cut-off labels and the second row off the screen (Android Auto picks the size),
  so Now is a list, and the tabs have no icons so all six rows should fit. The Garage tab works on his real door (he closed it from the car).
- Garage and music: Android Auto opens the player for any tapped playable row, so that can't be avoided there. The garage clips are "quiet" (Focus: MAY_DUCK
  only while a line plays). A custom browse action on the state row moves the door through `aside`, a second player outside the session. Google documents
  those for Android Automotive only; prefs.rowButtons (shown in setup) is the limit Android Auto reports. If it's 0 in Mat's car, drop the buttons.
  Never move the door from onGetChildren (a "page" that acts when opened): a prefetch or refresh could open it.
- Not built: School and Home tabs, Tell me more, Mark done.

## Android Auto app (12/22/2026): uplink 2.46.0 · car app first version (Mat must install it) · phone unchanged
- Mat chose a media-app TARS for Android Auto: Now tab, Replay, voice requests, plus a test Talk button. Code in car/ (Kotlin, Media3 1.4.1), built and
  emulator-tested by .github/workflows/car.yml, published on release car-latest. Details and install steps: car/README.md.
- Device name is "car": askSystem() gives it the watch's prompt, but alarms and songs treat it as not-the-watch (a "watch" timer is never pushed).
- NOT tested in a real car or on Mat's phone. Open: does Talk work in the car (GET /logs, kind "car": which way it listened and how it ended);
  how Google hears "on TARS"; does the listening screen open with the phone locked. If Talk fails, drop it and keep the voice requests.
- Not built (second version, after it works in his car): School and Home tabs, Tell me more, Mark done. Skip does nothing: one item plays at a time.
- The phone's own log shows turns from the watch but not from the car (index.html imports device "watch" only).

## Garage stall (12/21/2026): uplink 2.45.3 · phone 2.50.3 · watch build after 56 (Mat must install it)
- 6:50 PM: the watch's open reached HA and MyQ took it, but the door only read open 21 s later (6 good opens: 11 to 14 s) and Mat had used the
  wall button. Also likely 12/19 22:37 UTC. The MyQ integration (bvdcode) shows "opening" for up to 60 s once the cloud accepts, moved or not.
- home.js realDoor(): cover "opening" + the device's garage_door binary_sensor "off" for 18 s → state "closed", stalled: true. GarageActivity:
  STALL_MS message + unlock, watches on to 75 s in case it's late, keeps the screen on. No automatic resend (a second command could stop a
  door just opened from the wall). Panel: doorStuck. MyQ losing commands isn't fixable here.

## Continuity (12/21/2026): uplink 2.45.2 · phone 2.50.2 · no watch install
Mat asked how to make TARS feel like a real assistant at no extra cost; chose the nightly log, answerable briefings and loose ends.
- worker/lib/diary.js: KV "diary" {last, days:[{day,lines}], loose:[{id,at,day,text,after,raised}]}. Cron 4:07 AM (retries 4:22/4:37/4:52, flag
  "sent:diary") → nightLog() → one forced-tool Haiku call per finished day (4 AM to 4 AM, at most 3 to catch up). Kept 7 days (5 shown), loose ends 14.
  namesStudent() (notes.js) drops any line naming a student; Ember's first names are exempt. GET/POST /diary {clear|drop|run}.
- brain.js: DIARY_RULE, diaryText, looseText, earlierText, pickLoose, touches, openBrief. "Asked already" is read from the conversation, not stored
  per question (no extra KV write); the nightly run marks `raised`. pastText() in worker.js builds it for /ask and /context.
- Briefings are appended to "convo" with device "briefing", kept out of `recent`/`prev` (a "yes" can't hit them) and out of /warm's cache timing.
- The phone sends EARLIER TODAY only when its own conversation is empty; hearBrief() puts a briefing in its history once.
- guardDoor: a bare yes needs open/raise/lift in what he just said ("garage opener" isn't enough).
- Report card: 5 new questions (h-days-refer, h-loose-ask, h-loose-order, h-earlier, h-brief-answer); its world now has a diary and Ember on.
  First run on real Haiku (2.45.0): watch 151/160, phone 148/160. 2.45.1 fixed what it showed, in code: briefCue() (his answer to a briefing),
  noteCue() for "what does X need to work on", fixNotes() keeps the piece. h-unknown-wife now expects the Ember lookup.
  2.45.1 scored watch 152, phone 153 of 160. 2.45.2: briefAnswer() logs bare names after the briefing's question (Haiku failed it 5 of 8 even when
  retried). The case's world has Kevin, Jon and Mom.
- No screen for the log in Settings yet.

## Audit after the Claude 5.6 release (12/21/2026): uplink 2.44.2 · phone 2.49.1
- Models: TARS runs claude-haiku-5-5 (unchanged, still current); the report card's Sonnet tier is claude-sonnet-5-5. Nothing uses Opus. Before moving
  that tier to claude-sonnet-5-6: `thinking: {type:"between_tools"}` returns a 400 there, thinking is always on and counts toward max_tokens
  (1024 is too low), and changing earlier turns can return a 400.
- cleanSystem() cut each system block at 20,000 characters while the phone's prompt was about 28,000-30,000. Now SYSTEM_MAX (80,000), with a test.
  The report card builds its prompt on the uplink, so it never saw the cut: phone scores before this don't reflect the real phone.
- brain.guardDoor(reply, text, prevText): <door action="open"> runs only if Mat's words mention the garage/door/gate, or are a yes/"open it" after an answer
  that did; otherwise it's held as a plan. Worker and phone. Closing isn't held.
- Open: no limit on wrong access codes (LIGHTS_CODE can open the garage); a Cloudflare rate limit is the likely fix.

## Ember on the watch (12/19/2026): watch build 53
- EmberTileService (three dimmest, from GET /hearth cached in prefs "ember"/"emberAt", refetched when older than 10 min; freshness 30 min;
  resources = every ember_<pid>.png, RES_VERSION "ember1") → EmberActivity (Views; Emily first, then dimmest first; tap a card for
  actions; POST /hearth {log:{who: name, how}}; refreshes the tile). Ember.kt holds the model, EmberStore and helpers.
- Adding a portrait: render it from hearthside/portraits.js at 4× (144×160, nearest) into watch/app/src/main/res/drawable-nodpi/ember_<pid>.png
  and add the pid to EmberTileService.PORTRAITS.

## Garage door (12/19/2026): uplink 2.44.0 · phone 2.48.0 · watch build 45
- Door: Genie SilentMax 1000 Revolution with the MyQ hub. Home Assistant 2026.12.2 has a built-in **Marketplace** (Settings > Marketplace;
  HACS isn't installed and isn't needed). Installed "MyQ" v0.2.27 by bvdcode, which replaces the core myq domain. Entity
  `cover.garage_garage_door_garage_door` (area Garage), plus `binary_sensor.garage_garage_door_door_open`. Sign-in used "Sign in with a
  browser": Chrome now hides the com.myqops:// callback in the Console, so it was copied from DevTools Network (Keep log on, the 302's location).
- Worker: home.js TEMPLATE returns `doors` (covers with device_class garage/gate: id, name, area, state, since=last_changed); `setDoor()`.
  POST /home {door, action:"open"|"close"} (full code only; House Lights gets 403). /ask runs `<door ref="d1" action="open|close"/>`.
- Brain: `doorState()` / `doorsText()` add "Garage doors: [d1] …: open for 25 minutes" to the LIGHTS section (refs d1…); prompt rule in the
  home section; "door" added to the tag lists and noWhatIf. Phone: homeCache.doors (setHomeLights 6th arg), homeText() uses B.doorsText,
  doorTag(); door tags are blocked while answering from email.
- Home Assistant automations (built in chat, not in this repo): `automation.garage_open_15_minutes` (05:00–22:00, open 15 min → notify);
  `automation.garage_night_auto_close` (22:00–05:00: open at 22:00 or open 10 min at night → "closing in 5 minutes" with Close now / Keep open,
  then cover.close_cover; mode single); `automation.garage_notification_buttons` (CLOSE_GARAGE action → close; door closed → clear_notification
  tag "garage"). Notifications go to notify.mobile_app_mat_s_phone and notify.mobile_app_galaxy_watch9_513r (the HA app on the Watch 9),
  title "TARS · Garage". Not tested on a real open door yet.
- 2.48 / 2.44 / watch build 45: House Lights codes may now move the door (Mat's choice; the worker no longer 403s). Panel: panel.doorCard()
  (hold 1 s, fill runs across; render() skips while panel.holding), panel.moveDoor() (doorMoving shows OPENING… up to 45 s, refreshes at
  4/12/25/40 s), Garage card before Outlets. Watch: GarageTileService (fetch /home doors when older than 20 s, cache Prefs.doorsJson;
  tapping the tile background reloads) → GarageActivity + HoldButton (1 s ring; polls /home every 3 s up to ~40 s for the end state).
  Tiles can't take long-presses, hence the tile → activity step.
- Watch build 53 (12/20): Mat's first close from the tile never reached HA (logbook showed one close_cover, which worked), so: the whole
  tile now opens GarageActivity (no dead zone around the button), a tick when the hold starts, "Hold until the ring fills" on an early
  let-go, and failed or unfinished moves go to the problem log via prefs.addMiss ("garage close: …").
- Watch build 54 (12/20): the Garage tile shows how long the door has been open or closed ("for 2 h 5 min", "since 11:25 AM"). It's a
  tile timeline (one entry a minute for an hour, then every 5 min out to 6 h), so the minutes move with no network; the 5-minute
  freshness still re-reads HA. Door.label()/forText()/sinceText() in Uplink.kt; GarageActivity shows "CLOSED · 2 H 5 MIN".
- Watch build 55 (12/20): Mat picked logo A "Classic" (house + paneled door) from the mockups (artifact "TARS garage tile logo options").
  PNGs garage_closed (amber #EF9F27), garage_open (red #FF6B5E, door raised), garage_offline (grey) in drawable-nodpi, 144 px, drawn from
  the mockup's SVG with cairosvg. Tile resources version "2"; the logo replaces the "GARAGE" label; GarageActivity shows it too.
- Watch build 56 (12/20): the tile kept counting "open for 2 min" after the door was closed elsewhere, while the hold screen showed
  closed. GarageActivity now redraws the tile when its live reading differs from the cache, and on onStop; an open door's tile
  freshness is 60 s (closed stays 5 min). Still no push from HA to the watch (a door moved elsewhere can show stale up to ~5 min when closed).
- Phone 2.49 (12/20): panel.render() keeps the room cards by area; a door whose area matches a room (the Garage motion light) goes into
  that room's .tiles via doorCard(d, true), which returns just the tile and puts the state on it ("CLOSED · HOLD TO OPEN").
- Not done: Emily's garage opener (different brand, model unknown); her phone isn't in the HA mobile_app list.

## Ember, formerly Hearthside (12/18/2026; renamed by Mat, path still /hearthside/): uplink 2.42.1 (birthdays: person.birthday "MM-DD"; birthdaysSoon/birthdayLine; #update= link) · phone 2.45.0 · page hearthside/
- What: Mat's relationship tracker (Stardew-style). Page `hearthside/index.html` + `portraits.js` (hand-built 36x40 sprites, ids mom, chris,
  jon, dustin, emily, kevin, brandon, mark, chrisw; unknown ids get a silhouette). Uses TARS's `tars.cfg` (same origin) or its own `hearth.cfg`.
- Data: KV "hearth" {people:[{id,name,rel,group,fade,aliases,last,how,pid,seed}], spouse:{name,pid,date:{last,every},surprise:{last,every},
  birthday "MM-DD", anniversary}, log (last 200), seen (calendar events, 3 days)}. Names live only in KV; the first setup came from a
  `#setup=<base64 JSON>` link Claude gave Mat in chat (never in this repo, never sent to a server).
- Names: whoIs() — a two-word name must match in full ("Chris White"); a one-word name matches the first word of a contact ("Chris Graham"
  → Chris, his brother). Mat: "Chris" always means his brother. Contact names are in his phone, not here.
- Tasker (Mat bought it 12/18): three profiles (Phone Ringing sets %HSDir=in; Phone Offhook sets %HSStart=%TIMES; Phone Idle POSTs
  {kind, dir, in:%CNAME, out:%CONAME, start, end} to /hearth/tasker, then clears both) + a text profile {kind:"text", who}. Steps are
  in the page (PHONE SETUP). A variable Tasker doesn't have arrives as its own name ("%CNAME") and counts as empty. Calls and SMS reach
  Ember (seen in hearth:phone 12/21). Received Text (%SMSRN) can't see RCS, so since 12/21 the steps use Event › UI › Notification on the
  Messages app with who:%evtprm2; that version is not yet verified on Mat's phone.
- Decisions (Mat): hearts + lanterns; fades Mom 7 days, brothers 14, friends 30; Emily date night every 14 days, surprise every 30; calls
  with Emily never count; Emily never spoken about unless he asks, nudges by notification only; tonight-with-friends isn't a date night.
- Schedule: hearthSchedule() every cron minute: calendar scan at minutes%30==20 and 23:55; Emily nudge 12:00–12:30 (sent:hearth,
  hearth:nudged). Evening wrap-up asks "see anyone today?" (makeBriefing hearthNote).
- NOT done yet: the report card wasn't rerun after HEARTH_RULE (no access code here): run it from phone Settings › REPORT CARD and add
  cases for "I called Mom" / "who should I call" / "when was our last date night". Watch has no Hearthside screen (TARS covers it by voice).
- Tests: `node tests/hearth_test.mjs`, `python3 tests/hearth_page_test.py` (real worker on localhost:8787 + the page on :8000).

## Earlier session (12/16–17/2026): uplink 2.39.2 · phone 2.43.2 · watch build 44 (installed on Mat's Watch 9)
Newest feature details are at the BOTTOM of this file (Crew features, Home Hub link, Vinyl and cooking) and in CHANGELOG.md.

**State.** Everything is pushed and live; all suites pass. No watch install was needed for 2.37–2.39.
- 2.36 two-step email jobs. 2.37 rehearsal notes, patterns, moods, running jokes, movie night host; messages to a phone wait for a yes
  in code (guardTell). 2.38 Home Hub (Wolfie, maintenance, shopping). 2.39 Vinyl Vault and cooking.
- Checked on the live system: Home Hub reads, vinyl lookups, patterns, one generated recipe.
- Simulated only: Home Hub writes, shopping adds from TARS, logging a play, vinyl lights after a pick, recipe links, Showtime timing.
- Report card on Haiku, 155 questions: watch 146, phone 147 (at 2.39.1; after 2.39.2 only a 16-question subset was rerun, 14 passed).

**Decisions (Mat).** Haiku, not Sonnet (about 10x the cost). Heads-ups off; patterns only when asked. Photo feature on hold. No wake word;
wrist buzz on hold. Buttery voice kept. Vinyl Vault passcode is typed in by Mat (phone Settings › VINYL VAULT), never extracted.
A kitchen speaker he and Emily could both use was discussed, not decided.

**Rules.**
- Ask Mat before pushing live unless he asked for that feature. Push only after worker_test, calendar_test, hearth_test, hearth_page_test, v2_test, smoke, voice_test and
  panel_test all pass. Bump VERSION in index.html whenever brain.js changes. Update CHANGELOG.md and this file each release.
- When Haiku misses a rule, fix it in code (reflex, fixNotes, guardTell, cookMove…), not with more rules.
- A new tag goes in parseTags, hideTags, the Sentencer mute list (lookups only), the phone's applyTags, and the phone's email block list if
  it's an action. Emails can't trigger actions except a plan Mat said yes to.
- Public repo: no student names, sheet ids, private links, passcodes or access codes. Names in tests are invented. Band data is read fresh, never stored.
- Live checks go through the TARS page's own api() in Mat's Chrome. Don't extract the access code or write made-up entries into his real data.
- Home Hub: when Code.gs or TarsBridge.gs changes, BOTH Apps Script deployments need the new version; never swap or archive either.
- vinyl.js reads the Records tab by column position; if the Vault's columns move, fix readVault.

**Known misses.** "Metronome in three" (the watch handles it locally), "a little warmer", a rehearsal note with no piece named, some next-year
dates, a lamp and its mixer turned off together. Home Hub questions took 6–7 s live. Not built: "am I free Thursday, if so add the sectional".
If heads-ups return: NO_SCHOOL_RE matches "holiday" too broadly and winter break wasn't on the calendar.

**Next.** 1) Ask Mat how the simulated-only features did in real use. 2) Confirm the Vinyl Vault passcode is saved. 3) Fix what he reports, then rerun
the full report card on both devices. 4) Ideas not chosen yet: hot tub log, saving gift ideas to Instagift, kitchen speaker, sensors.

## Notes from 12/15/2026 (still apply)
- Report card: phone Settings › REPORT CARD › RUN THE TEST after any prompt or model change; compare with the last run before calling it done.
  Flags: GET /flags. Turn each real mistake into a question with POST /score/cases (made-up names), then fix it.
- Mat chose to stay on Haiku (12/15): Sonnet scored 86–88 of 88 against 75–80, at about 10 times the cost per question. Fix misses in reflex().
- One brain: edit worker/lib/brain.js only; the phone loads it. Bump index.html's VERSION with it (the version is in the file's address).
  Run the report card for both devices. Repeat a mistake in the prompt twice? Do it in code instead (spelledWho, lineNotBand).
- Watch failures before they reach the uplink are in /logs, kind "watch".
- Hub voice: names go through as heard (spelled letters win); etiquette remove any time today; pass-offs <passoff who num
  mode=pass|notyet|undo note/>, <linewho block/>, <linecall who block/> (Hub v128). Roster kept 12 h in KV "hub:roster" (schedule),
  used for TARS's spelling + the watch's speech hints (GET /hub/roster).
- Dropped watch connections: the watch sends rid; the uplink saves the answer only when the stream was cut; GET /ask/result?rid=.
- KV writes ~2 per question (free plan 1,000/day): spend = one key with a running total (spendTotal), no claude:at, ctx:warm invalid
  after the newest convo turn (no delete), /perf batched in memory.
- Band tools (watch ToolsActivity.kt): metronome FLASHES on the beat (Choreographer frames, coral beat 1) + optional sample-exact
  SOUND; tuner (YIN). Local.parse = instant/offline voice commands; offline timers; tile METRO/TUNER chips. <timer plan="A 15; B 20"/>.
- Heads-ups are OFF for now (Mat, 12/15; HEADS_UPS_ON in worker.js; see CHANGELOG 2.31.1 before re-enabling). When on (worker/lib/headsup.js): push 2 min before each class (agenda board times; IF Tue until 2027 then Thu; settings.headsUp).
  Quiet on weekends / all-day no-school calendar days. MAP-testing days not known.
- Decided: wrist buzz parked (every app haptic was uneven on the Watch 9; no click primitives); no wake word; pinch can't be used
  by apps (Quick Launch suggested). Ask Mat before pushing live.
- Watch install: adb from the Mac, fresh filename, `adb -s IP:PORT install -r --no-streaming`; phone Bluetooth off if the watch drops.

## Architecture
- `index.html`: a single file with no external dependencies.
  - Speech input: Chrome Web Speech API (push-to-talk button, or hold Space).
  - Brain: the Worker's `/chat` route streams the Anthropic Messages API (SSE). The page splits the stream into sentences and queues each one for TTS as soon as it's complete, so speech starts before the reply finishes.
  - Voice: the Worker's `/tts` route calls Fish Audio `POST /v1/tts` with `reference_id` = the voice model ID (default `6a57e35f5c8244dbb5d012a3c434ec16`, changeable in settings).
  - Robot filter: a Web Audio chain (highpass → mid peak → lowpass → compressor → analyser). The comb delay node is still wired in but muted since v1.0.1, because Mat heard it as echo/reverb. The "Filter amount" setting controls the EQ.
  - Voice library: about 40 fixed lines (boot line, settings confirmations at every 10%, fillers, errors) generated on first run and stored in Cache Storage under `tars-voice-v1`, keyed by voice ID + text. **Audio is never committed to the repo**, deliberately: the voice may be a community clone of a real actor, and the repo is public.
  - Settings (humor / honesty / discretion) go into the system prompt on every turn. They change through sliders, local voice commands (`tryLocalCommand`), or Claude emitting `<set humor=60/>`, which the page applies and hides.
  - localStorage keys: `tars.cfg`, `tars.settings`, `tars.theme`, `tars.cacheVoice`. These are per device.
- `worker/worker.js`: routes `/ping`, `/chat`, `/tts`. Requires the `X-Access-Code` header. Uses a CORS allowlist. Model is set by `CLAUDE_MODEL` (default `claude-haiku-5-5`); Fish model by `FISH_MODEL` (default `s2.1-pro`). Caps max_tokens at 800, the last 30 messages, and 1500 characters per TTS request.

## Live context (v1.2)
- **Weather:** Open-Meteo (free, no key), fetched from the page and cached for 30 minutes. Defaults to Savannah (32.0809, -81.0912). The settings checkbox "Use this device's location" (`cfg.deviceLoc`) switches to GPS and falls back to Savannah if location is unavailable. Includes current conditions, the next 12 hours, and 4 days.
- **Calendar:** Worker `GET /calendar` fetches the Google Calendar secret iCal feed (`GCAL_ICS_URL` secret) and returns the next 8 days as wall-clock times in America/New_York. It handles RRULE (daily/weekly/monthly/yearly, BYDAY with ordinals, BYMONTHDAY, COUNT, UNTIL), EXDATE, RECURRENCE-ID overrides, cancelled events, all-day events, and UTC times. Limitation: TZIDs other than Eastern are treated as Eastern. The page caches the result for 10 minutes.
- Both are added to the system prompt every turn. `freshContext()` waits up to 3.5 seconds for stale data before each reply.
- Worker is deployed by pasting into the Cloudflare editor (no wrangler token). Keep worker.js free of block comments and of quote characters inside regexes, because the editor's auto-closing mangles them when the code is typed in.

## Web search (v1.3)
- `/chat` with `search: true` adds `web_search_20250305` (max_uses 2, user_location Savannah). If the org hasn't enabled web search (a 400 mentioning search), the worker retries without tools and sets the header `X-Search: unavailable`, and the page logs a one-time hint.
- Billed to Mat's Individual Org API credit ($100/month from his Max plan; no auto-reload). About 1 cent per searched question.
- The page inserts a space between text blocks (search answers arrive as several cited blocks), shows SEARCHING on `server_tool_use`, and tags the log entry.

## Background (v1.4)
- `#space` canvas, absolutely positioned and centered on the #robot rect (recomputed on resize/load). Original procedural black hole: starfield, about 6000 disk particles (3200 on mobile) with Keplerian speeds and Doppler brightening, a lensed arc plus a faint secondary image for the far side, a shadow, and a photon ring. Dark theme only; toggle `cfg.bg`; pauses when hidden; one static frame if prefers-reduced-motion.
- Mat first offered a film still of Gargantua. It isn't used: the repo is public and the frame is the film's artwork. Keep the background procedural and original.
- Gotcha: the element id "space" creates `window.space`, so the renderer is exposed as `window.tarsSpace`.

## Adding calendar events (v1.5)
- Mat's choices: full Google sign-in, an immediate add with an UNDO receipt (v2.10; was an Add/Cancel card), and reminders as calendar alerts.
- Worker: `/google/connect?code=ACCESS_CODE` redirects to Google OAuth (scope calendar.events, offline, prompt=consent) with state `nonce.HMAC(ACCESS_CODE, nonce)`. `/google/callback` exchanges the code and **shows the refresh token once** for Mat to save as the secret `GOOGLE_REFRESH_TOKEN`. Claude never handles it. `POST /calendar/add` refreshes the access token (cached in memory) and inserts into `primary` with timeZone America/New_York and a popup alert override.
- The OAuth app must be **published** (In production), or refresh tokens expire after 7 days.
- Page: Claude emits `<event title start end location alert allday/>` or `<reminder text at/>`. `applyTags` turns them into `.action-card`s. Reminders become 15-minute events titled "Reminder: …" with alert 0. Nothing is added until Mat taps ADD. The prompt includes the write rules only when `/ping` reports `calendarWrite`.
- Google Cloud project `tars-516502` (named "TARS"): Calendar API enabled; Auth Platform set to External, **In production**; home page plus privacy.html; authorized domains artificialfear.github.io and mathew-t-graham.workers.dev; Web client "TARS uplink" with redirect `https://tars-uplink.mathew-t-graham.workers.dev/google/callback`. Set up 2026-12-01.
- Not supported yet: editing or deleting events.

## Prompt caching (v1.6; worker deployed 2026-12-01, version 8c8045bc)
- The system prompt is one fixed text block with `cache_control` (persona, rules, tag formats). It must not contain anything that changes per turn, or the cache breaks. Toggling search or calendar-write changes it, which is fine because that's rare.
- Per-turn data goes in a `[STATUS <time>] … [END STATUS]` text block at the front of each user message (`liveContext()`). Settings, weather, and calendar are included only when they differ from what was last sent (`lastSent`). User messages are stored in `history` exactly as sent, so the prefix stays identical turn to turn.
- History is trimmed to 22 messages; trimming or a failed request resets `lastSent`, so the next status is complete.
- Worker adds top-level `cache_control` (automatic caching up to the latest message) and passes array system blocks through `cleanSystem()`. Haiku 5.5 and Sonnet 5.5 cache at 512+ tokens.
- `/ping` reports `caching: true` on the v1.6 worker. If it doesn't, the page sends the system prompt as a plain string (`uplinkCaching`), so an older worker still works.
- The page logs `[TARS] tokens: {input, cacheRead, cacheWrite}` to the console and keeps it in `window.tarsLastUsage`.

## Face layout (v1.8)
- `.robot` = 4-column grid of `.slab`s, aspect 1:2.05, width min(440px, 92vw). Seams via `.slab::before/::after`.
- `.s2` holds `section.lcd#logPanel` (role=button): header "LOG" + `#status`, then `#miniLog` (last 6 messages, rendered by `renderMini()` from MutationObservers on `#log`/`#sub`; top fades out with a mask).
- `.s3` holds the Settings LCD: `input.bar` ranges (fill = CSS var `--v`), `#out-*` outputs, and `canvas#wave`.
- `#setPanel` (role=button) opens `#setView` overlay (`.bigscreen.setscreen`): `#big-*` ranges + `.step` −/+ buttons (announce debounced 700 ms), `#bigout-*`. `renderSettings()` updates both small and big. Small bars have pointer-events: none.
- `.s2` also holds `svg.badge`: "TARS" rotated -90° (textLength fixed) plus braille cells for T, A, R, S, generated by a small script (dots placed in an unrotated frame, then mapped x→y). Color #d4683f.
- Pose (v2.8): all slabs share one top line; `.s1` rotate(2.2deg) from its top-right corner and `.s4` rotate(-2.2deg) from its top-left, so the feet splay out (A-frame). z-index 1 behind `.s2`/`.s3`; speaking/thinking animations compose with `--pose` via `--dy`. Robot width min(420px, 84vw) leaves room for the splay.
- Finish (v2.8): `.slab` background layers = diagonal sheen, cloudy radial reflections, center seam, block seams (13 / 70.5 / 89%), two ribbed bands (`--rib`), brushed grain, and a steel falloff using `--slab-a/-b/-mid/-hi/-hi2` (both themes). Outer slabs add `.tiles-head` / `.tiles-foot` grids. `.lcd.blank` (two, at 75.5%) are empty dark-glass screens, aria-hidden.
- Talk safety: `recEndedAt` + `lateStopTap()` ignore taps/Space within 6 s after recognition ends while thinking or a filler plays (Android auto-ends recognition, so Mat's 'stop' tap used to abort the reply). `playNext()` returns to THINK, not STANDBY, while `chatAbort` is pending.
- Voice failures: `fetchTTS` has a 20 s timeout; `voiceErrorText()` maps Fish 402/401/429 to plain messages, logged once (`voiceErrShown`). `playNext()` falls back to `backupSpeak()` (speechSynthesis, pitch .6) for non-filler items with no audio. `/chat` has a 45 s no-data stall timer (`armStall`).
- Name fix: `fixName()` rewrites tires/tars/stars/tours… to TARS at the start, after greetings, or as a trailing vocative; system prompt also tells Claude about the mishearing.
- Reply length: Haiku 5.5 adaptive thinking ate the old 400-token limit (search answers stopped at max_tokens after "Checking."). Client sends max_tokens 1024; worker v1.7 sends thinking disabled + output_config.effort low, max 1500, and retries without them on a 400 that mentions thinking/effort.
- Extra calendars: worker `extraCalendars()` reads each `GCAL_EXTRA` entry with the Google refresh token (calendar.events scope covers reading), merges into /calendar with `calendar: label`; per-calendar failures go to `errors`. Family calendar id: family06711125634688429454@group.calendar.google.com. Other calendars Mat has: STEM Band Calendar, Home Hub (not added).
- Voice consistency: worker /tts sends temperature 0.45, top_p 0.6, prosody.normalize_loudness (falls back to a plain request on 400/422); /ping returns fishModel + voiceStyle. Client `levelFor()` scales each clip to RMS 0.14 (clamped 0.35–3x); `say()` speaks sentence 1 alone, then batches ~200 chars per clip; saved-line cache keyed by `voiceSig()` = voice|fishModel/voiceStyle|VOICE_STYLE and force-rebuilt on change. Worker FISH_MODEL is currently s2.1-pro-free.
- Full log lives in the `#logView` overlay (`.bigscreen`, CLR `#clearLog`, CLOSE `#closeLog`); `openLog()/closeLog()`; `actionCard()` opens it.
- Phones (≤560px): `.robot` aspect 1:1.7, width `max(250px, min(92vw, (100dvh - 170px)/1.7))`; `.dock` (talk + type form, hint hidden) is one sticky row at the bottom.
- Font: `fonts/vt323.woff2` (VT323, SIL OFL), from @fontsource/vt323.

## v2.0 (2026-12-02): deploy pipeline, memory, briefings, notifications, calendar changes, streaming voice, credits
- **Deploys:** Workers Builds connected 2026-12-02 (repo artificialfear/tars, branch main, root /, deploy `npx wrangler deploy`, preview builds off). The worker is now multi-file (`worker/worker.js` + `worker/lib/{ics,google,calendar,msgpack,push}.js`) and is deployed by **Cloudflare Workers Builds** from `wrangler.toml` on every push to main. Don't edit it in the dashboard anymore (it'd be overwritten). `keep_vars = true` keeps dashboard variables (FISH_MODEL, GCAL_EXTRA, GOOGLE_CLIENT_SECRET). Secrets are untouched by deploys.
- **KV namespace** `tars-kv` (id 4a8c61e8adde434798ec7d11894f6e7c, binding `KV`) holds: `memory`, `log:*` (14-day TTL, newest first), `spend:YYYY-MM`, `spend:total`, `fish:credit`, `settings`, `push:subs`, `vapid` (notification key pair, generated on first use), `briefing:latest`, `sent:*` flags.
- **Problem log:** worker logs Claude/Fish/calendar/push failures and cut-off replies (stop_reason max_tokens); the page reports voice/chat/stream/card failures via `POST /log` (`reportProblem`). Read with `GET /logs` or Settings → SHOW PROBLEM LOG.
- **Memory:** only on explicit request. Claude emits `<remember>note</remember>` / `<forget>key words</forget>`; the page holds speech until the closing tag, posts to `/memory`, logs "Saved to memory". MEMORY section rides in the status block (re-sent only when it changes). Settings lists notes with ✕ and FORGET EVERYTHING (two taps).
- **Calendar:** with Google sign-in, all calendars are read through the Google API (`lib/calendar.js`) with event ids; the iCal feed is only a fallback. The page numbers events `[e1]…` (`calRefs`); Claude emits `<change ref="e3" start=…/>` / `<cancel ref="e3"/>` → confirm cards → `/calendar/update` (keeps duration when only start moves) / `/calendar/delete`. `<event … calendar="family"/>` adds to the Family calendar. Recurring instances are marked "(repeats)" and only that occurrence changes.
- **Briefings + notifications:** cron every 15 min (`runSchedule`): morning briefing (default 06:15 weekdays, per Mat), optional evening preview (default off), daily credit check after 9 AM. `makeBriefing()` = Open-Meteo Savannah + 7 days of calendars + memory → Claude (no thinking) → KV + Web Push (`lib/push.js`, aes128gcm + VAPID, no libraries). Tapping the notification opens `?briefing=1` → briefing card with ▶ PLAY. "Brief me" also works in conversation (prompt rule).
- **Streaming voice:** `GET /tts/live?code=…` WebSocket. Worker relays to Fish `wss://api.fish.audio/v1/tts/live` (MessagePack, `lib/msgpack.js`), PCM 16-bit 44.1 kHz back to the page. `LiveTake` schedules chunks seamlessly (gain 1.27 to match clip level), flushes after the first sentence, falls back to clips if the socket fails or no audio in 5 s (reported to the log). Fillers/fixed lines still use clips; live audio waits for `clipEndsAt`. Toggle: Settings → Streaming voice (`cfg.liveVoice`, default on).
- **Credits:** worker meters every reply (tee of the SSE stream) at Haiku 5.5 list prices ($0.10/$0.50 per MTok, cache write $0.125, cache read $0.01, $0.01 per search) into `spend:*`. Fish balance from `GET /wallet/self/api-credit` (cached 1 h). Anthropic remaining = balance Mat enters in Settings − spend since then. Warnings: Fish < $1, Anthropic < $5, expiry within 7 days → shown at power-on (once a day) and pushed daily.

## v2.2 (2026-12-02): lights through Home Assistant
- Home Assistant OS runs in a UTM VM on Mat's personal M1 MacBook (2 GB RAM, 2 cores, bridged on Wi-Fi, a serial "Terminal" device for the `ha` CLI). It serves on **port 80** (http://homeassistant.local, not :8123). The Mac and VM live on the **Click for Virus** network (the Screenwise/Nokia router, 192.168.18.x) along with the Kasa and Govee lights; Wu-Tang LAN (192.168.1.x) is the main router upstream. Mac: no sleep on power adapter; "Start Home Assistant" AppleScript app in Login Items starts the VM.
- Integrations: Tuya (Smart Life: Back Deck, Living Room Floor Lamp, Lower Movie Screen Lights, Mac Monitor Light), TP-Link Smart Home (Kasa), Govee lights local. Google Home keeps working in parallel (Smart Life/Kasa/Govee cloud links).
- Link: Cloudflared app in Home Assistant (brenner-tobias repo) runs remote-managed tunnel **tars-home** (id 23646965-9c09-45e2-b8a3-483523690fd7, token pasted by Mat). Workers VPC Service **home-assistant** (01a239bb-00a6-74a2-8db3-564dd69c85b1) targets 172.30.32.1:80 (Core as seen from the app network) and is bound to the worker as `HA` in wrangler.toml. No public hostname; nothing exposed.
- Worker: `worker/lib/home.js`. GET /home = one `/api/template` call listing light.* plus room-assigned outlet/switch entities with area, state, brightness, capabilities; POST /home {ids, on, brightness, color, kelvin} calls light/switch services. Needs secret `HA_TOKEN` (long-lived token "TARS" from Mat's HA profile).
- Switches are listed only when they're the device's main switch (name == device name) and have a room. Client marks switches whose names don't say light/lamp (or say outlet/plug) as (outlet); the prompt keeps outlets out of room/"all lights" commands and asks before cutting computer/audio power (DAW Outlet, PC/Mixing Board Outlet).
- Scenes: the template also returns scene.* (Settings > Automations & scenes > Scenes in HA). Status lists them as [s1]…; tag `<scene ref="s1"/>`; POST /home {scene}. Back Deck Light (Smart Life bulb) is powered by the Kasa wall switch Back Deck Lights; the prompt prefers a room's switch when its bulb is offline.
- Client: LIGHTS status section with refs [l1]…, refreshed every 20 s before a question; tag `<lights ref="l1 l2" power="on|off" brightness kelvin color/>` runs immediately (no card), logged in the mission log; failures go to the problem log.

## v2.3 (2026-12-02): panel mode
- `cfg.panel` (per device; ?panel=1 sets it), `cfg.panelRoom` (default "Movie Room", shown first and full width), `cfg.panelDim` minutes (0 = never). body.panel switches .wrap to a two-column grid (TARS + dock left, #home right; stacked in portrait).
- `panel` object: polls /home every 8 s (60 s while dimmed), Wake Lock to keep the screen on, idle cover with clock, optimistic updates, slider sends 350 ms after the last move and on release, re-render paused while a slider is held. isOutlet()/isRiskyOutlet() shared with the voice prompt: outlets excluded from room ALL ON/OFF; risky outlets (pc/daw/mix/computer/speaker/amp/subwoofer) need a second tap within 4 s to turn off.
- Test: tests/panel_test.py (port 8002).

## v2.4 (2026-12-02): routines with music
- HA scripts created through the config API: `script.rip_and_tear` (if no `scene.rip_and_tear_restore` exists, snapshot every light.* in areas basement/movie_room/studio with scene.create; then light.turn_on those areas red 100%) and `script.stand_down` (scene.turn_on the snapshot, then scene.delete it). Edit them in HA → Settings → Automations & scenes → Scripts.
- Worker: template also returns script.*; POST /home {scene} runs scene.* or script.*. /media (GET list, GET ?for=, POST ?for= raw audio ≤20 MB with X-File-Name, POST ?for=&delete=1) stores audio in KV `media:<entity>` with metadata; /home also returns `media`.
- Client: runRoutine() for voice and panel; routineSound plays the KV audio (cached in Cache Storage "tars-media", object URL), ducks to 15% when mode isn't standby, and on end runs the script named Stand Down. Running Stand Down stops the song. Settings → ROUTINE SOUNDS lists scripts (except Stand Down) with ADD/REPLACE, PLAY, REMOVE.
- Mat's song: "The Only Thing They Fear Is You" (6.6 MB MP3), uploaded by Mat in Settings (Chrome's upload tool caps at 3.8 MB).

## v2.5 (2026-12-02): undo
- Every POST /home light change first runs scene.create scene_id `tars_undo` with the affected entities; POST /home {undo:true} turns that scene on (error "Nothing to undo." if it doesn't exist). Tag `<undo/>`; panel ↶ UNDO button. Caveat: restores what HA *reported*; the Tuya light bar (Batman Bookshelf, light.light_bar) has reported "white" when it was blue.

## v2.6 (2026-12-02): panel redesign (worker v2.3)
- Layout: body.panel hides .robot, .hint and .type-row; .wrap is a 128px mic column (#talk + #micStat, which setMode updates) beside #home. Portrait / ≤820px: one column, dock sticky at the bottom. The black hole (`tarsSpace.resize()`, called from panel.apply) centers on #talk when #robot has no size.
- Lights are `.tile`s built by panel.tile(): tap (pointerup without movement) → toggle(); horizontal drag past 10px → relative dim (v0 + dx/width·100), pointer capture, `panel.sliding` pauses render() and polling, dim() debounced 350 ms plus a final send on release; vertical movement is left to scrolling (touch-action: pan-y). Enter/Space toggle, ←/→ ±10%. `--tint` = lightTint(l) from the worker's `rgb` / `kelvin`.
- Colors: the `.pal` button sets panel.colorFor; roomCard() adds one `.drawer` (8 colors if l.color, then warm/cool). panel.color() updates rgb/kelvin locally; send() keeps local color over HA's stale report for the lights just changed.
- Rooms: roomCard() with one `.rpow` button → panel.room(area) (off if any on, else on; outlets and offline bulbs skipped). Featured room (cfg.panelRoom) goes straight into #rooms; the rest and Outlets go into `.room-cols` (CSS columns). shortName() drops a leading room name unless only "Light/Lamp/Bulb" would be left.
- Scenes: grid of `.scene-btn`s with sceneIcon() (music if it has a sound, then vinyl/movie/night by name, else bolt for scripts, sparkle for scenes). Stand Down is never a scene button: `#standBtn` shows while routineSound.for is set or `homeCache.restorePending`.
- Worker listHome(): template adds color_mode, rgb_color, color_temp_kelvin → `rgb` ([r,g,b] or null; null in color_temp/white modes) and `kelvin`; drops scene.tars_undo and scene.*_restore from `scenes` and returns `restorePending` (a *_restore scene exists).
- HA script.stand_down (edited in HA, not in this repo, 2026-12-02): after restoring the scene it waits 1 s and, if light.light_bar is on, sets it to hs [240, 100] (blue), because the Tuya bar can report white when it's blue. Undo (scene.tars_undo) can still restore white.

## v2.15.2 (2026-12-03): wake word vs. TALK on Android
- Mat's report: after the greeting the talk button "activates" (wake ring), nothing is picked up, and TALK then does nothing. Cause: startListening() aborted the wake recognizer and started its own at once; Android refuses a new session until the old one's onend. Now wake.pause() returns a promise that settles on the aborted recognizer's onend (or 1 s), kept in wake.closing; startListening() and wake.begin() wait for it; an InvalidStateError on start retries in 800 ms. wake.resume() default delay is 2000 ms (after voiceRoute releases the media player at 1.5 s). voice_test's fake mic has a strict mode (window.__strictMic) that refuses overlapping sessions and releases after 250 ms, like Android.

## v2.15.1 (2026-12-03): wake word diagnostics
- Mat reports the wake word never worked on his Android phone (setting on, screen on). wake.status() fills `#wakeStat` (state, why not, starts, last heard, last error); wake.report() sends error codes to the problem log (kind "wake", with the phone's user-agent platform), once per code. not-allowed no longer switches cfg.wake off. Next step: read his status line / /logs and fix the real cause.

## v2.15 (2026-12-03): panel polish (worker v2.8)
- Active scene: the HA template now returns each scene's `at` (its state = last activation time) and each script's last_triggered. listHome() returns `activeScene` = the latest one (not internal), unless KV "lights:handAt" (written by setLights for anything but {scene}) is later, or it's over 12 h old. (scene.create scenes like tars_undo report "unknown", so they can't be used for this.) Page: homeCache.activeScene via setHomeLights' 5th argument; panel.scene() sets it, setLocal() clears it; `.scene-btn.active`.
- Compact: `#compactBtn` toggles cfg.panelCompact; roomCard() folds non-featured rooms (`.foldable.collapsed`), panel.peek holds rooms opened this session; the room power button works while folded.
- Offline `light.*` tiles say "WALL SWITCH OFF?" (switches keep "OFFLINE").
- House Lights hides the Outlets card and hiddenInLights() scenes (any with a song, or named Rip and Tear); parseLightCommand() skips them too. panel.note keeps a voice reply in #homeStat for 5 s.

## v2.14 (2026-12-03): House Lights voice commands
- `#lightsMic` (shown in lights-only mode when the browser has SpeechRecognition) → lightsMic.start() → runLightCommand(text) → parseLightCommand(): undo; a scene by name (nameHit: whole name = 3, all significant words = 2/1); otherwise targets = named lights (name or shortName), else rooms, else "all" (non-outlets), then off / percent / brighter-dimmer / color word / white word / on. Risky outlets and offline bulbs are refused with a message. Feedback goes to #homeStat and speechSynthesis. Uses panel.send, runRoutine, undoLights. Tests in panel_test (House Lights section, fake SpeechRecognition).
- iPhone: Safari has webkitSpeechRecognition, but it may not work from a Home Screen app. If the SPEAK button is missing or silent on Emily's iPhone, that's why.
- Google Cloud project "TARS" (tars-516502): Gmail API enabled 2026-12-03; OAuth app is External and "In production" (1/100 users), no scopes listed on the consent screen (not needed for Mat's own unverified app).

## v2.13.1 (2026-12-03): more name mishearings
- NAME_RE adds taurus/torus/tarus/cars/car's/charles/chars (Mat's phone hears these). At the start of an utterance, RISKY_NAME (cars, charles) only becomes TARS after a greeting, a comma, or when the next word is a request word (ASKS); after a greeting or at the end after a comma it always does. Test cases in smoke.py.

## v2.13 (2026-12-03): read-only Gmail (worker v2.7)
- Worker: worker/lib/gmail.js. POST /gmail/search {q, n≤10} → {results: [{id, from, subject, date, snippet, unread}]}; POST /gmail/read {id} → {from, to, subject, date, body (plain text, else stripped HTML, long URLs → [link], max 6000 chars)}. GET requests only. /ping `gmail` = the sign-in's scopes include gmail.readonly (googleScopes()). The Google sign-in asks for calendar.events + gmail.readonly; the access-token cache resets when GOOGLE_REFRESH_TOKEN changes. Lights code can't reach /gmail/*.
- Page: TARS replies with only `<mail q="…"/>` or `<readmail ref="m2"/>`; after the reply, runMail() calls the worker and ask(null, {mailData, depth}) sends the results as the next user message, framed as data from other people. At most 3 lookups in a row. Refs m1… map to message ids (mailRefs, latest search only). While answering from email (fromMail), action tags (set/event/reminder/change/cancel/lights/undo/scene/remember/forget) are stripped unrun and logged. mailBusy stops conversation mode from re-listening mid-lookup.
- Setup (Mat): enable the Gmail API in the Google Cloud project, add the gmail.readonly scope to the OAuth consent screen, open /google/connect?code=…, allow Gmail, paste the new refresh token into GOOGLE_REFRESH_TOKEN.
- Tests: worker_test "Gmail (read-only)", v2_test 3e.

## v2.12.1 (2026-12-03): memory saves (worker v2.6)
- KV allows ~1 write/s per key. Page: memoryPost() spaces writes ≥1.1 s apart (memLastWrite) and retries twice (1.5 s, 3 s) on 5xx/429; tags were already chained through memChain. Worker: kvPutRetry() for the memory list (waits 1.1 s, 2.2 s on a 429 error). Tests: worker_test (refused once → retried), v2_test 3d (three <remember> tags, one refused, all saved in order ≥1 s apart).
- 2026-12-03: Claude loaded 22 notes about Mat into TARS's memory from Claude's own memory (30 total with TARS's 8). No money details, nothing personal about Emily beyond her job.

## v2.12 (2026-12-03): hands-free listening
- `convo` (cfg.convo, default on): startListening() without {convo:true} calls convo.start(); setMode() going speaking/thinking → standby calls convo.next(), which re-listens after 450 ms with {convo:true}. A re-listen that hears nothing ends the conversation quietly (no LINES.noHear). isSignOff() phrases ("that's all", "thanks", "never mind", "goodnight"…, ≤6 words) end it after TARS answers. HUSH during a reply, typing and a hidden page end it. Tapping STOP while listening still just sends.
- `wake` (cfg.wake, default off): a continuous SpeechRecognition while standby, booted, visible, not in a conversation. WAKE_RE = (hey|hay|hi|ok|okay) + NAME_RE; acts on the final result: words after the wake word go straight to handleUtterance, otherwise it opens the mic. Restarts on end (250 ms, backoff on errors); a blocked mic turns it off. setMode() pauses it whenever not standby. `.talk.wake` ring and "SAY HEY TARS" in #micMode.
- Android limit: each recognizer restart may beep, and the wake listener restarts every several seconds of silence. If that's too annoying, the upgrade is a real wake-word engine (Picovoice Porcupine, needs a free access key).
- Test: tests/voice_test.py (fake SpeechRecognition).

## v2.11 (2026-12-03): humor cue light
- `.cue` lens (with `.cue-label` "CUE") at 48% on `.s3`, and `.cue-dot` in #micStat for panel mode; both light while `body.joking`.
- TARS writes `<cue/>` right before a joke (prompt section "Cue light"; persona line now says the light does the signaling). applyTags() turns it into `cueLight.on()`; setMode("standby"|"listening") calls `cueLight.off()`, which keeps it lit at least 2.5 s. hideTags() hides `cue`. The light covers the rest of that reply, not just the joke sentence.
- Test: tests/v2_test.py section 3c.

## v2.10 (2026-12-03): calendar adds without a confirm card
- Mat's choice: `<event>` / `<reminder>` are added immediately by actionCard() (now a receipt: ADDING → ADDED TO … / REMINDER SET, with UNDO → /calendar/delete {calendar, id} and TRY AGAIN on failure). Receipts don't open the full log; a failure does, and TARS says LINES.addFailed. The prompt tells TARS the add happens right away and to confirm in one sentence. changeCard() (moves and deletes) still needs a tap. Mini log shows "[tap to confirm]" only for non-receipt cards. v2.10.1: after a successful add the app speaks confirmLine() (title, spokenWhen() = today/tomorrow/weekday/date + time, which calendar); the prompt tells TARS not to confirm or repeat the details himself.

## v2.9.1 (2026-12-03): fades (worker v2.5)
- worker/lib/home.js `fadeFor(body)`: `transition` seconds on light.turn_on/turn_off, scene.turn_on (scenes and undo); default `FADE` 1.5, body.transition overrides (clamped 0–10, 0 = none). Not sent to scripts or switches. Home Assistant drops it for lights without the transition feature (Tuya, Govee); checked live on 2026-12-03.
- Panel drag and arrow-key dims send transition 0.4.

## Home Assistant automations (built 2026-12-03, in HA, not in this repo)
- script.goodnight: light.turn_off (transition 10) for areas basement, studio, living_room, kitchen, back_deck, garage, bedroom; switch.turn_off for back deck lights, garage motion light and door-into-garage light switches (not outlets, LEDs or motion-sensor switches); movie_room only if media_player.movie_room_tv (the 4K Streamer) is off/unavailable/unknown/standby.
- automation.goodnight_sweep: 01:00 every night → script.goodnight.
- scene.intermission: screen lights blue 40%, ceiling 2700K ~35%, poster/corner/floor lamps warm 25%. For Auto Showtime/Intermission, which waits on the ADB integration (Stremio on the 4K Streamer doesn't report play/pause over Cast).

## v2.9 (2026-12-03): voice through the media player (car / Bluetooth)
- Problem: on Android Auto, YouTube played through the car but TARS was silent. All his audio is Web Audio (`ctx`), which plays straight to the output found at power-on and doesn't take media audio focus.
- `voiceRoute` (after initAudio): the chain ends `comp → analyser → MediaStreamAudioDestinationNode → <audio id="voiceOut">` when `cfg.mediaRoute` (default true), else `analyser → ctx.destination`. `hold()` resumes ctx and plays the element (awaited in playNext before each clip starts; called by setMode for thinking/speaking); `release()` pauses it 1.5 s after (0 s when listening). If play() is refused it reports to the problem log and falls back to direct. `rewire()` on mediaDevices `devicechange` and on becoming visible: resume ctx and restart the element. ctx.onstatechange resumes an interrupted context.
- Settings: `#cfgMediaRoute` checkbox; `#soundTest` → soundTest(): beep 1 (660 Hz WAV in a plain Audio element), beep 2 (880 Hz oscillator into the analyser via the route), result in `#soundOut`.
- NOT yet confirmed in Mat's car. If beep 2 is still silent on Android Auto while beep 1 plays, next ideas: keep the element playing for the whole session while connected, or move speech playback to plain <audio> elements (losing the robot filter on that output).
- Tests: tests/v2_test.py section 3b plus the TEST SOUND and setting toggles in section 4.

## v2.7 (2026-12-03): House Lights (worker v2.4)
- Worker: secret `LIGHTS_CODE` (8+ characters, must differ from ACCESS_CODE). With it, only /ping (returns `{role:"lights", home, logs}` and nothing about TARS), /home, GET /media and POST /log are allowed; everything else gets 403 "This code only controls the lights." /tts/live still checks ACCESS_CODE only.
- Page: `feat.role` ("lights" | "full") comes from /ping. `applyRole()` toggles `html.lights-only` (hides .dock, .robot, #panelBtn, the black hole, and every settings row without class `lo`), renames to House Lights (title, header, boot screen, settings title) and swaps the manifest and icons to `manifest-lights.webmanifest` / `icons/lights-*.png`. An inline script in <head> does the same from localStorage before first paint, and `?lights=1` marks a new device as House Lights for setup. The server decides the real role: a full code on such a device turns it back into TARS.
- `startLights()` on boot and after settings close: panel only; no weather, calendar, memory, credits, voice library or boot line. Space-to-talk is off.
- Devices: Emily's phone and the movie room Galaxy tablet (Mat's choice, 2026-12-03; the tablet gives up the mic). Featured room stays Movie Room.
- Scene button order (v2.7.1): `SCENE_ORDER` in index.html (names matched ignoring case and punctuation); unlisted scenes follow A to Z. Only the panel uses it; the voice status keeps the worker's A–Z order.
- Test: tests/panel_test.py has a House Lights section (fresh context, ?lights=1 setup, route allowlist check).

## Scenes built for Mat (HA config API, editable in HA → Scenes)
- `scene.late_night_vinyl` "Late Night Vinyl": basement corner + floor lamps off, Couch Lights (light.h619z) red 10%, Godzilla (light.h612f) purple 10%, Batman Bookshelf (light.light_bar) blue 10%, Door Into Garage switch off; Arcade untouched. Prompt "record cue" maps record talk to a scene with vinyl/record in its name.

## Testing
`car/test.sh` (Android Auto app, runs on GitHub), `node tests/hearth_test.mjs` and `python3 tests/hearth_page_test.py` (Hearthside), `node tests/worker_test.mjs` (worker routes with fake Google/Claude/Fish/KV, push encryption, cron), `node tests/calendar_test.mjs` (iCal parsing), `python3 tests/v2_test.py` (v2 page features incl. a mocked live-voice WebSocket), `python3 tests/panel_test.py` (panel mode: tiles, drag-to-dim, color drawer, Stand Down, layouts), `python3 tests/voice_test.py` (conversation mode and wake word), and `python3 tests/smoke.py`: Playwright with mocked Worker routes and a tone MP3 fixture. It covers setup, the voice-library build, local commands, tag parsing, sentence chunking (abbreviations, decimals), history, theme, and mobile. Screenshots go to `tests/shots/` (gitignored).

## Decisions (Mat)
- Option B (custom web app) over ElevenLabs Agents. Version 1 = conversation + settings dials, push-to-talk.
- Repo: `artificialfear/tars`.
- Voice: a Fish Audio community voice Mat found.

## Open items
- Smart-home actions via Home Assistant (waiting on the Green hub; start a chat with "TARS smart home").
- "Hey TARS" wake word, which would likely need a local/PC version.
- Briefing uses default humor (75%) for scheduled runs; the page's humor setting isn't stored on the worker.
- GOOGLE_CLIENT_SECRET is a plain dashboard variable; should become a Secret.

## Routine songs on the movie room speakers (v2.16 / worker v2.9)
- App: `routineSound.play(sc)` asks the worker first (`POST /home {castSound}`); the worker reads `media_player.movie_room_tv` (or `CAST_TARGET`) and, unless off/standby/unavailable/unknown, calls `media_player.play_media` with a signed `/media/cast` link (HMAC with the access code, 3 h, Range supported). `{cast:{ok:false}}` means the app plays it locally.
- Stand Down: `POST /home {castStop:true}`; the worker stops the streamer only if its `media_content_id` contains `/media/cast?`.
- A cast song's end is timed from its duration (the app reads it from the cached file); a sleeping tablet or phone may miss that timer, so Stand Down may need a tap.
- House Lights still hides Rip and Tear (songs hidden in lights-only mode), so the tablet can't start it.
- Home Assistant can't see the receiver; if it's off, the song plays on whatever the streamer's HDMI output is feeding, or nowhere.

## Light effects (Home Assistant, 2026-12-03)
- Home Assistant UI on Mat's Mac: http://192.168.18.36/ or http://homeassistant.local/ (port 80; .3 was a typo that cost an evening, 12/19). The VM's MAC is b6:10:6a:2d:c3:90; no IP reservation (the Nokia admin login is unknown).
- Govee strips are `govee_light_local` (LAN, no cloud rate limit): light.h618f Movie Room Ceiling, light.h612f Godzilla, light.h619z Basement Couch Lights. Effects: none, sunset, rainbow, candlelight, romantic, movie, energetic, twinkle, breathe (+ snow_flake, dating, crossing on the ceiling).
- script.rip_and_tear_chaos: red flicker loop on the ceiling (random rgb [255, 0–34, 0], 20–100%, every 150–500 ms) while scene.rip_and_tear_restore exists; cap 4000 steps (~20–30 min).
- script.rip_and_tear: after the red, Godzilla effect energetic and starts the chaos script.
- script.stand_down: turns off the chaos script and sets Godzilla effect none before restoring.
- scene.late_night_vinyl: couch lights = candlelight at 26 brightness. scene.intermission: ceiling = breathe at 90.
- Stremio playback is invisible to Cast (Movie Room TV stays "idle"); Auto Intermission needs the Android Debug Bridge integration test first.
- Android Debug Bridge: media_player.movie_room_movie_room_adb ("Movie Room ADB") reports playing/paused. Stremio hands playback to Just Player (app_id com.brouken.player).
- automation.auto_intermission: playing → paused for 5 s, Stremio/Just Player, not during Rip and Tear → scene.intermission (3 s fade).
- automation.auto_showtime: → playing for 2 s, same conditions → scene.it_s_showtime (3 s fade).
- Note: HA also has media_player.4k_streamer and media_player.theater_room (Cast, both off); the live 4K Streamer is media_player.movie_room_tv.
- automation.movie_room_fast_check: every 2 s while media_player.movie_room_tv is on, homeassistant.update_entity on the ADB player. ADB options: get_sources off, screencap_interval 0 (each check ~1–2 s). Auto Intermission waits 3 s paused, Auto Showtime 1 s playing.
- script.intermission_smooth: Kasa bulbs (poster light, corner + floor lamps) that are off go on at 1% with no fade, then scene.intermission with a 3 s fade (Kasa flashes to its old brightness when told to fade up from off). Auto Intermission runs it the moment playback pauses; the worker runs it for the Intermission button (worker 2.9.2: any scene.X with a script.X_smooth). Fast check now every 1 s, max_exceeded silent.
- Smooth helpers rebuilt (generated from the scenes): script.it_s_showtime_smooth and script.intermission_smooth. Kasa bulbs going off fade to 1% then switch off (they remember 1%, so the next fade-up doesn't flash at the old brightness); Kasa bulbs coming on start at 1% then fade 3 s; Govee strips (no transition support) step in 8 jumps over ~3 s; everything else via scene.apply with a 3 s fade; then scene.turn_on (transition 0) so the scene counts as active. Intermission ceiling is warm white 2700 K at 90 again (breathe removed: it pulsed). Auto Showtime runs the Showtime helper. If a scene is edited in HA, rebuild its helper.
- Intermission: Lower Movie Screen Lights (Tuya, no transition) now 100% at 2700 K. Smooth helpers step any light without the transition feature (Govee 8 jumps × 350 ms; Tuya cloud 6 × 500 ms).
- Lower Movie Screen Lights (Tuya) stay dark in white/color_temp mode (likely RGB-only strip) while HA reports on: always use rgb_color for them. Intermission uses rgb [255,167,87] at 255. The ADB player flips to "off" briefly while paused (seen in history); harmless for the automations (they trigger on playing→paused and →playing).
- script.end_rip_and_tear (chaos off, Godzilla effect none, scene.delete rip_and_tear_restore) runs first in both _smooth helpers and from automation.rip_and_tear_ends_on_scene (any saved scene changing state). Worker 2.9.4 also stops TARS's cast song when a scene runs, and hides _smooth/_chaos/end_ scripts.
- App 2.16.2: voice media route primed in the power-on tap; watchdog switches to direct output if the player's clock doesn't move (logs "media route silent…").
- switch.bookshelf_display_lights (Kasa plug, basement; was switch.christmas_tree_lights): on in It's Showtime, Intermission, Movie Over, Basement Default (and their _smooth helpers' scene.apply); off in Late Night Vinyl; Rip and Tear turns it off and includes it in its snapshot (Stand Down restores it); Goodnight leaves it on (Mat's choice).
- Ending Rip and Tear resets light.light_bar (Batman Bookshelf: hs 238/100, bri 178) and light.h619z (Couch: effect none, rgb 71/255/71, bri 153) to their Basement Default look: Stand Down does it after the snapshot restore (replaced the old blue pin); script.end_rip_and_tear does it unless the scene taking over (field `scene`, passed by the automation and the _smooth helpers) includes that light.
- Goodnight: first step now targets an entity_id template (area lights of basement, studio, living_room, kitchen, back_deck, garage, bedroom, minus light.light_bar and light.h619z), so the Batman Bookshelf and Couch Lights stay on overnight, like the Bookshelf Display Lights.
- switch.basement_door_into_garage_light_switch: off in It's Showtime, Intermission (scenes + _smooth helpers), Movie Over, Basement Default, Late Night Vinyl and Goodnight; Rip and Tear turns it off and snapshots it (Stand Down restores it).
- Rip and Tear chaos now flickers light.h618f (ceiling), light.h619z (couch) and light.h612f (Godzilla), each its own random red/brightness per step; Godzilla's energetic effect step removed.
- Kasa fades in the _smooth helpers shortened so they finish with the rest: 2 s transitions (was 3), fade-out-to-1% then off after 2.2 s (was 3.3), 1% pre-step pause 150 ms (was 300).
- Rip and Tear chaos is now three parallel loops: Govee strips red flicker (150–500 ms); Kasa lights in basement/movie room/studio flash 10%↔100% at random, per light (350–900 ms, transition 0); Tuya lights there (cloud: light_bar, lower movie screen, Mac monitor) pulse 15%↔100% every 1.8–2.8 s. Light lists come from area_entities ∩ integration_entities at run time, so new bulbs join automatically.
- Fix: parallel branches share variables in HA scripts, so the Kasa and Tuya flash loops now use separate names (kasa_lights / tuya_lights); before, both flashed the Tuya list. Every flash also sends rgb_color [255,0,0] (Tuya drops to white mode on a brightness-only command).
- Rip and Tear also turns off switch.basement_basement_bookshelf_lights (Basement Bookshelf Lights plug) and snapshots it, so Stand Down restores it.
- automation.morning_lights ("Morning Lights"): Mon–Fri trigger 05:49, Sat–Sun 06:29 (trigger ids weekday/weekend) — Sink Light (Kasa) on at 1% if off, then fades to 100% over 59 s; a minute later (5:50 / 6:30) Living Room Floor Lamp (Tuya) on at its last setting.

## v2.17.1 (2026-12-03, worker v2.9.6): scene pill timing, Monstrum
- Pill lag: after a tap, `/home` and the 1.5 s refresh still reported the old scene (a `_smooth` helper calls scene.turn_on a few seconds after the worker returns), so `setHomeLights` overwrote the optimistic highlight and the pill only caught up on a later poll (60 s while dimmed). Now `runRoutine` sets `homeCache.pendingScene = {id, until: now + 20 s}`; `setHomeLights` keeps that id lit until a report agrees (then clears it) or it expires. `setLocal`, undo and a failed run clear it. Tests in panel_test ("stale report").
- Home Assistant (built in chat, not in this repo): `script.monstrum_scene` (field `monster`; per-monster basement looks + a couch-strip drift loop), `automation.monstrum_follow_the_music` (watches `sensor.mat_s_phone_last_notification` from the Android companion app, allow-listed to YouTube Music; Artificial Fear titles → monster; turns off `switch.basement_basement_bookshelf_lights`), `automation.basement_stop_monstrum_on_scene_change` (Basement Default / It's Showtime stop the drift; Basement Default re-applies couch green 71/255/71 @153). Worker v2.9.6 hides `script.monstrum_scene` from the buttons and from activeScene.
- Basement Default scene now sets the movie room to its Intermission values (Lower Movie Screen rgb 255/167/87 @255, ceiling h618f 2700 K @90, poster light studio_spotlight_2 2700 K @64). Edited through the config API, not live edit.
- Worker v2.9.7 (KV free-tier limits: 1,000 lists/writes/deletes and 100,000 reads a day): `mediaList()` was a KV list on every /home poll (8 s per open panel) and tripped Cloudflare's 50% warning. Now: index key `mediaidx` + 10-min isolate memory; KV list only if the index is missing; `/media` upload/delete call `mediaList(env, true)` to rebuild it. `lights:handAt`: reads reused 20 s per isolate (`handMem`), writes at most one per 10 s per isolate (reset after any scene so the next hand change is always written). Don't add per-poll KV operations without a cache.
- v2.17.2 (2026-12-04): just saying "Basement Default" made TARS send a big `<lights … power="off"/>` (incl. PC/mixing board and DAW outlets) plus the scene. `homeTagNow` now drops every outlet (`isOutlet`) from a multi-id light tag (logs "Left alone…", reportProblem); a single named outlet still switches. Prompt: TARS can't create/edit scenes; "create/make/set/start <scene>" = run it with the scene tag alone. Changing the prompt text breaks the prompt cache once.
- v2.17.3 (2026-12-04): song routines (Rip and Tear) are spoken as one word, `songLine(sc)` (the routine's name, "Rip and tear."; was "Engaged." in 2.17.3): in `ask()`, a `<scene>` tag whose script has media sets `songQuiet`, clears the clip batch, calls `convo.end()`; `say()` then speaks SONG_WORD once (nothing if speech already started) and drops the rest. Mat asked because TARS talked at length over the music (ducking it to 15%). Test in v2_test.py.
- v2.17.5 (2026-12-05): voiceRoute.setup() no longer makes the MediaStreamDestination while ctx.state !== "running": it connects direct, waits for statechange → running, then sets up the media route (fresh-launch silence on Android, ~50% of launches; the 2.16.2 currentTime watchdog can't see a silent-but-playing stream). Unconfirmed on Mat's phone; fallback is cfg.mediaRoute off. Test in v2_test.py 3b.
- v2.17.6 (2026-12-05): Android Auto test: both TEST SOUND beeps play and answers play, but "TARS online" was silent (2.17.5 made prime() a no-op while ctx was starting). prime() is now async: await ctx.resume(), finish the deferred media setup, el.play(), primedAt, release(8000). voiceRoute.warm() makes the boot line wait until the player has run ~1.5 s (Bluetooth/car wake-up). A Claude voice call mutes TARS in the car (call mode). Tests in v2_test.py 3b.
- v2.17.7 (2026-12-05): 2.17.6 didn't fix it (Android Auto, call ended, boot line silent, answers fine). `bootLine` (before the boot handler): unlock() makes a plain Audio element and plays a 50 ms near-silent WAV inside the tap; say() fetches the cached boot clip and plays it on that element (no robot filter, no analyser), falling back to speak(). prime() now release(0) right after play (only unlocks). voiceRoute.warm() is unused. If still silent in the car, next step is on-screen diagnostics at power-on.
- v2.17.8 + worker 2.9.8 (2026-12-05): search fixes (see CHANGELOG). I couldn't read Mat's log (no access code here), so the cause is a best guess: the "say Checking. before searching" prompt line. Worker logs search (refused + detail), search-skipped, search-paused; the page logs pause_turn. Check /logs for these if he still hears "I didn't actually search". pause_turn is not continued (the client keeps only text history).
- worker 2.9.9 (2026-12-05): FADE 2 s. setLights: on + transition + brightness_pct → reads each light's state; off lights with supported_features & 32 (transition) get turn_on 1%/transition 0, 150 ms, then the real turn_on. No brightness = plain turn_on with transition (Kasa fades in to its last level). Off = turn_off with transition (unchanged).
- Worker 2.9.10: makeBriefing gets the calendar via briefingCalendar() (grouped under "Today, Monday, December 7"-style headings, 12-hour times) plus dateKey() (8 days of ISO date = weekday), and the prompt says to copy weekdays from them. Before, bare ISO dates made the model put events on wrong weekdays.

## /ask and the watch (worker 2.10, Dec 13)
- worker/lib/brain.js: pure prompt/status/tag helpers (systemPrompt for device "watch", statusBlock, lightsText, parseTags, spokenText, calendarBody, confirmLine, forgetNotes). worker.js askTars() does the I/O.
- /ask body { text, history: [{role, text}] (last 8), persona: {humor, honesty, discretion}, device } → { text, joke, actions:[{type, ok, detail}] }. Non-streaming Claude with web_search (max 2); up to 3 Gmail rounds; tags run after (none if the answer came from email). Can't change settings or move/delete events (prompt says use the app). Scene with a song: cast to media_player.movie_room_tv if on; no auto Stand Down timer on the watch.
- /tts defaults to TARS's Fish voice (DEFAULT_VOICE, or env TARS_VOICE).
- Watch app: watch/ (Kotlin, Views, minSdk 30, compileSdk 34, AGP 8.5.2, Kotlin 1.9.24, Gradle 8.9 in CI). MainActivity (RecognizerIntent → /ask → /tts MediaPlayer; RemoteInput fallback; 5-min history; long-press TALK = SetupActivity; intent extras code/uplink/listen), TarsTileService (protolayout 1.2 / tiles 1.4), TarsComplicationService (SHORT_TEXT, MONOCHROMATIC_IMAGE, SMALL_IMAGE). .github/workflows/watch.yml builds on watch/** changes and replaces the watch-latest release (tars-watch.apk). Signing: debug key unless repo secrets WATCH_KEYSTORE_B64 / WATCH_KEYSTORE_PASS exist (creating them from this session was blocked by the safety check; Mat can add them).
- Watch build 5: in-app SpeechRecognizer (RECORD_AUDIO; popup only as fallback), ExoPlayer streaming GET /tts?text= with X-Access-Code (first audio ~0.7–0.9 s vs ~4 s whole clip), fixed debug key watch/app/debug.keystore (builds 1–3 were throwaway keys: one uninstall needed to move to 4+). Worker 2.10.1 added GET /tts.

## Shared TARS + watch build 9 (worker 2.11, app 2.18, Dec 13)
- KV "persona" {humor, honesty, discretion, at}: GET/POST /persona. Phone pushes on setSetting (debounced) and adopts the uplink's values on freshContext (every 60 s); /ask uses body.persona || KV.
- KV "convo": last 30 turns {role, text, device, at} with times kept increasing; GET /convo?since=, POST /convo {device, turns}. /ask uses turns from the last 15 min as history (else body.history) and appends its own exchange. Phone (shared object in index.html) records each finished exchange and imports device "watch" turns into history and the log (⌚).
- /ask stream: NDJSON {type:"sentence"} (brain.Sentencer: waits out half-written tags, mutes email lookups, "Dr." guard), then {type:"done", text, joke, actions, tail}. The last sentence goes out when Claude finishes; tail = confirmations (or everything if nothing was streamed).
- /home {scene, song:true}: stopCast for Stand Down, castSound for a routine with media.
- Watch: MainActivity rewritten (stream queue in one ExoPlayer, gen counter for stop, follow-up after "?", listen on ACTION_MAIN launch unless from Recents, GitHub release check every 12 h), SceneActivity (invisible, runs a scene), TarsScenesTileService (scenes cached 10 min in prefs).
- HA automation `rip_and_tear_song_ends` ("Rip and Tear: Stand Down when the song ends"): media_player.movie_room_tv leaves "playing", from_state media_content_id contains "/media/cast?", and rip_and_tear_chaos is on or scene.rip_and_tear_restore exists → script.stand_down. Mode single.
- HA web UI from the Mac is now http://homeassistant.local/ (port 80; 192.168.18.3 and :8123 no longer load).

## Watch plays routine songs when the TV is off (worker 2.12, watch build 11)
- Mat chose: Movie Room TV off → the song plays on the watch (option 3). SongService (foreground, mediaPlayback) plays the signed /media/cast link and runs the standDown scene when it ends or errors, or when its notification button is tapped; Stand Down run from the tile or via TARS just stops it (SongService.stop). MainActivity starts the song after TARS finishes talking (pendingSong in done()).
- HA's "song ends" automation only covers the TV; the watch covers its own playback. If the watch dies mid-song, the lights stay on Rip and Tear (no HA timer yet).

## Proactive TARS, timers, routines, location, band data (worker 2.13, app 2.19, watch build 12, Dec 13)
- Cron is now every minute (wrangler.toml). runSchedule: fireAlarms (KV "alarms"; due within 60 s are awaited and pushed on the dot; watch timers skipped), arrivalCheck (person.mat each minute, KV "loc:last" written on change only, welcome push 5 AM–11 PM, ≤1 per 3 h), leaveCheck every 5 min (own calendar only; Nominatim geocode cached 30 days in "geo:*", OSRM drive ×1.15; "leave:<id>:<start>" sent flags), mailCheck at minute%10==3 (settings.mail.q; "mail:seen" seeded silently on first run), briefings as before. Settings gained leave/mail/welcome; a one-time migration (s.v=2) turned the evening wrap-up on.
- lib/alarms.js (timers/reminders), lib/routines.js (HA automation builder, ids tars_*, alias "TARS: …"; list via /states, delete via DELETE /config/automation/config/<id>; whereIsMat), lib/band.js (Sheets values:batchGet on Progress Charts, Admin - Band Ninja, Raven Band Hub; the spreadsheet ids are NOT in the repo: KV settings.band {progress, admin, hub}, set via POST /settings, or BAND_* vars; nothing read is stored; tests use made-up student names only), lib/proactive.js (leave-by/mail/welcome helpers).
- New tags (both brains): <timer minutes label/> <timer cancel/>, <routine …/> (read back first, tag only after yes), <band topic block instrument/> (a lookup like <mail>; muted in the Sentencer). Page copies TIMERS_RULE/ROUTINES_RULE/BAND_RULE from brain.js: keep in step. /context feeds the page's status (timers, routines, location).
- HA: zone.school created (31.99597, -81.1164, 250 m). person.mat tracks device_tracker.mat_s_phone (Companion app).
- Google: scope now includes spreadsheets.readonly; Mat must reconnect (/google/connect) and paste the new GOOGLE_REFRESH_TOKEN, and enable the Google Sheets API in the Cloud project. Until then feat.band is false and TARS says the band sheets aren't connected.
- Interrupt by talking: phone `barge` (getUserMedia with echo cancelling, 600 ms echo calibration, 4 × 60 ms above 2.5× → stop + listen), watch Barge.kt (VOICE_COMMUNICATION + AEC, 12 × 20 ms). Both off by default (beta).
- Watch: Timers.kt (USE_EXACT_ALARM, TimerReceiver rings: 6 s buzz + alarm-sound notification; POST_NOTIFICATIONS asked when the first timer is set), listen window after every answer (5 s, quiet close, never the popup), random greeting on open.

## Timer countdown (app 2.19.2, worker 2.13.1, watch build 13)
- Watch: Prefs.timersJson [{id, at, label}] kept by Timers.set/cancel/receiver; MainActivity ticks every second while resumed (pill R.id.timer, reply bottom margin 62→86 dp while shown); onResume merges GET /alarms timers (phone ones too) with local ones in their last 90 s (the cron hands those off). Long-press cancels locally + POST /alarms {cancel: id}.
- Phone: phoneTimers (pills in #timerRow, ✕ → POST /alarms cancel); fed by /context timerItems (power-on, page visible again, each ask) and timerTag responses.
- askTars: `looked` flag: after a band/mail lookup the tail is the whole final answer (a pre-lookup sentence used to swallow it).

## Response-speed tracing (app 2.20.0, worker 2.14.0, watch build 15, Dec 13 late)
- Goal: find where the time goes between Mat finishing talking and TARS's voice starting, before tuning anything. Nothing was timed before this; the old "first sentence ≈ 1.3 s" was a one-off measurement.
- Device marks (ms from end of speech; else from recognition; else from ask start): `heard` (recognizer result), `sent` (request out), `token` (phone: first text delta), `sentence` (first sentence ready), `audio` (his voice actually playing; fillers excluded). Stages: listen = heard, prep = sent−heard (phone freshContext), think = sentence−sent, voice = audio−sentence, total = audio.
  - Phone: `perf` object in index.html. rec.onspeechend → recSpeechEndAt; rec.onend → recEndedAt. Marks in ask/say/playNext/LiveTake.audio. Typed turns aren't timed. A band/email lookup keeps the same trace (kind "lookup"). Server: `X-Claude-Ms` header from /chat (time to Claude's response headers; exposed via CORS).
  - Watch: inner class Trace in MainActivity (SystemClock.elapsedRealtime). onEndOfSpeech → tEnd, onResults → tHeard. Sent at first isPlaying (once the done line has arrived) or at done if voice already started; voice off → sent at done with voice:false. Uplink.postPerf.
- Worker: askTars records `timing` {context (the 12 parallel lookups before Claude), token, sentence, claude (first reply done), lookup, actions, total} and `kind` (plain/action/lookup/search), returned in /ask and the stream's done line. lib/perf.js cleans traces (devices phone/watch, known stages only, 0–120 s), keeps the last 100 in KV "perf", summarizes median and p90 ("slow") per device, overall and per kind.
- Routes: POST /perf (one trace), GET /perf (summary + text; `?raw=1` adds items; `?clear=1` empties). Phone Settings › RESPONSE SPEED: SHOW TIMES / START OVER.
- Suspects to check against the numbers: the recognizer's end-of-speech wait (listen), the uplink's context gathering on every watch turn (server.context), and Fish's first audio per sentence (voice).

## Raven Band Hub bridge (worker 2.28 / app 2.33 / Hub v126, Dec 15)
- Mat chose: needs + etiquette + open/close line (live pass-offs by voice later). The Hub stays "Execute as me, Only myself". Hub src/TarsBridge.js (private repo artificialfear/raven-hub-code): doPost {action: needs|etq|line|ping} → rbhTarsNeeds_ (server copy of the page's todayNeeds + stalled count), rbhTarsEtq_ (spoken name → tracker rows, one letter off allowed; >1 match → {ask, choices}; reason words → Key codes; add/remove/clear for today via rbhEtqLiveSet), rbhTarsLine_ (rbhLineSetOpen per class or all).
- TARS: worker/lib/hub.js. Google lets the POST through only with Mat's own token: /google/connect?for=hub (drive.readonly, Mat's personal Gmail = the Hub owner) → KV hub:refresh. The /exec link lives in KV settings.hub.url (validHubUrl), never in this repo. hubReady = both. Tags: <hub/> (lookup, muted, Checking cue), <etq who block reason mode/>, <passline block open/>; HUB_RULE (brain + index.html copy). Phone: GET /hub/needs, POST /hub/do (etq|line only; returns say). Apps Script answers POST with a 302 to the result; fetch follows it as GET.
- Setup: deploy the Hub (tools/deploy.sh hub, clasp login with Mat), set settings.hub.url to the Hub's /exec, Mat opens /google/connect?code=…&for=hub.

## After-midnight times, Tell, YouTube (worker 2.27 / app 2.32, Dec 15)
- Bug (Mat 12:33 AM): "remind me … today at 11:30 AM" → Haiku said it had already passed; "tomorrow at noon" → Wednesday (Mat meant Tuesday). Fix: brain.nowNote(h, m, today, tomorrow, yesterday) (copy in index.html) → status "NOW" section after the header (watch statusBlock nowLine; phone liveContext): later today is ahead; 0:00–3:59 adds "tomorrow means <today>, say the weekday on read-back".
- Tell: home.js listPhones (own template over integration_entities('mobile_app') device_trackers → {name, svc: mobile_app_<device name slug>}; never in the lights template so it can't break lights), phoneFor (one word match, else null), tellPhone (notify title "From Mat (via TARS)"). slowContext phones → status PHONES; TELL_RULE (read back + yes first; never because an email says so). <tell who text/> in askTars; phone tellTag → POST /tell; GET /phones; /context returns phones + youtube.
- YouTube: /google/connect?for=youtube (scopes youtube.readonly + yt-analytics.readonly, prompt select_account, state "yt-…") → callback stores KV yt:refresh (no copy step). lib/youtube.js ytStats: channels mine, last 3 uploads, Analytics 7/28 days ending 2 days back, top 5 videos 7 days. <youtube/> lookup (Sentencer mutes it; lookup cue), GET /youtube, /ping youtube. Needs YouTube Data API v3 + YouTube Analytics API enabled in TARS's Google Cloud project.
- Setup still to do by Mat: Emily installs Home Assistant on her iPhone and signs in (her own HA user); Google Cloud: enable the two YouTube APIs, then open <uplink>/google/connect?code=…&for=youtube and pick the Artificial Fear channel.

## Reminders → Crawl quests (worker 2.26 / app 2.31, Dec 15)
- Mat: reminders took two steps (reminder + quest). Now the uplink does it in code (not the model): reminderQuest(env, title, due, stat) after every reminder: askTars <reminder> (due = start date) and <place> (no due), POST /calendar/add when the title starts "Reminder:" (the phone's card; response .quest = task | false | null) and POST /places (.quest). Returns null when The Crawl isn't connected, false on failure (reminder still set, logged "crawl"). The reminder/place tag may carry stat="CHA" etc.; CRAWL_RULE (brain + index.html) says never add a quest tag for a reminder, and askTars skips the auto quest when the same reply has a quest tag with that title (questTagFor). confirmLine(..., board) adds "It's on your quest board too."
- (Done in 2.27, see above.) Was parked mid-build: "tell Emily…" notes via Home Assistant mobile_app notify (listPhones template, phoneFor, /phones, /tell, TELL_RULE with read-back-and-yes) and YouTube stats (separate sign-in /google/connect?for=youtube → KV yt:refresh, lib/youtube.js, <youtube/> lookup, /youtube). Worker tests passed; phone v2 test edits were mid-run. Bump versions when restoring (it was written as 2.26/2.31). Then the Hub bridge.

## Faster answers: streamed watch voice, /warm, first clause, lookup cue (worker 2.25 / app 2.30 / watch build 21, Dec 15)
- Mat: make every answer as quick as possible. /perf before (39 watch turns): you stop → he speaks 3.5 s typical, 5.1 s slow; voice 1.4 s (MP3 per sentence via GET /tts → ExoPlayer), think 1.5 s (context 0.4 s serial before Claude, first token 1.0 s, first sentence 1.2 s). Phone 2.0 s (already streams via /tts/live).
- Streamed watch voice: /ask with voice:"live" opens Fish live (worker/lib/livevoice.js LiveVoice) BEFORE askTars gathers context; Sentencer output (+ tail) → Fish text (flush after the first); Fish PCM → {type:"audio", rate, pcm base64} lines. 24000 Hz first (about half the bytes of 44.1k for the watch link; Fish hangs silently at 22050, checked Dec 15; 24000 and 44100 verified live), falls back to 44100 if Fish refuses or sends nothing in 5 s. After {type:"done", voice:"live"|"fail"} the stream stays open until Fish finishes → {type:"voice", state:"end"|"fail"}. Mid-answer failure → {type:"voice",state:"fail",audio}. Watch Voice.kt (AudioTrack MODE_STREAM, ×1.27 gain like the phone, odd-byte carry, hold while the clip plays); MainActivity liveOk/liveFailed: nothing heard yet → all sentences so far + tail go to the MP3 queue; some heard → that plays out, the rest waits (mp3Wait). Old uplink (no voice field in done) → MP3 path. Prefs.liveVoice + setup checkbox.
- /warm (watch onReadyForSpeech, ≥3 s apart): slowContext() (weather, calendars, HA lights/media/routines/location, gmail/band/crawl ready) → KV "ctx:warm" {at, homeOn, v}; askTars uses it when < 30 s old (timing.warm = 1); memory/persona/convo/alarms/places always fresh; any action deletes ctx:warm. If KV "claude:at" (set on every askTars Claude call) is > 4 min old, one max_tokens:1 call with the same system + tools re-primes the prompt cache. KV not Cache API: caches.default is a no-op on workers.dev.
- First clause: brain.earlyClause (copy in index.html): first chunk only, comma + 5 words, blocked by EARLY_BLOCK (I'll/let me/check/data/sheet/board/status…) and META_RE, not "1,250". Sentencer({early:true}) in askTars (follow-up too if nothing spoken); phone flushSentences (earlyTried).
- Lookup cue: askTars emits {type:"lookup", what} at the first band/quests/mail tag when nothing was spoken; watch plays a saved look_*.mp3 ("Checking." / "One moment." / "Pulling that up.", fetched once like greetings), live audio and MP3s wait for it (max 2.5 s).
- /tts/live start accepts rate (16000/22050/24000/44100, default 44100) for testing rates from the page.
- perf: traces carry path live|mp3 (+ summary "Streamed voice (n)" / "Voice by sentence (n)"); fetch/follow got names.
- Verify: after Mat uses build 21 for a while, GET /perf: watch "Streamed voice" total should be ~2 s; check /logs kind voice-live / warm for failures.

## Finish quests by voice, Rip and Tear safety net (worker 2.24 / app 2.29, Dec 14 night)
- <quest finish="walk Wolfie"/> (CRAWL_RULE in brain.js + index.html copy). crawl.js finishCrawlQuest: lists task docs (id from doc name, rev = max(j._rev, field _rev)), matchQuest (word overlap like The Crawl's own voiceMatch; ambiguous → "More than one quest could be that: A, B" spoken as a correction), skips done and resting repeats, PATCHes j with tarsDone + _rev+10 (updateMask j,_rev,at). /crawl/finish for the phone's questTag. The Crawl (its repo, js/09-actions.js tarsFinish, no version bump per Mat) completes flagged quests with completeQuest when visible and fresh. So it counts only once The Crawl opens.
- Home Assistant: new automation `rip_and_tear_safety_net` (created through the HA config API): script.rip_and_tear_chaos on for 10 min, or scene.rip_and_tear_restore exists with chaos and stand_down off for 2 min → script.stand_down. The existing chaos script already stops itself at ~20–30 min but never restored the lights. Closes the old "watch dies mid-song" known issue.
- Self-check fix 2.23.1: the Crawl check forced a token refresh with a future clock and Google rejected it; crawlToken(env, now, fresh=true) now.

## Place reminders, quests in briefings, self-check (worker 2.23 / app 2.28, Dec 14 night)
- Place reminders: worker/lib/places.js, KV "places" [{id,text,zone home|school,on arrive|leave,set}], 21-day expiry. Tag <place text zone on/> / <place cancel="…"/> (PLACES_RULE in brain.js, copy in index.html; watch prompt only when HA is set up, phone when feat.timers && feat.home). Route /places (GET, POST add/cancel). arrivalCheck: on any zone change (loc:last → person.mat state) firePlaces() pushes "TARS · Reminder" for arrive-here and leave-there ones, day or night. Listed in the status's TIMERS AND REMINDERS (askTars and /context). Depends on HA person tracking; untested on a real arrival yet.
- Briefings: makeBriefing reads crawlBoard() when crawlReady and adds QUEST BOARD to the prompt, with "one short sentence, skip habits/everyday routines". Untested live.
- Self-check: HEALTH (google = readAllCalendars 1 day, home = listHome, band = bandCheck A1, crawl = token) every 15 min (minutes % 15 === 8). KV "health" {k:{fails,told,error}}; push after 2 fails in a row 7:00–22:00, and a "back up" push. GET /health runs the checks now.

## Watch calendar changes, reminder alerts, "Copy that" (worker 2.22 / app 2.27, Dec 14 night)
- Mat asked the watch to move a reminder and it refused ("use the TARS app"). Now askTars builds calRefs ([e1]… for events with id+cal; briefingCalendar(events, today, refs) prints them and "(repeats)") and handles <change ref …/> (updateEvent, read back with brain.changeLine) and <cancel ref/> (deleteEvent; the prompt says to ask which event first and only tag after "yes"). No confirm card on the watch.
- updateEvent/deleteEvent now read the event first and return before/after ({title,start,allDay}); syncReminder() drops the old "Reminder: …" alert (alarms.dropReminder, exact text) and re-adds it at the new time. Used by /calendar/update, /calendar/delete (phone card) and the watch tags. Before this, a moved reminder still alerted at the old time.
- "Copy that": the persona used it as THE example of taking orders; replaced with "rare, never twice running, never tacked on". stripMeta drops a trailing "Copy that." after an answer; the Sentencer and the phone's say() skip a "Copy that." sentence after something was said.
- The phone "Claude 400 … text: Input should be a valid string" errors in /logs (Dec 14 03:43/03:51 UTC) were from 2.19.0, already fixed in 2.19.1; none since.

## Cold band sheets (worker 2.21, Dec 14 night)
- After the no-search fix, band answers were 2–3 s except the first one after a few idle minutes (~12.7 s in "lookup"); Mat confirmed later ones were fast. The Google token is already warm (every turn reads the calendar first), so the cold part is Google Sheets loading the big spreadsheets. band.js bandWarm() reads A1 of progress/admin/hub; runSchedule runs it when minutes % 4 === 1 between 6:00 and 22:00 local. Nothing stored (Mat's rule). askTars timing now has fetch (sheet/board read) and follow (Claude's second pass) and logs kind "slow" when lookup > 6 s: check /logs if it recurs.

## Misheard band questions (worker 2.20 / app 2.26 / watch build 20, Dec 14 night)
- The watch transcribed "first chair flute" as "first share flute"; Haiku didn't emit <band/> and said it didn't have the roster. BAND_RULE (brain.js + index.html copy) now names common mishearings, says to look up anything that could be about the band, and forbids "I don't have the roster in front of me". Watch: RecognizerIntent.EXTRA_BIASING_STRINGS (API 33+) with MainActivity.BIAS (chairs, pass-offs, instruments, blocks, scenes, quest board). Add words there as new mishearings turn up.

## Band answers slow (worker 2.19 / app 2.25, Dec 14 night)
- /perf showed band lookups (sheets) take 0.5–0.7 s, but on some turns the lookup step was ~11.5 s: the follow-up Claude call still had the web_search tool, and Haiku sometimes searched after getting the sheet data. run(onText, { noSearch }) drops tools on every follow-up (band, quests, mail); the phone's follow-up /chat sends search:false when opts.mailData. Band/quest follow-ups are now streamed through a fresh Sentencer (`follow`), so sentences are spoken as written; the done line's tail is then only the extra lines. Mail follow-ups stay unstreamed (fromMail rules).
- Check after a day: GET /perf?raw=1, kind "lookup", server.lookup should be ~1–2 s.

## Watch build 19 (Dec 14 night): timer ring in the app, live tile ring
- Mat: the tile ring didn't move, and he wanted it in the app too. Tiles only refresh when Wear OS allows (freshness/requestUpdate aren't honored often), so the tile's countdown now uses protolayout dynamic data: secsLeft = platform time → durationUntil(end).toIntSeconds(); the ArcLine length is a DegreesProp with that dynamic value (AngularLayoutConstraint 360) and the minutes Text is a dynamic StringProp (constraint "00"); static values are the fallback. Hour-plus timers keep a static h:mm.
- App: TimerRingView (Face.kt), full-screen behind everything in activity_main.xml; tick() calls ring.show(at, from); it redraws ~30 fps while a timer runs (5 dp track #242424, amber arc from 12 o'clock, clockwise). The timer pill stays.

## Watch build 18 (Dec 14 night): staging, wrist-down fixes, new tile
- Layout: MainActivity.face() now calls stage(big) — LISTEN/THINK scale the SlabsView ×1.9 and move it down 48 dp, move the status 72 dp down (12 sp, 2 lines; your partial words, no "Listening…"), fade the reply ScrollView and joke dot out; SPEAK/IDLE put them back (250 ms). Header is 6 dp lower than build 17 (slabs 20 dp, status 58, reply 74). Button: mic_quiet grey outline DONE (listening; tap = stopListening) / STOP (thinking); mic_speak amber outline STOP; mic_bg amber TALK. The LISTENING pulse is gone (Mat: redundant with the slabs). Mockups: canvas artboards Layout18 and Tiles.
- Wrist-down bug (Mat: "he doesn't respond, then the white Google mic screen comes back"): onStop used to stopAnswer() and recognizer.cancel(); the cancel's error then hit the onError fallback listenPopup(). Now onStop only stops the answer if isFinishing, calls recognizer.stopListening() (keep what was heard), sets `backgrounded`; onError never opens the popup unless the activity is RESUMED and not backgrounded.
- Tile (TarsTileService, "Monolith" + "Countdown"): runs on an executor; no timer → slabs (18×88 dp, amber strip), ArcText "TARS" at the top, TALK pill, next timed event (Uplink.events() = GET /calendar?days=2, cached 15 min in Prefs.eventsJson/eventsAt; "NEXT · TITLE 3:15 PM" or "TOMORROW · …"), freshness 15 min. A running timer → grey full ring + amber ArcLine sweep = 360 × left/total (total from WatchTimer.from: Timers.save keeps the first known start; phone timers use the uplink's `set`), minutes left, label, "ENDS h:mm"; freshness 60 s, and Timers.save calls TileService.getUpdater().requestUpdate() when the list changes.

## The Crawl quests (app 2.22.0, worker 2.16.0, Dec 14)
- Reading (worker 2.17 / app 2.23): tag <quests/> (alone) is a lookup like <band/>: worker askTars loop and the phone's runMail (req.crawl) fetch crawlBoard() → boardText(): open quests grouped Overdue / Due today / No due day / Next 7 days (capped 15 each) / "Later than that: N"; done quests skipped; repeating quests show "routine", habits "habit"; steps as n/m. GET /crawl/board returns it. Same CRAWL_SA roles (Cloud Datastore User covers reads). A board answer may still carry action tags (it's Mat's own data, not email).
- FORMAT (worker 2.18): The Crawl stores a quest doc as { _rev, j: JSON.stringify(quest incl. id), at: serverTimestamp } (its ser()/de() near src/crawl.html:13338) and reads a doc without a j string as plain fields. Before 2.18 the board read plain fields only, so it saw nothing but TARS's own quests. crawl.js taskOfDoc() unpacks j; docOfTask() writes the same shape. The tasks collection holds ~390 docs, mostly finished ones (done:true). GET /crawl/board?raw=1 lists them (title/done/due/rec/habit/keys).
- Narration filter (worker 2.18 / app 2.24): Haiku 5.5 sometimes wrote its plan as a sentence before a lookup tag or alongside the answer, and the streamer spoke it. Voice rule "Never narrate your process…" in brain.js and index.html, plus META_RE / stripMeta (brain.js, copy in index.html) dropping such sentences in Sentencer, final text and the phone's say()/shown. Tests list what it must keep ("I'll remind you at four").
- VERIFIED Dec 14 evening: Mat set it up (limited service account tars-quests@the-crawl-4a1d6 with Cloud Datastore User + Firebase Authentication Viewer; key in secret CRAWL_SA; linked as "Mat Graham") and added quests by voice on both phone and watch. The first key (id 286e0450…) was accidentally uploaded to the chat; Mat was told to delete it and use a new one.
- TARS adds quests to Mat's board in The Crawl (artificialfear/the-crawl, Firebase project the-crawl-4a1d6). The Crawl stores each quest as its own doc, data/users/<uid>/player/tasks/<id>, with no revision guard, and every open app listens to that collection, so nothing in The Crawl's code had to change.
- worker/lib/crawl.js: service-account JWT (RS256 via WebCrypto, scope cloud-platform) → access token (cached ~1 h); `crawlFindUid` (Identity Toolkit accounts:lookup by email); `crawlTask` builds the doc like The Crawl's addQuest(): {title ≤140, effort 1–5 (from size, else from est: ≤10→1, ≤30→2, ≤90→3, else 4; never 5 unless size="5"), est snapped to EST_OPTIONS (default 15), stat STR/INT/CON/DEX/CHA (else INT), due YYYY-MM-DD or null (past → today), done:false, created ms, _rev:1, src:"tars"}; `addCrawlQuest` POSTs to Firestore REST with documentId = "t"+base36 time+4 random (The Crawl's newId format). Keep in step with src/crawl.html (EFFORT, STATS, EST_OPTIONS, addQuest).
- Not done by TARS-added quests (they skip addQuest): The Crawl's "added" counters (player.adds, bump("added")), the add quip, and learnQuest. Repeats/habits aren't supported by the tag.
- Secret CRAWL_SA = the whole service-account JSON. Mat adds it himself (Cloudflare → tars-uplink → Settings → Variables and Secrets → Add → Secret); never ask for or handle the key. KV settings.crawl = {uid, name}, set by POST /settings {crawl:{email}} (looked up) or {crawl:{uid}}, or {crawl:{clear:true}}. Phone Settings › THE CRAWL (email + LINK, status from GET /crawl).
- Brain: CRAWL_RULE (brain.js, copy in index.html: keep in step like TIMERS/ROUTINES/BAND), tag <quest title due est stat size/>, on only when crawlReady (key + uid): /ping, /context and askTars all report `crawl`. Speak now, correct after: a failed add adds crawlFailLine ("Correction: “X” didn't make it onto your quest board.") to the watch tail; the phone's questTag POSTs /crawl/add and uses correctAfterSpeech(j.say).

## Read-back, watch cues, animated slabs (app 2.21.0, worker 2.15.0, watch build 16, Dec 13 late)
- Mat chose "speak now, correct after" for light changes (no added delay before he talks). lib/home.js `checkLights(env, ids, on)` polls /states/<id> at 0.6/1.5/3.0 s (`checkTiming.waits`, zeroed in tests) and returns {ok, bad:[{id,name,state: on|off|offline}]}. brain.js `checkLine(bad, okCount, on)` → "Correction: X didn't answer. Y is still on. The rest are off." askTars: after each lights tag, a failed read-back adds act("check", false) and the line to `extra` (spoken in the tail). /home POST with `check: true` (only the phone's voice homeTag sends it; panel taps don't) returns `check {ok, bad, say}`; the phone's correctAfterSpeech() waits for his speech to finish, then logs and speaks it. Scenes and undo aren't read back (a scene has no single "right" state).
- Watch Cue.kt: generated PCM notes (AudioTrack, USAGE_ASSISTANCE_SONIFICATION, 22.05 kHz) + predefined haptics. LISTEN at onReadyForSpeech, HEARD at a non-blank result, FAIL on no match/network/uplink error/player error/any "✗" action. Prefs.sounds (default on; setup checkbox); buzzes always.
- Watch Face.kt: SlabsView (FaceState IDLE/LISTEN/THINK/SPEAK; LISTEN uses onRmsChanged; SPEAK flicker is synthetic, not the real voice level; IDLE redraws at ~20 fps) . ArcTextView (curved status on the top arc) was removed in build 17: Mat saw it run together and cut off on the watch. The status is the plain 10 sp line again, at 52 dp under the slabs (54×38 dp at 14 dp); reply ScrollView top margin 68 dp; status text turns white while listening. MainActivity.face(state) sets slabs, arc colour and TALK (mic_listening now bright amber + scale pulse, mic_wait, mic_speak). 

## Session handoff (Dec 13, 2026, late)
- Versions: phone 2.33.1, worker 2.28.0, watch build 21 (build 14 confirmed installed by Mat; 15 = response-speed tracing; 16 = cues, read-back, animated slabs; 17 = curved status removed after Mat saw it cut off).
- Verified live: shared persona/convo, watch streaming, Scenes tile, watch plays the routine song when the Movie Room TV is off then Stand Down, HA automation rip_and_tear_song_ends, timers/reminders + countdown pills, routines by voice (create/list/delete), location (person.mat, zone.school), Raven Band data (Google reconnected with Sheets; Mat confirmed), email alerts, welcome home, greetings, minute cron.
- Correction: the evening wrap-up is NOT verified. It shipped after 8:30 PM on Dec 13, so it has never fired. Test it by setting the time a couple of minutes ahead in phone Settings (it fires in a 30-min window, once per day via "sent:evening"), then set it back to 8:30 PM.
- Built but not yet verified on a device: evening wrap-up, interrupt-by-talking (beta, off by default), watch 5 s listen window, optional spoken watch greeting (build 14), leave-by alerts (need a real event with an address), response-speed tracing (build 15 / 2.20.0), watch cues + animated slabs + light read-back (build 16 / 2.21.0 / worker 2.15.0).
- Design: watch "animated slabs" mockup (idle/listening/thinking/speaking; status text curved along the top edge; TALK changes per state) on a Claude design canvas: https://claude.ai/artifact/Q1UG7JGKHYHLC22QvYEk2M. Built in watch build 16.
- Measured cost: band question ≈ $0.0005–0.0012, web search ≈ $0.012, plain reply ≈ $0.0004; ≈ $0.21 this month over 168 replies.
- Decisions: proactive features are notifications, not speech (the evening wrap-up opens a card with PLAY). Wake word stays off; no "Hey TARS" station. Band data is pass-offs, rosters/chairs and events, read fresh and never stored, and a grade means both its blocks. With the TV off, the song plays on whichever device started it. The watch greeting is text by default, with a spoken toggle.
- Public repo: never commit student names, sheet IDs, tokens or home coordinates (band sheet IDs live in KV settings.band).
- Known issues: leave-by has no live traffic; the sccpss.com email rule may be noisy; no HA backup timer if the watch dies mid-song; evening days aren't editable in the app; the old "Stand Down button missing" question (which screen) was never answered.
- Next: install build 15, use TARS normally for a day, then read Settings › RESPONSE SPEED (or GET /perf) and fix the slowest stage; test the evening wrap-up; test the greeting toggle, listen window and countdown on the watch; build the animated slabs if Mat approves the mockup; tune leave-by/email after real alerts; maybe an HA safety timer for Rip and Tear and editable wrap-up days. Watch face is parked.

## Crew features (worker 2.37 / app 2.41, 2026-12-16)
- worker/lib/notes.js (KV "rehearsal", "running"), worker/lib/patterns.js (reads the band sheets and the etiquette tracker; KV "hub:show" holds
  events, open checklist tasks and piece titles, never students). Tone, cue and callback rules are pure functions at the end of brain.js.
- Status sections: REHEARSAL NOTES, RUNNING JOKES, MOOD, and BEFORE HE STARTS (the cue). The phone gets them from /context.
- Routes: /notes, /patterns, /running. Tags: <note>, <patterns/>, <bit>, <movie>.
- Patterns are never spoken unprompted (Mat turned heads-ups off).

## Home Hub link (worker 2.38 / app 2.42, 2026-12-16)
- worker/lib/hub.js houseCall/houseBody/houseSay; KV settings.house.url (never in this repo) and KV house:items (names, 12 h).
- Connect: deploy TarsBridge.gs as its own web app (Execute as Me, Only myself), then POST /settings { house: { url } }. { house: { clear: true } } turns it off.
- Mat plans to rework the Home Hub app itself in another chat; TarsBridge.gs depends on the Code.gs functions listed at its top.

## Vinyl and cooking (worker 2.39 / app 2.43, 2026-12-16)
- vinyl.js reads Records by column position (A..I, R..V, Y, and M for track lists): if the Vault's columns ever move, fix readVault. Spins go to the
  Vault's /exec with the passcode; Vault code unchanged. Routes: /vinyl, /vinyl/code, /cook.
- cook.js: KV "cook" lasts 3 h after the last step. The recipe comes from Claude as tool data (RECIPE_TOOL) or a page's JSON-LD Recipe.

## Faster Home Hub answers (worker 2.40 / app 2.44, 2026-12-17)
- hub.js shoppingList() reads Shopping!A:B with the read-only Google sign-in when settings.house.sheet is set (POST /settings { house: { sheet } };
  never in this repo), else asks the script. If the Shopping tab's name or first two columns change, fix it there.
- brain.js asksShopping / asksDue are the reflexes, shoppingSay the wording, houseLikely the early read in askTars.
- Worker 2.41: what's due is read from the Sheet as well (houseStatus). It finds columns by heading, so columns can move but not be renamed
  (ID, Pet, Item, Task, Frequency (days), Last Done, Next Due, Active). If tarsHouse_ in TarsBridge.gs is reworded, change houseText to match.
