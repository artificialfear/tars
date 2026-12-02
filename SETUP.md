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
4. Click **Edit code**. Delete everything in the editor, paste in the full contents of `worker/worker.js` from this repo, and click **Deploy**.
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

## 5. Power on

1. Open **https://artificialfear.github.io/tars/** in **Chrome**, on your computer or Android phone.
2. Tap **TAP TO POWER ON**. On first run the settings panel opens.
3. Paste the **uplink URL** and **access code**, then tap **TEST UPLINK**. TARS should answer out loud.
4. Close settings. TARS builds its voice library in the background (about 40 short lines, one time per browser).
5. Tap **TALK** and allow the microphone when Chrome asks.

Each device needs the URL and code entered once; they're saved in that browser only.

---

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
