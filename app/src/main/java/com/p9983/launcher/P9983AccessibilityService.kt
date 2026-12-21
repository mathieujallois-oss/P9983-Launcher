package com.p9983.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class P9983AccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: P9983AccessibilityService? = null
            private set

        @Volatile
        var currentForegroundPackage: String? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank() && pkg != "com.android.systemui") {
                currentForegroundPackage = pkg
                sendBroadcast(Intent(KeyboardOverlayService.ACTION_REFRESH_DOCK).setPackage(packageName))
            }
        }
    }

    override fun onInterrupt() {}

    fun isHomeScreenActive(): Boolean = currentForegroundPackage == packageName

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused

        val root = rootInActiveWindow ?: return null
        return findEditableRecursive(root)
    }

    private fun findEditableRecursive(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableRecursive(child)
            if (found != null) return found
        }
        return null
    }

    fun commitText(textToInsert: String): Boolean {
        val node = findFocusedEditableNode() ?: return false
        val currentText = if (node.text != null && node.text.toString() != node.hintText?.toString()) {
            node.text.toString()
        } else {
            ""
        }
        val selStart = node.textSelectionStart.coerceIn(0, currentText.length)
        val selEnd = node.textSelectionEnd.coerceIn(selStart, currentText.length)
        val newText = if (node.textSelectionStart >= 0) {
            currentText.substring(0, selStart) + textToInsert + currentText.substring(selEnd)
        } else {
            currentText + textToInsert
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (ok && node.textSelectionStart >= 0) {
            val newCursor = (selStart + textToInsert.length).coerceIn(0, newText.length)
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
        }
        return ok
    }

    fun performBackspace(): Boolean {
        val node = findFocusedEditableNode() ?: return false
        val currentText = node.text?.toString() ?: return false
        if (currentText.isEmpty()) return true

        val selStart = node.textSelectionStart.coerceIn(0, currentText.length)
        val selEnd = node.textSelectionEnd.coerceIn(selStart, currentText.length)

        val (newText, newCursor) = when {
            node.textSelectionStart < 0 -> {
                currentText.dropLast(1) to (currentText.length - 1).coerceAtLeast(0)
            }
            selStart != selEnd -> {
                (currentText.substring(0, selStart) + currentText.substring(selEnd)) to selStart
            }
            selStart > 0 -> {
                (currentText.substring(0, selStart - 1) + currentText.substring(selEnd)) to (selStart - 1)
            }
            else -> return true
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
        }
        return ok
    }

    fun performEnter(): Boolean {
        val node = findFocusedEditableNode() ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val done = node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            if (done) return true
        }
        return commitText("\n")
    }
}
