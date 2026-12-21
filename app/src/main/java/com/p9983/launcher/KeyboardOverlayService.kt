package com.p9983.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat

class KeyboardOverlayService : Service() {

    companion object {
        const val ACTION_REFRESH_DOCK = "com.p9983.launcher.REFRESH_DOCK"
        const val ACTION_RELOAD_LAYOUT = "com.p9983.launcher.RELOAD_LAYOUT"
        const val ACTION_HOME_KEY_TYPED = "com.p9983.launcher.HOME_KEY_TYPED"
        const val EXTRA_KEY_CHAR = "extra_key_char"
        const val EXTRA_IS_BACKSPACE = "extra_is_backspace"

        private const val CHANNEL_ID = "p9983_overlay_channel"
        private const val NOTIF_ID = 9983

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private data class KeySpec(
        val main: String,
        val alt: String = "",
        val weight: Float = 1f,
        val code: String = main
    )

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var isShift = false
    private var isAlt = false
    private var isCollapsed = false
    private var cachedApps: List<AppItem> = emptyList()
    private val handler = Handler(Looper.getMainLooper())

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_REFRESH_DOCK -> refreshRecentDock()
                ACTION_RELOAD_LAYOUT -> buildKeyboardRows()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()

        val filter = IntentFilter().apply {
            addAction(ACTION_REFRESH_DOCK)
            addAction(ACTION_RELOAD_LAYOUT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }

        if (Settings.canDrawOverlays(this)) {
            setupOverlay()
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (overlayView == null && Settings.canDrawOverlays(this)) {
            setupOverlay()
        } else {
            buildKeyboardRows()
            refreshRecentDock()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        overlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        overlayView = null
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Clavier persistant P'9983",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)

        val settingsIntent = PendingIntent.getActivity(
            this, 0, Intent(this, SettingsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("P'9983 Clavier actif")
            .setContentText("Touchez pour ouvrir les réglages AZERTY/QWERTY & raccourcis")
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentIntent(settingsIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun setupOverlay() {
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_keyboard, null)
        overlayView = view

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
        }

        windowManager.addView(view, params)

        view.findViewById<TextView>(R.id.btnDockHome).setOnClickListener {
            vibrateKey()
            val home = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(home)
        }

        val btnCollapse = view.findViewById<TextView>(R.id.btnToggleCollapse)
        val kbBody = view.findViewById<View>(R.id.keyboardBody)
        btnCollapse.setOnClickListener {
            vibrateKey()
            isCollapsed = !isCollapsed
            kbBody.visibility = if (isCollapsed) View.GONE else View.VISIBLE
            btnCollapse.text = if (isCollapsed) "▴" else "▾"
        }

        cachedApps = AppRepository.loadAllApps(this)
        buildKeyboardRows()
        refreshRecentDock()
    }

    private fun refreshRecentDock() {
        val view = overlayView ?: return
        val container = view.findViewById<LinearLayout>(R.id.llRecentApps) ?: return
        if (cachedApps.isEmpty()) {
            cachedApps = AppRepository.loadAllApps(this)
        }
        val recents = AppRepository.getRecentApps(this, cachedApps, 8)
        container.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (app in recents) {
            val tile = inflater.inflate(R.layout.item_dock_tile, container, false)
            tile.findViewById<ImageView>(R.id.ivDockIcon).setImageDrawable(app.icon)
            tile.findViewById<TextView>(R.id.tvDockLabel).text = app.label
            tile.setOnClickListener {
                vibrateKey()
                AppRepository.launchApp(this, app)
            }
            container.addView(tile)
        }
    }

    private fun getRowsForCurrentLayout(): List<List<KeySpec>> {
        val isAzerty = PrefsManager.getLayout(this) == PrefsManager.LAYOUT_AZERTY
        return if (isAzerty) {
            listOf(
                listOf(
                    KeySpec("A", "#"), KeySpec("Z", "1"), KeySpec("E", "2"), KeySpec("R", "3"),
                    KeySpec("T", "("), KeySpec("Y", ")"), KeySpec("U", "_"), KeySpec("I", "-"),
                    KeySpec("O", "+"), KeySpec("P", "@")
                ),
                listOf(
                    KeySpec("Q", "*"), KeySpec("S", "4"), KeySpec("D", "5"), KeySpec("F", "6"),
                    KeySpec("G", "/"), KeySpec("H", ":"), KeySpec("J", ";"), KeySpec("K", "'"),
                    KeySpec("L", "\""), KeySpec("M", "€")
                ),
                listOf(
                    KeySpec("alt", "", 1.15f, "ALT"),
                    KeySpec("W", "7"), KeySpec("X", "8"), KeySpec("C", "9"), KeySpec("V", "?"),
                    KeySpec("B", "!"), KeySpec("N", ","), KeySpec(".", "."),
                    KeySpec("⌫", "", 1.25f, "DEL")
                ),
                listOf(
                    KeySpec("⇧", "", 1.4f, "SHIFT"),
                    KeySpec("0", "0", 1.0f, "0"),
                    KeySpec("␣", "", 3.4f, "SPACE"),
                    KeySpec("sym", "", 1.3f, "SYM"),
                    KeySpec("↵", "", 1.4f, "ENTER")
                )
            )
        } else {
            // Authentic P'9983 QWERTY layout
            listOf(
                listOf(
                    KeySpec("Q", "#"), KeySpec("W", "1"), KeySpec("E", "2"), KeySpec("R", "3"),
                    KeySpec("T", "("), KeySpec("Y", ")"), KeySpec("U", "_"), KeySpec("I", "-"),
                    KeySpec("O", "+"), KeySpec("P", "@")
                ),
                listOf(
                    KeySpec("A", "*"), KeySpec("S", "4"), KeySpec("D", "5"), KeySpec("F", "6"),
                    KeySpec("G", "/"), KeySpec("H", ":"), KeySpec("J", ";"), KeySpec("K", "'"),
                    KeySpec("L", "\""), KeySpec("⌫", "", 1.1f, "DEL")
                ),
                listOf(
                    KeySpec("alt", "", 1.15f, "ALT"),
                    KeySpec("Z", "7"), KeySpec("X", "8"), KeySpec("C", "9"), KeySpec("V", "?"),
                    KeySpec("B", "!"), KeySpec("N", ","), KeySpec("M", "."), KeySpec("$", "€"),
                    KeySpec("↵", "", 1.25f, "ENTER")
                ),
                listOf(
                    KeySpec("⇧", "", 1.4f, "SHIFT"),
                    KeySpec("0", "0", 1.1f, "0"),
                    KeySpec("␣", "", 3.5f, "SPACE"),
                    KeySpec("sym", "", 1.3f, "SYM"),
                    KeySpec("⇧", "", 1.3f, "SHIFT")
                )
            )
        }
    }

    private fun buildKeyboardRows() {
        val view = overlayView ?: return
        val rowViews = listOf(
            view.findViewById<LinearLayout>(R.id.row1),
            view.findViewById<LinearLayout>(R.id.row2),
            view.findViewById<LinearLayout>(R.id.row3),
            view.findViewById<LinearLayout>(R.id.row4)
        )
        val rows = getRowsForCurrentLayout()
        val marginPx = dp(1.5f)

        for (i in rows.indices) {
            val rowLayout = rowViews[i]
            rowLayout.removeAllViews()
            for (spec in rows[i]) {
                val keyContainer = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        spec.weight
                    ).apply {
                        setMargins(marginPx, marginPx, marginPx, marginPx)
                    }
                    setBackgroundResource(
                        if ((spec.code == "SHIFT" && isShift) || (spec.code == "ALT" && isAlt))
                            R.drawable.bg_p9983_key_active
                        else
                            R.drawable.bg_p9983_key
                    )
                    isClickable = true
                    isFocusable = false
                }

                // Secondary alt character (top-left, subtle P'9983 silver-gray)
                if (spec.alt.isNotEmpty()) {
                    val tvAlt = TextView(this).apply {
                        text = spec.alt
                        setTextColor(if (isAlt) 0xFFFFFFFF.toInt() else 0xFF7B8390.toInt())
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP or Gravity.START
                        ).apply {
                            setMargins(dp(4f), dp(2f), 0, 0)
                        }
                    }
                    keyContainer.addView(tvAlt)
                }

                // Primary character (center-right / center, crisp P'9983 geometric white)
                val displayMain = when {
                    spec.code in listOf("ALT", "SHIFT", "DEL", "ENTER", "SPACE", "SYM") -> spec.main
                    isShift -> spec.main.uppercase()
                    else -> spec.main.uppercase() // P'9983 keycaps always show uppercase geometric legends
                }

                val tvMain = TextView(this).apply {
                    text = displayMain
                    setTextColor(if (isAlt && spec.alt.isNotEmpty()) 0xFF6B7280.toInt() else 0xFFECEFF4.toInt())
                    setTextSize(
                        TypedValue.COMPLEX_UNIT_SP,
                        if (spec.main.length > 1) 11f else 15f
                    )
                    typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        if (spec.alt.isNotEmpty()) Gravity.CENTER or Gravity.END else Gravity.CENTER
                    ).apply {
                        if (spec.alt.isNotEmpty()) setMargins(0, dp(3f), dp(5f), 0)
                    }
                }
                keyContainer.addView(tvMain)

                keyContainer.setOnClickListener { handleKeyClick(spec) }
                keyContainer.setOnLongClickListener { handleKeyLongClick(spec) }

                rowLayout.addView(keyContainer)
            }
        }
    }

    private fun handleKeyClick(spec: KeySpec) {
        vibrateKey()
        when (spec.code) {
            "SHIFT" -> {
                isShift = !isShift
                buildKeyboardRows()
                return
            }
            "ALT", "SYM" -> {
                isAlt = !isAlt
                buildKeyboardRows()
                return
            }
            "DEL" -> {
                val acc = P9983AccessibilityService.instance
                if (acc != null && !acc.isHomeScreenActive()) {
                    acc.performBackspace()
                } else {
                    sendHomeKeyEvent("", true)
                }
                return
            }
            "ENTER" -> {
                P9983AccessibilityService.instance?.performEnter()
                return
            }
            "SPACE" -> {
                sendChar(" ")
                return
            }
        }

        // Letter or symbol
        val isSingleLetter = spec.main.length == 1 && spec.main[0].isLetter()
        val acc = P9983AccessibilityService.instance

        // On home screen: trigger BlackBerry Speed Key if assigned (when not in Alt mode)
        if (isSingleLetter && !isAlt && (acc == null || acc.isHomeScreenActive())) {
            val shortcut = PrefsManager.getShortcut(this, spec.main[0])
            if (shortcut != null && AppRepository.launchByUniqueKey(this, shortcut)) {
                return
            }
            sendHomeKeyEvent(spec.main.lowercase(), false)
            return
        }

        val outChar = when {
            isAlt && spec.alt.isNotEmpty() -> spec.alt
            isShift -> spec.main.uppercase()
            else -> spec.main.lowercase()
        }
        sendChar(outChar)

        if (isShift) {
            isShift = false
            buildKeyboardRows()
        }
    }

    private fun handleKeyLongClick(spec: KeySpec): Boolean {
        vibrateKey()
        if (spec.main.length == 1 && spec.main[0].isLetter()) {
            val shortcut = PrefsManager.getShortcut(this, spec.main[0])
            if (shortcut != null) {
                val launched = AppRepository.launchByUniqueKey(this, shortcut)
                if (launched) return true
            }
            Toast.makeText(
                this,
                "Aucun raccourci sur '${spec.main.uppercase()}' (Paramètres → Speed Keys)",
                Toast.LENGTH_SHORT
            ).show()
            return true
        }
        return false
    }

    private fun sendChar(ch: String) {
        val acc = P9983AccessibilityService.instance
        if (acc == null) {
            Toast.makeText(
                this,
                "Activez le service d'Accessibilité P'9983 pour écrire",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (acc.isHomeScreenActive()) {
            sendHomeKeyEvent(ch, false)
        } else {
            acc.commitText(ch)
        }
    }

    private fun sendHomeKeyEvent(ch: String, isBackspace: Boolean) {
        val intent = Intent(ACTION_HOME_KEY_TYPED).apply {
            setPackage(packageName)
            putExtra(EXTRA_KEY_CHAR, ch)
            putExtra(EXTRA_IS_BACKSPACE, isBackspace)
        }
        sendBroadcast(intent)
    }

    @Suppress("DEPRECATION")
    private fun vibrateKey() {
        try {
            val vib = getSystemService(VIBRATOR_SERVICE) as? Vibrator ?: return
            vib.vibrate(VibrationEffect.createOneShot(14, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()
}
