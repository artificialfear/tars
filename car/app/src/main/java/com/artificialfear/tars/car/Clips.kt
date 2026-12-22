package com.artificialfear.tars.car

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * One spoken item, filled by a worker thread while the player reads it. The player may stop, restart or re-read it
 * as often as it likes: that only re-reads these bytes and never asks TARS again.
 */
class Clip(val id: String) {
    private var buf = ByteArray(64 * 1024)
    private var size = 0
    private var done = false
    private var error: IOException? = null
    private val lock = Object()

    val bytes get() = synchronized(lock) { size }
    fun add(b: ByteArray, n: Int = b.size) = synchronized(lock) {
        if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n))
        System.arraycopy(b, 0, buf, size, n); size += n
        lock.notifyAll()
    }
    fun finish() = synchronized(lock) { done = true; lock.notifyAll() }
    fun fail(e: IOException) = synchronized(lock) { error = e; done = true; lock.notifyAll() }
    fun lengthOrUnset(): Long = synchronized(lock) { if (done && error == null) size.toLong() else C.LENGTH_UNSET.toLong() }
    fun copy(): ByteArray = synchronized(lock) { buf.copyOf(size) }

    /** Waits for bytes at [pos]. -1 at the end. */
    fun read(pos: Int, out: ByteArray, off: Int, len: Int): Int = synchronized(lock) {
        while (pos >= size) {
            error?.let { throw it }
            if (done) return -1
            try { lock.wait() } catch (e: InterruptedException) { Thread.currentThread().interrupt(); throw java.io.InterruptedIOException() }
        }
        val n = minOf(len, size - pos)
        System.arraycopy(buf, pos, out, off, n)
        n
    }
}

/** Reads tars://clip/<id>. */
class ClipDataSource(private val find: (String) -> Clip?) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var clip: Clip? = null
    private var pos = 0
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        clip = find(dataSpec.uri.lastPathSegment.orEmpty()) ?: throw IOException("Nothing to play")
        pos = dataSpec.position.toInt()
        opened = true
        transferStarted(dataSpec)
        val len = clip!!.lengthOrUnset()
        return if (len == C.LENGTH_UNSET.toLong()) len else len - pos
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val n = clip!!.read(pos, buffer, offset, length)
        if (n < 0) return C.RESULT_END_OF_INPUT
        pos += n; bytesTransferred(n)
        return n
    }
    override fun getUri() = uri
    override fun close() { uri = null; clip = null; if (opened) { opened = false; transferEnded() } }
}

/** The last few things he said, so replays cost nothing. Audio may be missing (it was cut off): the text is spoken again. */
class Store(context: Context) {
    data class Item(val id: String, val key: String, val title: String, val text: String, val at: Long)

    private val root = File(context.filesDir, "said")
    private val dir get() = root.apply { mkdirs() }
    private val index = File(root, "index.json")
    private fun file(id: String) = File(dir, "$id.aud")

    @Synchronized fun list(): List<Item> = runCatching {
        val a = JSONArray(index.readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { Item(it.getString("id"), it.optString("key"), it.optString("title"), it.optString("text"), it.optLong("at")) }
    }.getOrDefault(emptyList())

    fun get(id: String) = list().find { it.id == id }
    fun byKey(key: String) = list().find { it.key == key }
    fun audio(id: String): ByteArray? = file(id).takeIf { it.exists() }?.readBytes()

    @Synchronized fun saveAudio(id: String, b: ByteArray) {
        val tmp = File(dir, "$id.part")
        tmp.writeBytes(b); tmp.renameTo(file(id))
    }

    @Synchronized fun add(item: Item) {
        val all = (listOf(item) + list().filter { it.id != item.id }).take(KEEP)
        val a = JSONArray()
        all.forEach { a.put(JSONObject().put("id", it.id).put("key", it.key).put("title", it.title).put("text", it.text).put("at", it.at)) }
        val tmp = File(dir, "index.part")
        tmp.writeText(a.toString()); tmp.renameTo(index)
        val keep = all.map { it.id + ".aud" }.toSet()
        dir.listFiles()?.forEach { if (it.name.endsWith(".aud") && it.name !in keep) it.delete() }
    }
    companion object { const val KEEP = 12 }
}
