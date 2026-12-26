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
}
