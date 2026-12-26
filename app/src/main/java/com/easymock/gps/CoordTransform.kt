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
     * 严格解析文本或高德/地图分享链接中的坐标。
     * 注意：遇到 URL 时不会盲目抓取路径中的普通数字（避免把短链/ID/版本号当成低精度坐标）。
     */
    fun parseCoordinateInput(raw: String): LatLng? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // 1. 高德/地图 URL 参数 position= / location= / center=（支持 , 或 %2C）
        val paramMatch = Regex(
            "(?:position|location|center)=(-?\\d+\\.\\d+)(?:,|%2C)(-?\\d+\\.\\d+)",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (paramMatch != null) {
            val a = paramMatch.groupValues[1].toDoubleOrNull()
            val b = paramMatch.groupValues[2].toDoubleOrNull()
            if (a != null && b != null) return normalizeOrder(a, b)
        }

        // 2. 高德/腾讯常见独立参数 lng= / lon= 与 lat=（任意顺序）
        val lngParam = Regex("[?&](?:lng|lon|longitude)=(-?\\d+\\.\\d+)", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val latParam = Regex("[?&](?:lat|latitude)=(-?\\d+\\.\\d+)", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        if (lngParam != null && latParam != null && latParam in -90.0..90.0 && lngParam in -180.0..180.0) {
            return LatLng(latParam, lngParam)
        }

        // 3. 高德 ditu / wb.amap.com 常见 p=POIID,lat,lng,...（支持 , 或 %2C）
        val amapPMatch = Regex(
            "[?&]p=[^,&%]+(?:,|%2C)(-?\\d+\\.\\d+)(?:,|%2C)(-?\\d+\\.\\d+)",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (amapPMatch != null) {
            val a = amapPMatch.groupValues[1].toDoubleOrNull()
            val b = amapPMatch.groupValues[2].toDoubleOrNull()
            if (a != null && b != null) return normalizeOrder(a, b)
        }

        // 4. geo:lat,lng
        val geoMatch = Regex(
            "geo:(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (geoMatch != null) {
            val lat = geoMatch.groupValues[1].toDoubleOrNull()
            val lng = geoMatch.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                return LatLng(lat, lng)
            }
        }

        // 5. HTML / JSON 中的显式字段 "lng":121.473701,"lat":31.230416
        val jsonLng = Regex("\"(?:lng|lon|longitude)\"\\s*:\\s*(-?\\d+\\.\\d+)", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val jsonLat = Regex("\"(?:lat|latitude)\"\\s*:\\s*(-?\\d+\\.\\d+)", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        if (jsonLng != null && jsonLat != null && jsonLat in -90.0..90.0 && jsonLng in -180.0..180.0) {
            return LatLng(jsonLat, jsonLng)
        }

        // 6. 如果是包含 URL 的文本但未命中上述显式参数，拒绝盲目提取路径数字
        if (text.contains("http://", ignoreCase = true) || text.contains("https://", ignoreCase = true)) {
            return null
        }

        // 7. 纯坐标文本：要求至少带小数点，防止误识别普通整数
        val matches = Regex("-?\\d+\\.\\d+").findAll(text).mapNotNull {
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
