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
        // 两次迭代逼近，误差 < 1cm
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

    /**
     * 解析用户粘贴的坐标字符串。
     * 支持 "31.2304, 121.4737" 或高德/腾讯常用的 "121.4737,31.2304"，
     * 并自动识别中国范围内的经纬度顺序。
     */
    fun parseCoordinateInput(raw: String): LatLng? {
        val matches = Regex("-?\\d+(?:\\.\\d+)?").findAll(raw.trim()).mapNotNull {
            it.value.toDoubleOrNull()
        }.toList()
        if (matches.size < 2) return null

        val first = matches[0]
        val second = matches[1]

        // 自动识别中国常见的 "经度, 纬度"（如高德拾取器直接复制）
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
