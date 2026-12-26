package com.easymock.gps

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 坐标转换与解析工具。
 * 微信/高德/腾讯地图常用 GCJ-02（火星坐标系），而 Android LocationManager 使用 WGS-84。
 */
object CoordTransform {
    private const val PI = Math.PI
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323

    enum class CoordSystem {
        GCJ02,
        WGS84
    }

    data class LatLng(val lat: Double, val lng: Double)

    fun isOutOfChina(lat: Double, lng: Double): Boolean {
        return lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }

    fun wgs84ToGcj02(lat: Double, lng: Double): LatLng {
        if (isOutOfChina(lat, lng)) return LatLng(lat, lng)
        var dLat = transformLat(lng - 105.0, lat - 35.0)
        var dLng = transformLng(lng - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return LatLng(lat + dLat, lng + dLng)
    }

    fun gcj02ToWgs84(lat: Double, lng: Double): LatLng {
        if (isOutOfChina(lat, lng)) return LatLng(lat, lng)
        var wgsLat = lat
        var wgsLng = lng
        repeat(2) {
            val gcj = wgs84ToGcj02(wgsLat, wgsLng)
            wgsLat += lat - gcj.lat
            wgsLng += lng - gcj.lng
        }
        return LatLng(wgsLat, wgsLng)
    }

    fun toWgs84(lat: Double, lng: Double, system: CoordSystem): LatLng {
        return when (system) {
            CoordSystem.GCJ02 -> gcj02ToWgs84(lat, lng)
            CoordSystem.WGS84 -> LatLng(lat, lng)
        }
    }

    fun toGcj02(lat: Double, lng: Double, system: CoordSystem): LatLng {
        return when (system) {
            CoordSystem.GCJ02 -> LatLng(lat, lng)
            CoordSystem.WGS84 -> wgs84ToGcj02(lat, lng)
        }
    }

    /**
     * 从文本或高德地图分享链接中解析坐标。
     * 支持：
     * - "31.230416, 121.473701" 或 "121.473701,31.230416"
     * - "https://uri.amap.com/marker?position=121.473701,31.230416&name=..."
     * - "...&location=121.473701,31.230416" / "...&p=B001,31.230416,121.473701,名称"
     * - "geo:31.230416,121.473701"
     */
    fun parseCoordinateInput(raw: String): LatLng? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // 1. 优先匹配高德/地图 URL 参数 position= / location= / center=
        val paramMatch = Regex(
            "(?:position|location|center)=(-?\\d+(?:\\.\\d+)?)[,%](?:2C)?(-?\\d+(?:\\.\\d+)?)",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (paramMatch != null) {
            val a = paramMatch.groupValues[1].toDoubleOrNull()
            val b = paramMatch.groupValues[2].toDoubleOrNull()
            if (a != null && b != null) return normalizeOrder(a, b)
        }

        // 2. 匹配高德 ditu 常见 p=POIID,lat,lng,...
        val amapPMatch = Regex(
            "[?&]p=[^,&]+,(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (amapPMatch != null) {
            val a = amapPMatch.groupValues[1].toDoubleOrNull()
            val b = amapPMatch.groupValues[2].toDoubleOrNull()
            if (a != null && b != null) return normalizeOrder(a, b)
        }

        // 3. 匹配 geo:lat,lng
        val geoMatch = Regex(
            "geo:(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (geoMatch != null) {
            val lat = geoMatch.groupValues[1].toDoubleOrNull()
            val lng = geoMatch.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                return LatLng(lat, lng)
            }
        }

        // 4. 常规纯坐标文本
        val matches = Regex("-?\\d+(?:\\.\\d+)?").findAll(text).mapNotNull {
            it.value.toDoubleOrNull()
        }.toList()
        if (matches.size < 2) return null
        return normalizeOrder(matches[0], matches[1])
    }

    fun extractFirstUrl(raw: String): String? {
        return Regex("https?://\\S+", RegexOption.IGNORE_CASE)
            .find(raw)
            ?.value
            ?.trimEnd(',', '，', '。', ')', '）', ';', '；')
    }

    private fun normalizeOrder(first: Double, second: Double): LatLng? {
        // 自动识别中国常见的 "经度, 纬度"（如高德拾取器/URL position 参数）
        val isFirstLngChina = first in 72.0..138.0 && second in 0.8..56.0
        val lat: Double
        val lng: Double
        if (isFirstLngChina) {
            lng = first
            lat = second
        } else {
            lat = first
            lng = second
        }
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return LatLng(lat, lng)
    }
}
