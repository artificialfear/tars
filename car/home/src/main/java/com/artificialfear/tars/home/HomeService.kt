package com.artificialfear.tars.home

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.annotations.ExperimentalCarApi
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.artificialfear.tars.car.Engine
import com.artificialfear.tars.car.Lines
import com.artificialfear.tars.car.Say
import com.artificialfear.tars.car.Speaker
import com.artificialfear.tars.car.Want
import java.time.LocalDateTime

/** TARS Home: a smart-home app for Android Auto. Seven tiles that do things without opening a player. */
class HomeService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = HomeScreen(carContext)
    }
}

/**
 * The tiles. Titles never change: Android Auto counts a grid with different titles as another step and closes the app after
 * five, so everything live goes in the second line and the picture.
 */
@OptIn(ExperimentalCarApi::class)
class HomeScreen(car: CarContext) : Screen(car), DefaultLifecycleObserver {
    private val main = Handler(Looper.getMainLooper())
    val engine: Engine = Engine(car.applicationContext,
        onTitle = { id, t -> main.post { titled(id, t) } }, onSaved = {},
        onFollow = { after, id, _ -> main.post { doorClips.add(id); speaker.then(after, id) } },
        onInfo = { main.post { if (!gone) invalidate() } })
    val speaker = Speaker(car.applicationContext, engine::clip)
    private val doorClips = HashSet<String>()
    private var gone = false
    /** From the tap until TARS knows how it ended: the garage tile shows a spinner and takes no taps. */
    var doorBusy = false; private set
    private val tick = object : Runnable { override fun run() { engine.refresh(15_000); main.postDelayed(this, 20_000) } }

    init { lifecycle.addObserver(this); engine.prepareLines() }
    override fun onStart(owner: LifecycleOwner) { main.post(tick) }
    override fun onStop(owner: LifecycleOwner) { main.removeCallbacks(tick) }
    override fun onDestroy(owner: LifecycleOwner) { gone = true; main.removeCallbacks(tick); speaker.release(); engine.close() }

    override fun onGetTemplate(): Template {
        if (!engine.prefs.ready) return MessageTemplate.Builder("Open TARS Home on your phone and enter your access code.")
            .setTitle("TARS").setHeaderAction(Action.APP_ICON).build()
        val i = engine.info
        val items = ItemList.Builder()
        items.addItem(garageTile())
        items.addItem(tile("Talk", if (talking) "Listening" else "Tap, then speak", "talk") { talk() })
        items.addItem(tile("Weather", i?.weather?.let { Say.weatherTile(it) } ?: "Rest of today", i?.weather?.let { Say.sky(it) } ?: "partly") { ask("What's the weather for the rest of today?") })
        items.addItem(tile("Next event", i?.next?.let { Say.eventTile(it, LocalDateTime.now()) } ?: if (i != null) "None this week" else "What's next", "calendar", i?.next?.start?.dayOfMonth?.toString()) {
            ask("What's my next event, and when do I need to leave for it?") })
        items.addItem(tile("Raven Band", when (val n = engine.hub) { null -> "What needs me"; 0 -> "Nothing waiting"; 1 -> "1 needs you"; else -> "$n need you" }, "raven", engine.hub?.takeIf { it > 0 }?.toString()) { ask("What needs me today?") })
        items.addItem(tile("Morning", if (i?.briefing == "morning") "Briefing is ready" else "Briefing", "morning") { speak(Want.Brief("morning")) })
        items.addItem(tile("Evening", if (i?.briefing == "evening") "Wrap-up is ready" else "Wrap-up", "evening") { speak(Want.Brief("evening")) })
        val b = GridTemplate.Builder().setTitle("TARS").setHeaderAction(Action.APP_ICON).setSingleList(items.build())
        if (runCatching { carContext.carAppApiLevel }.getOrDefault(1) >= 8) b.setItemSize(GridTemplate.ITEM_SIZE_SMALL)
        return b.build()
    }

    /** mark: the number drawn on the picture (the calendar's day, how many things are waiting). */
    private fun tile(title: String, text: String, icon: String, mark: String? = null, tap: () -> Unit) =
        GridItem.Builder().setTitle(title).setText(text).setImage(picture(icon, mark), GridItem.IMAGE_TYPE_ICON).setOnClickListener { tap() }.build()

    private val drawn = HashMap<String, CarIcon>()
    private fun picture(name: String, mark: String?): CarIcon = drawn.getOrPut("$name/$mark") {
        CarIcon.Builder(if (mark == null) IconCompat.createWithResource(carContext, Pictures.id(name))
            else IconCompat.createWithBitmap(Pictures.marked(carContext.resources, name, mark))).build()
    }

    private fun garageTile(): GridItem {
        val d = engine.info?.door
        if (doorBusy || d?.moving == true || (engine.info == null && engine.infoAt == 0L))
            return GridItem.Builder().setTitle("Garage").setText(if (d == null) "Checking" else if (d.state == "opening") "Opening" else if (d.state == "closing") "Closing" else "Working").setLoading(true).build()
        if (d == null || d.offline) return tile("Garage", "Can't see it", "garage_offline") { engine.refresh(0) }
        val text = Say.doorTile(d)
        return if (d.state == "open") tile("Garage", text, "garage_open") { moveDoor(Want.Garage(false)) }
        else tile("Garage", text, "garage_closed") {
            // Closing is one tap. Opening the house takes a second one, wherever he is.
            screenManager.push(OpenScreen(carContext, engine.info?.away) { moveDoor(Want.Garage(true, sure = true)) })
        }
    }

    fun moveDoor(w: Want.Garage) {
        if (doorBusy) return
        doorBusy = true
        val id = engine.start(w)
        doorClips.add(id)
        speaker.say(id, overMusic = true)
        invalidate()
    }
    private var talkId: String? = null
    private val talking get() = talkId != null && !heard
    private var heard = false
    private fun talk() {
        if (talking) return
        heard = false
        val id = engine.start(Want.Talk)
        talkId = id
        speaker.say(id, overMusic = false)
        invalidate()
    }
    private fun ask(q: String) = speak(Want.Ask(q))
    private fun speak(w: Want) {
        CarToast.makeText(carContext, "One moment", CarToast.LENGTH_SHORT).show()
        speaker.say(engine.start(w), overMusic = false)
    }

    /** The engine's running commentary. For the door, anything but "opening" or "closing" means it's settled. */
    private fun titled(id: String, title: String) {
        if (gone || title.isEmpty()) return
        val door = id in doorClips
        if (id == talkId && title != "Listening…") { heard = true; invalidate() }
        if (door && title != Lines.TITLES[Lines.G_OPENING] && title != Lines.TITLES[Lines.G_CLOSING]) { doorBusy = false; invalidate() }
        if (door || id == talkId || title.startsWith("No signal") || title.contains("rejected")) CarToast.makeText(carContext, title, CarToast.LENGTH_LONG).show()
    }

    companion object { const val AMBER = 0xFFEF9F27.toInt() }
}

/** "Open the garage?" */
class OpenScreen(car: CarContext, private val away: Boolean?, private val yes: () -> Unit) : Screen(car) {
    override fun onGetTemplate(): Template = MessageTemplate.Builder(when (away) {
        false -> "Open the garage?"
        true -> "You're away from home. Open the garage anyway?"
        null -> "I can't tell if you're home. Open the garage anyway?"
    }).setTitle("Garage").setHeaderAction(Action.BACK)
        .addAction(Action.Builder().setTitle("Open").setBackgroundColor(CarColor.PRIMARY).setOnClickListener { yes(); finish() }.build())
        .addAction(Action.Builder().setTitle("Not now").setOnClickListener { finish() }.build())
        .build()
}
