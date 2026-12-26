package com.easymock.gps

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.easymock.gps.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var store: FavoriteStore
    private lateinit var adapter: FavoriteAdapter

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* 用户授权后直接再次点击即可 */ }

    private val mapPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val lat = result.data!!.getDoubleExtra(MapPickerActivity.EXTRA_LAT, Double.NaN)
            val lng = result.data!!.getDoubleExtra(MapPickerActivity.EXTRA_LNG, Double.NaN)
            if (!lat.isNaN() && !lng.isNaN()) {
                binding.etCoord.setText("%.6f, %.6f".format(lat, lng))
                // Leaflet/OSM 地图返回的是 WGS-84 坐标
                binding.chipWgs84.isChecked = true
                Toast.makeText(this, "已填入地图选点坐标（WGS-84）", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val running = intent?.getBooleanExtra(MockLocationService.EXTRA_RUNNING, false) ?: false
            val error = intent?.getStringExtra(MockLocationService.EXTRA_ERROR)
            val label = intent?.getStringExtra(MockLocationService.EXTRA_LABEL)
            val lat = if (intent?.hasExtra(MockLocationService.EXTRA_WGS_LAT) == true) {
                intent.getDoubleExtra(MockLocationService.EXTRA_WGS_LAT, 0.0)
            } else null
            val lng = if (intent?.hasExtra(MockLocationService.EXTRA_WGS_LNG) == true) {
                intent.getDoubleExtra(MockLocationService.EXTRA_WGS_LNG, 0.0)
            } else null
            updateStatusUi(running, label, lat, lng, error)
            if (!error.isNullOrBlank()) {
                Toast.makeText(this@MainActivity, error, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = FavoriteStore(this)
        setupFavorites()
        restoreLastInput()
        bindActions()
        requestNeededPermissions()
        updateStatusUi(
            MockLocationService.isRunning,
            MockLocationService.activeLabel,
            MockLocationService.activeLat,
            MockLocationService.activeLng,
            null
        )
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(MockLocationService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stateReceiver, filter)
        }
        updateStatusUi(
            MockLocationService.isRunning,
            MockLocationService.activeLabel,
            MockLocationService.activeLat,
            MockLocationService.activeLng,
            null
        )
    }

    override fun onStop() {
        super.onStop()
        runCatching { unregisterReceiver(stateReceiver) }
    }

    private fun setupFavorites() {
        adapter = FavoriteAdapter(
            onUse = { item ->
                binding.etCoord.setText("%.6f, %.6f".format(item.lat, item.lng))
                binding.etName.setText(item.name)
                if (item.coordSystem == CoordTransform.CoordSystem.GCJ02) {
                    binding.chipGcj02.isChecked = true
                } else {
                    binding.chipWgs84.isChecked = true
                }
                startMockFromCurrentInput()
            },
            onDelete = { item ->
                store.remove(item.id)
                refreshFavorites()
                Toast.makeText(this, "已删除「${item.name}」", Toast.LENGTH_SHORT).show()
            }
        )
        binding.rvFavorites.layoutManager = LinearLayoutManager(this)
        binding.rvFavorites.adapter = adapter
        refreshFavorites()
    }

    private fun refreshFavorites() {
        val list = store.list()
        adapter.submit(list)
        binding.tvFavoritesEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun restoreLastInput() {
        binding.etCoord.setText(store.loadLastCoord())
        binding.etName.setText(store.loadLastName())
        if (store.loadLastSystem() == CoordTransform.CoordSystem.GCJ02) {
            binding.chipGcj02.isChecked = true
        } else {
            binding.chipWgs84.isChecked = true
        }
        binding.switchJitter.isChecked = store.loadLastJitter()
    }

    private fun bindActions() {
        binding.btnDevOptions.setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            }.onFailure {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        binding.btnPickMap.setOnClickListener {
            val parsed = CoordTransform.parseCoordinateInput(binding.etCoord.text?.toString().orEmpty())
            val sys = currentCoordSystem()
            val wgs = parsed?.let { CoordTransform.toWgs84(it.lat, it.lng, sys) }
                ?: CoordTransform.LatLng(31.230416, 121.473701)
            val intent = Intent(this, MapPickerActivity::class.java).apply {
                putExtra(MapPickerActivity.EXTRA_LAT, wgs.lat)
                putExtra(MapPickerActivity.EXTRA_LNG, wgs.lng)
            }
            mapPickerLauncher.launch(intent)
        }

        binding.btnSaveFavorite.setOnClickListener {
            val raw = binding.etCoord.text?.toString().orEmpty()
            val parsed = CoordTransform.parseCoordinateInput(raw)
            if (parsed == null) {
                Toast.makeText(this, "坐标格式无效，请输入如 31.230416, 121.473701", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val name = binding.etName.text?.toString()?.trim().orEmpty()
            store.add(name, parsed.lat, parsed.lng, currentCoordSystem())
            refreshFavorites()
            Toast.makeText(this, "已保存到常用地址", Toast.LENGTH_SHORT).show()
        }

        binding.btnToggleMock.setOnClickListener {
            if (MockLocationService.isRunning) {
                stopMock()
            } else {
                startMockFromCurrentInput()
            }
        }
    }

    private fun currentCoordSystem(): CoordTransform.CoordSystem {
        return if (binding.chipWgs84.isChecked) {
            CoordTransform.CoordSystem.WGS84
        } else {
            CoordTransform.CoordSystem.GCJ02
        }
    }

    private fun startMockFromCurrentInput() {
        val raw = binding.etCoord.text?.toString().orEmpty()
        val parsed = CoordTransform.parseCoordinateInput(raw)
        if (parsed == null) {
            Toast.makeText(this, "坐标格式无效，请输入如 31.230416, 121.473701", Toast.LENGTH_SHORT).show()
            return
        }
        val sys = currentCoordSystem()
        val name = binding.etName.text?.toString()?.trim().orEmpty()
        val jitter = binding.switchJitter.isChecked
        store.saveLastInput(raw, name, sys, jitter)

        val wgs = CoordTransform.toWgs84(parsed.lat, parsed.lng, sys)
        val label = if (name.isNotBlank()) name else "%.6f, %.6f".format(parsed.lat, parsed.lng)

        val intent = Intent(this, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_START
            putExtra(MockLocationService.EXTRA_WGS_LAT, wgs.lat)
            putExtra(MockLocationService.EXTRA_WGS_LNG, wgs.lng)
            putExtra(MockLocationService.EXTRA_LABEL, label)
            putExtra(MockLocationService.EXTRA_JITTER, jitter)
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopMock() {
        val intent = Intent(this, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_STOP
        }
        startService(intent)
    }

    private fun updateStatusUi(
        running: Boolean,
        label: String?,
        wgsLat: Double?,
        wgsLng: Double?,
        error: String?
    ) {
        if (running) {
            binding.cardStatus.setCardBackgroundColor(getColor(R.color.status_active_bg))
            binding.tvStatusTitle.setTextColor(getColor(R.color.status_active_fg))
            binding.tvStatusTitle.text = getString(R.string.status_running)
            val detail = if (wgsLat != null && wgsLng != null) {
                val gcj = CoordTransform.wgs84ToGcj02(wgsLat, wgsLng)
                "${label ?: ""}\nWGS-84: %.6f, %.6f\nGCJ-02: %.6f, %.6f".format(
                    wgsLat, wgsLng, gcj.lat, gcj.lng
                )
            } else {
                label ?: "运行中"
            }
            binding.tvStatusDetail.text = detail.trim()
            binding.btnToggleMock.text = getString(R.string.btn_stop)
            binding.btnToggleMock.setBackgroundColor(getColor(R.color.danger))
        } else {
            binding.cardStatus.setCardBackgroundColor(getColor(R.color.status_idle_bg))
            binding.tvStatusTitle.setTextColor(getColor(R.color.status_idle_fg))
            binding.tvStatusTitle.text = getString(R.string.status_idle)
            binding.tvStatusDetail.text = error
                ?: "提示：首次使用请先点击右上角「开发者选项」选择本应用为模拟位置信息应用"
            binding.btnToggleMock.text = getString(R.string.btn_start)
            binding.btnToggleMock.setBackgroundColor(getColor(R.color.brand_primary))
        }
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }
}
