package com.easymock.gps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class FavoriteLocation(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val coordSystem: CoordTransform.CoordSystem
)

class FavoriteStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun list(): MutableList<FavoriteLocation> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<FavoriteLocation>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val sysName = obj.optString("coordSystem", CoordTransform.CoordSystem.GCJ02.name)
                val sys = runCatching { CoordTransform.CoordSystem.valueOf(sysName) }
                    .getOrDefault(CoordTransform.CoordSystem.GCJ02)
                result.add(
                    FavoriteLocation(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "常用地址"),
                        lat = obj.getDouble("lat"),
                        lng = obj.getDouble("lng"),
                        coordSystem = sys
                    )
                )
            }
            result
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun add(name: String, lat: Double, lng: Double, coordSystem: CoordTransform.CoordSystem): FavoriteLocation {
        val items = list()
        val item = FavoriteLocation(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "%.6f, %.6f".format(lat, lng) },
            lat = lat,
            lng = lng,
            coordSystem = coordSystem
        )
        items.add(0, item)
        save(items)
        return item
    }

    fun remove(id: String) {
        val items = list().filterNot { it.id == id }
        save(items)
    }

    private fun save(items: List<FavoriteLocation>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("lat", item.lat)
                    put("lng", item.lng)
                    put("coordSystem", item.coordSystem.name)
                }
            )
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    fun saveLastInput(raw: String, name: String, system: CoordTransform.CoordSystem, jitter: Boolean) {
        prefs.edit()
            .putString(KEY_LAST_COORD, raw)
            .putString(KEY_LAST_NAME, name)
            .putString(KEY_LAST_SYS, system.name)
            .putBoolean(KEY_LAST_JITTER, jitter)
            .apply()
    }

    fun loadLastCoord(): String = prefs.getString(KEY_LAST_COORD, "31.230416, 121.473701") ?: ""
    fun loadLastName(): String = prefs.getString(KEY_LAST_NAME, "") ?: ""
    fun loadLastSystem(): CoordTransform.CoordSystem {
        val s = prefs.getString(KEY_LAST_SYS, CoordTransform.CoordSystem.GCJ02.name)
        return runCatching { CoordTransform.CoordSystem.valueOf(s ?: "GCJ02") }
            .getOrDefault(CoordTransform.CoordSystem.GCJ02)
    }
    fun loadLastJitter(): Boolean = prefs.getBoolean(KEY_LAST_JITTER, false)

    companion object {
        private const val PREFS_NAME = "easymock_prefs"
        private const val KEY_ITEMS = "favorites_json"
        private const val KEY_LAST_COORD = "last_coord"
        private const val KEY_LAST_NAME = "last_name"
        private const val KEY_LAST_SYS = "last_sys"
        private const val KEY_LAST_JITTER = "last_jitter"
    }
}
