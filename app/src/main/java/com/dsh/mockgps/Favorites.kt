package com.dsh.mockgps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 收藏位置，存 SharedPreferences 里的 JSON 数组 */
object Favorites {

    data class Fav(
        val name: String,
        val lat: Double,
        val lng: Double,
        /** true 表示存的是 GCJ-02（高德图层下收藏的） */
        val gcj: Boolean
    )

    private const val PREFS = "mockgps_fav"
    private const val KEY = "list"

    fun load(ctx: Context): MutableList<Fav> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<Fav>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    Fav(
                        o.optString("name", "未命名"),
                        o.optDouble("lat", 0.0),
                        o.optDouble("lng", 0.0),
                        o.optBoolean("gcj", false)
                    )
                )
            }
            list
        } catch (t: Throwable) {
            mutableListOf()
        }
    }

    fun save(ctx: Context, list: List<Fav>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().apply {
                    put("name", it.name)
                    put("lat", it.lat)
                    put("lng", it.lng)
                    put("gcj", it.gcj)
                }
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun add(ctx: Context, fav: Fav): List<Fav> {
        val list = load(ctx)
        list.add(0, fav)
        val trimmed = list.take(50).toMutableList()
        save(ctx, trimmed)
        return trimmed
    }

    fun removeAt(ctx: Context, index: Int): List<Fav> {
        val list = load(ctx)
        if (index in list.indices) list.removeAt(index)
        save(ctx, list)
        return list
    }
}
