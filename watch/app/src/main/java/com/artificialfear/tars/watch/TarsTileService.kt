package com.artificialfear.tars.watch

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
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

/** A tile with one big TALK button that opens TARS already listening. */
class TarsTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val launch = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping("listen", ActionBuilders.AndroidBooleanExtra.Builder().setValue(true).build())
                    .build()
            ).build()
        val click = ModifiersBuilders.Clickable.Builder().setId("talk").setOnClick(launch).build()

        // Option B: TARS's four slabs, full height, outer two darker; an amber TALK block across the
        // middle two. The whole tile is the button.
        fun slab(color: Int) = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(26f)).setHeight(dp(112f))
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(color)).build()).build())
            .build()
        fun gap() = LayoutElementBuilders.Spacer.Builder().setWidth(dp(4f)).build()
        val slabs = LayoutElementBuilders.Row.Builder()
            .addContent(slab(0xFF5E5E5E.toInt())).addContent(gap())
            .addContent(slab(0xFF878787.toInt())).addContent(gap())
            .addContent(slab(0xFF878787.toInt())).addContent(gap())
            .addContent(slab(0xFF5E5E5E.toInt()))
            .build()
        val talk = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(50f)).setHeight(dp(30f))
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder()
                    .setColor(argb(0xFFEF9F27.toInt()))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(3f)).build()).build()).build())
            .addContent(LayoutElementBuilders.Text.Builder().setText("TALK")
                .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(14f))
                    .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                    .setColor(argb(0xFF412402.toInt())).build()).build())
            .build()
        val tars = LayoutElementBuilders.Box.Builder()
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(click).build())
            .addContent(slabs).addContent(talk)
            .build()
        val label = LayoutElementBuilders.Text.Builder()
            .setText("TARS")
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(12f)).setColor(argb(0xFF878787.toInt())).build())
            .build()
        val column = LayoutElementBuilders.Column.Builder()
            .addContent(tars)
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(8f)).build())
            .addContent(label)
            .build()
        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(androidx.wear.protolayout.DimensionBuilders.expand())
            .setHeight(androidx.wear.protolayout.DimensionBuilders.expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(click).build())
            .addContent(column)
            .build()

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion("1")
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
            .build()
        return Futures.immediateFuture(tile)
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion("1").build())
}
