package com.artificialfear.tars.home

import android.os.Build
import android.os.Bundle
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
import com.artificialfear.tars.car.Lines
import com.artificialfear.tars.car.Prefs
import com.artificialfear.tars.car.Uplink
import kotlin.concurrent.thread

/** On the phone, once: the access code. Everything else happens in the car. */
class SetupActivity : ComponentActivity() {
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
