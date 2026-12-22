package com.artificialfear.tars.car

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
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

/** TARS as a media app: Android Auto browses these lists and plays what's picked, in his voice. */
@OptIn(UnstableApi::class)
class CarService : MediaLibraryService() {
    private lateinit var engine: Engine
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        engine = Engine(this, onTitle = { id, t -> main.post { retitle(id, t) } }, onSaved = {
            main.post { session.notifyChildrenChanged(REPLAY, engine.store.list().size, null) }
        })
        val source = DefaultMediaSourceFactory(DataSource.Factory { ClipDataSource(engine::clip) },
            ExtractorsFactory { arrayOf(PcmExtractor(), Mp3Extractor(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)) })
            // The engine does its own retrying; a failed clip has nothing more to give.
            .setLoadErrorHandlingPolicy(object : DefaultLoadErrorHandlingPolicy(0) {
                override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
            })
        player = ExoPlayer.Builder(this, source)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        session = MediaLibrarySession.Builder(this, player, Library())
            .setCustomLayout(listOf(button("Talk to TARS", R.drawable.ic_talk, TALK), button("Say it again", R.drawable.ic_again, AGAIN)))
            .build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_tars) })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session.release(); player.release(); engine.close()
        super.onDestroy()
    }

    private fun button(name: String, icon: Int, action: String) =
        CommandButton.Builder().setDisplayName(name).setIconResId(icon).setSessionCommand(SessionCommand(action, Bundle.EMPTY)).build()

    private fun art(name: String): Uri = Uri.parse("android.resource://$packageName/drawable/$name")

    private fun folder(id: String, title: String) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(title).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).setExtras(LISTS).build()).build()

    private fun row(id: String, title: String, sub: String, icon: String = "tars_icon") = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(title).setSubtitle(sub).setArtist(sub).setArtworkUri(art(icon)).setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE).build()).build()

    private fun children(id: String): List<MediaItem>? = when (id) {
        ROOT -> listOf(folder(NOW, "Now"), folder(REPLAY, "Replay"))
        NOW -> if (!engine.prefs.ready) listOf(folder("setup", "Open TARS Car on your phone to finish setup"))
            else NOW_ROWS.map { row(it.id, it.title, it.sub, if (it.id == "talk") "ic_talk" else "tars_icon") }
        REPLAY -> engine.store.list().map { row("said:" + it.id, it.title, DateUtils.getRelativeTimeSpanString(it.at).toString()) }
        "setup" -> emptyList()
        else -> null
    }

    private fun wantOf(item: MediaItem): Pair<Want, String> {
        val id = item.mediaId
        if (id.startsWith("said:")) return Want.Replay(id.removePrefix("said:")) to "Replay"
        NOW_ROWS.find { it.id == id }?.let { return it.want to it.title }
        val w = Spoken.want(item.requestMetadata.searchQuery, engine.store.list().firstOrNull()?.id)
        return w to when (w) { is Want.Brief -> if (w.kind == "evening") "Evening wrap-up" else "Morning briefing"; is Want.Ask -> w.text; else -> "Replay" }
    }

    /** Starts the work and gives the player something to read as it comes in. */
    private fun playable(want: Want, title: String): MediaItem {
        val id = engine.start(want)
        return MediaItem.Builder().setMediaId(id).setUri("tars://clip/$id").setMediaMetadata(meta(title)).build()
    }
    private fun meta(title: String) = MediaMetadata.Builder().setTitle(title).setArtist("TARS").setArtworkUri(art("tars_art")).setIsBrowsable(false).setIsPlayable(true).build()

    private fun retitle(id: String, title: String) {
        val now = player.currentMediaItem ?: return
        if (now.mediaId != id || now.mediaMetadata.title == title) return
        player.replaceMediaItem(player.currentMediaItemIndex, now.buildUpon().setMediaMetadata(meta(title)).build())
    }

    private fun playNow(item: MediaItem) { player.setMediaItem(item); player.prepare(); player.play() }

    /** The car, Google's assistants, the system and this app may use it; briefings aren't for other apps. */
    private fun allowed(c: MediaSession.ControllerInfo) = c.uid == Process.myUid() || c.isTrusted || c.packageName in KNOWN

    private inner class Library : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (!allowed(controller)) return MediaSession.ConnectionResult.reject()
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(TALK, Bundle.EMPTY)).add(SessionCommand(AGAIN, Bundle.EMPTY)).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
        }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?) =
            Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "TARS"), LibraryParams.Builder().setExtras(LISTS).build()))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val all = children(parentId) ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            val from = (page.toLong() * pageSize).coerceAtMost(all.size.toLong()).toInt()
            val to = (from.toLong() + pageSize).coerceAtMost(all.size.toLong()).toInt()
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params))
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
            val item = listOf(ROOT, NOW, REPLAY).flatMap { children(it).orEmpty() }.find { it.mediaId == mediaId }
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

    class Row(val id: String, val title: String, val sub: String, val want: Want)

    companion object {
        const val ROOT = "root"; const val NOW = "now"; const val REPLAY = "replay"
        const val TALK = "com.artificialfear.tars.car.TALK"; const val AGAIN = "com.artificialfear.tars.car.AGAIN"
        val NOW_ROWS = listOf(
            Row("talk", "Talk to TARS", "Test: tap, wait for the beep, speak", Want.Talk),
            Row("morning", "Morning briefing", "Weather, today's events, quests", Want.Brief("morning")),
            Row("needs", "What needs me today", "From the Raven Band Hub", Want.Ask("What needs me today?")),
            Row("next", "Next event", "What's next and when to leave", Want.Ask("What's my next event, and when do I need to leave for it?")),
            Row("weather", "Weather", "The rest of today", Want.Ask("What's the weather for the rest of today?")),
            Row("evening", "Evening wrap-up", "Tomorrow, and what to get ready", Want.Brief("evening")),
        )
        // Android Auto: show both kinds of row as a list, not a grid.
        val LISTS = Bundle().apply {
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
        }
        val KNOWN = setOf(
            "com.google.android.projection.gearhead",          // Android Auto
            "com.google.android.googlequicksearchbox",         // Google Assistant
            "com.google.android.apps.bard",                    // Gemini
            "com.google.android.carassistant",                 // Assistant driving mode
        )
    }
}
