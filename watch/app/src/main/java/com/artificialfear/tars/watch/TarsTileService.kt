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

        val title = LayoutElementBuilders.Text.Builder()
            .setText("TARS")
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(16f)).setColor(argb(0xFFB8B8B8.toInt())).build())
            .build()
        val talkLabel = LayoutElementBuilders.Text.Builder()
            .setText("TALK")
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(22f)).setColor(argb(0xFF111111.toInt())).build())
            .build()
        val button = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(96f)).setHeight(dp(96f))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(0xFFE8A33D.toInt()))
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(48f)).build())
                            .build()
                    )
                    .setClickable(click)
                    .build()
            )
            .addContent(talkLabel)
            .build()
        val spacer = LayoutElementBuilders.Spacer.Builder().setHeight(dp(10f)).build()
        val column = LayoutElementBuilders.Column.Builder()
            .addContent(title).addContent(spacer).addContent(button)
            .build()
        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(androidx.wear.protolayout.DimensionBuilders.expand())
            .setHeight(androidx.wear.protolayout.DimensionBuilders.expand())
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
