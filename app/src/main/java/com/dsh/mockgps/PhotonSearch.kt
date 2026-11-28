package com.dsh.mockgps

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 全球地点搜索。用 Photon（komoot 开源地理编码，OSM 数据），
 * 免费、无需 key、返回 WGS84 坐标，国内可直连。
 */
object PhotonSearch {

    data class Result(
        val name: String,
        val detail: String,
        val lat: Double,
        val lng: Double
    )

    fun search(query: String, limit: Int = 8): List<Result> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://photon.komoot.io/api/?q=$q&limit=$limit&lang=zh"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("User-Agent", "MockGps/2.0 (Android)")
        }
        return try {
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parse(body)
        } catch (t: Throwable) {
            emptyList()
        } finally {
            conn.disconnect()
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
            for (k in listOf("street", "housenumber", "city", "state", "country")) {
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
