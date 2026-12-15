package com.artificialfear.tars.watch

import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Uplink address, access code, and whether replies are spoken. The SAVE button checks the code first. */
class SetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        val prefs = Prefs(this)
        val url = findViewById<EditText>(R.id.uplink)
        val code = findViewById<EditText>(R.id.code)
        val speak = findViewById<CheckBox>(R.id.speak)
        val msg = findViewById<TextView>(R.id.msg)
        val listenOnOpen = findViewById<CheckBox>(R.id.listenOnOpen)
        val followUp = findViewById<CheckBox>(R.id.followUp)
        val listenWindow = findViewById<CheckBox>(R.id.listenWindow)
        val sounds = findViewById<CheckBox>(R.id.sounds)
        val barge = findViewById<CheckBox>(R.id.barge)
        val greet = findViewById<CheckBox>(R.id.speakGreeting)
        val liveVoice = findViewById<CheckBox>(R.id.liveVoice)
        liveVoice.isChecked = prefs.liveVoice
        greet.isChecked = prefs.speakGreeting
        listenOnOpen.isChecked = prefs.listenOnOpen
        followUp.isChecked = prefs.followUp
        listenWindow.isChecked = prefs.listenWindow
        sounds.isChecked = prefs.sounds
        barge.isChecked = prefs.barge
        url.setText(prefs.uplink)
        code.setText(prefs.code)
        speak.isChecked = prefs.speak
        findViewById<Button>(R.id.save).setOnClickListener {
            val oldUrl = prefs.uplink; val oldCode = prefs.code
            prefs.uplink = url.text.toString().ifBlank { DEFAULT_UPLINK }
            prefs.code = code.text.toString()
            prefs.speak = speak.isChecked
            prefs.listenOnOpen = listenOnOpen.isChecked
            prefs.followUp = followUp.isChecked
            prefs.listenWindow = listenWindow.isChecked
            prefs.sounds = sounds.isChecked
            prefs.barge = barge.isChecked
            prefs.speakGreeting = greet.isChecked
            prefs.liveVoice = liveVoice.isChecked
            msg.text = "Checking…"
            lifecycleScope.launch {
                try {
                    val v = withContext(Dispatchers.IO) { Uplink(prefs).ping() }
                    msg.text = "Connected (uplink $v)."
                    setResult(RESULT_OK)
                    finish()
                } catch (e: Exception) {
                    prefs.uplink = oldUrl; prefs.code = oldCode
                    msg.text = e.message ?: "Couldn't reach the uplink."
                }
            }
        }
    }
}
