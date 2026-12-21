package com.p9983.launcher

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private var allApps: List<AppItem> = emptyList()
    private lateinit var llShortcuts: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        allApps = AppRepository.loadAllApps(this)
        llShortcuts = findViewById(R.id.llShortcuts)

        val rgLayout = findViewById<RadioGroup>(R.id.rgLayout)
        val rbAzerty = findViewById<RadioButton>(R.id.rbAzerty)
        val rbQwerty = findViewById<RadioButton>(R.id.rbQwerty)

        if (PrefsManager.getLayout(this) == PrefsManager.LAYOUT_QWERTY) {
            rbQwerty.isChecked = true
        } else {
            rbAzerty.isChecked = true
        }

        rgLayout.setOnCheckedChangeListener { _, checkedId ->
            val newLayout = if (checkedId == R.id.rbQwerty) {
                PrefsManager.LAYOUT_QWERTY
            } else {
                PrefsManager.LAYOUT_AZERTY
            }
            PrefsManager.setLayout(this, newLayout)
            sendBroadcast(Intent(KeyboardOverlayService.ACTION_RELOAD_LAYOUT).setPackage(packageName))
            Toast.makeText(this, "Clavier passé en $newLayout", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnToggleOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Autorisez d'abord la superposition (étape 1)", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val svc = Intent(this, KeyboardOverlayService::class.java)
            if (KeyboardOverlayService.isRunning) {
                stopService(svc)
                Toast.makeText(this, "Clavier persistant arrêté", Toast.LENGTH_SHORT).show()
            } else {
                startForegroundService(svc)
                Toast.makeText(this, "Clavier persistant activé", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnPermOverlay).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        findViewById<Button>(R.id.btnPermAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnPermUsage).setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        findViewById<Button>(R.id.btnDefaultHome).setOnClickListener {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }

        renderShortcutList()
    }

    private fun renderShortcutList() {
        llShortcuts.removeAllViews()
        val appMap = allApps.associateBy { it.uniqueKey() }

        for (letter in 'A'..'Z') {
            val assignedKey = PrefsManager.getShortcut(this, letter)
            val assignedApp = assignedKey?.let { appMap[it] }
            val assignedLabel = when {
                assignedApp != null -> {
                    val tag = if (assignedApp.isWorkProfile) " [PRO]" else ""
                    "${assignedApp.label}$tag"
                }
                else -> "Non assigné"
            }

            val row = TextView(this).apply {
                text = "Touche $letter  →  $assignedLabel"
                setTextColor(if (assignedApp != null) 0xFFECEFF4.toInt() else 0xFF7D8590.toInt())
                textSize = 14f
                setPadding(24, 24, 24, 24)
                setBackgroundResource(R.drawable.bg_dock_tile)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 10
                }
                setOnClickListener { showAppPickerForLetter(letter) }
            }
            llShortcuts.addView(row)
        }
    }

    private fun showAppPickerForLetter(letter: Char) {
        val labels = mutableListOf("— Aucun raccourci (effacer) —")
        labels.addAll(allApps.map { app ->
            if (app.isWorkProfile) "${app.label} [PRO]" else app.label
        })

        AlertDialog.Builder(this)
            .setTitle("Raccourci pour la touche $letter")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    PrefsManager.setShortcut(this, letter, null)
                } else {
                    val selected = allApps[which - 1]
                    PrefsManager.setShortcut(this, letter, selected.uniqueKey())
                }
                renderShortcutList()
            }
            .show()
    }
}
