package com.artificialfear.tars.car

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Drives the app the way Android Auto does (MediaBrowser + transport controls) against a pretend uplink. */
@RunWith(AndroidJUnit4::class)
class CarTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val server = MockWebServer()
    private val seen = CopyOnWriteArrayList<Pair<String, String>>()
    @Volatile private var cut = false          // drop /ask partway
    @Volatile private var liveVoice = true
    @Volatile private var door = "closed"
    @Volatile private var away = "false"
    @Volatile private var works = true         // the opener does what it's told
    @Volatile private var doorDown = false
    private lateinit var browser: MediaBrowserCompat
    private lateinit var car: MediaControllerCompat

    private fun pcm(seconds: Double) = Base64.encodeToString(ByteArray((24000 * 2 * seconds).toInt()) { (it * 31 % 64).toByte() }, Base64.NO_WRAP)

    /** A silent MP3: MPEG-1 layer III, 128 kbps, 44.1 kHz frames. */
    private fun mp3(frames: Int): okio.Buffer {
        val f = ByteArray(417); f[0] = 0xFF.toByte(); f[1] = 0xFB.toByte(); f[2] = 0x90.toByte(); f[3] = 0xC0.toByte()
        return okio.Buffer().apply { repeat(frames) { write(f) } }
    }

    @Before fun start() {
        java.io.File(context.filesDir, "said").deleteRecursively()
        Engine.stallMs = 4_000; Engine.pollMs = 400
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!; val body = request.body.readUtf8()
                seen.add(request.method + " " + path to body)
                fun json(s: String) = MockResponse().setBody(s)
                if (request.getHeader("X-Access-Code") != "good") return MockResponse().setResponseCode(401)
                return when {
                    path == "/car" -> json("""{"ok":true,"weather":{"temp":64,"code":3,"day":true,"text":"overcast","high":70},"next":{"title":"Reminder: Dentist","start":"${LocalDate.now().plusDays(1)}T14:30"},""" +
                        (if (doorDown) """"door":null""" else """"door":{"id":"cover.g","state":"$door","since":"${java.time.OffsetDateTime.now().minusMinutes(125)}"}""") + ""","away":$away,"briefing":"morning"}""")
                    path == "/hub/needs" -> json("""{"ok":true,"text":"Needs Mat (3):\n- a"}""")
                    path == "/home" -> { val open = JSONObject(body).getString("action") == "open"; if (works) door = if (open) "opening" else "closing"
                        if (works) java.util.Timer().schedule(object : java.util.TimerTask() { override fun run() { door = if (open) "open" else "closed" } }, 1500); json("{}") }
                    path == "/briefing" && request.method == "GET" -> json("""{"text":"Seventy degrees. Two events.","kind":"morning","at":"T1","date":"${LocalDate.now()}"}""")
                    path == "/briefing" -> json("""{"text":"Tomorrow is quiet.","kind":"evening","at":"T2","date":"${LocalDate.now()}"}""")
                    path == "/tts" -> MockResponse().setBody(mp3(80))
                    path.startsWith("/ask/result") -> json("""{"ok":true,"answer":{"text":"Saved answer."}}""")
                    path == "/ask" && cut -> MockResponse().setBody("""{"type":"sentence","text":"Sav"}""" + "\n" + "x".repeat(5000)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                    path == "/ask" -> json(listOf("""{"type":"sentence","text":"Clear skies."}""")
                        .plus(if (liveVoice) List(4) { """{"type":"audio","rate":24000,"pcm":"${pcm(0.5)}"}""" } else listOf("""{"type":"voice","state":"fail","audio":false}"""))
                        .plus("""{"type":"done","text":"Clear skies.","actions":[]}""").plus(if (liveVoice) """{"type":"voice","state":"end"}""" else "").joinToString("\n"))
                    else -> json("{}")
                }
            }
        }
        server.start()
        Prefs(context).apply { uplink = "http://localhost:${server.port}"; code = "good" }
        val up = CountDownLatch(1)
        inst.runOnMainSync {
            browser = MediaBrowserCompat(context, ComponentName(context, CarService::class.java), object : MediaBrowserCompat.ConnectionCallback() {
                override fun onConnected() { car = MediaControllerCompat(context, browser.sessionToken); up.countDown() }
            }, null)
            browser.connect()
        }
        assertTrue("the car connected", up.await(15, TimeUnit.SECONDS))
    }

    @After fun stop() {
        inst.runOnMainSync { car.transportControls.stop(); browser.disconnect() }
        Thread.sleep(500)
        server.shutdown()
    }

    private fun rows(id: String): List<MediaBrowserCompat.MediaItem> {
        var out: List<MediaBrowserCompat.MediaItem> = emptyList()
        val got = CountDownLatch(1)
        val cb = object : MediaBrowserCompat.SubscriptionCallback() {
            override fun onChildrenLoaded(p: String, c: MutableList<MediaBrowserCompat.MediaItem>) { out = c.toList(); got.countDown() }
            override fun onChildrenLoaded(p: String, c: MutableList<MediaBrowserCompat.MediaItem>, o: Bundle) = onChildrenLoaded(p, c)
        }
        inst.runOnMainSync { browser.subscribe(id, cb) }
        assertTrue("rows for $id", got.await(10, TimeUnit.SECONDS))
        inst.runOnMainSync { browser.unsubscribe(id, cb) }
        return out
    }
    private fun until(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("waited for: $what; state=${car.playbackState} title=${title()} seen=${seen.map { it.first }}"); Thread.sleep(50) }
    }
    private fun title() = car.metadata?.description?.title?.toString()
    private fun state() = car.playbackState?.state
    private fun playing() = state() == PlaybackStateCompat.STATE_PLAYING
    private fun ended() = state() == PlaybackStateCompat.STATE_STOPPED || state() == PlaybackStateCompat.STATE_PAUSED || state() == PlaybackStateCompat.STATE_NONE
    private fun count(p: String) = seen.count { it.first == p && !(p == "POST /tts" && JSONObject(it.second).optString("text") in Lines.TEXT.values) }
    private fun play(id: String) = inst.runOnMainSync { car.transportControls.playFromMediaId(id, null) }
    private fun say(q: String) = inst.runOnMainSync { car.transportControls.playFromSearch(q, null) }

    @Test fun tabsAndRows() {
        assertEquals(listOf("Now", "Garage", "Replay"), rows(browser.root).map { it.description.title.toString() })
        val now = rows("now")
        assertEquals(6, now.size)
        assertTrue(now.all { it.isPlayable && it.description.iconUri != null })
        assertEquals("nothing is asked by looking", 0, count("POST /ask") + count("POST /briefing") + count("POST /home"))
    }

    /** Reads a tab until it says what's wanted (it fills in after the first look). */
    private fun rowsWhen(id: String, ok: (List<MediaBrowserCompat.MediaItem>) -> Boolean): List<MediaBrowserCompat.MediaItem> {
        var r = rows(id)
        val end = System.currentTimeMillis() + 20_000
        while (!ok(r)) { if (System.currentTimeMillis() > end) throw AssertionError("$id stayed ${r.map { it.description.title }}"); Thread.sleep(300); r = rows(id) }
        return r
    }
    private fun names(r: List<MediaBrowserCompat.MediaItem>) = r.map { it.description.title.toString() }
    private fun waitTitle(t: String) = until("title $t") { title() == t }

    @Test fun rowsShowRealThings() {
        val r = rowsWhen("now") { l -> l.any { it.description.title == "Dentist" } && l.any { it.description.title == "3 things need you today" } }
        assertEquals("Tomorrow at 2:30 PM", r.first { it.mediaId == "next" }.description.subtitle.toString())
        assertEquals("64° and overcast", r.first { it.mediaId == "weather" }.description.title.toString())
        assertEquals("Ready to play", r.first { it.mediaId == "morning" }.description.subtitle.toString())
        assertEquals(listOf("talk", "morning", "needs", "next", "weather", "evening"), r.map { it.mediaId })
        assertEquals("Now is a list", 1, browser.extras?.getInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"))
        for (i in r) {
            val b = context.contentResolver.openInputStream(i.description.iconUri!!).use { android.graphics.BitmapFactory.decodeStream(it) }
            assertEquals(400, b.width)
            val colors = HashSet<Int>(); for (x in 0 until 400 step 5) for (y in 0 until 400 step 5) colors.add(b.getPixel(x, y))
            assertTrue("${i.mediaId} has a picture", colors.size > 2)
        }
        assertFalse("no search button", browser.extras?.getBoolean("android.media.browse.SEARCH_SUPPORTED", false) ?: false)
    }

    @Test fun garageOpensAndSaysSo() {
        val r = rowsWhen("garage") { names(it) == listOf("Garage is closed", "Open the garage") }
        assertEquals(listOf("Garage is closed", "Open the garage"), names(r))
        assertEquals("For 2 h 5 min", r[0].description.subtitle.toString())
        play("garage:open")
        waitTitle("Opening the garage"); waitTitle("Garage is open")
        until("he says it") { playing() }
        assertEquals(1, count("POST /home"))
        assertEquals("open", JSONObject(seen.first { it.first == "POST /home" }.second).getString("action"))
        assertEquals("Close the garage", names(rowsWhen("garage") { it.size == 2 && names(it)[1] != "Open the garage" })[1])
        until("ended") { ended() }
        // Say it again, and the car's play button, only repeat his words.
        inst.runOnMainSync { car.transportControls.sendCustomAction(CarService.AGAIN, null) }
        until("again") { playing() }
        inst.runOnMainSync { car.transportControls.skipToPrevious() }
        Thread.sleep(1500)
        assertEquals("the door was only told once", 1, count("POST /home"))
        assertTrue("not kept for replay", rows("replay").isEmpty())
    }

    @Test fun garageTwoTapsSendOne() {
        play("garage:open"); Thread.sleep(500); play("garage:open"); Thread.sleep(2500)
        assertEquals(1, count("POST /home"))
    }

    @Test fun garageAwayAsksFirst() {
        away = "true"
        val r = rowsWhen("garage") { it.size == 2 && names(it)[1] == "Open anyway" }
        assertEquals("Open anyway", r[1].description.title.toString())
        assertTrue(r[1].isBrowsable && !r[1].isPlayable)
        assertEquals(listOf("Yes, open the garage"), names(rows(r[1].mediaId!!)))
        play("garage:open")              // an old screen from before he left
        waitTitle("Away from home: not opened")
        assertEquals(0, count("POST /home"))
        play("garage:sure")
        waitTitle("Garage is open")
        assertEquals(1, count("POST /home"))
    }

    @Test fun garageUnknownPlaceAsksFirstAndClosingNever() {
        away = "null"
        rowsWhen("garage") { it.size == 2 && names(it)[1] == "Open anyway" && it[1].description.subtitle.toString().contains("can't tell") }
        door = "open"; away = "true"
        play("garage:close")
        waitTitle("Garage is closed")
        assertEquals("close", JSONObject(seen.first { it.first == "POST /home" }.second).getString("action"))
    }

    @Test fun garageStuckIsSaidNotRetried() {
        works = false
        play("garage:open")
        waitTitle("Door hasn't moved")
        until("he says it") { playing() }
        assertEquals(1, count("POST /home"))
    }

    @Test fun garageAlreadyOpenSendsNothing() {
        door = "open"
        play("garage:open")
        waitTitle("Garage is open")
        assertEquals(0, count("POST /home"))
    }

    @Test fun garageOutOfSight() {
        doorDown = true
        assertEquals(1, rowsWhen("garage") { names(it)[0] == "Can't see the garage" }.size)
        play("garage:open")
        waitTitle("Can't see the garage")
        assertEquals(0, count("POST /home"))
    }

    @Test fun musicGetsTheSpeakersBack() {
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        val heard = CopyOnWriteArrayList<Int>()
        val music = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build())
            .setOnAudioFocusChangeListener({ heard.add(it) }, android.os.Handler(context.mainLooper)).build()
        audio.requestAudioFocus(music)
        play("morning")
        until("playing") { playing() }
        until("music asked to wait") { heard.contains(android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) }
        until("music told to go on") { heard.lastOrNull() == android.media.AudioManager.AUDIOFOCUS_GAIN }
        assertFalse("never told to stop for good", heard.contains(android.media.AudioManager.AUDIOFOCUS_LOSS))
        audio.abandonAudioFocusRequest(music)
    }

    private fun listenAsMusic(run: (List<Int>) -> Unit) {
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        val heard = CopyOnWriteArrayList<Int>()
        val music = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build())
            .setOnAudioFocusChangeListener({ heard.add(it) }, android.os.Handler(context.mainLooper)).build()
        audio.requestAudioFocus(music)
        try { run(heard) } finally { audio.abandonAudioFocusRequest(music) }
    }
    private fun neverPaused(heard: List<Int>) = assertTrue("music was never paused: $heard",
        heard.none { it == android.media.AudioManager.AUDIOFOCUS_LOSS || it == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT })

    @Test fun garageKeepsTheMusicGoing() = listenAsMusic { heard ->
        play("garage:open")
        waitTitle("Garage is open"); until("he says it") { playing() }; until("ended") { ended() }
        neverPaused(heard)
    }

    @Test fun garageRowButtonLeavesThePlayerAlone() = listenAsMusic { heard ->
        val r = rowsWhen("garage") { names(it) == listOf("Garage is closed", "Open the garage") }
        assertEquals(listOf(CarService.GARAGE_OPEN), r[0].description.extras!!.getStringArrayList(androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_KEY_CUSTOM_BROWSER_ACTION_ID_LIST))
        assertEquals(3, browser.extras!!.getParcelableArrayList<Bundle>(androidx.media.utils.MediaConstants.BROWSER_SERVICE_EXTRAS_KEY_CUSTOM_BROWSER_ACTION_ROOT_LIST)!!.size)
        val before = title()
        var said = ""
        val got = CountDownLatch(1)
        inst.runOnMainSync {
            browser.sendCustomAction(CarService.GARAGE_OPEN, Bundle(), object : MediaBrowserCompat.CustomActionCallback() {
                override fun onResult(a: String?, e: Bundle?, res: Bundle?) { said = res?.getString(androidx.media.utils.MediaConstants.EXTRAS_KEY_CUSTOM_BROWSER_ACTION_RESULT_MESSAGE).orEmpty(); got.countDown() }
            })
        }
        assertTrue(got.await(5, TimeUnit.SECONDS)); assertEquals("Opening the garage", said)
        until("the door is told") { count("POST /home") == 1 }
        rowsWhen("garage") { names(it)[0] == "Garage is open" }
        Thread.sleep(1500)
        assertFalse("the player never started", playing()); assertEquals(before, title())
        assertEquals(1, count("POST /home"))
        neverPaused(heard)
    }

    @Test fun garageRowButtonAwayDoesNothing() {
        away = "true"
        rowsWhen("garage") { it.size == 2 && names(it)[1] == "Open anyway" }.let { assertTrue(it[0].description.extras?.containsKey(androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_KEY_CUSTOM_BROWSER_ACTION_ID_LIST) != true) }
        inst.runOnMainSync { browser.sendCustomAction(CarService.GARAGE_OPEN, Bundle(), null) }
        Thread.sleep(2000)
        assertEquals(0, count("POST /home"))
    }

    @Test fun anItemFromBeforeDoesNothing() {
        play("0123456789abcdef")
        Thread.sleep(2000)
        assertEquals(0, count("POST /briefing") + count("POST /ask") + count("POST /home"))
    }

    @Test fun briefingUsesTodaysThenReplaysFree() {
        play("morning")
        until("playing") { playing() }
        assertEquals("Morning briefing", title())
        assertEquals(0, count("POST /briefing"))
        until("ended") { ended() }
        play("morning")
        until("playing again") { playing() }
        assertEquals("the voice was only made once", 1, count("POST /tts"))
        assertEquals(1, rows("replay").size)
    }

    @Test fun eveningIsWrittenWhenMissing() {
        say("evening wrap-up")
        until("playing") { playing() }
        assertEquals(1, count("POST /briefing"))
        assertEquals("Evening wrap-up", title())
    }

    @Test fun spokenQuestionOnceThenAgainAndReplay() {
        say("what's on my calendar tomorrow on TARS")
        until("playing") { playing() }
        assertEquals("What's on my calendar tomorrow", title())
        val b = JSONObject(seen.first { it.first == "POST /ask" }.second)
        assertEquals("what's on my calendar tomorrow", b.getString("text"))
        assertEquals("car", b.getString("device"))
        val names = car.playbackState.customActions.map { it.name.toString() }
        assertEquals(listOf("Talk to TARS", "Say it again"), names)
        until("ended") { ended() }
        inst.runOnMainSync { car.transportControls.sendCustomAction(CarService.AGAIN, null) }
        until("again") { playing() }
        until("ended again") { ended() }
        // The car's own play button after the end, too.
        inst.runOnMainSync { car.transportControls.play() }
        until("play button") { playing() }
        play(rows("replay").first().mediaId!!)
        until("replay") { playing() }
        assertEquals("never asked twice", 1, count("POST /ask"))
        assertEquals(0, count("POST /tts"))
    }

    @Test fun droppedAnswerIsFetchedNotAskedAgain() {
        cut = true
        say("add dentist friday")
        until("playing") { playing() }
        assertEquals(1, count("POST /ask"))
        assertEquals(1, seen.count { it.first.startsWith("GET /ask/result") })
    }

    @Test fun noLiveVoiceStillSpeaks() {
        liveVoice = false
        say("weather please")
        until("playing") { playing() }
        assertEquals(1, count("POST /tts"))
    }

    @Test fun wrongCodeSaysSo() {
        Prefs(context).code = "bad"
        java.io.File(context.filesDir, "lines").deleteRecursively()
        play("weather")
        until("error") { state() == PlaybackStateCompat.STATE_ERROR || title() == "Access code rejected" }
        until("title") { title() == "Access code rejected" }
    }

    @Test fun talkWithoutTheMicDoesntHang() {
        play("talk")
        until("a reason in the title") { title()?.contains("microphone", true) == true }
        assertEquals(0, count("POST /ask"))
        until("he says so") { playing() }
    }

    @Test fun notSetUpYet() {
        Prefs(context).code = ""
        val r = rows("now")
        assertEquals(1, r.size)
        assertFalse(r[0].isPlayable)
    }

    @Test fun whatWordsMean() {
        assertEquals(Want.Brief("morning"), Spoken.want("", null))
        assertEquals(Want.Brief("morning"), Spoken.want("my briefing on TARS", null))
        assertEquals(Want.Brief("evening"), Spoken.want("Evening wrap up", null))
        assertEquals(Want.Ask("how did the briefing for parents go"), Spoken.want("how did the briefing for parents go", null))
        assertEquals(Want.Replay("a"), Spoken.want("that again", "a"))
    }
}
