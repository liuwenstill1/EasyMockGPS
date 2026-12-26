package com.easymock.gps

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.easymock.gps.databinding.ActivityMapPickerBinding

/**
 * 零 API Key、零外链 CDN 的内置高德地图选点页。
 * 直接用 HTML5 Canvas 渲染高德公开矢量瓦片（webrd01-04.is.autonavi.com，GCJ-02），
 * 解决国内网络下 unpkg/OpenStreetMap 白屏的问题。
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
            useWideViewPort = true
            loadWithOverviewMode = true
            userAgentString = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        }
        binding.webMap.webViewClient = WebViewClient()
        binding.webMap.webChromeClient = WebChromeClient()
        binding.webMap.addJavascriptInterface(MapBridge(), "AndroidBridge")
        binding.webMap.loadDataWithBaseURL(
            "https://www.amap.com/",
            buildAmapCanvasHtml(pickedLat, pickedLng),
            "text/html",
            "UTF-8",
            null
        )

        binding.btnZoomIn.setOnClickListener {
            binding.webMap.evaluateJavascript("zoomBy(1);", null)
        }
        binding.btnZoomOut.setOnClickListener {
            binding.webMap.evaluateJavascript("zoomBy(-1);", null)
        }
        binding.btnOpenAmap.setOnClickListener {
            openExternalAmap(pickedLat, pickedLng)
        }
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

    private fun openExternalAmap(lat: Double, lng: Double) {
        val appUri = Uri.parse("androidamap://viewMap?sourceApplication=EasyMockGPS&poiname=目标位置&lat=$lat&lon=$lng&dev=0")
        val appIntent = Intent(Intent.ACTION_VIEW, appUri).apply {
            setPackage("com.autonavi.minimap")
        }
        if (runCatching { startActivity(appIntent) }.isSuccess) {
            Toast.makeText(this, "在高德选点后点「分享→复制链接」，回到主界面点「粘贴高德」即可", Toast.LENGTH_LONG).show()
            return
        }
        val webUri = Uri.parse("https://uri.amap.com/marker?position=$lng,$lat")
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, webUri)) }
            .onFailure {
                Toast.makeText(this, "未检测到高德地图 App", Toast.LENGTH_SHORT).show()
            }
    }

    private fun updateCoordLabel() {
        binding.tvPickedCoord.text = "高德 GCJ-02：%.6f, %.6f".format(pickedLat, pickedLng)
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

        @JavascriptInterface
        fun onTileError(msg: String) {
            runOnUiThread {
                binding.tvMapStatus.text = "瓦片加载异常：$msg（可点右上角「打开高德」分享链接回来）"
            }
        }

        @JavascriptInterface
        fun onTileLoaded() {
            runOnUiThread {
                binding.tvMapStatus.text = "高德矢量街道图已就绪 · 拖动或点击地图选点（GCJ-02）"
            }
        }
    }

    private fun buildAmapCanvasHtml(initLat: Double, initLng: Double): String = """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <style>
            html, body { width: 100%; height: 100%; margin: 0; padding: 0; overflow: hidden; background: #eef2f6; touch-action: none; }
            #map { width: 100%; height: 100%; display: block; }
            #pin {
              position: fixed;
              left: 50%; top: 50%;
              width: 24px; height: 24px;
              margin-left: -12px; margin-top: -12px;
              pointer-events: none;
              display: flex; align-items: center; justify-content: center;
            }
            #pin .ring {
              width: 20px; height: 20px;
              border: 3px solid #e11d48;
              border-radius: 50%;
              background: rgba(225,29,72,0.18);
              box-sizing: border-box;
            }
            #pin .dot {
              position: absolute;
              width: 6px; height: 6px;
              border-radius: 50%;
              background: #e11d48;
            }
          </style>
        </head>
        <body>
          <canvas id="map"></canvas>
          <div id="pin"><div class="ring"></div><div class="dot"></div></div>
          <script>
            var canvas = document.getElementById('map');
            var ctx = canvas.getContext('2d');
            var TILE = 256;
            var centerLat = $initLat;
            var centerLng = $initLng;
            var zoom = 15;
            var dpr = window.devicePixelRatio || 1;
            var tileCache = {};
            var loadedOnce = false;
            var errShown = false;

            function resize() {
              canvas.width = Math.floor(window.innerWidth * dpr);
              canvas.height = Math.floor(window.innerHeight * dpr);
              canvas.style.width = window.innerWidth + 'px';
              canvas.style.height = window.innerHeight + 'px';
              draw();
            }

            function latLngToWorld(lat, lng, z) {
              var scale = TILE * Math.pow(2, z);
              var x = (lng + 180) / 360 * scale;
              var sinLat = Math.sin(lat * Math.PI / 180);
              sinLat = Math.max(-0.9999, Math.min(0.9999, sinLat));
              var y = (0.5 - Math.log((1 + sinLat) / (1 - sinLat)) / (4 * Math.PI)) * scale;
              return { x: x, y: y };
            }

            function worldToLatLng(wx, wy, z) {
              var scale = TILE * Math.pow(2, z);
              var lng = wx / scale * 360 - 180;
              var n = Math.PI - 2 * Math.PI * wy / scale;
              var lat = 180 / Math.PI * Math.atan(0.5 * (Math.exp(n) - Math.exp(-n)));
              lat = Math.max(-85, Math.min(85, lat));
              return { lat: lat, lng: lng };
            }

            function emitCenter() {
              if (window.AndroidBridge && window.AndroidBridge.onPick) {
                window.AndroidBridge.onPick(centerLat, centerLng);
              }
            }

            function getTile(tx, ty, z) {
              var key = z + '/' + tx + '/' + ty;
              if (tileCache[key]) return tileCache[key];
              var sub = ((tx + ty) & 3) + 1;
              var img = new Image();
              img.crossOrigin = 'anonymous';
              img.onload = function() {
                if (!loadedOnce && window.AndroidBridge && window.AndroidBridge.onTileLoaded) {
                  loadedOnce = true;
                  window.AndroidBridge.onTileLoaded();
                }
                draw();
              };
              img.onerror = function() {
                if (!loadedOnce && !errShown && window.AndroidBridge && window.AndroidBridge.onTileError) {
                  errShown = true;
                  window.AndroidBridge.onTileError('请检查手机网络连接');
                }
              };
              img.src = 'https://webrd0' + sub + '.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=' + tx + '&y=' + ty + '&z=' + z;
              tileCache[key] = img;
              return img;
            }

            function draw() {
              var w = window.innerWidth;
              var h = window.innerHeight;
              ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
              ctx.fillStyle = '#eef2f6';
              ctx.fillRect(0, 0, w, h);

              var cw = latLngToWorld(centerLat, centerLng, zoom);
              var topLeftX = cw.x - w / 2;
              var topLeftY = cw.y - h / 2;
              var maxTile = Math.pow(2, zoom);

              var startTX = Math.floor(topLeftX / TILE);
              var endTX = Math.floor((topLeftX + w) / TILE);
              var startTY = Math.floor(topLeftY / TILE);
              var endTY = Math.floor((topLeftY + h) / TILE);

              for (var tx = startTX; tx <= endTX; tx++) {
                for (var ty = startTY; ty <= endTY; ty++) {
                  if (ty < 0 || ty >= maxTile) continue;
                  var wrapX = ((tx % maxTile) + maxTile) % maxTile;
                  var img = getTile(wrapX, ty, zoom);
                  if (img.complete && img.naturalWidth > 0) {
                    var dx = Math.floor(tx * TILE - topLeftX);
                    var dy = Math.floor(ty * TILE - topLeftY);
                    ctx.drawImage(img, dx, dy, TILE, TILE);
                  }
                }
              }
            }

            window.zoomBy = function(delta) {
              var next = Math.max(4, Math.min(18, zoom + delta));
              if (next !== zoom) {
                zoom = next;
                draw();
              }
            };

            // 单指拖动平移 + 点击居中
            var dragging = false;
            var moved = false;
            var startX = 0, startY = 0;
            var startWorld = null;
            var lastPinchDist = null;

            canvas.addEventListener('touchstart', function(e) {
              if (e.touches.length === 1) {
                dragging = true;
                moved = false;
                startX = e.touches[0].clientX;
                startY = e.touches[0].clientY;
                startWorld = latLngToWorld(centerLat, centerLng, zoom);
                lastPinchDist = null;
              } else if (e.touches.length === 2) {
                dragging = false;
                var dx = e.touches[0].clientX - e.touches[1].clientX;
                var dy = e.touches[0].clientY - e.touches[1].clientY;
                lastPinchDist = Math.hypot(dx, dy);
              }
            }, { passive: true });

            canvas.addEventListener('touchmove', function(e) {
              if (e.touches.length === 1 && dragging && startWorld) {
                var dx = e.touches[0].clientX - startX;
                var dy = e.touches[0].clientY - startY;
                if (Math.hypot(dx, dy) > 4) moved = true;
                var nextLL = worldToLatLng(startWorld.x - dx, startWorld.y - dy, zoom);
                centerLat = nextLL.lat;
                centerLng = nextLL.lng;
                draw();
                emitCenter();
              } else if (e.touches.length === 2 && lastPinchDist !== null) {
                var dx2 = e.touches[0].clientX - e.touches[1].clientX;
                var dy2 = e.touches[0].clientY - e.touches[1].clientY;
                var dist = Math.hypot(dx2, dy2);
                if (dist / lastPinchDist > 1.35) {
                  window.zoomBy(1);
                  lastPinchDist = dist;
                } else if (dist / lastPinchDist < 0.72) {
                  window.zoomBy(-1);
                  lastPinchDist = dist;
                }
              }
            }, { passive: true });

            canvas.addEventListener('touchend', function(e) {
              if (dragging && !moved && e.changedTouches.length === 1) {
                var rect = canvas.getBoundingClientRect();
                var cx = e.changedTouches[0].clientX - rect.left;
                var cy = e.changedTouches[0].clientY - rect.top;
                var cw = latLngToWorld(centerLat, centerLng, zoom);
                var nextLL = worldToLatLng(cw.x + (cx - window.innerWidth / 2), cw.y + (cy - window.innerHeight / 2), zoom);
                centerLat = nextLL.lat;
                centerLng = nextLL.lng;
                draw();
                emitCenter();
              }
              dragging = false;
              lastPinchDist = null;
            }, { passive: true });

            // 鼠标调试支持
            canvas.addEventListener('mousedown', function(e) {
              dragging = true; moved = false;
              startX = e.clientX; startY = e.clientY;
              startWorld = latLngToWorld(centerLat, centerLng, zoom);
            });
            window.addEventListener('mousemove', function(e) {
              if (!dragging || !startWorld) return;
              var dx = e.clientX - startX, dy = e.clientY - startY;
              if (Math.hypot(dx, dy) > 4) moved = true;
              var nextLL = worldToLatLng(startWorld.x - dx, startWorld.y - dy, zoom);
              centerLat = nextLL.lat; centerLng = nextLL.lng;
              draw(); emitCenter();
            });
            window.addEventListener('mouseup', function() { dragging = false; });

            window.addEventListener('resize', resize);
            resize();
            emitCenter();
          </script>
        </body>
        </html>
    """.trimIndent()

    companion object {
        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"
    }
}
