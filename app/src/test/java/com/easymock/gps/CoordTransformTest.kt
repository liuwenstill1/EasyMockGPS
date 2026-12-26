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
    }

    @Test
    fun parseAmapUrls() {
        val marker = CoordTransform.parseCoordinateInput(
            "https://uri.amap.com/marker?position=121.473701,31.230416&name=%E4%BA%BA%E6%B0%91%E5%B9%BF%E5%9C%BA"
        )
        assertNotNull(marker)
        assertEquals(31.230416, marker!!.lat, 1e-6)
        assertEquals(121.473701, marker.lng, 1e-6)

        val ditu = CoordTransform.parseCoordinateInput(
            "https://www.amap.com/regeo?lng=121.473701&lat=31.230416&p=B001,31.230416,121.473701,Test"
        )
        assertNotNull(ditu)
        assertEquals(31.230416, ditu!!.lat, 1e-6)
        assertEquals(121.473701, ditu.lng, 1e-6)

        val geo = CoordTransform.parseCoordinateInput("geo:31.230416,121.473701")
        assertNotNull(geo)
        assertEquals(31.230416, geo!!.lat, 1e-6)
        assertEquals(121.473701, geo.lng, 1e-6)
    }
}
