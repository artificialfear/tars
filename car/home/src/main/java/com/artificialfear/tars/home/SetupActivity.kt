package com.artificialfear.tars.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.artificialfear.tars.car.Lines
import com.artificialfear.tars.car.Listen
import com.artificialfear.tars.car.Prefs
import com.artificialfear.tars.car.Uplink
import kotlin.concurrent.thread

/** On the phone, once: the access code. Everything else happens in the car. */
class SetupActivity : ComponentActivity() {
    private var refresh: () -> Unit = {}
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    override fun onResume() { super.onResume(); Listen.appVisible = true; refresh() }
    override fun onPause() { Listen.appVisible = false; super.onPause() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        fun text(s: String, size: Float, color: Int) = TextView(this).apply { text = s; textSize = size; setTextColor(color); setPadding(0, pad / 4, 0, pad / 4) }.also { col.addView(it, MATCH_PARENT, WRAP_CONTENT) }
        text("TARS HOME", 26f, HomeScreen.AMBER)
        text("Your full TARS access code (not the House Lights one)", 15f, 0xFFFFFFFF.toInt())
        val code = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setText(prefs.code); hint = "Access code" }
        col.addView(code, MATCH_PARENT, WRAP_CONTENT)
        val save = Button(this).apply { text = "SAVE AND CHECK" }
        col.addView(save, MATCH_PARENT, WRAP_CONTENT)
        val status = text(if (prefs.ready) "Code saved. Look for TARS Home in Android Auto." else "Not connected yet.", 15f, 0xFFB0B0B0.toInt())
        text("For the Talk tile", 15f, 0xFFFFFFFF.toInt())
        val mic = Button(this).also { col.addView(it, MATCH_PARENT, WRAP_CONTENT) }
        val top = Button(this).also { col.addView(it, MATCH_PARENT, WRAP_CONTENT) }
        text("Android blocks the microphone for apps that aren't on screen. \"Appear on top\" lets TARS open a small listening screen on the phone while you talk.", 13f, 0xFFB0B0B0.toInt())
        mic.setOnClickListener { ask.launch(Manifest.permission.RECORD_AUDIO) }
        top.setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        refresh = {
            mic.text = if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "MICROPHONE: ALLOWED" else "ALLOW MICROPHONE"
            top.text = if (Settings.canDrawOverlays(this)) "APPEAR ON TOP: ALLOWED" else "ALLOW APPEAR ON TOP"
        }
        text("Build ${BuildConfig.VERSION_CODE}", 12f, 0xFFB0B0B0.toInt())
        save.setOnClickListener {
            val old = prefs.code
            prefs.code = code.text.toString()
            status.text = "Checking…"
            thread {
                val up = Uplink(prefs)
                val said = try {
                    val v = up.ping()
                    runCatching { Lines(this, up).fetch() }
                    "Connected (uplink $v). Look for TARS Home in Android Auto."
                } catch (e: Exception) { prefs.code = old; e.message ?: "Couldn't reach the uplink." }
                runOnUiThread { status.text = said }
            }
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF000000.toInt()); addView(col)
            setOnApplyWindowInsetsListener { v, i ->       // apps draw behind the status bar from Android 15 on
                if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }
                i
            }
        })
    }
}
