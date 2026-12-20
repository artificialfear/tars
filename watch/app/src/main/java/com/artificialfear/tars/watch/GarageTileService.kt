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
        Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion("1").build())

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

    private fun tile(ready: Boolean, d: Door?, k: Float): TileBuilders.Tile {
        val col = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        col.addContent(text("GARAGE", 11f * k, 0xFF878787.toInt(), bold = true))
        col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f * k)).build())
        when {
            !ready -> col.addContent(text("Open TARS once to set up", 12f * k, 0xFFEFEFEF.toInt()))
            d == null -> col.addContent(text("No garage door found", 12f * k, 0xFFEFEFEF.toInt()))
            else -> {
                val open = d.isOpen
                val word = d.word()
                col.addContent(text(word, (if (word.length > 8) 16f else 22f) * k,
                    if (d.offline) 0xFF878787.toInt() else if (open) 0xFFFF6B5E.toInt() else 0xFFEFEFEF.toInt(), bold = true))
                col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(12f * k)).build())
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
                // Build 46: the whole tile opens the garage screen, so a tap just beside the button still counts.
                .setClickable(ModifiersBuilders.Clickable.Builder().setId("garage_all").setOnClick(openGarage()).build())
                .build())
            .addContent(col.build()).build()
        return TileBuilders.Tile.Builder()
            .setResourcesVersion("1")
            // A moving door is looked at again soon; a still one every five minutes (Wear OS decides in the end).
            .setFreshnessIntervalMillis(if (d?.moving == true) 15_000L else 5 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
            .build()
    }

    companion object {
        /** Ask Wear OS to redraw the Garage tile (after the door was moved). */
        fun refresh(context: Context) {
            runCatching { TileService.getUpdater(context).requestUpdate(GarageTileService::class.java) }
        }
    }
}
