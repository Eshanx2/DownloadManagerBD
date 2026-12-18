package com.eshan.dlmanager

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class Entry(val title: String, val url: String)

/** ডাউনলোডের আইডি, বুকমার্ক, হিস্ট্রি আর সেটিংস সেভ রাখে। */
object Store {

    private fun dl(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    private fun br(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("browser", Context.MODE_PRIVATE)

    // ---------- ডাউনলোড ----------

    fun loadIds(ctx: Context): List<Long> =
        dl(ctx).getString("ids", "").orEmpty().split(",").mapNotNull { it.trim().toLongOrNull() }

    fun saveIds(ctx: Context, ids: List<Long>) {
        dl(ctx).edit().putString("ids", ids.joinToString(",")).apply()
    }

    fun addDownload(ctx: Context, id: Long, url: String) {
        val ids = loadIds(ctx).toMutableList()
        ids.add(id)
        saveIds(ctx, ids)
        dl(ctx).edit().putString("url_$id", url).apply()
    }

    fun removeDownload(ctx: Context, id: Long) {
        saveIds(ctx, loadIds(ctx).filter { it != id })
        dl(ctx).edit().remove("url_$id").apply()
    }

    fun downloadUrl(ctx: Context, id: Long): String =
        dl(ctx).getString("url_$id", "").orEmpty()

    // ---------- সেটিংস ----------

    fun getBool(ctx: Context, key: String, def: Boolean): Boolean =
        br(ctx).getBoolean(key, def)

    fun setBool(ctx: Context, key: String, value: Boolean) {
        br(ctx).edit().putBoolean(key, value).apply()
    }

    // ---------- বুকমার্ক ও হিস্ট্রি ----------

    fun loadList(ctx: Context, key: String): MutableList<Entry> {
        val out = ArrayList<Entry>()
        try {
            val arr = JSONArray(br(ctx).getString(key, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Entry(o.optString("t"), o.optString("u")))
            }
        } catch (e: Exception) {
            // নষ্ট ডাটা হলে খালি তালিকা
        }
        return out
    }

    fun saveList(ctx: Context, key: String, list: List<Entry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().put("t", e.title).put("u", e.url))
        }
        br(ctx).edit().putString(key, arr.toString()).apply()
    }

    /** নতুন হলে true, আগে থেকেই থাকলে false। */
    fun addBookmark(ctx: Context, title: String, url: String): Boolean {
        val list = loadList(ctx, "bookmarks")
        if (list.any { it.url == url }) return false
        list.add(0, Entry(title, url))
        saveList(ctx, "bookmarks", list)
        return true
    }

    fun addHistory(ctx: Context, title: String, url: String) {
        val list = loadList(ctx, "history")
        if (list.isNotEmpty() && list[0].url == url) return
        list.add(0, Entry(title, url))
        while (list.size > 200) list.removeAt(list.size - 1)
        saveList(ctx, "history", list)
    }

    fun clearHistory(ctx: Context) {
        br(ctx).edit().remove("history").apply()
    }
}
