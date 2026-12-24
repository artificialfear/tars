package com.artificialfear.tars.car

import android.Manifest
import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.concurrent.thread

/** One-time setup on the phone, plus buttons that do exactly what the car's rows do, so it can be tried indoors. */
@OptIn(UnstableApi::class)
class SetupActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var playing: TextView
    private lateinit var talk: TextView
    private lateinit var mic: Button
    private lateinit var top: Button
    private lateinit var controller: ListenableFuture<MediaController>
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = dp(24); setPadding(p, dp(48), p, p) }
        fun text(s: String, size: Float = 15f, color: Int = GREY) = TextView(this).apply { text = s; textSize = size; setTextColor(color); setPadding(0, dp(6), 0, dp(6)) }.also { col.addView(it, MATCH_PARENT, WRAP_CONTENT) }
        fun button(s: String, go: () -> Unit) = Button(this).apply { text = s; setOnClickListener { go() } }.also { col.addView(it, MATCH_PARENT, WRAP_CONTENT) }

        text("TARS CAR", 26f, AMBER)
        text("1. Your full TARS access code (not the House Lights one)", color = WHITE)
        val code = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setText(prefs.code); hint = "Access code" }
        col.addView(code, MATCH_PARENT, WRAP_CONTENT)
        button("SAVE AND CHECK") { save(code.text.toString()) }
        status = text(if (prefs.ready) "Code saved." else "Not connected yet.")
        text("2. For the Talk test", color = WHITE)
        mic = button("") {
            ask.launch(listOfNotNull(Manifest.permission.RECORD_AUDIO, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null).toTypedArray())
        }
        top = button("") { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        text("Android blocks the microphone for apps that aren't on screen. \"Appear on top\" lets TARS open a small listening screen on the phone while you talk.", 13f)
        text("3. Try it here first", color = WHITE)
        button("PLAY MORNING BRIEFING") { play("morning") }
        button("TALK TO TARS") { play("talk") }
        button("STOP") { withPlayer { it.stop() } }
        playing = text("")
        talk = text("", 13f)
        text("Build ${BuildConfig.VERSION_CODE}", 12f)
        setContentView(ScrollView(this).apply { setBackgroundColor(0xFF000000.toInt()); addView(col) })

        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, CarService::class.java))).buildAsync()
        withPlayer { p ->
            p.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = show(player)
                override fun onPlayerError(error: PlaybackException) = show(p)
            })
            show(p)
        }
        fromSearch(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); fromSearch(intent) }
    override fun onResume() { super.onResume(); Listen.appVisible = true; refresh() }
    override fun onPause() { Listen.appVisible = false; super.onPause() }
    override fun onDestroy() { MediaController.releaseFuture(controller); super.onDestroy() }

    private fun show(p: Player) {
        val t = p.mediaMetadata.title ?: ""
        playing.text = when {
            p.playerError != null -> "✗ $t"
            p.playbackState == Player.STATE_BUFFERING -> "… $t"
            p.isPlaying -> "▶ $t"
            else -> t
        }
        refresh()
    }

    private fun refresh() {
        val m = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        mic.text = if (m) "MICROPHONE: ALLOWED" else "ALLOW MICROPHONE"
        top.text = if (Settings.canDrawOverlays(this)) "APPEAR ON TOP: ALLOWED" else "ALLOW APPEAR ON TOP"
        talk.text = listOf(
            if (prefs.lastTalk.isBlank()) "" else "Last talk: " + prefs.lastTalk,
            when (prefs.rowButtons) { -1 -> ""; 0 -> "Garage button without the player: not supported by the car"; else -> "Garage button without the player: supported by the car" },
        ).filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun save(code: String) {
        val old = prefs.code
        prefs.code = code
        status.text = "Checking…"
        thread {
            val up = Uplink(prefs)
            val said = try {
                val v = up.ping()
                runCatching { Lines(this, up).fetch() }
                "Connected (uplink $v). Restart Android Auto if TARS was already open there."
            } catch (e: Exception) { prefs.code = old; e.message ?: "Couldn't reach the uplink." }
            runOnUiThread { status.text = said }
        }
    }

    private fun play(id: String) = withPlayer { it.setMediaItem(MediaItem.Builder().setMediaId(id).build()); it.prepare(); it.play() }

    private fun fromSearch(i: Intent?) {
        if (i?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        val q = i.getStringExtra(SearchManager.QUERY).orEmpty()
        i.action = null
        withPlayer {
            it.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(q).build()).setMediaMetadata(MediaMetadata.EMPTY).build())
            it.prepare(); it.play()
        }
    }

    private fun withPlayer(go: (MediaController) -> Unit) = controller.addListener({ runCatching { controller.get() }.getOrNull()?.let(go) }, mainExecutor)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    companion object { const val AMBER = 0xFFEF9F27.toInt(); const val WHITE = 0xFFFFFFFF.toInt(); const val GREY = 0xFFB0B0B0.toInt() }
}
