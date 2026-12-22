# TARS for Android Auto

TARS as a media app: his icon on the car screen, two tabs, and his own voice through the car speakers.

- **Now:** Talk to TARS (a test), Morning briefing, What needs me today, Next event, Weather, Evening wrap-up.
- **Replay:** the last 12 things he said. Replays are saved on the phone and cost nothing.
- **By voice:** "Play my briefing on TARS", or "Play what's on my calendar tomorrow on TARS": anything that isn't a briefing
  is asked as a question.
- **On the player:** Talk to TARS and Say it again.

**Download:** https://github.com/artificialfear/tars/releases/download/car-latest/tars-car.apk
(rebuilt by GitHub every time `car/` changes).

## Install (once), on the phone

1. Open the download link in Chrome on the phone, then open the file. Allow Chrome to install apps if asked.
   If Samsung's Auto Blocker stops it: Settings > Security and privacy > Auto Blocker > off, install, then turn it back on.
2. Open **TARS Car**. Type the full TARS access code (not the House Lights one) and tap **SAVE AND CHECK**.
3. Tap **ALLOW MICROPHONE** and **ALLOW APPEAR ON TOP** (only the Talk test needs these). If "Appear on top" is greyed out:
   Settings > Apps > TARS > three-dot menu > Allow restricted settings, then try again.
4. Tap **PLAY MORNING BRIEFING** and **TALK TO TARS** to try both at home.
5. **Let Android Auto show it:** Settings > search "Android Auto" > Additional settings in the app. Tap **Version**, then tap
   **Version and permission info** 10 times and accept. Three-dot menu > **Developer settings** > check **Unknown sources**.
6. Connect to the car. If TARS isn't in the app list, look in Android Auto's **Customize launcher** on the phone.

To update, download and open the new file; it installs over the old one.

## How it works

- `CarService`: a Media3 MediaLibraryService. Only Android Auto, Google's assistants, the system and this app can connect.
- `Engine` gets the words (`/briefing` or `/ask`, device "car") and his voice into a `Clip`; the player reads the clip. Replaying,
  restarting or losing the connection never asks TARS a second time.
- `Listen`: Android silences the mic for apps that aren't on screen, so Talk opens `ListenActivity` on the phone for a few seconds
  (needs "Appear on top"). It uses the phone's mic, not the car's. Results go to the problem log as kind "car".
- `car/test.sh` runs on the CI emulator: a MediaBrowser drives the app as Android Auto does, against a pretend uplink.
