package com.artificialfear.tars.car

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.time.LocalDateTime

/** TARS as a media app: Android Auto browses these lists and plays what's picked, in his voice. */
@OptIn(UnstableApi::class)
class CarService : MediaLibraryService() {
    private lateinit var engine: Engine
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var focus: Focus
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        engine = Engine(this, onTitle = { id, t -> main.post { retitle(id, t) } }, onSaved = {
            main.post { session.notifyChildrenChanged(REPLAY, engine.store.list().size, null) }
        }, onFollow = { after, id, t -> main.post { follow(after, id, t, 40) } }, onInfo = {
            main.post { for (tab in listOf(NOW, GARAGE)) session.notifyChildrenChanged(tab, children(tab).orEmpty().size, null) }
        })
        val source = DefaultMediaSourceFactory(DataSource.Factory { ClipDataSource(engine::clip) },
            ExtractorsFactory { arrayOf(PcmExtractor(), Mp3Extractor(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)) })
            // The engine does its own retrying; a failed clip has nothing more to give.
            .setLoadErrorHandlingPolicy(object : DefaultLoadErrorHandlingPolicy(0) {
                override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
            })
        player = ExoPlayer.Builder(this, source)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        focus = Focus(this, player)
        player.addListener(focus)
        session = MediaLibrarySession.Builder(this, player, Library())
            .setCustomLayout(listOf(button("Talk to TARS", R.drawable.ic_talk, TALK), button("Say it again", R.drawable.ic_again, AGAIN)))
            .build()
        engine.prepareLines()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_tars) })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session.release(); focus.drop(); player.release(); engine.close()
        super.onDestroy()
    }

    private fun button(name: String, icon: Int, action: String) =
        CommandButton.Builder().setDisplayName(name).setIconResId(icon).setSessionCommand(SessionCommand(action, Bundle.EMPTY)).build()

    private fun res(name: String): Uri = Uri.parse("android.resource://$packageName/drawable/$name")

    private fun folder(id: String, title: String, icon: Uri? = null, sub: String? = null, style: Bundle = LISTS) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(title).setSubtitle(sub).setArtist(sub).setArtworkUri(icon).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).setExtras(style).build()).build()

    private fun row(id: String, title: String, sub: String, art: Uri) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(title).setSubtitle(sub).setArtist(sub).setArtworkUri(art).setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE).build()).build()

    private fun children(id: String): List<MediaItem>? = when (id) {
        ROOT -> listOf(folder(NOW, "Now", res("t_now"), style = GRID), folder(GARAGE, "Garage", res("t_garage")), folder(REPLAY, "Replay", res("t_replay")))
        NOW -> if (!engine.prefs.ready) NOT_SET_UP else tiles()
        GARAGE -> if (!engine.prefs.ready) NOT_SET_UP else garage()
        ANYWAY -> listOf(row("garage:sure", "Yes, open the garage", "You're away from home", Art.tile("up", hot = true)))
        REPLAY -> engine.store.list().map { row("said:" + it.id, it.title, DateUtils.getRelativeTimeSpanString(it.at).toString(), Art.tile(iconOf(it.title))) }
        "setup" -> emptyList()
        else -> null
    }
    private val NOT_SET_UP get() = listOf(folder("setup", "Open TARS Car on your phone to finish setup"))

    /** The Now tab. Always the same order, so each tile keeps its place. */
    private fun tiles(): List<MediaItem> {
        val i = engine.info
        val now = LocalDateTime.now()
        val next = i?.next
        val w = i?.weather
        val looked = i != null
        return NOW_ROWS.map {
            when (it.id) {
                "talk" -> row(it.id, it.title, it.sub, Art.tile("talk", hot = true))
                "morning" -> row(it.id, it.title, if (i?.briefing == "morning") "Ready to play" else it.sub, Art.tile("sunrise"))
                "next" -> if (next != null) row(it.id, next.title.removePrefix("Reminder: "), Say.day(next.start, now), Art.tile("calendar", Say.time(next.start)))
                    else row(it.id, it.title, if (looked) "Nothing this week" else it.sub, Art.tile("calendar"))
                "weather" -> if (w != null) row(it.id, w.text.replaceFirstChar { c -> c.uppercase() }, if (w.high != null) "High of ${w.high}" else it.sub, Art.tile(Say.sky(w), "${w.temp}°"))
                    else row(it.id, it.title, it.sub, Art.tile("partly"))
                "needs" -> row(it.id, it.title, it.sub, Art.tile("hub", engine.hub?.toString().orEmpty()))
                else -> row(it.id, it.title, if (i?.briefing == "evening") "Ready to play" else it.sub, Art.tile("evening"))
            }
        }
    }

    /** One row for how the door is, one to move it. Away from home, opening goes through a page that asks first. */
    private fun garage(): List<MediaItem> {
        val fresh = engine.infoAt > 0 && SystemClock.elapsedRealtime() - engine.infoAt < 5 * 60_000
        val d = engine.info?.door.takeIf { fresh }
        if (d == null || d.offline) return listOf(row("garage:state", if (engine.infoAt == 0L) "Checking the garage…" else "Can't see the garage", "Tap to check again", Art.tile("garage_offline")))
        val state = row("garage:state", "Garage is " + d.state, d.forText(), Art.tile(if (d.state == "closed") "garage_closed" else "garage_open"))
        val act = when {
            d.moving -> null
            d.state == "open" -> row("garage:close", "Close the garage", "TARS tells you when it's shut", Art.tile("down"))
            engine.info?.away == false -> row("garage:open", "Open the garage", "TARS tells you when it's open", Art.tile("up"))
            else -> folder(ANYWAY, "Open anyway", Art.tile("up"), if (engine.info?.away == true) "You're away from home" else "I can't tell if you're home")
        }
        return listOfNotNull(state, act)
    }

    private fun iconOf(title: String) = when (title) {
        "Morning briefing" -> "sunrise"; "Evening wrap-up" -> "evening"
        else -> NOW_ROWS.find { (it.want as? Want.Ask)?.text?.take(60) == title }?.icon ?: "said"
    }

    private fun wantOf(item: MediaItem): Pair<Want, String> {
        val id = item.mediaId
        when (id) {
            "garage:state" -> return Want.GarageState to "Checking the garage…"
            "garage:open" -> return Want.Garage(true) to "Garage"
            "garage:sure" -> return Want.Garage(true, sure = true) to "Garage"
            "garage:close" -> return Want.Garage(false) to "Garage"
        }
        if (id.startsWith("said:")) return Want.Replay(id.removePrefix("said:")) to "Replay"
        NOW_ROWS.find { it.id == id }?.let { return it.want to it.title }
        // An item from an earlier session (the system may bring one back): replay it if it's kept, never guess.
        if (id.isNotEmpty() && item.requestMetadata.searchQuery == null) return Want.Replay(id) to "Replay"
        val w = Spoken.want(item.requestMetadata.searchQuery, engine.store.list().firstOrNull()?.id)
        return w to when (w) { is Want.Brief -> if (w.kind == "evening") "Evening wrap-up" else "Morning briefing"; is Want.Ask -> w.text; else -> "Replay" }
    }

    /** Starts the work and gives the player something to read as it comes in. */
    private fun playable(want: Want, title: String): MediaItem {
        val id = engine.start(want)
        return MediaItem.Builder().setMediaId(id).setUri("tars://clip/$id").setMediaMetadata(meta(title, when (want) {
            is Want.Garage, is Want.GarageState -> "garage_closed"; is Want.Talk -> "talk"
            is Want.Ask -> NOW_ROWS.find { it.want == want }?.icon ?: "said"; else -> iconOf(title)
        })).build()
    }
    private fun meta(title: String, icon: String) = MediaMetadata.Builder().setTitle(title).setArtist("TARS").setArtworkUri(Art.player(icon)).setIsBrowsable(false).setIsPlayable(true).build()

    private fun retitle(id: String, title: String) {
        val at = indexOf(id)
        if (at < 0) return
        val now = player.getMediaItemAt(at)
        if (now.mediaMetadata.title == title) return
        player.replaceMediaItem(at, now.buildUpon().setMediaMetadata(now.mediaMetadata.buildUpon().setTitle(title).build()).build())
    }
    private fun indexOf(id: String) = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == id } ?: -1

    /** Queues [id] after [after]. The player may not have [after] yet (it's being handed over), so it looks again shortly. */
    private fun follow(after: String, id: String, title: String, tries: Int) {
        val at = indexOf(after)
        if (at >= 0) player.addMediaItem(at + 1, MediaItem.Builder().setMediaId(id).setUri("tars://clip/$id").setMediaMetadata(meta(title, "garage_closed")).build())
        else if (tries > 0) main.postDelayed({ follow(after, id, title, tries - 1) }, 50)
    }

    private fun playNow(item: MediaItem) { player.setMediaItem(item); player.prepare(); player.play() }

    /** The car, Google's assistants, the system and this app may use it; briefings aren't for other apps. */
    private fun allowed(c: MediaSession.ControllerInfo) = c.uid == Process.myUid() || c.isTrusted || c.packageName in KNOWN

    private inner class Library : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (!allowed(controller)) return MediaSession.ConnectionResult.reject()
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                // No search page: it's an empty box, and its button sits over the last tile. "Play … on TARS" doesn't use it.
                .remove(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH).remove(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT)
                .add(SessionCommand(TALK, Bundle.EMPTY)).add(SessionCommand(AGAIN, Bundle.EMPTY)).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
        }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?) =
            Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "TARS"), LibraryParams.Builder().setExtras(LISTS).build()))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId == NOW) engine.refresh(60_000) else if (parentId == GARAGE) engine.refresh(10_000)
            val all = children(parentId) ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            val from = (page.toLong() * pageSize).coerceAtMost(all.size.toLong()).toInt()
            val to = (from.toLong() + pageSize).coerceAtMost(all.size.toLong()).toInt()
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params))
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
            val item = listOf(ROOT, NOW, GARAGE, ANYWAY, REPLAY).flatMap { children(it).orEmpty() }.find { it.mediaId == mediaId }
            return Futures.immediateFuture(if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
        }

        // One tap, one item: only the first is started, so nothing is asked that he didn't pick.
        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
            val first = mediaItems.firstOrNull() ?: return Futures.immediateFuture(emptyList())
            val (want, title) = wantOf(first)
            return Futures.immediateFuture(listOf(playable(want, title)))
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            when (command.customAction) {
                TALK -> playNow(playable(Want.Talk, "Listening…"))
                AGAIN -> if (player.currentMediaItem != null) { player.seekToDefaultPosition(); player.prepare(); player.play() }
                else -> return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    class Row(val id: String, val title: String, val sub: String, val want: Want, val icon: String = "said")

    companion object {
        const val ROOT = "root"; const val NOW = "now"; const val REPLAY = "replay"; const val GARAGE = "garage"; const val ANYWAY = "garage:anyway"
        const val TALK = "com.artificialfear.tars.car.TALK"; const val AGAIN = "com.artificialfear.tars.car.AGAIN"
        val NOW_ROWS = listOf(
            Row("talk", "Talk to TARS", "Tap, wait for the beep, speak", Want.Talk),
            Row("morning", "Morning briefing", "Today, start to finish", Want.Brief("morning")),
            Row("needs", "What needs me today", "From the Raven Band Hub", Want.Ask("What needs me today?"), "hub"),
            Row("next", "Next event", "What's next and when to leave", Want.Ask("What's my next event, and when do I need to leave for it?"), "calendar"),
            Row("weather", "Weather", "The rest of today", Want.Ask("What's the weather for the rest of today?"), "partly"),
            Row("evening", "Evening wrap-up", "Tomorrow, and what to get ready", Want.Brief("evening")),
        )
        // Android Auto: show both kinds of row as a list, not a grid.
        val LISTS = Bundle().apply {
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
        }
        val GRID = Bundle().apply {
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 2)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2)
        }
        val KNOWN = setOf(
            "com.google.android.projection.gearhead",          // Android Auto
            "com.google.android.googlequicksearchbox",         // Google Assistant
            "com.google.android.apps.bard",                    // Gemini
            "com.google.android.carassistant",                 // Assistant driving mode
        )
    }
}
