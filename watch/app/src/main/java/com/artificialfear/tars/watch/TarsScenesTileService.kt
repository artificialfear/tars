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
 * Four scene buttons in TARS's style, no talking needed: It's Showtime, Intermission, Stand Down and
 * Rip and Tear (or the first four scenes the house has). Each opens SceneActivity, which runs it.
 */
class TarsScenesTileService : TileService() {

    private val exec = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val wanted = listOf(Regex("showtime", RegexOption.IGNORE_CASE), Regex("intermission", RegexOption.IGNORE_CASE),
        Regex("stand ?down", RegexOption.IGNORE_CASE), Regex("rip and tear", RegexOption.IGNORE_CASE))

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        exec.submit<TileBuilders.Tile> { tile(pick(scenes())) }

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

    private fun pick(all: List<Pair<String, String>>): List<Pair<String, String>> {
        val out = wanted.mapNotNull { re -> all.firstOrNull { re.containsMatchIn(it.second) } }.toMutableList()
        for (s in all) if (out.size < 4 && s !in out && !Regex("goodnight", RegexOption.IGNORE_CASE).containsMatchIn(s.second)) out.add(s)
        return out.take(4)
    }

    private fun label(name: String) = name.uppercase()
        .replace("IT'S ", "").replace("IT’S ", "").replace(" AND ", " & ")

    private fun button(id: String, name: String): LayoutElementBuilders.LayoutElement {
        val launch = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(SceneActivity::class.java.name)
                    .addKeyToExtraMapping("scene", ActionBuilders.AndroidStringExtra.Builder().setValue(id).build())
                    .addKeyToExtraMapping("name", ActionBuilders.AndroidStringExtra.Builder().setValue(name).build())
                    .build()
            ).build()
        val standDown = Regex("stand ?down", RegexOption.IGNORE_CASE).containsMatchIn(name)
        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(80f)).setHeight(dp(46f))
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder()
                    .setColor(argb(if (standDown) 0xFF878787.toInt() else 0xFF3A3A3A.toInt()))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(4f)).build()).build())
                .setClickable(ModifiersBuilders.Clickable.Builder().setId("scene:$id").setOnClick(launch).build())
                .build())
            .addContent(LayoutElementBuilders.Text.Builder()
                .setText(label(name))
                .setMaxLines(2)
                .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(10f))
                    .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                    .setColor(argb(if (standDown) 0xFF111111.toInt() else 0xFFEF9F27.toInt())).build())
                .build())
            .build()
    }

    private fun tile(scenes: List<Pair<String, String>>): TileBuilders.Tile {
        val title = LayoutElementBuilders.Text.Builder().setText("TARS · SCENES")
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(11f)).setColor(argb(0xFF878787.toInt())).build())
            .build()
        val col = LayoutElementBuilders.Column.Builder().addContent(title)
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(8f)).build())
        if (scenes.isEmpty()) {
            col.addContent(LayoutElementBuilders.Text.Builder().setText("Open TARS once to set up")
                .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(12f)).setColor(argb(0xFFEFEFEF.toInt())).build()).build())
        } else {
            for (row in scenes.chunked(2)) {
                val r = LayoutElementBuilders.Row.Builder()
                row.forEachIndexed { i, s ->
                    if (i > 0) r.addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(6f)).build())
                    r.addContent(button(s.first, s.second))
                }
                col.addContent(r.build()).addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f)).build())
            }
        }
        val root = LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand()).addContent(col.build()).build()
        return TileBuilders.Tile.Builder()
            .setResourcesVersion("1")
            .setFreshnessIntervalMillis(30 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root))
            .build()
    }
}
