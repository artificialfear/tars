// Streaming voice for the watch (worker 2.25): while TARS writes his answer, the uplink feeds the
// sentences straight to Fish Audio's live WebSocket and sends the audio back inside the same /ask
// stream as {type:"audio", rate, pcm (base64, 16-bit mono little-endian)} lines. The watch plays them as
// they arrive, so his voice starts without a second trip (watch → uplink → Fish) per sentence.
//
// If the live voice can't start (Fish refuses, errors, or sends nothing for a few seconds), it tries the
// next sample rate once, then gives up with {type:"voice", state:"fail"}; the watch then speaks the rest
// the old way (one MP3 per sentence). After the answer, {type:"voice", state:"end"} says all audio is out.

import { encode as mpEncode, decode as mpDecode } from "./msgpack.js";

// 24 kHz is about half the data of the phone's 44.1 kHz (the watch's link and speaker don't need more; Fish
// sends nothing at all at 22.05 kHz, checked Dec 15);
// 44.1 kHz is the known-good fallback.
export const VOICE_RATES = [24000, 44100];
export const NO_AUDIO_MS = 5000;
export const END_WAIT_MS = 30000;

export function b64(bytes) {
  let s = "";
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(s);
}

export class LiveVoice {
  /**
   * connect(): Promise<WebSocket> already accepted (Fish's live endpoint)
   * request(rate): the Fish "start" request for that sample rate
   * emit(obj): writes one line to the watch
   */
  constructor({ connect, request, emit, log = () => {}, rates = VOICE_RATES, noAudioMs = NO_AUDIO_MS, endWaitMs = END_WAIT_MS }) {
    Object.assign(this, { connect, request, emit, log, rates, noAudioMs, endWaitMs });
    this.texts = []; this.rateAt = 0; this.ws = null; this.attempt = 0;
    this.gotAudio = false; this.failed = false; this.finished = false; this.ended = false;
    this.watch = null; this.audioBytes = 0;
    this.done = new Promise((r) => { this.resolve = r; });
  }

  get rate() { return this.rates[this.rateAt]; }
  get live() { return !this.failed; }

  open() { this.start(); return this; }

  start() {
    const attempt = ++this.attempt;
    this.ws = null;
    this.connect().then((ws) => {
      if (attempt !== this.attempt || this.failed || this.finished) { try { ws.close(1000, "not needed"); } catch {} return; }
      this.ws = ws;
      ws.addEventListener("message", (ev) => {
        if (attempt !== this.attempt) return;
        let m; try { m = mpDecode(new Uint8Array(ev.data)); } catch { return; }
        if (m && m.event === "audio" && m.audio && m.audio.length) this.audio(m.audio);
        else if (m && m.event === "finish") { if (m.reason === "error") this.trouble("Fish ended the stream with an error"); else this.finish(); }
      });
      ws.addEventListener("close", (ev) => { if (attempt === this.attempt && !this.finished && !this.failed) { if (this.gotAudio) this.finish(); else this.trouble("Fish closed the stream (" + ev.code + " " + (ev.reason || "") + ")"); } });
      ws.addEventListener("error", () => { if (attempt === this.attempt) this.trouble("Fish stream error"); });
      this.send({ event: "start", request: this.request(this.rate) });
      this.texts.forEach((t, i) => { this.send({ event: "text", text: t + " " }); if (i === 0) this.send({ event: "flush" }); });
      if (this.ended) this.send({ event: "stop" });
    }).catch((e) => { if (attempt === this.attempt) this.trouble("Live voice couldn't connect: " + e.message); });
  }

  send(msg) { try { this.ws && this.ws.send(mpEncode(msg)); } catch (e) { this.trouble("Live voice send failed: " + e.message); } }

  say(text) {
    const t = String(text || "").trim();
    if (!t || this.failed || this.finished) return;
    this.texts.push(t);
    if (this.ws) { this.send({ event: "text", text: t + " " }); if (this.texts.length === 1) this.send({ event: "flush" }); }
    if (this.texts.length === 1) this.arm();
  }

  // No audio a few seconds after the first words went in: treat it as a failure.
  arm() {
    clearTimeout(this.watch);
    this.watch = setTimeout(() => { if (!this.gotAudio && !this.failed && !this.finished) this.trouble("no audio after " + Math.round(this.noAudioMs / 1000) + " seconds"); }, this.noAudioMs);
  }

  audio(bytes) {
    if (this.failed || this.finished) return;
    if (!this.gotAudio) { this.gotAudio = true; clearTimeout(this.watch); }
    this.audioBytes += bytes.length;
    this.emit({ type: "audio", rate: this.rate, pcm: b64(bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes)) });
  }

  // Before any audio: try the next rate once (all the text is sent again). After audio: give up.
  trouble(why) {
    if (this.failed || this.finished) return;
    clearTimeout(this.watch);
    try { this.ws && this.ws.close(1000, "retry"); } catch {}
    if (!this.gotAudio && this.rateAt + 1 < this.rates.length) {
      this.log("voice-live", why + " at " + this.rate + " Hz; trying " + this.rates[this.rateAt + 1] + " Hz");
      this.rateAt++;
      this.start();
      if (this.texts.length) this.arm();
      return;
    }
    this.failed = true;
    this.log("voice-live", why);
    this.emit({ type: "voice", state: "fail", detail: why, audio: this.gotAudio });
    this.resolve();
  }

  finish() {
    if (this.finished || this.failed) return;
    this.finished = true; clearTimeout(this.watch);
    try { this.ws && this.ws.close(1000, "done"); } catch {}
    this.resolve();
  }

  // The answer is complete: Fish says the rest, then we wait for its last audio (at most END_WAIT_MS).
  end() {
    if (this.ended) return this.done;
    this.ended = true;
    if (!this.texts.length) this.finish();
    else if (this.ws) this.send({ event: "stop" });
    const cap = new Promise((r) => setTimeout(r, this.endWaitMs));
    return Promise.race([this.done, cap]).then(() => { if (!this.finished && !this.failed) this.finish(); });
  }

  cancel() {
    this.attempt++; this.failed = true; clearTimeout(this.watch);
    try { this.ws && this.ws.close(1000, "cancelled"); } catch {}
    this.resolve();
  }
}
