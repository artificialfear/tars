package com.artificialfear.tars.watch

import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Invisible: runs the scene a Scenes-tile button names, buzzes, shows a short note, and closes. */
class SceneActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("scene") ?: run { finish(); return }
        val name = intent.getStringExtra("name") ?: id
        val prefs = Prefs(this)
        if (!prefs.ready) { Toast.makeText(this, "Set up TARS first", Toast.LENGTH_SHORT).show(); finish(); return }
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { Uplink(prefs).runScene(id) } }
            val err = res.exceptionOrNull()
            if (err == null) {
                runCatching { (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) }
                val song = res.getOrNull()
                if (Regex("stand ?down", RegexOption.IGNORE_CASE).containsMatchIn(name)) SongService.stop(this@SceneActivity)
                if (song != null) SongService.play(this@SceneActivity, song)
                Toast.makeText(this@SceneActivity, "✓ $name" + if (song != null) " (song on the watch)" else "", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@SceneActivity, "✗ " + (err.message ?: "The house didn't answer"), Toast.LENGTH_LONG).show()
            }
            finish()
        }
    }
}
