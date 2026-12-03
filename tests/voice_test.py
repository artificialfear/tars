"""Hands-free listening: conversation mode and the "Hey TARS" wake word, with a fake speech
recognizer standing in for the microphone. Run: python3 tests/voice_test.py"""
import json, subprocess, sys, time, pathlib
from playwright.sync_api import sync_playwright

ROOT = pathlib.Path(__file__).resolve().parent.parent
TONE = (ROOT / "tests" / "tone.mp3").read_bytes()
WORKER = "https://tars-test.example.workers.dev"
failures = []
def check(c, m):
    print(("PASS " if c else "FAIL ") + m)
    if not c: failures.append(m)
def sse(text):
    ev = lambda o: "data: " + json.dumps(o) + "\n\n"
    return (ev({"type": "message_start", "message": {"usage": {"input_tokens": 10}}}) +
            ev({"type": "content_block_start", "index": 0, "content_block": {"type": "text", "text": ""}}) +
            ev({"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": text}}) + ev({"type": "message_stop"}))

# A fake SpeechRecognition: each start() registers an instance the test can drive.
FAKE_SR = """
window.__recs = [];
window.__strictMic = false;   // true = like Android: a second session can't start until the first has fully ended
class FakeSR {
  constructor() { this.continuous = false; this.interimResults = false; this.started = false; this.ended = false; window.__recs.push(this); }
  start() {
    if (window.__strictMic && window.__recs.some((r) => r !== this && r.started && !r.ended)) {
      const e = new Error("recognition has already started"); e.name = "InvalidStateError"; throw e;
    }
    this.started = true;
  }
  stop() { this._end(); }
  abort() { this.aborted = true; this._end(); }
  _end() { if (this.ending || this.ended) return; this.ending = true; setTimeout(() => { this.ended = true; this.onend && this.onend(); }, window.__strictMic ? 250 : 0); }
  say(text, final = true) {
    const r = [{ transcript: text }]; r.isFinal = final;
    this.onresult && this.onresult({ resultIndex: 0, results: [r] });
  }
}
window.SpeechRecognition = FakeSR; window.webkitSpeechRecognition = FakeSR;
"""

srv = subprocess.Popen([sys.executable, "-m", "http.server", "8003"], cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
time.sleep(0.8)
try:
    with sync_playwright() as p:
        b = p.chromium.launch(channel="chromium", args=["--autoplay-policy=no-user-gesture-required"])
        page = b.new_page(viewport={"width": 1000, "height": 1100}); page.set_default_timeout(8000)
        state = {"chat": [], "replies": []}
        def handle(route):
            req = route.request; path = req.url.replace(WORKER, "").split("?")[0]
            body = json.loads(req.post_data) if req.post_data else {}
            if path == "/ping":
                return route.fulfill(status=200, content_type="application/json", body=json.dumps({"ok": True, "model": "claude-haiku", "version": "2.5", "calendars": [], "home": False}))
            if path == "/tts": return route.fulfill(status=200, body=TONE, content_type="audio/mpeg")
            if path == "/chat":
                state["chat"].append(body)
                return route.fulfill(status=200, body=sse(state["replies"].pop(0) if state["replies"] else "Copy that."), content_type="text/event-stream")
            route.fulfill(status=200, content_type="application/json", body="{}")
        page.route(WORKER + "/**", handle)
        page.route("https://api.open-meteo.com/**", lambda r: r.fulfill(status=503, body=""))
        errors = []; page.on("pageerror", lambda e: errors.append(str(e)))
        page.add_init_script(FAKE_SR + f"localStorage.setItem('tars.cfg', JSON.stringify({{worker:'{WORKER}', code:'secret', liveVoice:false, fillers:false, bg:false}}));")
        page.goto("http://localhost:8003/index.html")
        page.click("#boot"); page.wait_for_timeout(1500)
        page.wait_for_function("mode === 'standby'", timeout=15000)
        recs = lambda: page.evaluate("window.__recs.length")
        last = "window.__recs[window.__recs.length - 1]"
        lastUser = lambda: (state["chat"][-1]["messages"][-1]["content"] if isinstance(state["chat"][-1]["messages"][-1]["content"], str)
                            else " ".join(c.get("text", "") for c in state["chat"][-1]["messages"][-1]["content"]))

        # --- conversation mode (on by default) ---
        check(page.evaluate("cfg.convo !== false") and page.evaluate("!cfg.wake"), "defaults: conversation mode on, wake word off")
        n = recs(); page.click("#talk"); page.wait_for_timeout(100)
        check(recs() == n + 1 and page.evaluate("mode") == "listening", "tap starts listening")
        state["replies"].append("Forty-two.")
        page.evaluate(f"{last}.say('what is the answer'); {last}.stop()")
        page.wait_for_function("mode === 'listening'", timeout=15000)
        check("what is the answer" in lastUser() and recs() == n + 2, "after he answers, he listens again on his own")
        state["replies"].append("Copy that.")
        page.evaluate(f"{last}.say('and the question'); {last}.stop()")
        page.wait_for_function(f"window.__recs.length === {n + 3}", timeout=15000)
        check(len(state["chat"]) == 2, "second turn went through without a tap")
        # silence ends the conversation without "I didn't catch that"
        chats = len(state["chat"]); page.evaluate(f"{last}.stop()"); page.wait_for_timeout(1500)
        check(page.evaluate("mode") == "standby" and recs() == n + 3 and not page.evaluate("convo.active") and len(state["chat"]) == chats, "staying quiet ends the conversation")
        check("didn't catch" not in page.text_content("#log"), "no 'didn't catch that' when the conversation just ends")
        # sign-off phrase ends it after his answer
        page.click("#talk"); state["replies"].append("Anytime.")
        page.evaluate(f"{last}.say(\"that's all, thanks\"); {last}.stop()")
        page.wait_for_timeout(2500)
        k = recs()
        check(page.evaluate("mode") == "standby" and not page.evaluate("convo.active") and page.evaluate(f"{last}.ended"), "'that's all' ends the conversation after he answers")
        # hush ends it
        page.click("#talk"); state["replies"].append("This is a long answer that goes on for a while. And on. And on some more.")
        page.evaluate(f"{last}.say('tell me something long'); {last}.stop()")
        page.wait_for_function("mode === 'speaking'", timeout=15000)
        r0 = recs(); page.click("#talk"); page.wait_for_timeout(1500)
        check(page.evaluate("mode") == "standby" and recs() == r0, "tapping HUSH ends the conversation")
        # typing ends it
        page.evaluate("cfg.convo = false")
        page.click("#talk"); state["replies"].append("Done.")
        page.evaluate(f"{last}.say('one question'); {last}.stop()"); page.wait_for_timeout(2500)
        check(page.evaluate("mode") == "standby" and page.evaluate(f"{last}.ended"), "conversation mode off: one question, then stops")
        page.evaluate("cfg.convo = true")

        # --- wake word ---
        page.evaluate("cfg.wake = true; wake.resume(0)"); page.wait_for_timeout(300)
        check(page.evaluate("!!wake.r") and page.evaluate(f"{last}.continuous") and page.evaluate("document.getElementById('talk').classList.contains('wake')"), "wake word: background listener running, mic button shows it")
        check("Wake word: listening" in page.text_content("#wakeStat") and "started 1" in page.text_content("#wakeStat"), "status line shows the wake word listening: " + page.text_content("#wakeStat"))
        page.evaluate(f"{last}.say('so anyway the stars were out', true)"); page.wait_for_timeout(300)
        check("last heard: \"so anyway the stars were out\"" in page.text_content("#wakeStat"), "status line shows what it last heard")
        check(page.evaluate("mode") == "standby" and page.evaluate("!!wake.r"), "other talk is ignored")
        page.evaluate(f"{last}.say('hey tires', true)"); page.wait_for_timeout(300)
        check(page.evaluate("mode") == "listening" and not page.evaluate("!!wake.r") and page.evaluate(f"!{last}.continuous"), "'Hey TARS' (heard as 'hey tires') opens the mic")
        state["replies"].append("Lights are on.")
        page.evaluate(f"{last}.say('turn on the deck lights'); {last}.stop()")
        page.wait_for_function("mode === 'listening'", timeout=15000)
        check("turn on the deck lights" in lastUser(), "the question after the wake word is asked")
        page.evaluate(f"{last}.stop()"); page.wait_for_timeout(2600)
        check(page.evaluate("!!wake.r") and page.evaluate("mode") == "standby", "when the conversation ends, it listens for the wake word again")
        state["replies"].append("Sixty degrees.")
        page.evaluate(f"{last}.say('hey tars what is the temperature', true)")
        page.wait_for_function("mode === 'listening'", timeout=15000)
        check("what is the temperature" in lastUser() and "hey" not in lastUser().lower().split("what")[0], "'Hey TARS, <question>' in one breath goes straight through")
        page.evaluate(f"{last}.stop()"); page.wait_for_timeout(1500)
        page.evaluate("document.dispatchEvent(new Event('visibilitychange'))")
        page.evaluate("Object.defineProperty(document, 'hidden', {value: true, configurable: true}); document.dispatchEvent(new Event('visibilitychange'))"); page.wait_for_timeout(200)
        check(not page.evaluate("!!wake.r"), "wake word stops when the page is hidden")
        page.evaluate("Object.defineProperty(document, 'hidden', {value: false, configurable: true}); document.dispatchEvent(new Event('visibilitychange'))"); page.wait_for_timeout(2400)
        check(page.evaluate("!!wake.r"), "and comes back when it's visible again")
        page.evaluate(f"{last}.onerror && {last}.onerror({{error: 'not-allowed'}})"); page.wait_for_timeout(200)
        check("blocked" in page.text_content("#wakeStat") and page.evaluate("cfg.wake") is True, "a blocked mic is explained, and the setting stays on")
        # Android: tapping TALK while the wake listener holds the mic must still work
        page.evaluate("window.__strictMic = true; convo.end(); stopSpeaking(); setMode('standby'); wake.fails = 0; wake.resume(0)"); page.wait_for_timeout(300)
        check(page.evaluate("!!wake.r"), "wake listener running before the tap")
        n = recs(); page.click("#talk"); page.wait_for_timeout(600)
        check(page.evaluate("mode") == "listening" and page.evaluate(f"{last}.started && !{last}.ended && !{last}.continuous"), "TALK works while the wake word is on (waits for the wake listener to let go)")
        page.evaluate(f"{last}.stop()"); page.wait_for_timeout(3200)
        check(page.evaluate("!!wake.r") and page.evaluate(f"{last}.started"), "wake listener comes back after, without a clash")
        page.evaluate("window.__strictMic = false")
        page.click("#settingsBtn"); page.uncheck("#cfgWake"); page.click("#closeSettings"); page.wait_for_timeout(500)
        check(not page.evaluate("!!wake.r") and not page.evaluate("cfg.wake"), "turning it off in settings stops it")
        check(not errors, "no page errors " + "; ".join(errors))
        b.close()
finally:
    srv.terminate()
print("\nALL PASSED" if not failures else f"\n{len(failures)} FAILED")
sys.exit(1 if failures else 0)
