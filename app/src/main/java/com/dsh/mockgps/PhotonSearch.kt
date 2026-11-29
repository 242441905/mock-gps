package com.dsh.mockgps

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * 全球地点搜索。
 *
 * 两个坑（都实测过）：
 * 1. Photon 带 `lang=zh` 参数会直接返回 0 条，必须去掉；
 * 2. 纯中文查询只能匹配到中国境内的同名地点（搜「东京塔」得到的是丹东的东京城镇），
 *    所以中文查询要先翻译成英文再查一遍，结果合并去重。
 */
object PhotonSearch {

    data class Result(
        val name: String,
        val detail: String,
        val lat: Double,
        val lng: Double
    ) {
        fun key(): String = String.format(Locale.ROOT, "%.5f,%.5f", lat, lng)
    }

    fun search(query: String, limit: Int = 8): List<Result> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()

        val out = LinkedHashMap<String, Result>()
        fun absorb(list: List<Result>) {
            list.forEach { out.putIfAbsent(it.key(), it) }
        }

        // 1. 原文直查
        absorb(request(q, limit))

        // 2. 含中文 → 翻译成英文再查一次，覆盖国外地名
        if (hasCjk(q)) {
            val en = translate(q)
            if (!en.isNullOrBlank() && !en.equals(q, ignoreCase = true)) {
                absorb(request(en, limit))
            }
        }

        return out.values.toList().take(12)
    }

    private fun hasCjk(s: String): Boolean =
        s.any { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF }

    private fun request(q: String, limit: Int): List<Result> {
        val url = "https://photon.komoot.io/api/?q=${URLEncoder.encode(q, "UTF-8")}&limit=$limit"
        val body = get(url, 12000) ?: return emptyList()
        return runCatching { parse(body) }.getOrElse { emptyList() }
    }

    /** 中文 → 英文，失败返回 null（调用方回退到原文查询） */
    private fun translate(text: String): String? {
        val url = "https://api.mymemory.translated.net/get?q=" +
                URLEncoder.encode(text, "UTF-8") + "&langpair=zh-CN|en"
        val body = get(url, 10000) ?: return null
        return runCatching {
            val o = JSONObject(body)
            if (o.optInt("responseStatus", 0) != 200) return null
            val rd = o.optJSONObject("responseData") ?: return null
            val t = rd.optString("translatedText").trim()
            if (t.isBlank() || t.contains("MYMEMORY", ignoreCase = true)) null else t
        }.getOrNull()
    }

    private fun get(url: String, timeout: Int): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeout
            readTimeout = timeout
            setRequestProperty("User-Agent", "MockGps/4.2 (Android)")
        }
        return try {
            if (conn.responseCode != 200) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun parse(body: String): List<Result> {
        val out = mutableListOf<Result>()
        val root = JSONObject(body)
        val features = root.optJSONArray("features") ?: return out

        for (i in 0 until features.length()) {
            val f = features.optJSONObject(i) ?: continue
            val geom = f.optJSONObject("geometry") ?: continue
            val coords = geom.optJSONArray("coordinates") ?: continue
            if (coords.length() < 2) continue
            val lng = coords.optDouble(0, Double.NaN)
            val lat = coords.optDouble(1, Double.NaN)
            if (lat.isNaN() || lng.isNaN()) continue

            val p = f.optJSONObject("properties") ?: JSONObject()
            val name = p.optString("name").ifBlank { p.optString("street") }

            val parts = mutableListOf<String>()
            for (k in listOf("street", "housenumber", "district", "city", "state", "country")) {
                val v = p.optString(k)
                if (v.isNotBlank() && v != name) parts.add(v)
            }

            out.add(
                Result(
                    name = name.ifBlank { "未命名地点" },
                    detail = parts.distinct().joinToString(" · "),
                    lat = lat,
                    lng = lng
                )
            )
        }
        return out
    }
}
