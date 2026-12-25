package com.artificialfear.tars.home

import androidx.car.app.OnDoneCallback
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.car.app.ScreenManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.artificialfear.tars.car.Engine
import com.artificialfear.tars.car.Door
import com.artificialfear.tars.car.Next
import com.artificialfear.tars.car.Prefs
import com.artificialfear.tars.car.Say
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.concurrent.CopyOnWriteArrayList

/** Builds and taps the car screens with Google's own test kit, against a pretend uplink. */
@RunWith(AndroidJUnit4::class)
class HomeTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val server = MockWebServer()
    private val seen = CopyOnWriteArrayList<Pair<String, String>>()
    @Volatile private var door = "closed"
    @Volatile private var away = "false"
    @Volatile private var works = true
    private lateinit var car: TestCarContext
    private lateinit var screen: HomeScreen
    private lateinit var control: ScreenController

    private fun <T> ui(f: () -> T): T { var r: Result<T>? = null; inst.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }

    @Before fun start() {
        Engine.stallMs = 4_000; Engine.pollMs = 400
        val mp3 = ByteArray(417 * 40).also { for (i in 0 until 40) { it[i * 417] = 0xFF.toByte(); it[i * 417 + 1] = 0xFB.toByte(); it[i * 417 + 2] = 0x90.toByte(); it[i * 417 + 3] = 0xC0.toByte() } }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!; val body = request.body.readUtf8()
                seen.add(request.method + " " + path to body)
                return MockResponse().apply {
                    when (path) {
                        "/car" -> setBody("""{"ok":true,"weather":{"temp":64,"code":3,"day":true,"text":"overcast","high":70},"next":{"title":"Reminder: Dentist","start":"${LocalDate.now().plusDays(1)}T14:30"},"door":{"id":"cover.g","state":"$door","since":"${OffsetDateTime.now().minusMinutes(125)}"},"away":$away,"briefing":"morning"}""")
                        "/hub/needs" -> setBody("""{"text":"Needs Mat (3):\n- a"}""")
                        "/tts" -> setBody(okio.Buffer().write(mp3))
                        "/briefing" -> setBody("""{"text":"Two events.","kind":"morning","at":"T1","date":"${LocalDate.now()}"}""")
                        "/home" -> { val open = JSONObject(body).getString("action") == "open"
                            if (works) { door = if (open) "opening" else "closing"
                                java.util.Timer().schedule(object : java.util.TimerTask() { override fun run() { door = if (open) "open" else "closed" } }, 1500) }
                            setBody("{}") }
                        else -> setBody("{}")
                    }
                }
            }
        }
        server.start()
        Prefs(ApplicationProvider.getApplicationContext()).apply { uplink = "http://localhost:${server.port}"; code = "good" }
        ui {
            car = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
            screen = HomeScreen(car)
            control = ScreenController(screen)
            control.moveToState(Lifecycle.State.RESUMED)
        }
    }
    @After fun stop() { ui { control.moveToState(Lifecycle.State.DESTROYED) }; Thread.sleep(300); server.shutdown() }

    private fun tiles() = ui { (screen.onGetTemplate() as GridTemplate).singleList!!.items.map { it as GridItem } }
    private fun tile(t: String) = tiles().first { it.title.toString() == t }
    private fun until(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("waited for $what; tiles=${tiles().map { "${it.title}: ${it.text}" }} seen=${seen.map { it.first }}"); Thread.sleep(100) }
    }
    private fun tap(d: androidx.car.app.model.OnClickDelegate) { ui { d.sendClick(object : OnDoneCallback {}) }; inst.waitForIdleSync() }
    private fun moves() = seen.filter { it.first == "POST /home" }.map { JSONObject(it.second).getString("action") }
    private fun pushed() = ui { car.getCarService(ScreenManager::class.java) as TestScreenManager }.screensPushed.filterIsInstance<OpenScreen>()
    private fun question(): MessageTemplate { val q = pushed().last(); return ui { if (q.lifecycle.currentState == Lifecycle.State.INITIALIZED) ScreenController(q).moveToState(Lifecycle.State.RESUMED); q.onGetTemplate() as MessageTemplate } }

    @Test fun tilesAreLiveAndKeepTheirTitles() {
        val before = tiles().map { it.title.toString() }
        until("real numbers") { tile("Weather").text.toString() == "64°, overcast" && tile("Raven Band").text.toString() == "3 need you" }
        assertEquals("titles never change", before, tiles().map { it.title.toString() })
        assertEquals("Closed, 2 h", tile("Garage").text.toString())
        assertEquals("Dentist, " + LocalDate.now().plusDays(1).format(java.time.format.DateTimeFormatter.ofPattern("EEE", java.util.Locale.US)), tile("Next event").text.toString())
        assertTrue(moves().isEmpty())
    }

    @Test fun labelsFitTheTile() {
        val now = java.time.LocalDateTime.of(2026, 12, 25, 10, 20)
        fun e(t: String, at: java.time.LocalDateTime = now.plusDays(4)) = Say.eventTile(Next(t, at), now)
        assertEquals("Renew car", e("Reminder: Renew car registration"))
        assertEquals("Dentist, 2:30", e("Dentist", now.withHour(14).withMinute(30)))
        assertEquals("Dinner", e("Dinner with the Hendersons"))
        assertEquals("Professionaldev…", e("Professionaldevelopmentday"))
        val names = listOf("Winter Concert Rehearsal", "PL", "Lunch and Learn planning", "All-State auditions: day 2", "Meeting - Applications Team")
        for (n in names) assertTrue(e(n), e(n).length in 1..Say.TILE)
        for (m in listOf(0L, 5, 59, 60, 660, 2879, 2880, 20000)) for (s in listOf("open", "closed"))
            assertTrue(Say.doorTile(Door("x", s, 0), m * 60_000).length <= Say.TILE)
        assertEquals("Closed, 11 h", Say.doorTile(Door("x", "closed", 0), 11 * 3_600_000L + 9))
        assertEquals("64°, some clouds", Say.weatherTile(com.artificialfear.tars.car.Weather(64, 2, true, "partly cloudy", null)))
    }

    @Test fun louderButNeverOver() {
        val rate = 24000
        fun run(size: Float): Pair<Float, Int> {
            val l = com.artificialfear.tars.car.Louder(4f)
            var sum = 0.0; var peak = 0
            for (i in 0 until rate) {
                val v = l.next((Math.sin(i * 2 * Math.PI * 220 / rate) * size).toInt().toShort()).toInt()
                if (i > rate / 2) { sum += v.toDouble() * v; peak = maxOf(peak, Math.abs(v)) }
            }
            return Math.sqrt(sum / (rate / 2)).toFloat() to peak
        }
        val quiet = run(3000f); val loud = run(30000f)
        assertEquals("quiet speech is four times up", 3000 * 4 / Math.sqrt(2.0), quiet.first.toDouble(), 100.0)
        assertTrue("loud peaks are held: ${loud.second}", loud.second in 28000..31000)
    }

    @Test fun picturesAreInColorAndNumbered() {
        val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        for (n in listOf("garage_closed", "garage_open", "garage_offline", "talk", "sun", "moon", "partly", "cloud", "rain", "snow", "storm", "fog", "calendar", "raven", "morning", "evening")) {
            val b = android.graphics.BitmapFactory.decodeResource(res, Pictures.id(n), android.graphics.BitmapFactory.Options().apply { inScaled = false })
            assertEquals(n, 192, b.width)
        }
        fun px(m: String) = Pictures.marked(res, "calendar", m).let { b -> (0 until 192 * 192).count { b.getPixel(it % 192, it / 192) == 0xFF1B1D2A.toInt() } }
        assertTrue("the day is drawn", px("29") > 300)
        assertEquals("the raven's count is red", 0xFFE23B32.toInt(), Pictures.marked(res, "raven", "2").getPixel(148 - 28, 44))
    }

    @Test fun talkWithoutTheMicSaysWhy() {
        assertEquals("Tap, then speak", tile("Talk").text.toString())
        tap(tile("Talk").onClickDelegate!!)
        until("back to normal") { tile("Talk").text.toString() == "Tap, then speak" }
        assertTrue("nothing was asked", seen.none { it.first == "POST /ask" })
        until("he says so") { ui { screen.speaker.player.currentPosition > 100 || screen.speaker.player.playbackState == androidx.media3.common.Player.STATE_ENDED } }
    }

    @Test fun openingAsksThenOpensOnce() {
        until("door") { tile("Garage").text.toString().startsWith("Closed") }
        tap(tile("Garage").onClickDelegate!!)
        assertTrue("a tap on the tile only asks", moves().isEmpty())
        assertEquals("Open the garage?", question().message.toString())
        val yes = question().actions[0]
        tap(yes.onClickDelegate!!)
        assertTrue("spinner", tile("Garage").isLoading)
        tap(yes.onClickDelegate!!)               // a second tap
        until("open") { tile("Garage").text.toString().startsWith("Open") && !tile("Garage").isLoading }
        assertEquals(listOf("open"), moves())
    }

    @Test fun notNowDoesNothing() {
        until("door") { tile("Garage").text.toString().startsWith("Closed") }
        tap(tile("Garage").onClickDelegate!!)
        tap(question().actions[1].onClickDelegate!!)
        Thread.sleep(800)
        assertTrue(moves().isEmpty())
    }

    @Test fun awayIsSaid() {
        away = "true"; ui { screen.engine.refresh(0) }
        until("away") { screen.engine.info?.away == true }
        tap(tile("Garage").onClickDelegate!!)
        assertTrue(question().message.toString().startsWith("You're away from home"))
    }

    @Test fun closingIsOneTap() {
        door = "open"; ui { screen.engine.refresh(0) }
        until("open") { tile("Garage").text.toString().startsWith("Open") }
        tap(tile("Garage").onClickDelegate!!)
        until("closed") { tile("Garage").text.toString().startsWith("Closed") && !tile("Garage").isLoading }
        assertEquals(listOf("close"), moves())
    }

    @Test fun stuckDoorStopsTheSpinner() {
        works = false
        until("door") { tile("Garage").text.toString().startsWith("Closed") }
        tap(tile("Garage").onClickDelegate!!); tap(question().actions[0].onClickDelegate!!)
        assertTrue(tile("Garage").isLoading)
        until("given up") { !tile("Garage").isLoading }
        assertEquals(listOf("open"), moves())
    }

    @Test fun briefingPlays() {
        tap(tile("Morning").onClickDelegate!!)
        until("his voice") { ui { screen.speaker.player.currentPosition > 100 || screen.speaker.player.playbackState == androidx.media3.common.Player.STATE_ENDED } }
    }

    @Test fun withoutACodeItSaysSo() {
        Prefs(ApplicationProvider.getApplicationContext()).code = ""
        assertTrue(ui { screen.onGetTemplate() } is MessageTemplate)
    }
}
