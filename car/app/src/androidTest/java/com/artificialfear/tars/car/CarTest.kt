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
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!; val body = request.body.readUtf8()
                seen.add(request.method + " " + path to body)
                fun json(s: String) = MockResponse().setBody(s)
                if (request.getHeader("X-Access-Code") != "good") return MockResponse().setResponseCode(401)
                return when {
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
    private fun count(p: String) = seen.count { it.first == p }
    private fun play(id: String) = inst.runOnMainSync { car.transportControls.playFromMediaId(id, null) }
    private fun say(q: String) = inst.runOnMainSync { car.transportControls.playFromSearch(q, null) }

    @Test fun tabsAndRows() {
        assertEquals(listOf("Now", "Replay"), rows(browser.root).map { it.description.title.toString() })
        val now = rows("now")
        assertEquals(6, now.size)
        assertTrue(now.all { it.isPlayable && it.description.iconUri != null })
        assertEquals("nothing is asked by looking", 0, seen.size)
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
