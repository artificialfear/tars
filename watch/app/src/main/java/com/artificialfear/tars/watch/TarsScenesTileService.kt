package com.artificialfear.tars.watch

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
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Eight scene buttons in TARS's style, no talking needed, and MORE for the rest (build 44; it was four).
 * Each button opens SceneActivity, which runs the scene; MORE opens ScenesActivity, a scrolling list of them all.
 */
class TarsScenesTileService : TileService() {

    private val exec = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    // Two to a row, in this order. Short names go where the round screen is narrow (top), long ones in the middle.
    private class Slot(val find: Regex, val label: String)
    private fun slot(find: String, label: String) = Slot(Regex(find, RegexOption.IGNORE_CASE), label)
    private class Line(val width: Float, val slots: List<Slot>)
    private val lines = listOf(
        Line(64f, listOf(slot("vinyl", "VINYL"), slot("basement", "BASEMENT"))),
        Line(86f, listOf(slot("showtime", "SHOWTIME"), slot("intermission", "INTERMISSION"))),
        Line(86f, listOf(slot("movie over", "MOVIE OVER"), slot("movie room", "MOVIE ROOM"))),
        Line(80f, listOf(slot("stand ?down", "STAND DOWN"), slot("rip and tear", "RIP & TEAR"))),
    )

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        exec.submit<TileBuilders.Tile> {
            // Drawn for a 225 dp screen; smaller watches get everything a little smaller.
            val d = requestParams.deviceConfiguration
            val w = minOf(d.screenWidthDp, d.screenHeightDp)
            tile(scenes(), if (w > 0) (w / 225f).coerceIn(0.8f, 1.1f) else 1f)
        }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion("1").build())

    override fun onDestroy() { exec.shutdown(); super.onDestroy() }

    // The house's scenes, cached for ten minutes.
    private fun scenes(): List<Pair<String, String>> {
        val prefs = Prefs(this)
        if (prefs.ready && System.currentTimeMillis() - prefs.scenesAt > 10 * 60_000) {
            runCatching {
                val list = Uplink(prefs).scenes()
                val a = JSONArray(); list.forEach { a.put(JSONObject().put("id", it.first).put("name", it.second)) }
                prefs.scenesJson = a.toString(); prefs.scenesAt = System.currentTimeMillis()
            }
        }
        return runCatching {
            val a = JSONArray(prefs.scenesJson)
            (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("id") to o.getString("name") } }
        }.getOrDefault(emptyList())
    }

    private fun runScene(id: String, name: String) =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(SceneActivity::class.java.name)
                    .addKeyToExtraMapping("scene", ActionBuilders.AndroidStringExtra.Builder().setValue(id).build())
                    .addKeyToExtraMapping("name", ActionBuilders.AndroidStringExtra.Builder().setValue(name).build())
                    .build()
            ).build()

    private fun openList() = ActionBuilders.LaunchAction.Builder()
        .setAndroidActivity(ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName).setClassName(ScenesActivity::class.java.name).build())
        .build()

    private fun button(id: String, label: String, width: Float, height: Float, k: Float, back: Int, ink: Int,
                       launch: ActionBuilders.LaunchAction): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Box.Builder()
            .setWidth(dp(width * k)).setHeight(dp(height * k))
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder()
                    .setColor(argb(back))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(4f)).build()).build())
                .setClickable(ModifiersBuilders.Clickable.Builder().setId(id).setOnClick(launch).build())
                .build())
            .addContent(LayoutElementBuilders.Text.Builder()
                .setText(label)
                .setMaxLines(1)
                .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(10f * k))
                    .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                    .setColor(argb(ink)).build())
                .build())
            .build()

    private fun tile(scenes: List<Pair<String, String>>, k: Float): TileBuilders.Tile {
        val col = LayoutElementBuilders.Column.Builder()
        if (scenes.isEmpty()) {
            col.addContent(LayoutElementBuilders.Text.Builder().setText("Open TARS once to set up")
                .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(12f)).setColor(argb(0xFFEFEFEF.toInt())).build()).build())
        } else {
            for (line in lines) {
                val found = line.slots.mapNotNull { s -> scenes.firstOrNull { s.find.containsMatchIn(it.second) }?.let { s to it } }
                if (found.isEmpty()) continue
                val r = LayoutElementBuilders.Row.Builder()
                found.forEachIndexed { i, (s, scene) ->
                    if (i > 0) r.addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(5f * k)).build())
                    val calm = s.label == "STAND DOWN"
                    r.addContent(button("scene:" + scene.first, s.label, line.width, 34f, k,
                        if (calm) 0xFF878787.toInt() else 0xFF3A3A3A.toInt(), if (calm) 0xFF111111.toInt() else 0xFFEF9F27.toInt(),
                        runScene(scene.first, scene.second)))
                }
                col.addContent(r.build()).addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f * k)).build())
            }
            col.addContent(button("more", "MORE", 72f, 26f, k, 0xFF1C1C1C.toInt(), 0xFFC4C4C4.toInt(), openList()))
        }
        val root = LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand()).addContent(col.build()).build()
        return TileBuilders.Tile.Builder()
            .setResourcesVersion("1")
            .setFreshnessIntervalMillis(30 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
            .build()
    }
}
