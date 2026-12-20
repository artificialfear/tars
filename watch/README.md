# TARS for Galaxy Watch

A small Wear OS app: tap **TALK** (or the TARS tile, or a TARS complication on a watch face), speak, and
TARS answers on the screen and out loud in his voice. It uses the uplink's `/ask` route, so he can switch
lights and scenes, add calendar events and reminders, remember things, check Gmail and search the web,
the same as on the phone.

- **Download:** https://github.com/artificialfear/tars/releases/download/watch-latest/tars-watch.apk
  (rebuilt by GitHub every time `watch/` changes; see the "Watch app" workflow).
- **Say a greeting when opened** (setup, off by default): he says hello out loud, then listens.
- **Opens listening** from the app list or the Home double-press (Settings → Advanced features → Customize keys → Double press → TARS). Turn it off in setup ("Listen when opened").
- **Follow-up:** when TARS ends on a question, the watch listens again ("Listen again after a question").
- **TARS Scenes tile:** Showtime, Intermission, Stand Down, Rip and Tear in one tap.
- **TARS Garage tile:** shows whether the garage is open; tap its button, then **hold the ring** about a second to open or close.
- **Timers** ring on the watch ("set a ten-minute timer"); allow notifications the first time so you hear the alarm sound.
- **Listens a few seconds after every answer** in case you have more (setup: "Listen a few seconds after every answer").
- **Interrupt by talking (beta):** off by default; turn it on in setup and talk over him to cut in.
- **Long-press TALK** for setup (uplink address, access code, speech options).
- **Tap TARS's reply** to hear it again. Tap the button while he's talking to stop him.
- The conversation is remembered for five minutes after the last question.
- An orange dot at the top lights when he's joking (his cue light).

## Install (once), from the Mac

1. **ADB on the Mac.** If Watch Face Studio already installs faces on the watch, you have it. Otherwise, in
   Terminal: `brew install android-platform-tools`
2. **On the watch:** Settings → About watch → Software information → tap **Software version** 5 times
   (Developer options turn on). Then Settings → Developer options → turn on **ADB debugging** and
   **Wireless debugging**. The watch and the Mac must be on the same Wi-Fi.
3. **Pair** (first time only): Developer options → Wireless debugging → **Pair new device**. The watch
   shows an address like `192.168.1.40:41235` and a 6-digit code. On the Mac:
   `adb pair 192.168.1.40:41235` and type the code.
4. **Connect:** back on the Wireless debugging screen, use the address shown there (a different port):
   `adb connect 192.168.1.40:39017`
5. **Install:** download the APK above, then `adb install ~/Downloads/tars-watch.apk`
6. **Set the code:** open TARS on the watch; the setup screen opens. Type the access code (your full TARS
   code, not the House Lights one) and tap SAVE: it checks the code with the uplink. Or set it from the
   Mac (you type the code):
   `adb shell am start -n com.artificialfear.tars.watch/.MainActivity --es code 'YOUR-CODE'`
7. **Add the tile:** swipe left from the watch face to the end of the tiles → **+** → TARS.
   **Or the complication:** long-press a watch face → Customize → pick a complication slot → TARS.
8. Turn **Wireless debugging** back off when you're done (it uses battery).

## Updating

Download the new APK and run `adb install -r ~/Downloads/tars-watch.apk`.

From build 4 on, every build is signed with the same debug key (`app/debug.keystore`, Android's public
default password), so updates install straight over the old app. Builds 1–3 used a throwaway key: going
from one of those to build 4 or later needs `adb uninstall com.artificialfear.tars.watch` once first.
For a private release key instead, add two repository secrets on GitHub (Settings → Secrets and variables → Actions):
`WATCH_KEYSTORE_B64` (a keystore made with
`keytool -genkeypair -keystore tars-watch.jks -alias tars -keyalg RSA -validity 10000`, then
`base64 -i tars-watch.jks | pbcopy` to copy it) and `WATCH_KEYSTORE_PASS` (its password).

## How it works

- Speech: the watch's own speech recognizer (`RecognizerIntent`); if there isn't one, the system input
  screen (voice, keyboard or handwriting).
- `POST /ask` with `{ text, history, device: "watch" }` → `{ text, joke, actions }`. The worker builds
  TARS's status (weather, calendar, notes, lights), runs Claude, and carries out the action tags.
- `POST /tts` with `{ text }` → MP3 in TARS's voice, played on the watch speaker.
- Rip and Tear from the watch: the song plays on the Movie Room TV if it's on; there's no phone to play
  it otherwise, and Stand Down won't run on its own when the song ends (say "stand down").
