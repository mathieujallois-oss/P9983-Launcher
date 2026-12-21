package com.p9983.launcher

import android.content.Context

object PrefsManager {
    private const val PREFS_NAME = "p9983_prefs"
    private const val KEY_LAYOUT = "keyboard_layout"
    private const val KEY_SHORTCUT_PREFIX = "shortcut_"

    const val LAYOUT_AZERTY = "AZERTY"
    const val LAYOUT_QWERTY = "QWERTY"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLayout(context: Context): String =
        prefs(context).getString(KEY_LAYOUT, LAYOUT_AZERTY) ?: LAYOUT_AZERTY

    fun setLayout(context: Context, layout: String) {
        prefs(context).edit().putString(KEY_LAYOUT, layout).apply()
    }

    fun getShortcut(context: Context, letter: Char): String? =
        prefs(context).getString(KEY_SHORTCUT_PREFIX + letter.uppercaseChar(), null)

    fun setShortcut(context: Context, letter: Char, uniqueKey: String?) {
        val editor = prefs(context).edit()
        val k = KEY_SHORTCUT_PREFIX + letter.uppercaseChar()
        if (uniqueKey == null) editor.remove(k) else editor.putString(k, uniqueKey)
        editor.apply()
    }
}
