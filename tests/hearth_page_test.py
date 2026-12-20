# Run: python3 tests/hearth_page_test.py   (Ember page against the real worker on a local server; made-up people)
import base64, json, subprocess, sys, time, os, http.server, threading, functools
from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHOTS = os.path.join(ROOT, "tests", "shots"); os.makedirs(SHOTS, exist_ok=True)
fails = 0
def check(c, m):
    global fails
    print(("PASS " if c else "FAIL ") + m)
    if not c: fails += 1

srv = subprocess.Popen(["node", os.path.join(ROOT, "tests", "hearth_server.mjs")], stdout=subprocess.PIPE, text=True)
assert srv.stdout.readline().strip() == "ready"
httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 8000), functools.partial(http.server.SimpleHTTPRequestHandler, directory=ROOT))
httpd.RequestHandlerClass.log_message = lambda *a: None
threading.Thread(target=httpd.serve_forever, daemon=True).start()

DAY = 86400000
now = int(time.time() * 1000)
iso = lambda d: time.strftime("%Y-%m-%dT%H:%M:%S.000Z", time.gmtime((now - d * DAY) / 1000))
seed = {
  "people": [
    {"id": "mom", "name": "Mom", "group": "family", "fade": 7, "last": iso(22), "pid": "mom", "aliases": ["Mum"]},
    {"id": "chris", "name": "Chris", "group": "family", "rel": "Brother", "fade": 14, "last": iso(10), "pid": "chris"},
    {"id": "jon", "name": "Jon", "group": "family", "rel": "Brother", "fade": 14, "last": iso(22), "pid": "jon"},
    {"id": "dustin", "name": "Dustin", "group": "family", "rel": "Brother", "fade": 14, "last": iso(5), "pid": "dustin"},
    {"id": "kevin", "name": "Kevin", "fade": 30, "last": iso(47), "pid": "kevin"},
    {"id": "brandon", "name": "Brandon", "fade": 30, "last": iso(10), "pid": "brandon"},
    {"id": "mark", "name": "Mark", "rel": "Brother-in-law", "fade": 30, "last": iso(1), "pid": "mark"},
    {"id": "chrisw", "name": "Chris White", "fade": 30, "last": iso(1), "pid": "chrisw"},
  ],
  "spouse": {"name": "Pat", "pid": "emily", "date": {"last": iso(21), "every": 14}, "surprise": {"last": iso(60), "every": 30}, "birthday": "03-15", "anniversary": "06-23"},
}
link = "http://localhost:8000/hearthside/#setup=" + base64.urlsafe_b64encode(json.dumps(seed).encode()).decode()

try:
  with sync_playwright() as p:
    b = p.chromium.launch(channel="chromium")
    for name, vp in [("phone", {"width": 390, "height": 844}), ("desktop", {"width": 1200, "height": 900})]:
      ctx = b.new_context(viewport=vp, device_scale_factor=2 if name == "phone" else 1)
      pg = ctx.new_page(); errs = []
      pg.on("pageerror", lambda e: errs.append(str(e)))
      pg.add_init_script("localStorage.setItem('tars.cfg', JSON.stringify({worker:'http://localhost:8787', code:'test-code'}))")
      pg.goto(link if name == "phone" else "http://localhost:8000/hearthside/")
      pg.wait_for_selector(".card")
      check(pg.locator(".card").count() == (9 if name == "phone" else 10) and "#setup" not in pg.url, f"{name}: set up from the link (the desktop pass sees the phone's added person), link cleaned")
      check("lanterns burning low" in pg.inner_text("#sub"), f"{name}: header counts the low lanterns: " + pg.inner_text("#sub"))
      first = pg.locator(".card:not(.spouse)").first.inner_text()
      check(any(n in first for n in ("Kevin", "Mom", "Riley")), f"{name}: dimmest first")
      pg.wait_for_timeout(400); pg.screenshot(path=f"{SHOTS}/hearth_{name}.png", full_page=True)
      if name == "phone":
        pg.locator('.card[data-id="mom"]').click()
        pg.wait_for_selector(".veil.open")
        pg.screenshot(path=f"{SHOTS}/hearth_sheet.png")
        pg.click('[data-how="call"]'); pg.wait_for_timeout(1300)
        check("called · today" in pg.locator('.card[data-id="mom"]').inner_text(), "log a call from the sheet")
        check("Mom, called" in pg.inner_text("#logList"), "it shows under Lately")
        pg.locator('.card[data-id="mom"]').click(); pg.click("[data-undo]"); pg.wait_for_timeout(300)
        check("22 days ago" in pg.locator('.card[data-id="mom"]').inner_text(), "undo")
        pg.click("[data-x]")
        pg.locator(".card.spouse").click(); pg.click('[data-how="date"]'); pg.wait_for_timeout(1300)
        check("today" in pg.locator(".card.spouse").inner_text(), "date night on the spouse card")
        # tap a portrait in the room
        pg.locator("#room").scroll_into_view_if_needed(); box = pg.locator("#room").bounding_box()
        pg.mouse.click(box["x"] + (22 + 18) / 384 * box["width"], box["y"] + (18 + 20) / 216 * box["height"])
        check(pg.locator(".veil.open").count() == 1 and "Mom" in pg.inner_text("#sheet"), "tapping a portrait opens that person")
        pg.click("[data-edit]"); pg.select_option("#eFade", "10"); pg.click("#eSave"); pg.wait_for_timeout(300)
        check("fades after 10" in (pg.locator('.card[data-id="mom"]').click() or pg.inner_text("#sheet")), "edit the fade")
        pg.click("[data-x]")
        pg.locator('.card[data-id="jon"]').click(); check("ADD JON'S NUMBER" in pg.inner_text("#sheet"), "no number: offers to add one")
        pg.click("[data-addphone]"); pg.fill("#ePhone", "+1 (912) 555-0123"); pg.click("#eSave"); pg.wait_for_timeout(300)
        pg.locator('.card[data-id="jon"]').click()
        check(pg.locator('.reach a[href="tel:+19125550123"]').count() == 1 and pg.locator('.reach a[href="sms:+19125550123"]').count() == 1, "CALL and TEXT buttons with his number")
        pg.screenshot(path=f"{SHOTS}/hearth_reach.png"); pg.click("[data-x]")
        pg.click("#addBtn"); pg.fill("#eName", "Riley"); pg.click("#eSave"); pg.wait_for_timeout(300)
        check(pg.locator(".card").count() == 10, "add someone (silhouette)")
        upd = base64.urlsafe_b64encode(json.dumps([{"id": "jon", "birthday": time.strftime("%m-%d", time.localtime(time.time() + 86400))}, {"id": "nobody", "birthday": "01-01"}]).encode()).decode()
        pg.goto("http://localhost:8000/hearthside/#update=" + upd); pg.wait_for_selector(".card")
        check("birthday tomorrow" in pg.locator('.card[data-id="jon"]').inner_text() and "#update" not in pg.url, "an #update= link sets a birthday")
        pg.locator('.card[data-id="jon"]').click(); pg.click("[data-edit]"); pg.select_option("#eBM", "02"); pg.select_option("#eBD", "29"); pg.click("#eSave"); pg.wait_for_timeout(300)
        pg.locator('.card[data-id="jon"]').click(); check("Feb 29" in pg.inner_text("#sheet"), "edit a birthday"); pg.click("[data-x]")
        pg.click("#phoneBtn"); pg.wait_for_timeout(600); check("What your phone has sent" in pg.inner_text("#sheet") and "Nothing has reached Ember" in pg.inner_text("#sheet"), "phone check shows nothing sent yet"); check("HS Ring" in pg.inner_text("#sheet") and "localhost:8787/hearth/tasker" in pg.inner_text("#sheet"), "Tasker steps show his uplink")
        pg.screenshot(path=f"{SHOTS}/hearth_tasker.png")
      check(not errs, f"{name}: no page errors {errs}")
      sw = pg.evaluate("document.documentElement.scrollWidth <= innerWidth")
      check(sw, f"{name}: no sideways scrolling")
      ctx.close()
    # no settings: the connect form
    ctx = b.new_context(); pg = ctx.new_page(); pg.goto("http://localhost:8000/hearthside/")
    check(pg.locator("#connect:not(.hide)").count() == 1, "no uplink saved: asks to connect")
    pg.fill("#cWorker", "http://localhost:8787"); pg.fill("#cCode", "wrong"); pg.click("#cSave"); pg.wait_for_timeout(400)
    check("rejected" in pg.inner_text("#cMsg"), "a wrong code is refused")
    b.close()
finally:
  srv.terminate(); httpd.shutdown()
print(f"\n{fails} FAILED" if fails else "\nALL PASSED")
sys.exit(1 if fails else 0)
