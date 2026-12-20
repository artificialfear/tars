package com.artificialfear.tars.watch

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ember on the wrist (build 53): Emily's card first (date night, little surprise), then everyone, dimmest first,
 * each with a portrait, hearts and when he was last in touch. Tap someone for CALLED / TEXTED / SAW (Emily: DATE /
 * SURPRISE); the lantern refills on the uplink and the tile is redrawn. The crown scrolls.
 */
class EmberActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var list: LinearLayout
    private lateinit var sub: TextView
    private lateinit var scroll: ScrollView
    private var openId: String? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        if (!prefs.ready) { Toast.makeText(this, "Set up TARS first", Toast.LENGTH_SHORT).show(); finish(); return }

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        head.addView(TextView(this).apply {
            text = "EMBER"; textSize = 15f; letterSpacing = 0.2f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(EMBER_GOLD); gravity = Gravity.CENTER
        })
        sub = TextView(this).apply { textSize = 11f; setTextColor(EMBER_DIM); gravity = Gravity.CENTER }
        head.addView(sub)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(18), px(26), px(18), px(48))
        }
        body.addView(head, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = px(8) })
        body.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFocusable = true; isFocusableInTouchMode = true }
        scroll.addView(body)
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF1B1424.toInt()) }
        root.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
        scroll.requestFocus()      // the crown scrolls the list

        EmberStore.saved(this)?.let { show(it) } ?: run { sub.text = "Loading…" }
        lifecycleScope.launch {
            val fresh = withContext(Dispatchers.IO) { runCatching { EmberStore.fetch(this@EmberActivity, prefs) } }
            fresh.getOrNull()?.let { show(it); EmberTileService.refresh(this@EmberActivity) }
            if (fresh.isFailure && EmberStore.saved(this@EmberActivity) == null) sub.text = "Ember didn't answer"
        }
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()
    private fun pxf(dp: Float) = dp * resources.displayMetrics.density

    private fun show(b: EmberBoard) {
        list.removeAllViews()
        if (!b.ready) { sub.text = "Set up Ember on your phone"; return }
        sub.text = if (b.low == 0) "Every lantern's lit" else "${b.low} lantern${if (b.low == 1) "" else "s"} burning low"
        b.spouse?.let { list.addView(spouseCard(it)) }
        for (p in b.sorted()) list.addView(personCard(p))
    }

    private fun card(border: Int) = GradientDrawable().apply {
        setColor(0xFF2A1F33.toInt()); cornerRadius = pxf(10f); setStroke(px(2), border)
    }

    private fun portrait(pid: String): ImageView = ImageView(this).apply {
        val d = resources.getDrawable(emberPortrait(this@EmberActivity, pid), theme)
        (d as? BitmapDrawable)?.paint?.isFilterBitmap = false      // keep the pixels crisp
        setImageDrawable(d)
        scaleType = ImageView.ScaleType.FIT_CENTER
        background = GradientDrawable().apply { setColor(0xFF2E2440.toInt()); setStroke(px(2), 0xFFC08A44.toInt()); cornerRadius = pxf(3f) }
        setPadding(px(2), px(2), px(2), px(2))
    }

    /** Five pixel hearts as images (build 47): a "♥" character turns into a red emoji on the watch. */
    private fun heartRow(n: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, px(2), 0, px(2))
        for (i in 0 until 5) addView(ImageView(this@EmberActivity).apply {
            val d = resources.getDrawable(if (i < n) R.drawable.ember_heart_on else R.drawable.ember_heart_off, theme)
            (d as? BitmapDrawable)?.paint?.isFilterBitmap = false
            setImageDrawable(d); scaleType = ImageView.ScaleType.FIT_XY
        }, LinearLayout.LayoutParams(px(12), px(10)).apply { if (i > 0) leftMargin = px(2) })
    }

    private fun line(s: CharSequence, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun personCard(p: EmberPerson): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = card(if (p.overdue) 0xFF6A3A2A.toInt() else 0xFF3D2A1C.toInt())
            setPadding(px(8), px(7), px(8), px(7))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(portrait(p.pid), LinearLayout.LayoutParams(px(38), px(42)))
        val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(8), 0, 0, 0) }
        text.addView(line(p.name, 14f, EMBER_INK, bold = true))
        text.addView(heartRow(p.hearts))
        val last = (if (p.how.isNotBlank()) mapOf("call" to "called", "text" to "texted", "visit" to "saw them", "other" to "in touch")[p.how].orEmpty() + " · " else "") +
            p.ago() + (if (p.overdue) " · due" else "")
        text.addView(line(last, 10.5f, if (p.overdue) 0xFFFF9A7A.toInt() else EMBER_DIM))
        p.birthdayIn?.takeIf { it <= 14 }?.let { text.addView(line(if (it == 0) "🎂 birthday today!" else if (it == 1) "🎂 birthday tomorrow" else "🎂 birthday in $it days", 10.5f, EMBER_GOLD)) }
        row.addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        box.addView(row)
        if (openId == p.id) {
            if (p.phone.isNotBlank()) box.addView(reach(p.phone))
            box.addView(actions(p.name, listOf("call" to "CALLED", "text" to "TEXTED", "visit" to "SAW")))
        }
        box.setOnClickListener { openId = if (openId == p.id) null else p.id; EmberStore.saved(this)?.let { show(it) } }
        return wrap(box)
    }

    private fun spouseCard(s: EmberSpouse): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = card(0xFFC9506A.toInt())
            setPadding(px(8), px(7), px(8), px(7))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(portrait(s.pid).apply {
            background = GradientDrawable().apply { setColor(0xFF2E2440.toInt()); setStroke(px(2), 0xFFE07A90.toInt()); cornerRadius = pxf(3f) }
        }, LinearLayout.LayoutParams(px(38), px(42)))
        val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(8), 0, 0, 0) }
        text.addView(line(s.name, 14f, EMBER_INK, bold = true))
        text.addView(heartRow(s.date.hearts))
        text.addView(line("date night · " + agoText(s.date.days) + if (s.date.overdue) " · due" else "", 10.5f, if (s.date.overdue) 0xFFFF9A7A.toInt() else EMBER_DIM))
        text.addView(heartRow(s.surprise.hearts))
        text.addView(line("surprise · " + agoText(s.surprise.days) + if (s.surprise.overdue) " · due" else "", 10.5f, if (s.surprise.overdue) 0xFFFF9A7A.toInt() else EMBER_DIM))
        val soon = listOfNotNull(
            s.birthdayIn?.takeIf { it <= 30 }?.let { if (it == 0) "birthday today!" else "birthday in $it days" },
            s.anniversaryIn?.takeIf { it <= 30 }?.let { if (it == 0) "anniversary today!" else "anniversary in $it days" })
        if (soon.isNotEmpty()) text.addView(line(soon.joinToString(" · "), 10.5f, EMBER_GOLD))
        row.addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        box.addView(row)
        if (openId == "spouse") box.addView(actions(s.name, listOf("date" to "DATE", "surprise" to "SURPRISE")))
        box.setOnClickListener { openId = if (openId == "spouse") null else "spouse"; EmberStore.saved(this)?.let { show(it) } }
        return wrap(box)
    }

    private fun wrap(v: View) = FrameLayout(this).apply {
        addView(v, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = px(6) }
    }

    private fun actions(who: String, kinds: List<Pair<String, String>>): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(7), 0, 0) }
        kinds.forEachIndexed { i, (how, label) ->
            val b = TextView(this).apply {
                text = label; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setTextColor(EMBER_GOLD); setPadding(0, px(9), 0, px(9))
                background = GradientDrawable().apply { setColor(0xFF33263F.toInt()); cornerRadius = pxf(16f); setStroke(px(1), 0xFFC08A44.toInt()) }
                setOnClickListener { v -> v.performHapticFeedback(HapticFeedbackConstants.CONFIRM); log(who, how, label) }
            }
            row.addView(b, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = px(5) })
        }
        return row
    }

    /** CALL and TEXT (build 51): the watch's dialer and messages, with the number Mat saved in Ember. A call over a
     *  minute that goes through his phone is logged by Tasker there; after a text he taps TEXTED. */
    private fun reach(phone: String): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(7), 0, 0) }
        listOf("CALL" to Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone))),
            "TEXT" to Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone)))).forEachIndexed { i, (label, intent) ->
            val b = TextView(this).apply {
                text = label; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setTextColor(0xFF1B1424.toInt()); setPadding(0, px(10), 0, px(10))
                background = GradientDrawable().apply { setColor(EMBER_GOLD); cornerRadius = pxf(18f) }
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    catch (e: ActivityNotFoundException) { Toast.makeText(this@EmberActivity, "No ${if (label == "CALL") "phone" else "messages"} app on the watch", Toast.LENGTH_SHORT).show() }
                }
            }
            row.addView(b, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = px(5) })
        }
        return row
    }

    private fun log(who: String, how: String, label: String) {
        if (busy) return
        busy = true
        sub.text = "Logging…"
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { EmberStore.log(this@EmberActivity, prefs, who, how) } }
            busy = false
            val (board, say) = r.getOrNull() ?: (null to (r.exceptionOrNull()?.message ?: "No signal"))
            if (say != null) { Toast.makeText(this@EmberActivity, say, Toast.LENGTH_SHORT).show() }
            else Toast.makeText(this@EmberActivity, "Logged. ${who.split(" ").first()}'s lantern is lit.", Toast.LENGTH_SHORT).show()
            openId = null
            (board ?: EmberStore.saved(this@EmberActivity))?.let { show(it) }
            EmberTileService.refresh(this@EmberActivity)
        }
    }
}
