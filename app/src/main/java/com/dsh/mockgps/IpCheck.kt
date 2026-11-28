package com.dsh.mockgps

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 出口 IP 归属地检测。
 *
 * 抖音的「IP 属地」判定依据是**出口 IP**，跟 GPS 模拟位置完全无关。
 * 所以模拟定位只能骗过定位类功能，IP 属地必须靠代理把流量出口换掉。
 * 这里把两者的坐标都算出来，方便判断会不会露馅。
 */
object IpCheck {

    data class Info(
        val ip: String,
        val country: String,
        val region: String,
        val city: String,
        val isp: String,
        val lat: Double,
        val lng: Double
    ) {
        fun summary(): String =
            listOf(country, region, city, isp)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" · ")

        fun place(): String =
            listOfNotNull(
                region.ifBlank { null },
                city.ifBlank { null }
            ).distinct().joinToString(" ").ifBlank { country }
    }

    @Volatile
    private var cache: Info? = null

    @Volatile
    private var cacheAt: Long = 0L

    fun query(force: Boolean = false): Info? {
        val now = System.currentTimeMillis()
        if (!force && cache != null && now - cacheAt < 60_000) return cache

        return try {
            val url = URL("http://ip-api.com/json/?lang=zh-CN&fields=status,message,country,regionName,city,isp,lat,lon,query")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("User-Agent", "MockGps/2.1")
            }
            try {
                if (conn.responseCode != 200) return null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val o = JSONObject(body)
                if (o.optString("status") != "success") return null
                Info(
                    ip = o.optString("query"),
                    country = o.optString("country"),
                    region = o.optString("regionName"),
                    city = o.optString("city"),
                    isp = o.optString("isp"),
                    lat = o.optDouble("lat", 0.0),
                    lng = o.optDouble("lon", 0.0)
                ).also {
                    cache = it
                    cacheAt = System.currentTimeMillis()
                }
            } finally {
                conn.disconnect()
            }
        } catch (t: Throwable) {
            null
        }
    }
}
