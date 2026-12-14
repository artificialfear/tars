# TARS — handoff notes

Voice assistant with a TARS (Interstellar)-style personality. A static page on GitHub Pages plus a Cloudflare Worker that holds the keys.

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
`node tests/worker_test.mjs` (worker routes with fake Google/Claude/Fish/KV, push encryption, cron), `node tests/calendar_test.mjs` (iCal parsing), `python3 tests/v2_test.py` (v2 page features incl. a mocked live-voice WebSocket), `python3 tests/panel_test.py` (panel mode: tiles, drag-to-dim, color drawer, Stand Down, layouts), `python3 tests/voice_test.py` (conversation mode and wake word), and `python3 tests/smoke.py`: Playwright with mocked Worker routes and a tone MP3 fixture. It covers setup, the voice-library build, local commands, tag parsing, sentence chunking (abbreviations, decimals), history, theme, and mobile. Screenshots go to `tests/shots/` (gitignored).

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
- Home Assistant UI on Mat's Mac: http://192.168.18.3/ (homeassistant.local:8123 does not load from the Mac).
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
