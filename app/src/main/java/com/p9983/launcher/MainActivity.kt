package com.p9983.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var rvApps: RecyclerView
    private lateinit var adapter: AppAdapter
    private lateinit var tvClock: TextView
    private lateinit var tvDate: TextView
    private lateinit var tvSearchQuery: TextView
    private lateinit var btnClearSearch: TextView
    private lateinit var btnProfileFilter: TextView

    private var allApps: List<AppItem> = emptyList()
    private var searchQuery: String = ""
    private var profileFilterMode = 0 // 0 = All, 1 = Personal, 2 = Work

    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClock()
            clockHandler.postDelayed(this, 15000)
        }
    }

    private val homeKeyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != KeyboardOverlayService.ACTION_HOME_KEY_TYPED) return
            val isBs = intent.getBooleanExtra(KeyboardOverlayService.EXTRA_IS_BACKSPACE, false)
            val ch = intent.getStringExtra(KeyboardOverlayService.EXTRA_KEY_CHAR) ?: ""
            if (isBs) {
                if (searchQuery.isNotEmpty()) searchQuery = searchQuery.dropLast(1)
            } else {
                searchQuery += ch
            }
            applyFilters()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rvApps = findViewById(R.id.rvApps)
        tvClock = findViewById(R.id.tvClock)
        tvDate = findViewById(R.id.tvDate)
        tvSearchQuery = findViewById(R.id.tvSearchQuery)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        btnProfileFilter = findViewById(R.id.btnProfileFilter)

        rvApps.layoutManager = GridLayoutManager(this, 4)
        adapter = AppAdapter(emptyList()) { app ->
            AppRepository.launchApp(this, app)
        }
        rvApps.adapter = adapter

        findViewById<View>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        btnClearSearch.setOnClickListener {
            searchQuery = ""
            applyFilters()
        }

        btnProfileFilter.setOnClickListener {
            profileFilterMode = (profileFilterMode + 1) % 3
            btnProfileFilter.text = when (profileFilterMode) {
                1 -> "PERSO"
                2 -> "PRO"
                else -> "TOUTES"
            }
            applyFilters()
        }

        loadApps()
        startOverlayIfPermitted()
    }

    override fun onResume() {
        super.onResume()
        updateClock()
        clockHandler.post(clockRunnable)
        loadApps()

        val filter = IntentFilter(KeyboardOverlayService.ACTION_HOME_KEY_TYPED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(homeKeyReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(homeKeyReceiver, filter)
        }
        startOverlayIfPermitted()
    }

    override fun onPause() {
        super.onPause()
        clockHandler.removeCallbacks(clockRunnable)
        try { unregisterReceiver(homeKeyReceiver) } catch (_: Exception) {}
    }

    private fun startOverlayIfPermitted() {
        if (Settings.canDrawOverlays(this) && !KeyboardOverlayService.isRunning) {
            val svc = Intent(this, KeyboardOverlayService::class.java)
            startForegroundService(svc)
        }
    }

    private fun loadApps() {
        allApps = AppRepository.loadAllApps(this)
        applyFilters()
    }

    private fun applyFilters() {
        if (searchQuery.isEmpty()) {
            tvSearchQuery.text = "Tapez une lettre (Speed Key ou Recherche)..."
            btnClearSearch.visibility = View.GONE
        } else {
            tvSearchQuery.text = "Recherche : $searchQuery"
            btnClearSearch.visibility = View.VISIBLE
        }

        val filtered = allApps.filter { app ->
            val matchProfile = when (profileFilterMode) {
                1 -> !app.isWorkProfile
                2 -> app.isWorkProfile
                else -> true
            }
            val matchQuery = searchQuery.isBlank() ||
                app.label.contains(searchQuery, ignoreCase = true)
            matchProfile && matchQuery
        }
        adapter.update(filtered)
    }

    private fun updateClock() {
        val now = Date()
        tvClock.text = SimpleDateFormat("HH:mm", Locale.FRANCE).format(now)
        tvDate.text = SimpleDateFormat("EEEE d MMMM", Locale.FRANCE)
            .format(now)
            .replaceFirstChar { it.uppercase() } + " • P'9983"
    }
}
