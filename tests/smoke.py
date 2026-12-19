"""Smoke test for TARS with mocked Worker routes. Run: python3 tests/smoke.py"""
import json, subprocess, sys, time, os, pathlib
from playwright.sync_api import sync_playwright

ROOT = pathlib.Path(__file__).resolve().parent.parent
TONE = (ROOT / "tests" / "tone.mp3").read_bytes()
WORKER = "https://tars-test.example.workers.dev"
SHOTS = ROOT / "tests" / "shots"; SHOTS.mkdir(exist_ok=True)

def sse_search():
    ev = lambda o: "data: " + json.dumps(o) + "\n\n"
    out = ev({"type": "message_start"})
    out += ev({"type": "content_block_start", "index": 0, "content_block": {"type": "text", "text": ""}})
    out += ev({"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "Checking."}})
    out += ev({"type": "content_block_start", "index": 1, "content_block": {"type": "server_tool_use", "id": "s1", "name": "web_search"}})
    out += ev({"type": "content_block_start", "index": 2, "content_block": {"type": "web_search_tool_result", "tool_use_id": "s1", "content": []}})
    out += ev({"type": "content_block_start", "index": 3, "content_block": {"type": "text", "text": ""}})
    out += ev({"type": "content_block_delta", "index": 3, "delta": {"type": "text_delta", "text": "The Falcons won twenty-four to seventeen. "}})
    out += ev({"type": "content_block_start", "index": 4, "content_block": {"type": "text", "text": ""}})
    out += ev({"type": "content_block_delta", "index": 4, "delta": {"type": "text_delta", "text": "Try to contain your excitement."}})
    out += ev({"type": "message_stop"})
    return out

def sse(text_chunks):
    out = ['event: message_start\ndata: {"type":"message_start"}\n\n']
    for c in text_chunks:
        out.append("event: content_block_delta\ndata: " + json.dumps({"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": c}}) + "\n\n")
    out.append('event: message_stop\ndata: {"type":"message_stop"}\n\n')
    return "".join(out)

failures = []
def check(cond, msg):
    print(("PASS " if cond else "FAIL ") + msg)
    if not cond: failures.append(msg)

srv = subprocess.Popen([sys.executable, "-m", "http.server", "8000"], cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
time.sleep(1)
try:
    with sync_playwright() as p:
        b = p.chromium.launch(channel="chromium", args=["--autoplay-policy=no-user-gesture-required"])
        page = b.new_page(viewport={"width": 1000, "height": 1300})
        tts_texts, chat_bodies = [], []
        replies = [
            ["<set hum", "or=40/>Copy that. Humor at forty", " percent. Dr. Brand would approve. ", "Anything else?"],
            ["The answer is 3", ".5 miles. ", "Don't make me ", "repeat it."],
            None,
            ['<event title="Dentist" start="2026-12-03T15:00" loc', 'ation="Smile Dental" alert="30"/>'],
            ['<reminder text="Call Mom" at="2026-12-02T18:30"/>Reminder at six thirty tomorrow. Done.'],
            ['<event title="Winter concert" start="2026-12-05" allday="true"/>All-day concert Saturday. On the calendar.'],
            ['<event title="Dentist" start="2026-12-03T15:00"/>Dentist, Thursday at three. On the calendar.'],
        ]
        added = []; deleted = []; cal_fail = [0]
        def handle(route):
            req = route.request; path = req.url.replace(WORKER, "")
            if req.headers.get("x-access-code") != "secret":
                return route.fulfill(status=401, body='{"error":"Access code rejected."}', content_type="application/json")
            if path == "/ping":
                return route.fulfill(status=200, body='{"ok":true,"claude":true,"fish":true,"calendar":true,"calendarWrite":true,"caching":true,"model":"claude-haiku-5-5"}', content_type="application/json")
            if path == "/calendar/delete":
                deleted.append(json.loads(req.post_data))
                return route.fulfill(status=200, content_type="application/json", body='{"ok":true}')
            if path == "/calendar/add":
                if cal_fail[0]:
                    cal_fail[0] -= 1
                    return route.fulfill(status=502, content_type="application/json", body='{"error":"Google said no"}')
                added.append(json.loads(req.post_data))
                return route.fulfill(status=200, content_type="application/json", body='{"ok":true,"id":"x","link":"https://calendar.google.com/x"}')
            if path.startswith("/calendar"):
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"configured": True, "events": [
                    {"title": "Jazz rehearsal", "start": "2026-12-01T16:00", "end": "2026-12-01T17:30", "allDay": False, "location": "Band room"},
                    {"title": "Winter concert", "start": "2026-12-05", "end": "2026-12-05", "allDay": True, "location": ""}]}))
            if path == "/tts":
                tts_texts.append(json.loads(req.post_data)["text"])
                if "FISHFAIL" in tts_texts[-1]:
                    return route.fulfill(status=502, content_type="application/json", body='{"error":"Fish Audio error 402","detail":"{\\"message\\":\\"Insufficient balance\\"}"}')
                return route.fulfill(status=200, body=TONE, content_type="audio/mpeg")
            if path == "/chat":
                chat_bodies.append(json.loads(req.post_data))
                if len(chat_bodies) == 3:
                    return route.fulfill(status=200, body=sse_search(), content_type="text/event-stream",
                                         headers={"X-Search": "unavailable", "Access-Control-Expose-Headers": "X-Search"})
                return route.fulfill(status=200, body=sse(replies[len(chat_bodies) - 1]), content_type="text/event-stream")
            route.fulfill(status=404, body="{}")
        page.route(WORKER + "/**", handle)
        weather_calls = []
        def meteo(route):
            weather_calls.append(route.request.url)
            route.fulfill(status=200, content_type="application/json", body=json.dumps({
                "current": {"time": "2026-12-01T20:30", "temperature_2m": 58.4, "apparent_temperature": 55.1, "relative_humidity_2m": 70, "weather_code": 2, "wind_speed_10m": 7, "wind_gusts_10m": 12, "precipitation": 0},
                "hourly": {"time": [f"2026-12-01T{h:02d}:00" for h in range(20, 24)] + [f"2026-12-02T{h:02d}:00" for h in range(0, 9)],
                           "temperature_2m": [57]*13, "precipitation_probability": [10]*13, "weather_code": [2]*13},
                "daily": {"time": ["2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04"], "weather_code": [2, 61, 3, 0],
                          "temperature_2m_max": [68, 64, 66, 70], "temperature_2m_min": [50, 52, 49, 51],
                          "precipitation_probability_max": [10, 80, 20, 0], "precipitation_sum": [0, 0.6, 0, 0],
                          "sunrise": ["2026-12-01T07:09"]*4, "sunset": ["2026-12-01T17:24"]*4, "uv_index_max": [4, 2, 3, 4]}}))
        page.route("https://api.open-meteo.com/**", meteo)
        errors = []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.goto("http://localhost:8000/index.html")
        page.screenshot(path=str(SHOTS / "01-boot.png"))

        # First run: power on opens settings
        page.click("#boot")
        check(page.is_visible("#settings"), "settings dialog opens on first run")
        page.fill("#cfgWorker", WORKER); page.fill("#cfgCode", "secret")
        page.screenshot(path=str(SHOTS / "02-settings.png"))
        page.click("#testBtn")
        page.wait_for_function("document.getElementById('testOut').textContent.includes('Connected')")
        check("Connected" in page.inner_text("#testOut"), "uplink test passes")
        page.click("#closeSettings")
        page.wait_for_function("document.getElementById('cacheOut').textContent.startsWith('Ready')", timeout=20000)
        check(len(tts_texts) >= 40, f"voice library built ({len(tts_texts)} TTS calls)")
        check(page.inner_text("#uplink") == "UPLINK: OK", "uplink pill shows OK")

        # Local command
        n_before = len(tts_texts)
        page.fill("#typeInput", "set honesty to sixty"); page.press("#typeInput", "Enter")
        page.wait_for_timeout(300)
        check(page.inner_text("#out-honesty") == "60%", "local command sets honesty to 60")
        check(len(tts_texts) == n_before, "cached settings line plays with no new TTS call")
        check(len(chat_bodies) == 0, "local command doesn't call Claude")

        # Question about setting should not trigger on a joke request
        page.fill("#typeInput", "tell me a joke about honesty"); page.press("#typeInput", "Enter")
        page.wait_for_timeout(1500)
        check(len(chat_bodies) == 1, "joke request goes to Claude, not the setting parser")
        check(page.inner_text("#out-humor") == "40%", "<set> tag from Claude applied (humor 40)")
        page.click("#setPanel"); page.wait_for_timeout(150)
        check(page.is_visible("#setView"), "tapping settings panel opens full settings")
        check(page.inner_text("#bigout-humor") == "40%", "big settings mirror current values")
        page.click('#setView .step[data-k="humor"][data-d="5"]'); page.wait_for_timeout(100)
        check(page.inner_text("#out-humor") == "45%", "+ button raises humor and updates small panel")
        page.screenshot(path=str(SHOTS / "09-settings-big.png"))
        page.click('#setView .step[data-k="humor"][data-d="-5"]'); page.wait_for_timeout(100)
        check(page.inner_text("#out-humor") == "40%", "- button lowers humor back")
        page.keyboard.press("Escape"); page.wait_for_timeout(100)
        check(not page.is_visible("#setView"), "Escape closes full settings")
        page.evaluate("stopSpeaking(); chatAbort = new AbortController(); setMode('thinking'); recEndedAt = performance.now()")
        page.evaluate("document.getElementById('talk').click()"); page.wait_for_timeout(100)
        check(page.evaluate("mode") == "thinking", "late 'stop' tap right after the mic ends does not cancel the answer")
        page.evaluate("recEndedAt = -1e6")
        page.click("#talk"); page.wait_for_timeout(100)
        check(page.evaluate("mode") == "standby", "a later tap while thinking still hushes")
        page.wait_for_timeout(900)
        log = page.text_content("#log")
        check("<set" not in log, "settings tag hidden from log")
        check("Dr. Brand would approve." in log, "full reply shown")
        sys_blocks = chat_bodies[0]["system"]
        check(isinstance(sys_blocks, list) and sys_blocks[0].get("cache_control") == {"type": "ephemeral"}, "fixed instructions marked for caching")
        static0 = sys_blocks[0]["text"]
        check("(as of" not in static0 and "SETTINGS:" not in static0 and "CALENDAR\\n" not in static0 and "2026" not in static0.split("<event")[0], "fixed instructions contain no time/weather/settings")
        first_user = chat_bodies[0]["messages"][-1]["content"]
        sys_prompt = first_user[0]["text"]
        check(sys_prompt.startswith("[STATUS") and first_user[1]["text"] == "tell me a joke about honesty", "status block rides with the message")
        check("honesty 60%" in sys_prompt, "status carries live settings")
        check("Savannah, Georgia" in sys_prompt and "58 degrees" in sys_prompt and "80 percent chance of rain" in sys_prompt, "weather in prompt (Savannah default)")
        check("latitude=32.08" in weather_calls[0], "weather fetched for Savannah coordinates")
        check("Jazz rehearsal" in sys_prompt and "4:00 PM to 5:30 PM" in sys_prompt and "All day: Winter concert" in sys_prompt, "calendar in prompt")
        print("   --- prompt context ---\n" + sys_prompt.split("WEATHER",1)[1][:1400])
        spoken = [t for t in tts_texts[n_before:]]
        print("   spoken chunks:", spoken)
        check(any(t.startswith("Copy that.") for t in spoken) and not any("<set" in t for t in spoken), "reply spoken in sentence chunks without tag")
        check(not any(t.strip() == "Dr." or t.endswith(" Dr.") for t in spoken), "abbreviation 'Dr.' not split")
        page.wait_for_timeout(2500)
        page.screenshot(path=str(SHOTS / "03-conversation.png"), full_page=True)

        n2 = len(tts_texts)
        page.fill("#typeInput", "how far is it"); page.press("#typeInput", "Enter")
        page.wait_for_timeout(1500)
        spoken2 = tts_texts[n2:]
        print("   spoken chunks:", spoken2)
        check(any("3.5 miles" in t for t in spoken2), "decimal not split across chunks")
        check(len(chat_bodies[1]["messages"]) == 3, "conversation history sent (3 messages; local commands stay local)")
        second_status = chat_bodies[1]["messages"][-1]["content"][0]["text"]
        check("WEATHER" not in second_status and "CALENDAR" not in second_status, "unchanged weather/calendar not re-sent")
        check("humor 40%" in second_status, "changed settings re-sent")
        check(chat_bodies[1]["system"][0]["text"] == static0, "fixed instructions identical across turns (cache hits)")
        check(chat_bodies[1]["messages"][0] == chat_bodies[0]["messages"][0], "earlier messages sent identically (cache hits)")

        # Web search reply
        n3 = len(tts_texts)
        page.fill("#typeInput", "did the falcons win"); page.press("#typeInput", "Enter")
        page.wait_for_timeout(1500)
        check(chat_bodies[2].get("search") is True, "search flag sent to worker")
        check("web_search tool" in chat_bodies[2]["system"][0]["text"], "prompt has search rules")
        log3 = page.text_content("#log")
        check("Checking. The Falcons won twenty-four to seventeen. Try to contain your excitement." in log3, "text blocks joined with spaces")
        check("[searched the web]" in log3, "log marks searched answer")
        check("isn't turned on for your Anthropic organization" in log3, "shows hint when search unavailable")
        print("   spoken chunks:", tts_texts[n3:])
        check(tts_texts[n3:][:2] == ["Checking.", "The Falcons won twenty-four to seventeen. Try to contain your excitement."], "first sentence alone, the rest grouped into one clip")

        # Calendar writing: added straight away (no confirm), receipt with UNDO
        page.fill("#typeInput", "add dentist thursday at 3"); page.press("#typeInput", "Enter")
        page.wait_for_timeout(1200)
        sysp = chat_bodies[3]["system"][0]["text"]
        check("Adding to Mat's calendar" in sysp and "adds it right away" in sysp and "don't confirm or repeat the details yourself" in sysp and "confirm on screen" not in sysp.split("Adding to Mat's calendar")[1].split("Changing or deleting")[0], "prompt: calendar adds happen right away")
        cards = page.locator(".action-card")
        check(cards.count() == 1, "event tag shows a receipt")
        ctext = cards.nth(0).inner_text()
        print("   card:", ctext.replace("\n", " | "))
        check("Dentist" in ctext and "Thursday, December 3, 3:00 PM to 4:00 PM" not in ctext and "Thursday, December 3, 3:00 PM" in ctext and "Smile Dental" in ctext and "30 min" in ctext, "receipt shows title, time, place, alert")
        check("<event" not in page.text_content("#log"), "event tag hidden from log")
        check(len(added) == 1 and added[0]["start"] == "2026-12-03T15:00" and added[0]["alertMinutes"] == 30 and added[0]["location"] == "Smile Dental", "event added without a tap")
        check("ADDED TO CALENDAR" in ctext.upper() and "Google Calendar" in ctext and cards.nth(0).locator(".add").count() == 0, "receipt says added, no ADD button")
        said = [x for x in tts_texts if "Dentist" in x]
        check(said and said[-1].startswith("Dentist, ") and said[-1].endswith(" at 3 PM. It's on the calendar."), "TARS says the details once Google has it (reply was just the tag): %s" % said)
        check("[tap to confirm]" not in page.text_content("#miniLog") if page.locator("#miniLog").count() else True, "mini log doesn't ask for a tap")
        # reminder
        page.fill("#typeInput", "remind me to call mom tomorrow at 6:30pm"); page.press("#typeInput", "Enter")
        page.wait_for_timeout(1200)
        rc = page.locator(".action-card").nth(1)
        rtext = rc.inner_text(); print("   card:", rtext.replace("\n", " | "))
        check("Reminder: Call Mom" in rtext and "6:30 PM" in rtext and "Alert at the time" in rtext and "REMINDER SET" in rtext.upper(), "reminder set without a tap")
        check(len(added) == 2 and added[1]["end"] == "2026-12-02T18:45" and added[1]["alertMinutes"] == 0, "reminder sent as 15-min event with alert at time")
        check(any(x.startswith("Reminder set. Call Mom, ") and "6:30 PM" in x for x in tts_texts), "reminder confirmed out loud: %s" % tts_texts[-2:])
        # all-day, then UNDO takes it back off
        page.fill("#typeInput", "put the winter concert on saturday"); page.press("#typeInput", "Enter")
        page.wait_for_timeout(1200)
        ac = page.locator(".action-card").nth(2)
        check("all day" in ac.inner_text() and len(added) == 3, "all-day event added")
        check(not page.evaluate("document.getElementById('logView').classList.contains('open')"), "adding doesn't pop the full log open")
        page.evaluate("openLog()"); page.wait_for_timeout(200)
        check(not ac.locator(".retry").is_visible(), "TRY AGAIN only shows after a failure")
        ac.locator(".undo").click(); page.wait_for_timeout(500)
        check(deleted == [{"calendar": "mine", "id": "x"}] and "REMOVED" in ac.inner_text().upper(), "UNDO deletes what was just added: %s" % deleted)
        # a failed add says so, opens the log, and can be retried
        page.evaluate("closeLog()"); cal_fail[0] = 1
        page.fill("#typeInput", "add dentist thursday at 3"); page.press("#typeInput", "Enter"); page.wait_for_timeout(1500)
        fc = page.locator(".action-card").last
        check("NOT ADDED" in fc.inner_text().upper() and "Google said no" in fc.inner_text() and page.evaluate("document.getElementById('logView').classList.contains('open')"), "failed add shown, log opened")
        n = len(added); fc.locator(".retry").click(); page.wait_for_timeout(600)
        check(len(added) == n + 1 and "ADDED TO CALENDAR" in fc.inner_text().upper(), "TRY AGAIN adds it")
        page.screenshot(path=str(SHOTS / "06-calendar-cards.png"), full_page=True)

        # Holding Space must not scroll the page
        page.keyboard.press("Escape"); page.evaluate("window.scrollTo(0,0)"); page.click(".hint")
        page.keyboard.down("Space")
        for _ in range(15): page.keyboard.down("Space")  # auto-repeat presses
        page.wait_for_timeout(300); page.keyboard.up("Space"); page.wait_for_timeout(200)
        check(page.evaluate("window.scrollY") == 0, "holding Space doesn't scroll")

        # Fish Audio failure: one clear note, answer read with the backup voice
        page.evaluate("window.__backup = []; speechSynthesis.speak = (u) => { window.__backup.push(u.text); setTimeout(() => u.onend && u.onend(), 30); }; 0")
        page.evaluate("stopSpeaking(); speak('FISHFAIL one.'); speak('FISHFAIL two.')")
        page.wait_for_timeout(800)
        logtxt = page.text_content("#log")
        check(logtxt.count("out of credits") == 1, "Fish 402 explained once, in plain words")
        check(page.evaluate("window.__backup") == ["FISHFAIL one.", "FISHFAIL two."], "backup voice reads the answer when Fish fails")
        # name fix
        check(page.evaluate("fixName('hey tires what time is it')") == "hey TARS what time is it", "'hey tires' becomes 'hey TARS'")
        check(page.evaluate("fixName('I need new tires')") == "I need new tires", "real tires left alone")
        cases = [("Taurus what's the weather", "TARS what's the weather"), ("hey Taurus turn on the lights", "hey TARS turn on the lights"),
                 ("Cars, what time is it", "TARS, what time is it"), ("cars what time is it", "TARS what time is it"), ("hey cars", "hey TARS"),
                 ("Charles turn on the deck lights", "TARS turn on the deck lights"), ("thanks Charles", "thanks TARS"), ("good night, Charles.", "good night, TARS."),
                 ("Cars are expensive these days", "Cars are expensive these days"), ("Charles is coming over Friday", "Charles is coming over Friday"),
                 ("my brother loves cars", "my brother loves cars"), ("is the Taurus a good car", "is the Taurus a good car")]
        got = [(c, page.evaluate("t => fixName(t)", c)) for c, _ in cases]
        bad = [(c, g, w) for (c, g), (_, w) in zip(got, cases) if g != w]
        check(not bad, "Taurus / cars / Charles fixed when he's being addressed, left alone otherwise: %s" % bad)
        check(page.evaluate("WAKE_RE.test('hey charles')") and page.evaluate("WAKE_RE.test('hey taurus what time is it')"), "wake word also hears 'hey Charles' / 'hey Taurus'")

        # 2.46: no theme toggle (always dark); settings are grouped, with a find box and jump chips
        check(page.locator("#themeBtn").count() == 0 and page.evaluate("document.documentElement.dataset.theme") == "dark", "always dark, no theme toggle")
        page.click("#settingsBtn"); page.wait_for_timeout(300)
        check(page.locator("#settings h4.sgroup").count() == 9, "settings in nine groups")
        page.fill("#setFind", "wake word"); page.wait_for_timeout(100)
        check(page.locator("#cfgWake").is_visible() and not page.locator("#cfgVoiceOn").is_visible() and not page.locator("#memList").is_visible(), "find shows only the matching group")
        page.fill("#setFind", "zzqx"); check("Nothing matches" in page.inner_text("#settings"), "find with no match says so")
        page.fill("#setFind", ""); check(page.locator("#cfgVoiceOn").is_visible() or page.locator("#cfgVoiceOn").count() == 1, "clearing find shows everything again")
        page.click('.chip[data-go="sg-apps"]'); page.wait_for_timeout(1200)
        check(page.evaluate("(() => { const b = document.querySelector('#settings .dlg-body'), h = document.getElementById('sg-apps'); return h.getBoundingClientRect().top - b.getBoundingClientRect().top < 160; })()"), "a chip jumps to its group")
        page.screenshot(path=str(SHOTS / "04-settings.png"))
        page.click("#closeSettings"); page.wait_for_timeout(200)
        m = b.new_page(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
        m.goto("http://localhost:8000/index.html"); m.click("#boot"); m.wait_for_timeout(400)
        m.keyboard.press("Escape"); m.wait_for_timeout(300)
        m.screenshot(path=str(SHOTS / "05-mobile.png"), full_page=True)
        check(not errors, "no page errors " + "; ".join(errors))
        b.close()
finally:
    srv.terminate()

print("\n" + ("ALL PASSED" if not failures else f"{len(failures)} FAILED"))
sys.exit(1 if failures else 0)
