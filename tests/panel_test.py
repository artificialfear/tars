# Panel mode (wall tablet): layout, room order, light tiles (tap / drag to dim), colors, outlets, scenes, Stand Down, idle dim.
# Run: python3 tests/panel_test.py
import json, subprocess, sys, time, pathlib
from playwright.sync_api import sync_playwright
ROOT = pathlib.Path(__file__).resolve().parent.parent
SHOTS = ROOT / "tests" / "shots"; SHOTS.mkdir(exist_ok=True)
WORKER = "https://tars-test.example.workers.dev"
failures = []
def check(c, m):
    print(("PASS " if c else "FAIL ") + m)
    if not c: failures.append(m)

LIGHTS = [
  {"id": "light.back_deck_back_deck_light", "name": "Back Deck Light", "area": "Back Deck", "on": False, "offline": True, "brightness": None, "dims": True, "color": True, "temp": True},
  {"id": "switch.back_deck_back_deck_lights", "name": "Back Deck Lights", "area": "Back Deck", "on": True, "offline": False, "brightness": None, "dims": False, "color": False, "temp": False},
  {"id": "switch.basement_arcade", "name": "Arcade", "area": "Basement", "on": False, "offline": False, "brightness": None, "dims": False, "color": False, "temp": False},
  {"id": "light.basement_corner", "name": "Basement Corner Lamp", "area": "Basement", "on": True, "offline": False, "brightness": 34, "dims": True, "color": True, "temp": True},
  {"id": "light.movie_ceiling", "name": "Movie Room Ceiling", "area": "Movie Room", "on": True, "offline": False, "brightness": 80, "dims": True, "color": False, "temp": True},
  {"id": "light.lower_movie_screen", "name": "Lower Movie Screen Lights", "area": "Movie Room", "on": True, "offline": False, "brightness": 50, "dims": True, "color": True, "temp": True, "rgb": [255, 0, 0]},
  {"id": "light.movie_ambient", "name": "Movie Room Ambient Light", "area": "Movie Room", "on": False, "offline": False, "brightness": None, "dims": True, "color": True, "temp": True},
  {"id": "switch.studio_daw_outlet", "name": "DAW Outlet", "area": "Studio", "on": True, "offline": False, "brightness": None, "dims": False, "color": False, "temp": False},
  {"id": "light.mac_monitor", "name": "Mac Monitor Light", "area": "Studio", "on": True, "offline": False, "brightness": 100, "dims": True, "color": True, "temp": True},
]
srv = subprocess.Popen([sys.executable, "-m", "http.server", "8002"], cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
time.sleep(1)
try:
    with sync_playwright() as p:
        b = p.chromium.launch(channel="chromium", args=["--autoplay-policy=no-user-gesture-required"])
        page = b.new_page(viewport={"width": 1280, "height": 800}, has_touch=True); page.set_default_timeout(8000)
        posts = []; media_hits = []; state = {"restore": False, "streamer": False}
        def handle(route):
            req = route.request; path = req.url.replace(WORKER, "").split("?")[0]
            body = json.loads(req.post_data) if req.post_data else {}
            if path == "/ping":
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "claude": True, "fish": True, "model": "m", "home": True, "memory": False, "live": False, "calendars": []}))
            if path == "/home":
                if body: posts.append(body)
                if "castSound" in body or "castStop" in body:
                    return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "cast": {"ok": state["streamer"]} if "castSound" in body else {"ok": True, "stopped": False}}))
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "lights": LIGHTS, "scenes": [{"id": "scene.basement_default", "name": "Basement Default"}, {"id": "scene.its_showtime", "name": "It's Showtime"}, {"id": "scene.intermission", "name": "Intermission"}, {"id": "scene.late_night_vinyl", "name": "Late Night Vinyl"}, {"id": "scene.movie_over", "name": "Movie Over"}, {"id": "script.rip_and_tear", "name": "Rip and Tear"}, {"id": "script.stand_down", "name": "Stand Down"}], "restorePending": state["restore"],
                    "media": [{"for": "script.rip_and_tear", "name": "doom.mp3", "size": 4000, "type": "audio/mpeg"}],
                    "doors": [{"id": "cover.garage_garage_door_garage_door", "name": "Garage Door", "area": "Garage", "state": "closed", "since": None}]}))
            if path == "/media":
                media_hits.append(req.url)
                return route.fulfill(status=200, body=(ROOT / "tests" / "routine.mp3").read_bytes(), content_type="audio/mpeg")
            if path in ("/calendar", "/usage", "/settings", "/briefing", "/memory", "/log"):
                return route.fulfill(status=200, content_type="application/json", body='{"configured":false,"items":[],"events":[],"warnings":[]}')
            if path == "/tts":
                return route.fulfill(status=200, body=(ROOT / "tests" / "tone.mp3").read_bytes(), content_type="audio/mpeg")
            route.fulfill(status=404, body="{}")
        page.route(WORKER + "/**", handle)
        page.route("https://api.open-meteo.com/**", lambda r: r.fulfill(status=503, body=""))
        errors = []; page.on("pageerror", lambda e: errors.append(str(e)))
        page.add_init_script(f"""localStorage.setItem('tars.cfg', JSON.stringify({{worker:'{WORKER}', code:'secret', voiceOn:false, bg:false, panelDim: 2}}));""")
        page.goto("http://localhost:8002/index.html?panel=1")
        page.click("#boot"); page.wait_for_timeout(1500)
        check(page.evaluate("document.body.classList.contains('panel')"), "?panel=1 turns panel mode on")
        check("panel=1" in page.url, "panel flag kept in the address after power-on")
        rooms = page.locator(".room h4").all_inner_texts()
        check(rooms[0].upper() == "MOVIE ROOM" and rooms[-1].upper() == "OUTLETS", "Movie Room first, outlets last: %s" % rooms)
        check(page.locator(".room.featured h4").inner_text().upper() == "MOVIE ROOM", "the panel's room is the featured card")
        home = page.locator("#home").bounding_box(); talk = page.locator("#talk").bounding_box()
        check(not page.locator("#robot").is_visible(), "tablet: TARS figure replaced by the mic")
        check(talk["x"] + talk["width"] < home["x"] and talk["y"] + talk["height"] <= 800 and page.locator("#micStat").is_visible(), "mic on the left with its status, house on the right")
        check(not page.locator("#typeInput").is_visible(), "no type box in panel mode")
        check("1 OF" not in page.text_content("#homeStat") and "LIGHTS ON" in page.text_content("#homeStat"), "status line: " + page.text_content("#homeStat"))
        check(page.locator(".tile:not(.door)").count() == len(LIGHTS), "one tile per light and outlet")
        # Garage door (2.48): a hold-to-act button; a quick tap does nothing.
        G = page.locator(".tile.door")
        check(G.count() == 1 and "HOLD TO OPEN" in G.inner_text() and "CLOSED" in page.locator(".door-room .cnt").inner_text(), "garage card: closed, hold to open")
        n = len(posts); G.click(); page.wait_for_timeout(600)
        check(len(posts) == n, "a quick tap on the garage sends nothing")
        bb = G.bounding_box(); page.mouse.move(bb["x"] + 30, bb["y"] + bb["height"] / 2); page.mouse.down(); page.wait_for_timeout(500)
        check("KEEP HOLDING" in G.inner_text(), "holding shows KEEP HOLDING"); page.mouse.up(); page.wait_for_timeout(300)
        check(len(posts) == n, "letting go early sends nothing")
        page.mouse.move(bb["x"] + 30, bb["y"] + bb["height"] / 2); page.mouse.down(); page.wait_for_timeout(1300); page.mouse.up(); page.wait_for_timeout(400)
        check(posts[n:] == [{"door": "cover.garage_garage_door_garage_door", "action": "open"}] and "OPENING" in page.locator(".door-room .cnt").inner_text(), "a one-second hold opens the garage: %s" % posts[n:])
        # 2.50.3: MyQ took the open but the door never moved: say so and let him hold again
        page.evaluate("Object.values(panel.doorMoving)[0].at -= 20000; homeCache.at = Date.now(); panel.render()")
        check("HASN'T MOVED" in page.locator(".door-room .cnt").inner_text() and "HOLD TO OPEN" in G.inner_text(), "a stalled open says so and unlocks")
        page.evaluate("homeCache.doors[0].state = 'open'; panel.render()")
        check("OPEN" in page.locator(".door-room .cnt").inner_text() and "HOLD TO CLOSE" in G.inner_text(), "and clears if it opens late")
        page.evaluate("homeCache.doors[0].state = 'closed'")
        page.evaluate("panel.doorMoving = {}; panel.doorStuck = {}; panel.render()")
        # 2.49: when the house has a Garage room (the garage light), the door joins it, so Garage shows once.
        page.evaluate("""homeCache.lights.push({ id: 'switch.garage_motion_light', name: 'Garage Motion Light', area: 'Garage', on: true, dimmable: false, color: false, available: true }); panel.render()""")
        page.wait_for_timeout(200)
        heads = page.locator(".room h4").all_inner_texts()
        merged = page.locator(".room:not(.door-room) .tile.door")
        check([h.upper() for h in heads].count("GARAGE") == 1 and page.locator(".door-room").count() == 0 and merged.count() == 1 and "CLOSED · HOLD TO OPEN" in merged.inner_text(), "garage door joins the Garage room: %s" % heads)
        page.screenshot(path=str(SHOTS / "20c-panel-garage-room.png"), full_page=True)
        page.evaluate("homeCache.lights = homeCache.lights.filter(l => l.area !== 'Garage'); panel.render()")
        order = [x.strip().upper() for x in page.locator(".scene-btn .nm").all_inner_texts()]
        check(order == ["IT'S SHOWTIME", "INTERMISSION", "MOVIE OVER", "BASEMENT DEFAULT", "LATE NIGHT VINYL", "RIP AND TEAR"], "scene buttons in Mat's order: %s" % order)
        check(page.locator(".tile[data-id='light.lower_movie_screen']").evaluate("t => t.style.getPropertyValue('--tint')") == "rgb(255,0,0)", "tile tinted with the light's current color")
        check(page.locator("#home input[type=range]").count() == 0 and page.locator(".drawer").count() == 0, "no sliders, colors tucked away")
        page.screenshot(path=str(SHOTS / "20-panel.png"))
        T = lambda i: page.locator(f".tile[data-id='{i}']")

        # tap a tile to switch it
        T("light.movie_ambient").click(); page.wait_for_timeout(400)
        check(posts and posts[-1] == {"ids": ["light.movie_ambient"], "on": True}, "tap sends on: %s" % (posts[-1] if posts else None))
        # one power button per room, lights only
        page.locator(".room", has_text="Studio").locator(".rpow").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["light.mac_monitor"], "on": False}, "room power skips outlets: %s" % posts[-1])
        page.locator(".room", has_text="Back Deck").first.locator(".rpow").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["switch.back_deck_back_deck_lights"], "on": False}, "room power uses the wall switch, skips the offline bulb")
        n = len(posts); T("light.back_deck_back_deck_light").click(force=True); page.wait_for_timeout(300)
        check(len(posts) == n, "offline bulb tile does nothing")
        check("WALL SWITCH OFF?" in T("light.back_deck_back_deck_light").inner_text(), "offline bulb says the wall switch may be off")
        # risky outlet needs a second tap
        n = len(posts)
        T("switch.studio_daw_outlet").click(); page.wait_for_timeout(300)
        check(len(posts) == n and "TAP AGAIN" in T("switch.studio_daw_outlet").inner_text(), "DAW outlet asks for a second tap")
        T("switch.studio_daw_outlet").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["switch.studio_daw_outlet"], "on": False}, "second tap cuts the DAW outlet")
        # a voice group tag never takes outlets with it (only a single, named outlet is switched)
        n = len(posts)
        page.evaluate("""() => { homeRefs = { l1: 'light.lower_movie_screen', l2: 'switch.studio_daw_outlet', l3: 'switch.basement_arcade' }; return homeTag({ ref: 'l1 l2 l3', power: 'off' }); }"""); page.wait_for_timeout(400)
        check(posts[n:] == [{"ids": ["light.lower_movie_screen"], "on": False, "check": True}], "group off drops the outlets: %s" % posts[n:])
        n = len(posts)
        page.evaluate("""() => { homeRefs = { l2: 'switch.studio_daw_outlet' }; return homeTag({ ref: 'l2', power: 'off' }); }"""); page.wait_for_timeout(400)
        check(posts[n:] == [{"ids": ["switch.studio_daw_outlet"], "on": False, "check": True}], "an outlet named on its own still switches")
        # drag sideways to dim (relative): 50% + 20% of the tile's width = 70%
        bb = T("light.lower_movie_screen").bounding_box(); y = bb["y"] + bb["height"] / 2; x0 = bb["x"] + bb["width"] * 0.3
        n = len(posts)
        page.mouse.move(x0, y); page.mouse.down(); page.mouse.move(x0 + bb["width"] * 0.1, y, steps=4)
        check(page.evaluate("panel.sliding") and "60%" in T("light.lower_movie_screen").inner_text(), "tile shows the level while dragging")
        page.mouse.move(x0 + bb["width"] * 0.2, y, steps=4); page.mouse.up(); page.wait_for_timeout(700)
        new = posts[n:]
        check(new == [{"ids": ["light.lower_movie_screen"], "on": True, "brightness": 70, "transition": 0.4}], "drag dims once on release, no toggle: %s" % new)
        check("70%" in T("light.lower_movie_screen").inner_text(), "tile kept at 70%")
        # drag all the way left turns it off
        bb = T("light.basement_corner").bounding_box(); y = bb["y"] + bb["height"] / 2; x0 = bb["x"] + bb["width"] * 0.6
        page.mouse.move(x0, y); page.mouse.down(); page.mouse.move(x0 - bb["width"] * 0.55, y, steps=6); page.mouse.up(); page.wait_for_timeout(700)
        check(posts[-1] == {"ids": ["light.basement_corner"], "on": False}, "drag to the left edge turns it off: %s" % posts[-1])
        # a vertical move is scrolling, not a tap or a dim
        n = len(posts); bb = T("light.movie_ceiling").bounding_box(); x = bb["x"] + bb["width"] * 0.4
        page.mouse.move(x, bb["y"] + 10); page.mouse.down(); page.mouse.move(x + 3, bb["y"] + 45, steps=4); page.mouse.up(); page.wait_for_timeout(600)
        check(len(posts) == n, "vertical drag sends nothing")
        # keyboard
        T("light.movie_ceiling").focus(); page.keyboard.press("ArrowRight"); page.wait_for_timeout(600)
        check(posts[-1] == {"ids": ["light.movie_ceiling"], "on": True, "brightness": 90, "transition": 0.4}, "arrow key dims by 10: %s" % posts[-1])
        # colors in a drawer
        T("light.lower_movie_screen").locator(".pal").click(); page.wait_for_timeout(200)
        dr = page.locator(".drawer")
        check(dr.count() == 1 and dr.locator(".swatch[title=blue]").count() == 1, "palette opens one color drawer")
        n = len(posts); dr.locator(".swatch[title=blue]").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["light.lower_movie_screen"], "on": True, "color": "blue"} and len(posts) == n + 1, "color swatch")
        check(T("light.lower_movie_screen").evaluate("t => t.style.getPropertyValue('--tint')") == "rgb(10,108,255)", "tile takes the new color")
        T("light.movie_ceiling").locator(".pal").click(); page.wait_for_timeout(200)
        dr = page.locator(".drawer")
        check(dr.count() == 1 and dr.locator(".swatch[title=blue]").count() == 0 and "MOVIE ROOM CEILING" in dr.inner_text().upper(), "white-only light: whites only, one drawer at a time")
        dr.locator(".swatch[title=warm]").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["light.movie_ceiling"], "on": True, "kelvin": 2700}, "warm white")
        page.locator(".drawer .x").click(); page.wait_for_timeout(200)
        check(page.locator(".drawer").count() == 0, "drawer closes")
        page.screenshot(path=str(SHOTS / "20b-panel-used.png"))
        # scenes: Stand Down isn't a scene button; it appears only when there's something to put back
        check(page.locator(".scene-btn", has_text="Stand Down").count() == 0 and not page.locator("#standBtn").is_visible(), "Stand Down hidden while nothing to restore")
        page.locator(".scene-btn", has_text="It's Showtime").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"scene": "scene.its_showtime"}, "scene button runs the scene")
        check(page.locator(".scene-btn.active").count() == 1 and "IT'S SHOWTIME" in page.locator(".scene-btn.active").inner_text().upper(), "the scene just run is highlighted")
        page.screenshot(path=str(SHOTS / "20d-panel-active-scene.png"))
        # a stale report right after the tap (helper scripts finish a few seconds later) doesn't unlight the pill
        page.evaluate("setHomeLights(homeCache.lights, homeCache.scenes, undefined, false, null)"); page.wait_for_timeout(100)
        check(page.locator(".scene-btn.active").count() == 1 and "IT'S SHOWTIME" in page.locator(".scene-btn.active").inner_text().upper(), "tapped scene stays lit through a stale report")
        page.evaluate("setHomeLights(homeCache.lights, homeCache.scenes, undefined, false, 'scene.its_showtime')")
        check(page.evaluate("homeCache.pendingScene") is None, "Home Assistant agreeing ends the wait")
        page.evaluate("setHomeLights(homeCache.lights, homeCache.scenes, undefined, false, null)"); page.wait_for_timeout(100)
        check(page.locator(".scene-btn.active").count() == 0, "after that, reports are followed again")
        page.evaluate("homeCache.pendingScene = { id: 'scene.its_showtime', until: Date.now() - 1 }; setHomeLights(homeCache.lights, homeCache.scenes, undefined, false, null)")
        check(page.evaluate("homeCache.activeScene") is None, "an expired wait doesn't hold the pill")
        page.evaluate("setHomeLights(homeCache.lights, homeCache.scenes, undefined, false, 'scene.its_showtime')")
        page.click("#undoBtn"); page.wait_for_timeout(400)
        check(posts[-1] == {"undo": True}, "panel UNDO button")
        T("light.movie_ambient").click(); page.wait_for_timeout(300)
        check(page.locator(".scene-btn.active").count() == 0, "changing a light clears the highlight")
        # compact rooms: everything but the featured room folds to one line; tap to peek
        page.click("#compactBtn"); page.wait_for_timeout(200)
        folded = page.locator(".room.collapsed").count(); feat_open = page.locator(".room.featured .tile").first.is_visible()
        check(folded >= 3 and feat_open and not T("light.mac_monitor").is_visible() and page.text_content("#compactLbl") == "EXPAND", "COMPACT folds the other rooms, Movie Room stays open (%d folded)" % folded)
        page.screenshot(path=str(SHOTS / "20e-panel-compact.png"))
        page.locator(".room", has_text="Studio").locator(".room-head h4").click(); page.wait_for_timeout(200)
        check(T("light.mac_monitor").is_visible(), "tapping a folded room opens it")
        n = len(posts); page.locator(".room.collapsed .rpow").first.click(); page.wait_for_timeout(300)
        check(len(posts) == n + 1, "a folded room's power button still works without opening it")
        page.click("#compactBtn"); page.wait_for_timeout(200)
        check(page.locator(".room.collapsed").count() == 0 and page.evaluate("cfg.panelCompact") is False, "EXPAND opens everything again")
        # routine with a sound: plays here, Stand Down appears, stops it and restores
        page.locator(".scene-btn", has_text="Rip and Tear").click(); page.wait_for_timeout(1200)
        check({"scene": "script.rip_and_tear"} in posts[-3:] and {"castSound": "script.rip_and_tear", "castTitle": "Rip and Tear"} in posts[-2:] and page.evaluate("routineSound.for") == "script.rip_and_tear" and media_hits, "Rip and Tear runs; streamer off, so its song plays on this device: %s %s" % (media_hits, page.text_content("#log")[-300:]))
        check("music" in (page.locator(".scene-btn", has_text="Rip and Tear").get_attribute("aria-label") or ""), "routine with a song marked")
        check(page.locator("#standBtn").is_visible(), "Stand Down shows while the routine runs")
        page.screenshot(path=str(SHOTS / "20c-panel-routine.png"))
        page.click("#standBtn"); page.wait_for_timeout(600)
        check({"scene": "script.stand_down"} in posts[-2:] and {"castStop": True} in posts[-3:] and page.evaluate("routineSound.for") == "", "Stand Down stops the song (here and on the streamer) and restores")
        check(not page.locator("#standBtn").is_visible(), "Stand Down hides again")
        page.locator(".scene-btn", has_text="Rip and Tear").click(); page.wait_for_timeout(900)
        n_hits = len(media_hits)
        page.evaluate("routineSound.el.dispatchEvent(new Event('ended'))"); page.wait_for_timeout(600)
        check(posts[-1] == {"scene": "script.stand_down"}, "song ending runs Stand Down")
        check(len(media_hits) == n_hits, "song downloaded once, then reused")
        # streamer on: the song goes to the movie room speakers, nothing plays here
        state["streamer"] = True; n_posts = len(posts)
        page.locator(".scene-btn", has_text="Rip and Tear").click(); page.wait_for_timeout(1200)
        check(page.evaluate("!!routineSound.cast && !routineSound.el && routineSound.for === 'script.rip_and_tear'") and "movie room speakers" in page.text_content("#log"), "streamer on: song cast to the movie room, not played here")
        check(page.evaluate("!!routineSound.cast.timer"), "auto Stand Down timed from the song's length")
        page.click("#standBtn"); page.wait_for_timeout(600)
        check({"castStop": True} in posts[n_posts:] and page.evaluate("routineSound.cast") is None, "Stand Down stops the cast song")
        state["streamer"] = False
        state["restore"] = True; page.evaluate("refreshHome()"); page.wait_for_timeout(500)
        check(page.locator("#standBtn").is_visible(), "Stand Down shows when the house has lights to put back (no song)")
        state["restore"] = False; page.evaluate("refreshHome()"); page.wait_for_timeout(500)
        # idle dim + wake
        page.evaluate("panel.idleTimer && clearTimeout(panel.idleTimer); cfg.panelDim = 0.001; panel.poke()"); page.wait_for_timeout(300)
        check(page.evaluate("document.body.classList.contains('idle')"), "dims after idle")
        page.screenshot(path=str(SHOTS / "21-panel-idle.png"))
        n = len(posts); page.evaluate("cfg.panelDim = 5")
        page.click("#idleCover"); page.wait_for_timeout(300)
        check(not page.evaluate("document.body.classList.contains('idle')") and len(posts) == n, "tap wakes without switching anything")
        # portrait: controls on top, mic pinned at the bottom
        page.set_viewport_size({"width": 800, "height": 1280}); page.wait_for_timeout(400)
        page.screenshot(path=str(SHOTS / "22-panel-portrait.png"))
        t2 = page.locator("#talk").bounding_box(); h2 = page.locator("#home").bounding_box()
        check(t2["y"] > h2["y"] and t2["y"] + t2["height"] <= 1280, "portrait: mic below the controls, on screen")
        # phone: nothing wider than the screen
        page.set_viewport_size({"width": 390, "height": 844}); page.wait_for_timeout(400)
        page.screenshot(path=str(SHOTS / "23-panel-phone.png"), full_page=True)
        check(not page.locator("#robot").is_visible(), "phone: TARS figure hidden in panel mode")
        sw = page.evaluate("document.documentElement.scrollWidth")
        check(sw <= 390, "phone: no sideways overflow (page width %s)" % sw)
        check(page.locator("#talk").is_visible(), "phone: talk button still there")
        # panel off/on from the header button and settings
        page.click("#panelBtn"); page.wait_for_timeout(300)
        check(not page.locator("#home").is_visible() and "panel=1" not in page.url and page.locator("#robot").is_visible() and page.locator("#typeInput").is_visible(), "💡 button turns the panel off, TARS and the type box come back")
        page.click("#settingsBtn"); page.click("#panelOpen"); page.wait_for_timeout(500)
        check(page.locator("#home").is_visible() and not page.evaluate("document.getElementById('settings').open") and "panel=1" in page.url, "OPEN LIGHT PANEL in settings opens it and closes settings")
        # ---- House Lights: a fresh phone set up from the ?lights=1 link with the lights-only code
        ctx2 = b.new_context(viewport={"width": 390, "height": 844}, has_touch=True)
        p2 = ctx2.new_page(); p2.set_default_timeout(8000)
        hits = []; lposts = []; lstate = {"restore": False}
        def handle2(route):
            req = route.request; path = req.url.replace(WORKER, "").split("?")[0]; hits.append(req.method + " " + path)
            if req.headers.get("x-access-code") != "lights-abc123":
                return route.fulfill(status=401, content_type="application/json", body='{"error":"Access code rejected."}')
            if path == "/ping":
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "version": "2.4", "role": "lights", "home": True, "logs": True}))
            if path == "/home":
                if req.post_data: lposts.append(json.loads(req.post_data))
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "lights": LIGHTS, "scenes": [{"id": "scene.its_showtime", "name": "It's Showtime"}, {"id": "script.rip_and_tear", "name": "Rip and Tear"}, {"id": "script.stand_down", "name": "Stand Down"}], "restorePending": lstate["restore"], "activeScene": None,
                    "media": [{"for": "script.rip_and_tear", "name": "doom.mp3", "size": 4000, "type": "audio/mpeg"}]}))
            if path == "/media" and req.method == "GET":
                return route.fulfill(status=200, body=(ROOT / "tests" / "routine.mp3").read_bytes(), content_type="audio/mpeg")
            if path == "/log": return route.fulfill(status=200, content_type="application/json", body='{"ok":true}')
            route.fulfill(status=403, content_type="application/json", body='{"error":"This code only controls the lights."}')
        p2.add_init_script("""
window.__recs = [];
class FakeSR { constructor() { window.__recs.push(this); } start() {} stop() { setTimeout(() => this.onend && this.onend(), 0); } abort() { this.stop(); }
  say(text) { const r = [{ transcript: text }]; r.isFinal = true; this.onresult && this.onresult({ resultIndex: 0, results: [r] }); } }
window.SpeechRecognition = FakeSR; window.webkitSpeechRecognition = FakeSR;""")
        p2.route(WORKER + "/**", handle2)
        p2.route("https://api.open-meteo.com/**", lambda r: (hits.append("weather"), r.fulfill(status=503, body="")))
        err2 = []; p2.on("pageerror", lambda e: err2.append(str(e)))
        p2.goto("http://localhost:8002/index.html?panel=1&lights=1")
        check(p2.title() == "House Lights" and p2.text_content("#bootName") == "HOUSE LIGHTS", "setup link shows House Lights before any code")
        check(p2.evaluate("document.getElementById('manifestLink').getAttribute('href')") == "manifest-lights.webmanifest", "House Lights install name and icon")
        p2.click("#boot"); p2.wait_for_timeout(600)
        check(p2.evaluate("document.getElementById('settings').open"), "first run opens settings")
        vis = p2.evaluate("[...document.querySelectorAll('#settings .dlg-body > *')].filter(e => e.offsetParent !== null).length")
        check(vis == 4 and p2.locator("#cfgWorker").is_visible() and p2.locator("#cfgCode").is_visible() and not p2.locator("#cfgVoice").is_visible(), "settings show only the uplink, code, test and room rows (%s visible)" % vis)
        p2.screenshot(path=str(SHOTS / "24-lights-setup.png"))
        p2.fill("#cfgWorker", WORKER); p2.fill("#cfgCode", "lights-abc123"); p2.click("#closeSettings"); p2.wait_for_timeout(1500)
        n_outlets = len([l for l in LIGHTS if l["id"].startswith("switch.") and ("outlet" in l["name"].lower() or "light" not in l["name"].lower())])
        check(p2.locator("#home").is_visible() and p2.locator(".tile").count() == len(LIGHTS) - n_outlets, "House Lights opens straight to the panel, without the outlets")
        check(p2.locator(".room h4", has_text="Outlets").count() == 0, "no Outlets card in House Lights")
        check(not p2.locator("#talk").is_visible() and not p2.locator("#robot").is_visible() and not p2.locator("#panelBtn").is_visible(), "no TARS, no mic, no panel switch")
        check(p2.text_content("#brandName") == "HOUSE LIGHTS" and "lights=1" not in p2.url, "header says House Lights")
        p2.screenshot(path=str(SHOTS / "25-lights-phone.png"), full_page=True)
        p2.locator(".tile[data-id='light.movie_ambient']").click(); p2.wait_for_timeout(400)
        check(lposts and lposts[-1] == {"ids": ["light.movie_ambient"], "on": True}, "House Lights switches a light")
        check(p2.locator(".scene-btn", has_text="Rip and Tear").count() == 0 and p2.locator(".scene-btn", has_text="It's Showtime").count() == 1, "Rip and Tear hidden in House Lights; regular scenes stay")
        lstate["restore"] = True; p2.evaluate("refreshHome()"); p2.wait_for_timeout(500)
        p2.click("#standBtn"); p2.wait_for_timeout(500)
        check(lposts[-1] == {"scene": "script.stand_down"}, "Stand Down still shows in House Lights when Mat ran Rip and Tear")
        lstate["restore"] = False; p2.evaluate("refreshHome()"); p2.wait_for_timeout(500)
        # House Lights voice commands (her own mic button, no TARS)
        check(p2.locator("#lightsMic").is_visible(), "House Lights has a SPEAK button")
        P = lambda s: p2.evaluate("t => { const c = parseLightCommand(t); return c.body ? c.body : c.scene ? {scene: c.scene.id} : c.undo ? {undo: true} : {error: c.error}; }", s)
        cases = [
            ("turn off the movie room", {"ids": ["light.movie_ceiling", "light.lower_movie_screen", "light.movie_ambient"], "on": False}),
            ("Turn on the basement corner lamp", {"ids": ["light.basement_corner"], "on": True}),
            ("corner lamp blue", {"ids": ["light.basement_corner"], "on": True, "color": "blue"}),
            ("dim the ceiling to 30", {"ids": ["light.movie_ceiling"], "on": True, "brightness": 30}),
            ("set the mac monitor light to 40%", {"ids": ["light.mac_monitor"], "on": True, "brightness": 40}),
            ("make the mac monitor light warm", {"ids": ["light.mac_monitor"], "on": True, "kelvin": 2700}),
            ("it's showtime", {"scene": "scene.its_showtime"}), ("showtime", {"scene": "scene.its_showtime"}),
            ("undo", {"undo": True}),
        ]
        wrong = [(s, P(s), w) for s, w in cases if P(s) != w]
        check(not wrong, "voice commands understood: %s" % wrong)
        allc = P("turn all the lights off")
        check(allc.get("on") is False and "switch.studio_daw_outlet" not in allc["ids"] and "switch.basement_arcade" not in allc["ids"] and "light.mac_monitor" in allc["ids"], "'all the lights off' skips outlets")
        check("error" in P("turn off the DAW outlet") and "error" in P("rip and tear"), "outlets and Rip and Tear aren't reachable by voice in House Lights")
        check("wall switch" in P("turn on the back deck light").get("error", ""), "offline bulb: asks about the wall switch")
        check("which light" in P("make it brighter").get("error", "").lower(), "no light named: asks which")
        n = len(lposts); p2.click("#lightsMic"); p2.wait_for_timeout(100)
        check(p2.evaluate("document.getElementById('lightsMic').classList.contains('on')"), "mic button shows it's listening")
        p2.evaluate("const r = window.__recs[window.__recs.length - 1]; r.say('turn off the movie room'); r.stop();"); p2.wait_for_timeout(800)
        check(lposts[n:] and lposts[-1] == {"ids": ["light.movie_ceiling", "light.lower_movie_screen", "light.movie_ambient"], "on": False} and "MOVIE ROOM OFF" in p2.text_content("#homeStat"), "spoken command runs and is confirmed on screen: %s / %s" % (lposts[-1] if lposts else None, p2.text_content("#homeStat")))
        bad = [h for h in hits if not any(h.endswith(x) for x in (" /ping", " /home", " /media", " /log"))]
        check(not bad, "House Lights never calls TARS routes, weather or voice: %s" % bad)
        p2.reload(); p2.wait_for_timeout(300)
        check(p2.title() == "House Lights", "remembered as House Lights next time")
        check(not p2.locator("#boot").is_visible(), "no start screen once set up")
        p2.wait_for_timeout(1200)
        check(p2.locator(".tile").count() == len(LIGHTS) - n_outlets and not p2.evaluate("document.getElementById('settings').open"), "next start goes straight to the lights, no tap")
        p2.set_viewport_size({"width": 1280, "height": 800}); p2.wait_for_timeout(400)
        hb = p2.locator("#home").bounding_box()
        check(hb["x"] < 40 and hb["width"] > 1150, "tablet: lights use the full width (%s)" % hb)
        p2.screenshot(path=str(SHOTS / "26-lights-tablet.png"))
        check(not err2, "no House Lights page errors " + "; ".join(err2))
        ctx2.close()
        check(not errors, "no page errors " + "; ".join(errors))
        b.close()
finally:
    srv.terminate()
print("\n" + ("ALL PASSED" if not failures else f"{len(failures)} FAILED"))
sys.exit(1 if failures else 0)
