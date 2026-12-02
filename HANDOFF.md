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

## Testing
`python3 tests/smoke.py`: Playwright with mocked Worker routes and a tone MP3 fixture. It covers setup, the voice-library build, local commands, tag parsing, sentence chunking (abbreviations, decimals), history, theme, and mobile. Screenshots go to `tests/shots/` (gitignored).

## Decisions (Mat)
- Option B (custom web app) over ElevenLabs Agents. Version 1 = conversation + settings dials, push-to-talk.
- Repo: `artificialfear/tars`.
- Voice: a Fish Audio community voice Mat found.

## Open items / ideas for v2
- Smart-home actions (tie into the smart-home / Google Home replacement project) via Claude tool use in the Worker.
- "Hey TARS" wake word, which would likely need a local/PC version.
- Persistent memory across sessions (Cloudflare KV).
- Live info (weather, calendar) through Worker tools.
