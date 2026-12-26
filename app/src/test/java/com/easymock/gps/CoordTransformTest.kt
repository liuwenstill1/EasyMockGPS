package com.easymock.gps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CoordTransformTest {
    @Test
    fun roundTripGcj02AndWgs84() {
        val lat = 31.230416
        val lng = 121.473701
        val wgs = CoordTransform.gcj02ToWgs84(lat, lng)
        val back = CoordTransform.wgs84ToGcj02(wgs.lat, wgs.lng)
        assertTrue(abs(back.lat - lat) < 1e-6)
        assertTrue(abs(back.lng - lng) < 1e-6)
    }

    @Test
    fun parseLatLngAndLngLatOrder() {
        val a = CoordTransform.parseCoordinateInput("31.230416, 121.473701")
        val b = CoordTransform.parseCoordinateInput("121.473701,31.230416")
        assertNotNull(a)
        assertNotNull(b)
        assertEquals(a!!.lat, b!!.lat, 1e-6)
        assertEquals(a.lng, b.lng, 1e-6)
        assertNull(CoordTransform.parseCoordinateInput("invalid"))
        assertNull(CoordTransform.parseCoordinateInput("123, 456"))
    }

    @Test
    fun parseAmapUrlsAndRejectGarbageShortLinks() {
        val marker = CoordTransform.parseCoordinateInput(
            "https://uri.amap.com/marker?position=121.473701%2C31.230416&name=%E4%BA%BA%E6%B0%91%E5%B9%BF%E5%9C%BA"
        )
        assertNotNull(marker)
        assertEquals(31.230416, marker!!.lat, 1e-6)
        assertEquals(121.473701, marker.lng, 1e-6)

        val lngLat = CoordTransform.parseCoordinateInput(
            "https://www.amap.com/regeo?lng=121.473701&lat=31.230416"
        )
        assertNotNull(lngLat)
        assertEquals(31.230416, lngLat!!.lat, 1e-6)
        assertEquals(121.473701, lngLat.lng, 1e-6)

        val ditu = CoordTransform.parseCoordinateInput(
            "https://www.amap.com/?p=B001,31.230416,121.473701,Test"
        )
        assertNotNull(ditu)
        assertEquals(31.230416, ditu!!.lat, 1e-6)
        assertEquals(121.473701, ditu.lng, 1e-6)

        val geo = CoordTransform.parseCoordinateInput("geo:31.230416,121.473701")
        assertNotNull(geo)
        assertEquals(31.230416, geo!!.lat, 1e-6)
        assertEquals(121.473701, geo.lng, 1e-6)

        val wbEncoded = CoordTransform.parseCoordinateInput(
            "https://wb.amap.com/?p=B0MKGCW9MQ%2C30.438603144597884%2C114.44968968629836%2C%E6%B5%B7%E5%BA%95%E6%8D%9E"
        )
        assertNotNull(wbEncoded)
        assertEquals(30.438603144597884, wbEncoded!!.lat, 1e-9)
        assertEquals(114.44968968629836, wbEncoded.lng, 1e-9)

        // 短链在未跳转前不能瞎提取路径中的数字
        assertNull(CoordTransform.parseCoordinateInput("https://surl.amap.com/12ab34cd56"))
    }
}
