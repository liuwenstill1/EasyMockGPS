package com.easymock.gps

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import com.easymock.gps.databinding.ActivityMapPickerBinding

/**
 * 零 API Key 地图选点页（基于 OpenStreetMap + Leaflet）。
 * 选中的坐标为标准 WGS-84，回传后 MainActivity 会自动切换为 WGS-84。
 */
class MapPickerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMapPickerBinding
    private var pickedLat = 31.230416
    private var pickedLng = 121.473701

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMapPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        pickedLat = intent.getDoubleExtra(EXTRA_LAT, 31.230416)
        pickedLng = intent.getDoubleExtra(EXTRA_LNG, 121.473701)
        updateCoordLabel()

        binding.webMap.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
        }
        binding.webMap.webViewClient = WebViewClient()
        binding.webMap.webChromeClient = WebChromeClient()
        binding.webMap.addJavascriptInterface(MapBridge(), "AndroidBridge")
        binding.webMap.loadDataWithBaseURL(
            "https://openstreetmap.org",
            buildMapHtml(pickedLat, pickedLng),
            "text/html",
            "UTF-8",
            null
        )

        binding.btnCancel.setOnClickListener {
            setResult(Activity.RESULT_CANCELED)
            finish()
        }
        binding.btnConfirm.setOnClickListener {
            val data = Intent().apply {
                putExtra(EXTRA_LAT, pickedLat)
                putExtra(EXTRA_LNG, pickedLng)
            }
            setResult(Activity.RESULT_OK, data)
            finish()
        }
    }

    private fun updateCoordLabel() {
        binding.tvPickedCoord.text = "已选 WGS-84：%.6f, %.6f".format(pickedLat, pickedLng)
    }

    private inner class MapBridge {
        @JavascriptInterface
        fun onPick(lat: Double, lng: Double) {
            runOnUiThread {
                pickedLat = lat
                pickedLng = lng
                updateCoordLabel()
            }
        }
    }

    private fun buildMapHtml(lat: Double, lng: Double): String = """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <style>
            html, body, #map { height: 100%; margin: 0; padding: 0; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <script>
            var map = L.map('map').setView([$lat, $lng], 15);
            L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
              maxZoom: 19,
              attribution: '&copy; OpenStreetMap'
            }).addTo(map);
            var marker = L.marker([$lat, $lng], { draggable: true }).addTo(map);
            function emit(ll) {
              if (window.AndroidBridge) {
                window.AndroidBridge.onPick(ll.lat, ll.lng);
              }
            }
            map.on('click', function(e) {
              marker.setLatLng(e.latlng);
              emit(e.latlng);
            });
            marker.on('dragend', function() {
              emit(marker.getLatLng());
            });
          </script>
        </body>
        </html>
    """.trimIndent()

    companion object {
        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"
    }
}
