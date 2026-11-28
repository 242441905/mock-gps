package com.dsh.mockgps

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex

/**
 * Esri ArcGIS 瓦片（WGS84，全球覆盖，国内可直连）。
 * 注意 Esri 的 URL 顺序是 /{z}/{y}/{x}，和常见的 /{z}/{x}/{y} 相反。
 */
class ArcGisTileSource(private val satellite: Boolean) : OnlineTileSourceBase(
    if (satellite) "EsriSatellite" else "EsriStreet",
    1,
    19,
    256,
    if (satellite) ".jpg" else ".png",
    arrayOf("https://server.arcgisonline.com")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        return if (satellite) {
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
        } else {
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$z/$y/$x"
        }
    }
}
