package gay.depau.gmapstileoverlaydemo

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.TileOverlay
import com.google.android.gms.maps.model.TileOverlayOptions

class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var map: GoogleMap
    private var tileOverlay: TileOverlay? = null
    private var tileProvider: DebugTileProvider? = null

    // Settings state
    private var tileSize: Int = TILE_SIZE_STEPS[0]
    private var showGrid: Boolean = true
    private var overlayTransparency: Float = 0f
    private var mapType: Int = GoogleMap.MAP_TYPE_NORMAL
    private var useClearCache: Boolean = true
    private var settingsExpanded: Boolean = false

    // UI refs
    private lateinit var tileSizeSeekBar: SeekBar
    private lateinit var tileSizeLabel: TextView
    private lateinit var showGridSwitch: Switch
    private lateinit var transparencySeekBar: SeekBar
    private lateinit var transparencyLabel: TextView
    private lateinit var mapTypeSpinner: Spinner
    private lateinit var refreshModeSwitch: Switch
    private lateinit var settingsContent: ScrollView
    private lateinit var settingsHeader: TextView

    companion object {
        private const val LOCATION_PERMISSION_REQUEST = 1
        private val DEFAULT_LATLNG = LatLng(45.464138496633716, 9.191917141439973)
        private const val DEFAULT_ZOOM = 10f
        val TILE_SIZE_STEPS = intArrayOf(256, 512, 1024, 2048, 4096, 8192)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.map) as SupportMapFragment
        mapFragment.getMapAsync(this)

        val rootView = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            statusBarHeight = systemBars.top
            bottomNavHeight = systemBars.bottom
            applyMapPadding()
            insets
        }

        setupSettingsPanel()
    }

    private var statusBarHeight: Int = 0
    private var bottomNavHeight: Int = 0

    private fun applyMapPadding() {
        if (!::map.isInitialized) return
        map.setPadding(0, statusBarHeight, 0, bottomNavHeight)
    }

    private fun setupSettingsPanel() {
        settingsHeader = findViewById(R.id.settings_header)
        settingsContent = findViewById(R.id.settings_content)

        // Tap header to expand/collapse
        settingsHeader.setOnClickListener {
            settingsExpanded = !settingsExpanded
            settingsContent.visibility = if (settingsExpanded) View.VISIBLE else View.GONE
        }

        // --- Tile size slider ---
        tileSizeLabel = findViewById(R.id.label_tile_size_value)
        tileSizeSeekBar = findViewById(R.id.seekbar_tile_size)
        tileSizeSeekBar.max = TILE_SIZE_STEPS.size - 1
        tileSizeSeekBar.progress = 0
        tileSizeLabel.text = "${TILE_SIZE_STEPS[0]} px"
        tileSizeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                tileSize = TILE_SIZE_STEPS[progress]
                tileSizeLabel.text = "$tileSize px"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {
                applySettingsChange()
            }
        })

        // --- Show grid ---
        showGridSwitch = findViewById(R.id.switch_show_grid)
        showGridSwitch.setOnCheckedChangeListener { _, isChecked ->
            showGrid = isChecked
            applySettingsChange()
        }

        // --- Transparency ---
        transparencyLabel = findViewById(R.id.label_transparency_value)
        transparencySeekBar = findViewById(R.id.seekbar_transparency)
        transparencySeekBar.max = 100
        transparencySeekBar.progress = 0
        transparencySeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                overlayTransparency = progress / 100f
                transparencyLabel.text = "$progress%"
                tileOverlay?.transparency = overlayTransparency
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })

        // --- Map type ---
        mapTypeSpinner = findViewById(R.id.spinner_map_type)
        val mapTypeLabels = listOf("Normal", "Satellite", "Terrain", "Hybrid", "None")
        val mapTypeValues = listOf(
            GoogleMap.MAP_TYPE_NORMAL,
            GoogleMap.MAP_TYPE_SATELLITE,
            GoogleMap.MAP_TYPE_TERRAIN,
            GoogleMap.MAP_TYPE_HYBRID,
            GoogleMap.MAP_TYPE_NONE,
        )
        val adapter = ArrayAdapter(this, R.layout.spinner_item, mapTypeLabels)
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        mapTypeSpinner.adapter = adapter
        mapTypeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                mapType = mapTypeValues[position]
                if (::map.isInitialized) map.mapType = mapType
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        }

        // --- Refresh mode toggle ---
        refreshModeSwitch = findViewById(R.id.switch_refresh_mode)
        refreshModeSwitch.isChecked = useClearCache
        refreshModeSwitch.setOnCheckedChangeListener { _, isChecked ->
            useClearCache = isChecked
        }

        // --- Action buttons ---
        findViewById<Button>(R.id.btn_refresh).setOnClickListener {
            if (::map.isInitialized) recreateOverlay()
        }
        findViewById<Button>(R.id.btn_clear_cache).setOnClickListener {
            tileProvider?.tileSize = tileSize
            tileProvider?.showGrid = showGrid
            tileOverlay?.clearTileCache()
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        map = googleMap
        map.mapType = mapType
        map.uiSettings.isZoomControlsEnabled = true
        map.uiSettings.isMyLocationButtonEnabled = true

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            @Suppress("MissingPermission")
            map.isMyLocationEnabled = true
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                LOCATION_PERMISSION_REQUEST
            )
        }

        map.moveCamera(CameraUpdateFactory.newLatLngZoom(DEFAULT_LATLNG, DEFAULT_ZOOM))
        applyMapPadding()
        addOverlay()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == LOCATION_PERMISSION_REQUEST &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
            ) {
                @Suppress("MissingPermission")
                map.isMyLocationEnabled = true
            }
        }
    }

    private fun addOverlay() {
        val provider = DebugTileProvider(tileSize = tileSize, showGrid = showGrid)
        tileProvider = provider
        tileOverlay = map.addTileOverlay(
            TileOverlayOptions()
                .tileProvider(provider)
                .transparency(overlayTransparency)
                .fadeIn(false)
        )
    }

    private fun recreateOverlay() {
        tileOverlay?.remove()
        tileOverlay = null
        tileProvider = null
        addOverlay()
    }

    private fun applySettingsChange() {
        if (!::map.isInitialized) return
        if (useClearCache) {
            tileProvider?.tileSize = tileSize
            tileProvider?.showGrid = showGrid
            tileOverlay?.clearTileCache()
        } else {
            recreateOverlay()
        }
    }
}
