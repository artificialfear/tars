# Panel mode (wall tablet): layout, room order, toggles, sliders, outlets, scenes, idle dim.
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
  {"id": "light.lower_movie_screen", "name": "Lower Movie Screen Lights", "area": "Movie Room", "on": True, "offline": False, "brightness": 50, "dims": True, "color": True, "temp": True},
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
        posts = []; media_hits = []
        def handle(route):
            req = route.request; path = req.url.replace(WORKER, "").split("?")[0]
            body = json.loads(req.post_data) if req.post_data else {}
            if path == "/ping":
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "claude": True, "fish": True, "model": "m", "home": True, "memory": False, "live": False, "calendars": []}))
            if path == "/home":
                if body: posts.append(body)
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "lights": LIGHTS, "scenes": [{"id": "scene.its_showtime", "name": "It's Showtime"}, {"id": "script.rip_and_tear", "name": "Rip and Tear"}, {"id": "script.stand_down", "name": "Stand Down"}],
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
        robot = page.locator("#robot").bounding_box(); home = page.locator("#home").bounding_box(); talk = page.locator("#talk").bounding_box()
        check(robot["x"] + robot["width"] < home["x"] and talk["y"] + talk["height"] <= 800, "TARS left, house right, talk button on screen")
        check("1 OF" not in page.text_content("#homeStat") and "LIGHTS ON" in page.text_content("#homeStat"), "status line: " + page.text_content("#homeStat"))
        page.screenshot(path=str(SHOTS / "20-panel.png"))

        # toggle a light
        row = page.locator(".lt", has_text="Movie Room Ambient Light")
        row.locator(".sw").click(); page.wait_for_timeout(400)
        check(posts and posts[-1] == {"ids": ["light.movie_ambient"], "on": True}, "toggle sends on: %s" % (posts[-1] if posts else None))
        # room all off: lights only
        page.locator(".room", has_text="Studio").locator("button", has_text="ALL OFF").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["light.mac_monitor"], "on": False}, "room ALL OFF skips outlets: %s" % posts[-1])
        page.locator(".room", has_text="Back Deck").first.locator("button", has_text="ALL OFF").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["switch.back_deck_back_deck_lights"], "on": False}, "room ALL OFF uses the wall switch, skips the offline bulb")
        # risky outlet needs a second tap
        n = len(posts)
        daw = page.locator(".outlets .lt", has_text="DAW Outlet")
        daw.locator(".sw").click(); page.wait_for_timeout(300)
        check(len(posts) == n and "TAP AGAIN" in daw.inner_text(), "DAW outlet asks for a second tap")
        page.locator(".outlets .lt", has_text="DAW Outlet").locator(".sw").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["switch.studio_daw_outlet"], "on": False}, "second tap cuts the DAW outlet")
        # slider
        sl = page.locator(".lt", has_text="Lower Movie Screen Lights").locator("input[type=range]")
        sl.evaluate("(el) => { el.value = 20; el.dispatchEvent(new Event('input', {bubbles:true})); el.dispatchEvent(new Event('change', {bubbles:true})); }"); page.wait_for_timeout(600)
        bri = [x for x in posts if x.get("brightness") is not None]
        check(bri and bri[-1] == {"ids": ["light.lower_movie_screen"], "on": True, "brightness": 20}, "slider sets brightness once on release: %s" % (bri[-1] if bri else None))
        check(len([x for x in posts if x.get("brightness") == 20]) == 1, "no duplicate brightness send")
        # color + warm white
        page.locator(".lt", has_text="Lower Movie Screen Lights").locator(".swatch[title=blue]").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["light.lower_movie_screen"], "on": True, "color": "blue"}, "color swatch")
        page.locator(".lt", has_text="Movie Room Ceiling").locator(".swatch[title=warm]").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"ids": ["light.movie_ceiling"], "on": True, "kelvin": 2700}, "warm white on a white-only light")
        check(page.locator(".lt", has_text="Movie Room Ceiling").locator(".swatch[title=blue]").count() == 0, "no colors offered for a white-only light")
        # scene
        page.locator(".scene-btn", has_text="It's Showtime").click(); page.wait_for_timeout(400)
        check(posts[-1] == {"scene": "scene.its_showtime"}, "scene button runs the scene")
        page.click("#undoBtn"); page.wait_for_timeout(400)
        check(posts[-1] == {"undo": True}, "panel UNDO button")
        # routine with a sound: plays here, Stand Down stops it and restores
        page.locator(".scene-btn", has_text="Rip and Tear").click(); page.wait_for_timeout(1200)
        check(posts[-1] == {"scene": "script.rip_and_tear"} and page.evaluate("routineSound.for") == "script.rip_and_tear" and media_hits, "Rip and Tear runs and its song plays on this device: %s %s" % (media_hits, page.text_content("#log")[-300:]))
        check("♪" in page.locator(".scene-btn", has_text="Rip and Tear").inner_text(), "routine with a song marked ♪")
        page.locator(".scene-btn", has_text="Stand Down").click(); page.wait_for_timeout(600)
        check(posts[-1] == {"scene": "script.stand_down"} and page.evaluate("routineSound.for") == "", "Stand Down stops the song and restores")
        page.locator(".scene-btn", has_text="Rip and Tear").click(); page.wait_for_timeout(900)
        n_hits = len(media_hits)
        page.evaluate("routineSound.el.dispatchEvent(new Event('ended'))"); page.wait_for_timeout(600)
        check(posts[-1] == {"scene": "script.stand_down"}, "song ending runs Stand Down")
        check(len(media_hits) == n_hits, "song downloaded once, then reused")
        # idle dim + wake
        page.evaluate("panel.idleTimer && clearTimeout(panel.idleTimer); cfg.panelDim = 0.001; panel.poke()"); page.wait_for_timeout(300)
        check(page.evaluate("document.body.classList.contains('idle')"), "dims after idle")
        page.screenshot(path=str(SHOTS / "21-panel-idle.png"))
        n = len(posts); page.evaluate("cfg.panelDim = 5")
        page.click("#idleCover"); page.wait_for_timeout(300)
        check(not page.evaluate("document.body.classList.contains('idle')") and len(posts) == n, "tap wakes without switching anything")
        # portrait
        page.set_viewport_size({"width": 800, "height": 1280}); page.wait_for_timeout(400)
        page.screenshot(path=str(SHOTS / "22-panel-portrait.png"))
        r2 = page.locator("#robot").bounding_box(); h2 = page.locator("#home").bounding_box()
        check(r2["y"] < h2["y"], "portrait: TARS above the house controls")
        # phone: no TARS figure, nothing wider than the screen
        page.set_viewport_size({"width": 390, "height": 844}); page.wait_for_timeout(400)
        page.screenshot(path=str(SHOTS / "23-panel-phone.png"), full_page=True)
        check(not page.locator("#robot").is_visible(), "phone: TARS figure hidden in panel mode")
        sw = page.evaluate("document.documentElement.scrollWidth")
        check(sw <= 390, "phone: no sideways overflow (page width %s)" % sw)
        check(page.locator("#talk").is_visible(), "phone: talk button still there")
        # panel off/on from the header button and settings
        page.click("#panelBtn"); page.wait_for_timeout(300)
        check(not page.locator("#home").is_visible() and "panel=1" not in page.url, "💡 button turns the panel off")
        page.click("#settingsBtn"); page.click("#panelOpen"); page.wait_for_timeout(500)
        check(page.locator("#home").is_visible() and not page.evaluate("document.getElementById('settings').open") and "panel=1" in page.url, "OPEN LIGHT PANEL in settings opens it and closes settings")
        check(not errors, "no page errors " + "; ".join(errors))
        b.close()
finally:
    srv.terminate()
print("\n" + ("ALL PASSED" if not failures else f"{len(failures)} FAILED"))
sys.exit(1 if failures else 0)
