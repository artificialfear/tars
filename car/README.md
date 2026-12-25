# TARS for Android Auto

TARS as a media app: his icon on the car screen, three tabs, and his own voice through the car speakers.

- **Now:** a list: Talk to TARS, Morning briefing, What needs me today (how many), the next event (its time), the weather (the
  temperature) and Evening wrap-up. The numbers come from the uplink's `/car` and `/hub/needs`, read when the tab opens; no Claude.
- **Garage:** how the door is and for how long, and one button to open or close it. More than 1 km from home, or when TARS can't tell,
  opening goes through an "Open anyway" page first. He says when it's done, or that the door hasn't moved. Nothing is sent twice.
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
- `Art`: draws the tiles and player pictures on request; each picture's address holds everything in it. Icons: Tabler (MIT) and the watch's garage logo.
- `Focus`: borrows the speakers, so music resumes when he's done.
- `Listen`: Android silences the mic for apps that aren't on screen, so Talk opens `ListenActivity` on the phone for a few seconds
  (needs "Appear on top"). It uses the phone's mic, not the car's. Results go to the problem log as kind "car".
- `car/test.sh` runs on the CI emulator: a MediaBrowser drives the app as Android Auto does, against a pretend uplink.

# TARS Home (the tiles)

A second app, `car/home`: a smart-home app for Android Auto (Car App Library, category IOT). Seven small tiles: Garage, Talk, Weather, Next event,
Raven Band, Morning, Evening. Nothing opens a player. Closing the garage is one tap; opening asks first. TARS the media app stays as it is
(Talk, Replay, "Play ... on TARS").

Android Auto only shows this kind of app when it came from Google Play, so it goes on a private **internal test** there. Not public, no review.

1. In Play Console: Create app, name **TARS Home**, App, Free.
2. Upload key (once): two repository secrets on GitHub, `PLAY_KEYSTORE_B64` and `PLAY_KEYSTORE_PASS` (alias `upload`). Then GitHub builds
   `tars-home.aab` on the `home-latest` release.
3. Test and release > Testing > Internal testing: add your own Gmail as a tester, create a release, upload `tars-home.aab`, roll it out.
4. Open the tester link on the phone, accept, install from Google Play.
5. Open **TARS Home** on the phone, enter the full TARS access code, Save and check. Then connect to the car.

Shared code (uplink, voice, garage, pictures) is in `car/core`.
