package org.kagaz.scanner.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class QrEntry(val value: String, val kind: String, val time: Long)

class QrHistory(context: Context) {
    private val prefs = context.getSharedPreferences("qr_history", Context.MODE_PRIVATE)

    fun list(): List<QrEntry> {
        val arr = JSONArray(prefs.getString("items", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            QrEntry(o.getString("v"), o.getString("k"), o.getLong("t"))
        }
    }

    fun add(entry: QrEntry) = save(listOf(entry) + list().filterNot { it.value == entry.value }.take(199))

    fun remove(entry: QrEntry) = save(list().filterNot { it == entry })

    fun clear() = save(emptyList())

    fun exportJson(): String = prefs.getString("items", "[]")!!

    /** Merge entries from a backup into the current history (newest first, de-duplicated). */
    fun importJson(json: String) {
        val arr = JSONArray(json)
        val incoming = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            QrEntry(o.getString("v"), o.getString("k"), o.getLong("t"))
        }
        save((list() + incoming).distinctBy { it.value }.sortedByDescending { it.time }.take(200))
    }

    private fun save(items: List<QrEntry>) {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("v", it.value).put("k", it.kind).put("t", it.time)) }
        prefs.edit().putString("items", arr.toString()).apply()
    }
}
