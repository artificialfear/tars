package com.artificialfear.tars.watch

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

/**
 * Garage tile (build 45): the garage door's state and one button. Tiles only take taps, so the button opens
 * GarageActivity, where Mat holds a ring for a second to open or close (his choice: a long-press, so a stray
 * tap never opens the house). Read fresh from the uplink each time the tile is shown, with the last answer
 * as the fallback.
 */
class GarageTileService : TileService() {

    private val exec = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        exec.submit<TileBuilders.Tile> {
            val d = requestParams.deviceConfiguration
            val w = minOf(d.screenWidthDp, d.screenHeightDp)
            val prefs = Prefs(this)
            tile(prefs.ready, door(prefs), if (w > 0) (w / 225f).coerceIn(0.8f, 1.1f) else 1f)
        }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion(RES_VERSION).apply {
            // Mat's pick, logo A "Classic" (12/20): amber with the door down, red with it raised, grey offline.
            for ((id, res) in listOf("g_closed" to R.drawable.garage_closed, "g_open" to R.drawable.garage_open, "g_offline" to R.drawable.garage_offline)) {
                addIdToImageMapping(id, ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(res).build()).build())
            }
        }.build())

    override fun onDestroy() { exec.shutdown(); super.onDestroy() }

    private fun door(prefs: Prefs): Door? {
        if (prefs.ready && System.currentTimeMillis() - prefs.doorsAt > 20_000) {
            runCatching { Door.save(prefs, Uplink(prefs).doors()) }
        }
        return Door.saved(prefs).firstOrNull()
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) =
        LayoutElementBuilders.Text.Builder()
            .setText(s).setMaxLines(1)
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                .setColor(argb(color)).build())
            .build()

    private fun openGarage() = ActionBuilders.LaunchAction.Builder()
        .setAndroidActivity(ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName).setClassName(GarageActivity::class.java.name).build())
        .build()

    /**
     * Build 54: the tile shows how long the door has been open or closed. Tiles don't redraw by themselves, so it
     * carries a timeline: one layout per minute for the next hour, then every five minutes out to six hours, each
     * with its own "for … min" line. Wear OS swaps them on time with no network.
     */
    private fun tile(ready: Boolean, d: Door?, k: Float): TileBuilders.Tile {
        val timeline = TimelineBuilders.Timeline.Builder()
        val now = System.currentTimeMillis()
        val start = now - now % 60_000
        if (!ready || d == null || d.offline || d.moving || d.sinceMs() == null) {
            timeline.addTimelineEntry(entry(layout(ready, d, k, now), null, null))
        } else {
            val marks = (0..60).map { start + it * 60_000L } + (1..60).map { start + 3_600_000L + it * 300_000L }
            marks.forEachIndexed { i, t ->
                val end = if (i + 1 < marks.size) marks[i + 1] else null
                timeline.addTimelineEntry(entry(layout(ready, d, k, maxOf(t, now)), if (i == 0) null else t, end))
            }
        }
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RES_VERSION)
            // A moving door is looked at again soon; a closed one every five minutes (Wear OS decides in the end).
            // Build 56: an open door is re-read every minute, since "open" is the reading that matters and goes stale.
            .setFreshnessIntervalMillis(when { d?.moving == true -> 15_000L; d?.isOpen == true -> 60_000L; else -> 5 * 60_000L })
            .setTileTimeline(timeline.build())
            .build()
    }

    private fun entry(root: LayoutElementBuilders.LayoutElement, from: Long?, to: Long?): TimelineBuilders.TimelineEntry {
        val b = TimelineBuilders.TimelineEntry.Builder()
            .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(root).build())
        if (from != null || to != null) {
            val v = TimelineBuilders.TimeInterval.Builder()
            if (from != null) v.setStartMillis(from)
            if (to != null) v.setEndMillis(to)
            b.setValidity(v.build())
        }
        return b.build()
    }

    private fun layout(ready: Boolean, d: Door?, k: Float, now: Long): LayoutElementBuilders.LayoutElement {
        val col = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        if (ready && d != null) {
            // The garage logo stands in for the "GARAGE" label once there's a door to show.
            col.addContent(LayoutElementBuilders.Image.Builder()
                .setResourceId(when { d.offline -> "g_offline"; d.isOpen -> "g_open"; else -> "g_closed" })
                .setWidth(dp(34f * k)).setHeight(dp(34f * k))
                .setContentScaleMode(LayoutElementBuilders.CONTENT_SCALE_MODE_FIT).build())
            col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(2f * k)).build())
        } else {
            col.addContent(text("GARAGE", 11f * k, 0xFF878787.toInt(), bold = true))
            col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f * k)).build())
        }
        when {
            !ready -> col.addContent(text("Open TARS once to set up", 12f * k, 0xFFEFEFEF.toInt()))
            d == null -> col.addContent(text("No garage door found", 12f * k, 0xFFEFEFEF.toInt()))
            else -> {
                val open = d.isOpen
                val word = d.label()
                col.addContent(text(word, (if (word.length > 8) 16f else 22f) * k,
                    if (d.offline) 0xFF878787.toInt() else if (open) 0xFFFF6B5E.toInt() else 0xFFEFEFEF.toInt(), bold = true))
                // How long it has been like this, and since when (build 54).
                val howLong = if (d.offline || d.moving) "" else d.forText(now)
                if (howLong.isNotEmpty()) {
                    col.addContent(text(howLong, 13f * k, if (open) 0xFFFF6B5E.toInt() else 0xFFC4C4C4.toInt()))
                    col.addContent(text(d.sinceText(now), 10f * k, 0xFF878787.toInt()))
                }
                col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(10f * k)).build())
                // The button: opens GarageActivity, where the hold happens.
                val btn = LayoutElementBuilders.Box.Builder()
                    .setWidth(dp(128f * k)).setHeight(dp(48f * k))
                    .setModifiers(ModifiersBuilders.Modifiers.Builder()
                        .setBackground(ModifiersBuilders.Background.Builder()
                            .setColor(argb(if (open) 0xFF5A1F1A.toInt() else 0xFF3A3A3A.toInt()))
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(24f * k)).build()).build())
                        .setClickable(ModifiersBuilders.Clickable.Builder().setId("garage").setOnClick(openGarage()).build())
                        .build())
                    .addContent(LayoutElementBuilders.Column.Builder()
                        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                        .addContent(text(if (open) "CLOSE" else "OPEN", 14f * k, 0xFFEF9F27.toInt(), bold = true))
                        .addContent(text("tap, then hold the ring", 9f * k, 0xFFC4C4C4.toInt()))
                        .build())
                    .build()
                col.addContent(btn)
            }
        }
        val root = LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                // Build 53: the whole tile opens the garage screen, so a tap just beside the button still counts.
                .setClickable(ModifiersBuilders.Clickable.Builder().setId("garage_all").setOnClick(openGarage()).build())
                .build())
            .addContent(col.build()).build()
        return root
    }

    companion object {
        private const val RES_VERSION = "2"
        /** Ask Wear OS to redraw the Garage tile (after the door was moved). */
        fun refresh(context: Context) {
            runCatching { TileService.getUpdater(context).requestUpdate(GarageTileService::class.java) }
        }
    }
}
