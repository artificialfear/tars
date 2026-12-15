package com.artificialfear.tars.watch

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicFloat
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import java.time.Instant
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * The TARS tile (build 18, "Monolith"): TARS's four slabs with his amber strip, "TARS" curved along the top edge,
 * a TALK pill, and your next calendar event underneath. While a timer runs it becomes a countdown: an amber ring
 * around the edge drains toward the end, with the minutes left and the end time in the middle.
 * Tapping anywhere opens TARS already listening. Tiles can't tick, so it redraws every minute while a timer runs
 * (and at once when a timer is set or cancelled: Timers.save asks for it).
 */
class TarsTileService : TileService() {

    private val exec = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val grey = 0xFF9A9A9A.toInt()
    private val amber = 0xFFEF9F27.toInt()

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        exec.submit<TileBuilders.Tile> { build() }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion("1").build())

    override fun onDestroy() { exec.shutdown(); super.onDestroy() }

    private fun build(): TileBuilders.Tile {
        val now = System.currentTimeMillis()
        val timer = Timers.active(this).firstOrNull { it.at > now }
        val content = if (timer != null) countdown(timer, now) else monolith(nextEvent(now))
        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(expand()).setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(talkClick()).build())
            .apply { content.forEach { addContent(it) } }
            .build()
        return TileBuilders.Tile.Builder()
            .setResourcesVersion("1")
            .setFreshnessIntervalMillis(if (timer != null) 60_000L else 15 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
            .build()
    }

    private fun talkClick(): ModifiersBuilders.Clickable {
        val launch = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping("listen", ActionBuilders.AndroidBooleanExtra.Builder().setValue(true).build())
                    .build()
            ).build()
        return ModifiersBuilders.Clickable.Builder().setId("talk").setOnClick(launch).build()
    }

    // ---- pieces

    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) =
        LayoutElementBuilders.Text.Builder().setText(t).setMaxLines(1)
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color))
                .apply { if (bold) setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD) }
                .setLetterSpacing(androidx.wear.protolayout.DimensionBuilders.em(0.06f))
                .build())
            .build()

    private fun spacer(h: Float) = LayoutElementBuilders.Spacer.Builder().setHeight(dp(h)).build()

    private fun box(w: Float, h: Float, color: Int) = LayoutElementBuilders.Box.Builder()
        .setWidth(dp(w)).setHeight(dp(h))
        .setModifiers(ModifiersBuilders.Modifiers.Builder()
            .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(color)).build()).build())
        .build()

    /** TARS's slabs: outer two darker, the amber strip near the top of the second. */
    private fun slabs(w: Float, h: Float, gap: Float): LayoutElementBuilders.LayoutElement {
        val dark = 0xFF4A4A4A.toInt(); val light = 0xFFA8A8A8.toInt()
        val withStrip = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(w)).setHeight(dp(h))
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(light)).build())
                .setPadding(ModifiersBuilders.Padding.Builder().setTop(dp(h * 0.15f)).build())
                .build())
            .addContent(box(w * 0.66f, h * 0.07f, amber))
            .build()
        return LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(box(w, h, dark)).addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(gap)).build())
            .addContent(withStrip).addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(gap)).build())
            .addContent(box(w, h, light)).addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(gap)).build())
            .addContent(box(w, h, dark))
            .build()
    }

    /** "TARS" along the top edge. */
    private fun topLabel() = LayoutElementBuilders.Arc.Builder()
        .setAnchorAngle(degrees(0f))
        .addContent(LayoutElementBuilders.ArcText.Builder().setText("TARS")
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(11f)).setColor(argb(grey))
                .setLetterSpacing(androidx.wear.protolayout.DimensionBuilders.em(0.3f)).build())
            .build())
        .build()

    // ---- A · Monolith

    private fun monolith(next: String?): List<LayoutElementBuilders.LayoutElement> {
        val pill = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(60f)).setHeight(dp(24f))
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(amber))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(12f)).build()).build()).build())
            .addContent(text("TALK", 11f, 0xFF412402.toInt(), bold = true))
            .build()
        val col = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(spacer(8f))
            .addContent(slabs(16f, 66f, 4f))
            .addContent(spacer(8f))
            .addContent(pill)
            .addContent(spacer(6f))
            .addContent(LayoutElementBuilders.Row.Builder()
                .addContent(toolChip("METRO", "metronome"))
                .addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(6f)).build())
                .addContent(toolChip("TUNER", "tuner"))
                .build())
            .addContent(spacer(6f))
            .addContent(text(next ?: "TAP TO TALK", 9.5f, grey))
            .build()
        return listOf(topLabel(), col)
    }

    /** Build 23: one tap to the band tools (metronome at the last tempo, or the tuner), no talking needed. */
    private fun toolChip(label: String, mode: String): LayoutElementBuilders.LayoutElement {
        val launch = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(ActionBuilders.AndroidActivity.Builder()
                .setPackageName(packageName)
                .setClassName(ToolsActivity::class.java.name)
                .addKeyToExtraMapping("mode", ActionBuilders.AndroidStringExtra.Builder().setValue(mode).build())
                .build()).build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(48f)).setHeight(dp(20f))
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setClickable(ModifiersBuilders.Clickable.Builder().setId("tool-" + mode).setOnClick(launch).build())
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(0xFF2E2E2E.toInt()))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(10f)).build()).build()).build())
            .addContent(text(label, 8.5f, 0xFFEFEFEF.toInt(), bold = true))
            .build()
    }

    // ---- C · Countdown (while a timer runs)

    private fun countdown(t: WatchTimer, now: Long): List<LayoutElementBuilders.LayoutElement> {
        val left = t.at - now
        val total = (t.at - (if (t.from in 1 until t.at) t.from else now)).coerceAtLeast(left).coerceAtLeast(1L)
        val sweepNow = (360f * left / total).coerceIn(4f, 360f)
        // Build 19: the ring and the minutes are worked out by the watch from its own clock, so they keep moving
        // between tile refreshes (which Wear OS hands out sparingly). The static values are fallbacks.
        val secsLeft = DynamicInstant.platformTimeWithSecondsPrecision()
            .durationUntil(DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(t.at))).toIntSeconds()
        val sweepLive = DynamicFloat.onCondition(secsLeft.gt(0))
            .use(secsLeft.asFloat().times(360f * 1000f / total)).elseUse(0f)
        fun ring(len: Float, color: Int, live: DynamicFloat? = null) = LayoutElementBuilders.Arc.Builder()
            .setAnchorAngle(degrees(0f)).setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
            .addContent(LayoutElementBuilders.ArcLine.Builder()
                .setLength(if (live == null) degrees(len) else androidx.wear.protolayout.DimensionBuilders.DegreesProp.Builder(len).setDynamicValue(live).build())
                .apply { if (live != null) setLayoutConstraintsForDynamicLength(androidx.wear.protolayout.DimensionBuilders.AngularLayoutConstraint.Builder(360f).build()) }
                .setThickness(dp(6f)).setColor(argb(color)).build())
            .build()
        val mins = (left + 59_999) / 60_000
        val bigText: LayoutElementBuilders.LayoutElement = if (mins >= 60)
            text("%d:%02d".format(mins / 60, mins % 60), 34f, 0xFFEFEFEF.toInt(), bold = true)
        else LayoutElementBuilders.Text.Builder()
            .setText(TypeBuilders.StringProp.Builder("$mins")
                .setDynamicValue(secsLeft.plus(59).div(60).format()).build())
            .setLayoutConstraintsForDynamicText(TypeBuilders.StringLayoutConstraint.Builder("00").build())
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(34f)).setColor(argb(0xFFEFEFEF.toInt()))
                .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD).build())
            .build()
        val unit = if (mins >= 60) "HOURS LEFT" else "MIN LEFT"
        val ends = "ENDS " + SimpleDateFormat("h:mm a", Locale.US).format(Date(t.at)).uppercase()
        val col = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(slabs(11f, 34f, 3f))
            .addContent(spacer(8f))
            .addContent(text(t.label.ifBlank { "TIMER" }.uppercase().take(14), 10f, grey))
            .addContent(bigText)
            .addContent(text(unit, 9f, grey))
            .addContent(spacer(6f))
            .addContent(text(ends, 10f, amber))
            .build()
        return listOf(ring(360f, 0xFF242424.toInt()), ring(sweepNow, amber, sweepLive), col)
    }

    // ---- next event, from the uplink's calendar (cached 15 minutes)

    private fun nextEvent(now: Long): String? {
        val prefs = Prefs(this)
        if (prefs.ready && now - prefs.eventsAt > 15 * 60_000) {
            runCatching { prefs.eventsJson = Uplink(prefs).events().toString(); prefs.eventsAt = now }
        }
        val a = runCatching { JSONArray(prefs.eventsJson) }.getOrNull() ?: return null
        val wall = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
        val nowWall = wall.format(Date(now))
        val today = nowWall.take(10)
        for (i in 0 until a.length()) {
            val e = a.getJSONObject(i)
            if (e.optBoolean("allDay")) continue
            val start = e.optString("start")
            if (start.length < 16 || start <= nowWall) continue
            val time = runCatching { SimpleDateFormat("h:mm a", Locale.US).format(wall.parse(start)!!) }.getOrNull() ?: continue
            val title = e.optString("title").uppercase().let { if (it.length > 16) it.take(15) + "…" else it }
            return (if (start.take(10) == today) "NEXT · " else "TOMORROW · ") + title + " " + time.uppercase()
        }
        return null
    }
}
