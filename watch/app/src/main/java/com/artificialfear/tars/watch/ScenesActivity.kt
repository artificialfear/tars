package com.artificialfear.tars.watch

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Every scene the house has, in a scrolling list (build 44): MORE on the Scenes tile. A tap runs it and closes. */
class ScenesActivity : ComponentActivity() {
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(22), px(34), px(22), px(56))      // clear of the round edges at both ends
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xFF0B0B0B.toInt())
            isVerticalScrollBarEnabled = false
            isFocusable = true; isFocusableInTouchMode = true   // so the bezel scrolls it
            addView(list, MATCH_PARENT, WRAP_CONTENT)
        }
        setContentView(scroll)
        scroll.requestFocus()
        show(saved(prefs))
        if (!prefs.ready) return
        // The saved list shows at once; a fresh one replaces it if anything changed.
        lifecycleScope.launch {
            val fresh = withContext(Dispatchers.IO) { runCatching { Uplink(prefs).scenes() }.getOrNull() } ?: return@launch
            if (fresh.isEmpty() || fresh == saved(prefs)) return@launch
            val a = JSONArray(); fresh.forEach { a.put(JSONObject().put("id", it.first).put("name", it.second)) }
            prefs.scenesJson = a.toString(); prefs.scenesAt = System.currentTimeMillis()
            show(fresh)
        }
    }

    private fun saved(prefs: Prefs): List<Pair<String, String>> = runCatching {
        val a = JSONArray(prefs.scenesJson)
        (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("id") to o.getString("name") } }
    }.getOrDefault(emptyList())

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    private fun show(scenes: List<Pair<String, String>>) {
        list.removeAllViews()
        list.addView(TextView(this).apply {
            text = if (scenes.isEmpty()) "No scenes yet. Open TARS once to set up." else "ALL SCENES"
            setTextColor(0xFF878787.toInt()); textSize = 11f; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = px(8) })
        for ((id, name) in scenes) {
            val calm = Regex("stand ?down", RegexOption.IGNORE_CASE).containsMatchIn(name)
            list.addView(TextView(this).apply {
                text = name
                textSize = 14f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setTextColor(if (calm) 0xFF111111.toInt() else 0xFFEF9F27.toInt())
                background = GradientDrawable().apply { cornerRadius = px(4).toFloat(); setColor(if (calm) 0xFF878787.toInt() else 0xFF3A3A3A.toInt()) }
                setPadding(px(8), 0, px(8), 0)
                setOnClickListener {
                    startActivity(Intent(this@ScenesActivity, SceneActivity::class.java).putExtra("scene", id).putExtra("name", name))
                    finish()
                }
            }, LinearLayout.LayoutParams(MATCH_PARENT, px(48)).apply { bottomMargin = px(6) })
        }
    }
}
