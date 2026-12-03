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
        posts = []; media_hits = []; state = {"restore": False}
        def handle(route):
            req = route.request; path = req.url.replace(WORKER, "").split("?")[0]
            body = json.loads(req.post_data) if req.post_data else {}
            if path == "/ping":
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "claude": True, "fish": True, "model": "m", "home": True, "memory": False, "live": False, "calendars": []}))
            if path == "/home":
                if body: posts.append(body)
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "lights": LIGHTS, "scenes": [{"id": "scene.basement_default", "name": "Basement Default"}, {"id": "scene.its_showtime", "name": "It's Showtime"}, {"id": "scene.late_night_vinyl", "name": "Late Night Vinyl"}, {"id": "scene.movie_over", "name": "Movie Over"}, {"id": "script.rip_and_tear", "name": "Rip and Tear"}, {"id": "script.stand_down", "name": "Stand Down"}], "restorePending": state["restore"],
                    "media": [{"for": "script.rip_and_tear", "name": "doom.mp3", "size": 4000, "type": "audio/mpeg"}]}))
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
        check(page.locator(".tile").count() == len(LIGHTS), "one tile per light and outlet")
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
        # risky outlet needs a second tap
        n = len(posts)
        T("switch.studio_daw_outlet").click(); page.wait_for_timeout(300)
        check(len(posts) == n and "TAP AGAIN" in T("switch.studio_daw_outlet").inner_text(), "DAW outlet asks for a second tap")
        T("switch.studio_daw_outlet").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["switch.studio_daw_outlet"], "on": False}, "second tap cuts the DAW outlet")
        # drag sideways to dim (relative): 50% + 20% of the tile's width = 70%
        bb = T("light.lower_movie_screen").bounding_box(); y = bb["y"] + bb["height"] / 2; x0 = bb["x"] + bb["width"] * 0.3
        n = len(posts)
        page.mouse.move(x0, y); page.mouse.down(); page.mouse.move(x0 + bb["width"] * 0.1, y, steps=4)
        check(page.evaluate("panel.sliding") and "60%" in T("light.lower_movie_screen").inner_text(), "tile shows the level while dragging")
        page.mouse.move(x0 + bb["width"] * 0.2, y, steps=4); page.mouse.up(); page.wait_for_timeout(700)
        new = posts[n:]
        check(new == [{"ids": ["light.lower_movie_screen"], "on": True, "brightness": 70}], "drag dims once on release, no toggle: %s" % new)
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
        check(posts[-1] == {"ids": ["light.movie_ceiling"], "on": True, "brightness": 90}, "arrow key dims by 10: %s" % posts[-1])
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
        page.click("#undoBtn"); page.wait_for_timeout(400)
        check(posts[-1] == {"undo": True}, "panel UNDO button")
        # routine with a sound: plays here, Stand Down appears, stops it and restores
        page.locator(".scene-btn", has_text="Rip and Tear").click(); page.wait_for_timeout(1200)
        check(posts[-1] == {"scene": "script.rip_and_tear"} and page.evaluate("routineSound.for") == "script.rip_and_tear" and media_hits, "Rip and Tear runs and its song plays on this device: %s %s" % (media_hits, page.text_content("#log")[-300:]))
        check("music" in (page.locator(".scene-btn", has_text="Rip and Tear").get_attribute("aria-label") or ""), "routine with a song marked")
        check(page.locator("#standBtn").is_visible(), "Stand Down shows while the routine runs")
        page.screenshot(path=str(SHOTS / "20c-panel-routine.png"))
        page.click("#standBtn"); page.wait_for_timeout(600)
        check(posts[-1] == {"scene": "script.stand_down"} and page.evaluate("routineSound.for") == "", "Stand Down stops the song and restores")
        check(not page.locator("#standBtn").is_visible(), "Stand Down hides again")
        page.locator(".scene-btn", has_text="Rip and Tear").click(); page.wait_for_timeout(900)
        n_hits = len(media_hits)
        page.evaluate("routineSound.el.dispatchEvent(new Event('ended'))"); page.wait_for_timeout(600)
        check(posts[-1] == {"scene": "script.stand_down"}, "song ending runs Stand Down")
        check(len(media_hits) == n_hits, "song downloaded once, then reused")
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
        check(not errors, "no page errors " + "; ".join(errors))
        b.close()
finally:
    srv.terminate()
print("\n" + ("ALL PASSED" if not failures else f"{len(failures)} FAILED"))
sys.exit(1 if failures else 0)
