# TARS setup guide

TARS has two parts:

- **The page:** `index.html`, hosted free on GitHub Pages at `artificialfear.github.io/tars`. It's public, so it holds **no keys**.
- **The uplink:** a small Cloudflare Worker (free) that holds your API keys. It passes the page's requests to Claude (the brain) and Fish Audio (the voice).

The whole setup takes about 30–40 minutes. Do the steps in order and keep a notes file open, because you'll copy three values along the way.

---

## 1. Anthropic API key (the brain)

1. Go to **console.anthropic.com** and sign up. This account is separate from your Claude.ai subscription.
2. **Billing:** add a payment method and buy a small amount of credit. $5 will last a long time.
3. **Strongly recommended:** under *Limits*, set a monthly spend limit (e.g. $10) so nothing can run away.
4. Go to **API Keys → Create Key** and name it `tars`. Copy the key (it starts with `sk-ant-`). **You only see it once.**

## 2. Fish Audio API key (the voice)

1. Sign in at **fish.audio** (the account you used to find the voice).
2. Open the developer / **API Keys** page from your account menu and create a key. Copy it.
3. Add a little API credit. API billing is pay-as-you-go and separate from the app subscription. TARS's short replies cost pennies a month.

## 3. Cloudflare Worker (the uplink)

1. Sign up free at **dash.cloudflare.com**.
2. Go to **Workers & Pages → Create → Create Worker** (the "Hello World" starter is fine).
3. Name it `tars-uplink` and click **Deploy**.
4. Connect the code: in the worker go to **Settings → Builds → Connect**, pick GitHub, authorize Cloudflare for the `tars` repo, branch `main`, root directory `/`, deploy command `npx wrangler deploy`. Every push to main now deploys `worker/` using `wrangler.toml` (it also creates the cron schedule and KV binding). Create the KV namespace first (**Storage & databases → Workers KV → Create**, name `tars-kv`) and put its id in `wrangler.toml`.
5. Go back to the worker's **Settings → Variables and Secrets** and add these. Choose type **Secret** for all three:

   | Name | Value |
   |---|---|
   | `ANTHROPIC_API_KEY` | your `sk-ant-…` key |
   | `FISH_API_KEY` | your Fish Audio key |
   | `ACCESS_CODE` | a passphrase you make up, e.g. `cue-light-75` |

   Save or deploy after adding them.
6. Copy the worker's URL. It looks like `https://tars-uplink.YOURNAME.workers.dev`.

**Optional settings** (type **Text**, not Secret):
- `CLAUDE_MODEL`: defaults to `claude-haiku-5-5`, which is fast and cheap and ideal for voice. Set `claude-sonnet-5-5` if you want a smarter, slightly slower TARS.
- `FISH_MODEL`: defaults to `s2.1-pro`. Fish also offers `s2.1-pro-free` under a fair-use policy if you want to try free first.

## 4. GitHub repo

1. Create an **empty public** repo named `tars` under **artificialfear**, with no README.
2. Give Claude access: **github.com/apps/claude/installations/select_target → Configure → Only select repositories → add `tars`**.
3. Tell Claude it's ready. Claude pushes the code.
4. In the repo, go to **Settings → Pages → Deploy from a branch → `main` / root → Save**. Wait 1–2 minutes.

## Optional: link your Google Calendar (read-only)

1. On a computer, open **calendar.google.com → ⚙ Settings**.
2. In the left column, under **Settings for my calendars**, click your calendar (usually your name).
3. Scroll to **Integrate calendar** and copy the **Secret address in iCal format** (it ends in `basic.ics`).
4. In Cloudflare, open the worker's **Settings → Variables and Secrets → + Add variable**. Type: **Secret**, name: `GCAL_ICS_URL`, value: that address. Deploy.
5. In TARS, use **⚙ → TEST UPLINK**. It should say "Calendar: linked."

Anyone with that secret address can read your calendar. Never post it publicly. If it ever leaks, Google lets you reset it on the same settings page.

## Optional: let TARS add events and reminders (Google sign-in)

This is a one-time setup of about 15 minutes, done on a computer. Afterward, TARS can put events on your Google Calendar. You confirm each one with an Add/Cancel card first. Your phone gets them through the Google Calendar app.

**A. Make a Google Cloud project**
1. Go to **console.cloud.google.com** and sign in with the Google account that owns your calendar.
2. Use the project picker at the top → **New project** → name it `TARS` → **Create**, then make sure it's selected.
3. Search the top bar for **Google Calendar API** → open it → **Enable**.

**B. Set up the sign-in screen**
4. Search **Google Auth Platform** (it may be called **OAuth consent screen**) → **Get started**.
   - App name: `TARS` · Support email: you · Audience: **External** · Contact email: you → **Create**.
5. Open **Audience** → **Publish app** → confirm. *This step matters: while an app is in "Testing," Google signs it out after 7 days. Publishing keeps it signed in. It stays private; only you will use it.*

**C. Make the client**
6. Open **Clients** → **Create client** → type **Web application** → name `TARS uplink`.
7. Under **Authorized redirect URIs** → **Add URI** → paste exactly:
   `https://tars-uplink.mathew-t-graham.workers.dev/google/callback`
8. **Create.** Google shows a **Client ID** and **Client secret**. Keep that window open.

**D. Give them to the worker**
9. In Cloudflare, open the worker's **Settings → Variables and Secrets** and add two **Secrets**: `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`. Deploy.

**E. Sign in once**
10. Open `https://tars-uplink.mathew-t-graham.workers.dev/google/connect?code=YOUR_ACCESS_CODE` (your TARS access code).
11. Pick your Google account. You'll see **"Google hasn't verified this app."** That's expected, because it's your own app. Click **Advanced → Go to TARS (unsafe) → Continue/Allow**.
12. The page shows a long **refresh token**. Copy it into Cloudflare as a third **Secret** named `GOOGLE_REFRESH_TOKEN`. Deploy, then close that tab.
13. In TARS: **⚙ → TEST UPLINK** should say **"+ adding events."**

Try: "TARS, add dentist Thursday at three at Smile Dental," or "Remind me to call Mom tomorrow at six thirty."

If TARS ever says Google sign-in expired, repeat step 10–12. To cut TARS off completely, remove TARS at **myaccount.google.com → Security → Third-party apps**.

## 5. Power on

1. Open **https://artificialfear.github.io/tars/** in **Chrome**, on your computer or Android phone.
2. Tap **TAP TO POWER ON**. On first run the settings panel opens.
3. Paste the **uplink URL** and **access code**, then tap **TEST UPLINK**. TARS should answer out loud.
4. Close settings. TARS builds its voice library in the background (about 40 short lines, one time per browser).
5. Tap **TALK** and allow the microphone when Chrome asks.

Each device needs the URL and code entered once; they're saved in that browser only.

---

## Optional: Gmail (read-only)

Lets TARS search and read your personal Gmail. He can't send, delete or change anything.

1. **Google Cloud console** → the project TARS's calendar uses → **APIs & Services → Library** → search **Gmail API** → **Enable**.
2. **APIs & Services → OAuth consent screen → Data access** (or **Scopes**) → **Add or remove scopes** → tick `.../auth/gmail.readonly` → **Update** → **Save**.
3. Open `https://tars-uplink.mathew-t-graham.workers.dev/google/connect?code=YOUR_ACCESS_CODE`, sign in with your personal Google account, and allow **both** Calendar and **Read your email**. Google may warn that the app isn't verified; it's your own app, so choose **Advanced → Go to TARS**.
4. Copy the token it shows. In Cloudflare → **tars-uplink** → Settings → Variables and Secrets, **edit** `GOOGLE_REFRESH_TOKEN` and paste the new token. Save.
5. Reload TARS. Ask him "Did I get any email from Amazon this week?"

## Optional: House Lights (lights only, for other people's devices)

House Lights is the light panel on its own, for Emily's phone or a wall tablet. It can't talk to TARS or see your calendar, memory or credit.

1. Cloudflare → Workers & Pages → **tars-uplink** → Settings → Variables and Secrets → **Add** → type **Secret**, name `LIGHTS_CODE`, value: a new code of 8 or more characters, different from your ACCESS_CODE. Save. You don't need to redeploy.
2. On the device, open Chrome to `https://artificialfear.github.io/tars/?panel=1&lights=1` and tap **TAP TO START**.
3. Enter the uplink URL and the House Lights code, then close settings. The lights appear.
4. Chrome menu → **Add to Home screen**. It installs as **House Lights** with a light-bulb icon.
5. To cut those devices off, change `LIGHTS_CODE` in Cloudflare. Your own code keeps working.

## Things to try

- "Set humor to sixty percent." / "Lower your honesty." / "What's your discretion setting?"
- "TARS, give me a pep talk before my concert." Then try it again at humor 100.
- Drag the sliders. TARS announces the new value.
- On a keyboard, **hold Space** to talk.

## Troubleshooting

| Problem | Fix |
|---|---|
| UPLINK: CODE? | The access code in TARS settings doesn't match `ACCESS_CODE` in Cloudflare. |
| UPLINK: KEYS? | A key is missing in the worker's Variables and Secrets. Add it and redeploy. |
| UPLINK: OFFLINE | Wrong worker URL, or the worker code wasn't deployed. |
| "Claude error 401" | The Anthropic key is wrong or has no credit. |
| "Fish Audio error 402/401" | The Fish key is wrong or has no API credit. |
| Text appears but no voice | Check **Speak replies out loud** in settings, and the device's volume. |
| Mic does nothing | Use Chrome. Click the lock icon in the address bar → allow Microphone. |
| Voice sounds too thin or tinny | Lower **Filter amount** in settings, or turn the filter off. |
| Voice model removed from Fish | Paste a new voice ID in settings. The library rebuilds itself. |

## Security notes

- The keys live only in Cloudflare. The repo and the page never contain them.
- The access code stops strangers who find your worker URL from spending your credit. Don't post it anywhere public.
- The worker only accepts requests from `artificialfear.github.io` (and localhost for testing).
- The Anthropic spend limit from step 1 is your safety net.

## Galaxy Watch app

See [watch/README.md](watch/README.md): download the APK from the `watch-latest` release, install it with
`adb` over Wi-Fi from the Mac, enter the full access code on the watch, then add the TARS tile or
complication.
