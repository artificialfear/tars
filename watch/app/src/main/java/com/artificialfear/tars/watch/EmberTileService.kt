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
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

/**
 * Ember tile (build 53): the three dimmest lanterns (portrait, name, hearts). Emily's card is never on the tile.
 * Tapping anywhere opens EmberActivity, where everyone is listed and a call, text or visit can be logged.
 */
class EmberTileService : TileService() {

    private val exec = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        exec.submit<TileBuilders.Tile> {
            val d = requestParams.deviceConfiguration
            val w = minOf(d.screenWidthDp, d.screenHeightDp)
            val prefs = Prefs(this)
            var board = EmberStore.saved(this)
            if (prefs.ready && System.currentTimeMillis() - EmberStore.savedAt(this) > 10 * 60_000L) {
                runCatching { EmberStore.fetch(this, prefs) }.getOrNull()?.let { board = it }
            }
            tile(prefs.ready, board, if (w > 0) (w / 225f).coerceIn(0.8f, 1.1f) else 1f)
        }

    // Every portrait the watch has, so whichever three are dimmest can be shown.
    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        exec.submit<ResourceBuilders.Resources> {
            val b = ResourceBuilders.Resources.Builder().setVersion(RES_VERSION)
            for (pid in PORTRAITS) {
                b.addIdToImageMapping("p_$pid", ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder()
                        .setResourceId(emberPortrait(this, pid)).build()).build())
            }
            for ((id, res) in listOf("h_on" to R.drawable.ember_heart_on, "h_off" to R.drawable.ember_heart_off)) {
                b.addIdToImageMapping(id, ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(res).build()).build())
            }
            b.build()
        }

    override fun onDestroy() { exec.shutdown(); super.onDestroy() }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false, maxLines: Int = 1) =
        LayoutElementBuilders.Text.Builder()
            .setText(s).setMaxLines(maxLines)
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                .setColor(argb(color)).build())
            .build()

    // Pixel-heart images (build 47): a "♥" character is drawn as a red emoji on the watch, whatever its color.
    private fun hearts(n: Int, k: Float): LayoutElementBuilders.Row {
        val r = LayoutElementBuilders.Row.Builder()
        for (i in 0 until 5) {
            if (i > 0) r.addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(1.5f * k)).build())
            r.addContent(LayoutElementBuilders.Image.Builder().setResourceId(if (i < n) "h_on" else "h_off")
                .setWidth(dp(8.2f * k)).setHeight(dp(7f * k)).build())
        }
        return r.build()
    }

    private fun open() = ActionBuilders.LaunchAction.Builder()
        .setAndroidActivity(ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName).setClassName(EmberActivity::class.java.name).build())
        .build()

    /** One person: a framed portrait (gold frame when the lantern's lit, dim when it's low), name, hearts. */
    private fun person(p: EmberPerson, k: Float): LayoutElementBuilders.LayoutElement {
        val frame = if (p.overdue) 0xFF5A3A2A.toInt() else 0xFFC08A44.toInt()
        val pic = LayoutElementBuilders.Box.Builder()
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(frame))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(4f * k)).build()).build())
                .setPadding(ModifiersBuilders.Padding.Builder().setAll(dp(2.5f * k)).build())
                .build())
            .addContent(LayoutElementBuilders.Image.Builder()
                .setResourceId("p_" + (p.pid.takeIf { it in PORTRAITS } ?: "none"))
                .setWidth(dp(40f * k)).setHeight(dp(44f * k))
                .setContentScaleMode(LayoutElementBuilders.CONTENT_SCALE_MODE_FIT).build())
            .build()
        return LayoutElementBuilders.Column.Builder()
            .setWidth(dp(56f * k))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(pic)
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(3f * k)).build())
            .addContent(text(p.name.split(" ").first(), 11f * k, if (p.overdue) EMBER_INK else EMBER_DIM, bold = true))
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(2f * k)).build())
            .addContent(hearts(p.hearts, k))
            .build()
    }

    private fun tile(ready: Boolean, board: EmberBoard?, k: Float): TileBuilders.Tile {
        val col = LayoutElementBuilders.Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        col.addContent(text("EMBER", 12f * k, EMBER_GOLD, bold = true))
        col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f * k)).build())
        when {
            !ready -> col.addContent(text("Open TARS once to set up", 12f * k, EMBER_INK))
            board == null -> col.addContent(text("Tap to load", 12f * k, EMBER_INK))
            !board.ready || board.people.isEmpty() -> col.addContent(text("Set up Ember on your phone", 12f * k, EMBER_INK, maxLines = 2))
            else -> {
                val row = LayoutElementBuilders.Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
                board.sorted().take(3).forEachIndexed { i, p ->
                    if (i > 0) row.addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(4f * k)).build())
                    row.addContent(person(p, k))
                }
                col.addContent(row.build())
                col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(8f * k)).build())
                val low = board.low
                col.addContent(text(if (low == 0) "Every lantern's lit" else "$low lantern${if (low == 1) "" else "s"} burning low", 10f * k, EMBER_DIM))
            }
        }
        val root = LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(0xFF1B1424.toInt())).build())
                .setClickable(ModifiersBuilders.Clickable.Builder().setId("open").setOnClick(open()).build())
                .build())
            .addContent(col.build()).build()
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RES_VERSION)
            .setFreshnessIntervalMillis(30 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
            .build()
    }

    companion object {
        const val RES_VERSION = "ember2"
        /** Portraits drawn so far (res/drawable-nodpi/ember_<pid>.png). Anyone else gets the silhouette. */
        val PORTRAITS = listOf("mom", "chris", "jon", "dustin", "emily", "kevin", "brandon", "mark", "chrisw", "none")

        /** Ask Wear OS to redraw the Ember tile (after something was logged). */
        fun refresh(context: Context) {
            runCatching { TileService.getUpdater(context).requestUpdate(EmberTileService::class.java) }
        }
    }
}
