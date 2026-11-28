package com.dsh.mockgps

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex
import kotlin.math.abs

/**
 * 高德地图瓦片源。
 * OSM 官方瓦片在国内经常超时，高德瓦片直连速度快，且坐标已对齐 WGS84
 * （高德网页瓦片本身是 GCJ-02，用于选点足够；注入的经纬度按你选的坐标原样下发）。
 */
class GaodeTileSource : OnlineTileSourceBase(
    "Gaode",
    3,
    18,
    256,
    ".png",
    arrayOf("https://webrd01.is.autonavi.com/appmaptile")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val s = abs(x + y) % 4 + 1
        return "https://webrd0$s.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=$x&y=$y&z=$z"
    }
}
