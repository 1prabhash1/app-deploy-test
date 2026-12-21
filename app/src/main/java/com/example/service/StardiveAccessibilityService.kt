package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.core.protocol.Action
import com.example.core.protocol.Observation
import com.example.core.protocol.PhoneControl
import com.example.core.protocol.ScreenElement
import com.example.core.protocol.SwipeDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/**
 * Native Android replacement for iOS iCTRL runner.
 * Reads accessibility tree, captures screenshots (API 30+), and dispatches taps, swipes, and text.
 */
class StardiveAccessibilityService : AccessibilityService(), PhoneControl {

    override fun onServiceConnected() {
        super.onServiceConnected()
        _instance.value = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        _instance.value = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (_instance.value === this) _instance.value = null
        super.onDestroy()
    }

    override suspend fun observe(includeImage: Boolean): Observation {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.toDouble()
        val height = metrics.heightPixels.toDouble()
        val elements = mutableListOf<ScreenElement>()
        var keyboardVisible = false
        var activePackage = ""

        val activeWindows = runCatching { windows }.getOrNull().orEmpty()
        for (window in activeWindows) {
            if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                keyboardVisible = true
            }
            val root = window.root ?: continue
            if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION && activePackage.isEmpty()) {
                activePackage = root.packageName?.toString().orEmpty()
            }
            collectElements(root, elements, width, height, window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD)
        }

        if (elements.isEmpty()) {
            rootInActiveWindow?.let { root ->
                activePackage = root.packageName?.toString().orEmpty()
                collectElements(root, elements, width, height, false)
            }
        }

        val jpeg = if (includeImage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            captureScreenshotJpeg()
        } else {
            null
        }

        return Observation(
            jpegBytes = jpeg,
            width = width,
            height = height,
            elements = elements,
            appPackage = activePackage,
            keyboardVisible = keyboardVisible,
            capturedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun perform(action: Action, decidedFrom: Observation) {
        when (action) {
            is Action.Tap -> {
                val el = decidedFrom.element(action.element) ?: error("Element ${action.element} not found")
                dispatchTap(el.centerX.toFloat(), el.centerY.toFloat())
            }
            is Action.TapPoint -> dispatchTap(action.x.toFloat(), action.y.toFloat())
            is Action.Swipe -> dispatchSwipe(action.direction, decidedFrom.width.toFloat(), decidedFrom.height.toFloat())
            Action.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
            Action.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            is Action.Type -> typeIntoFocused(action.text)
            Action.Enter -> performEnter()
            is Action.Open -> openAppByName(action.app)
            is Action.Wait, is Action.Confirm, is Action.Say, is Action.Done -> Unit
        }
    }

    override suspend fun performTaps(taps: List<Action>, decidedFrom: Observation) {
        if (taps.size <= 1) {
            super.performTaps(taps, decidedFrom)
            return
        }
        val builder = GestureDescription.Builder()
        var startOffset = 0L
        for (tap in taps) {
            val (x, y) = decidedFrom.pointOf(tap) ?: continue
            val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
            builder.addStroke(GestureDescription.StrokeDescription(path, startOffset, 50L))
            startOffset += 110L
        }
        dispatchGestureSuspend(builder.build())
    }

    private fun collectElements(
        node: AccessibilityNodeInfo?,
        out: MutableList<ScreenElement>,
        screenW: Double,
        screenH: Double,
        isKeyboardWindow: Boolean,
    ) {
        if (node == null || out.size >= 140) return
        if (!node.isVisibleToUser) return

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val label = sequenceOf(node.text, node.contentDescription, node.hintText)
            .mapNotNull { it?.toString()?.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        val id = node.viewIdResourceName?.substringAfterLast("/")?.orEmpty() ?: ""
        val meaningful = node.isClickable || node.isEditable || node.isCheckable || label.isNotEmpty()

        val inBounds = rect.width() > 4 && rect.height() > 4 &&
            rect.right > 0 && rect.bottom > 0 &&
            rect.left < screenW && rect.top < screenH

        if (meaningful && inBounds && !(rect.width() >= screenW * 0.98 && rect.height() >= screenH * 0.98 && label.isEmpty())) {
            val cls = node.className?.toString().orEmpty()
            val kind = when {
                isKeyboardWindow -> "Key"
                node.isEditable || cls.contains("EditText") -> "TextField"
                node.isCheckable || cls.contains("Switch") || cls.contains("CheckBox") -> "Switch"
                node.isClickable || cls.contains("Button") -> "Button"
                cls.contains("Image") -> "Image"
                cls.contains("TextView") -> "StaticText"
                else -> "Element"
            }
            out += ScreenElement(
                index = out.size + 1,
                kind = kind,
                label = label.take(80),
                identifier = id,
                x = rect.left.toDouble(),
                y = rect.top.toDouble(),
                width = rect.width().toDouble(),
                height = rect.height().toDouble(),
                isClickable = node.isClickable,
                isEditable = node.isEditable,
                isCheckable = node.isCheckable,
                isKey = isKeyboardWindow,
                isFocused = node.isFocused,
                packageName = node.packageName?.toString().orEmpty(),
            )
        }

        for (i in 0 until node.childCount) {
            collectElements(node.getChild(i), out, screenW, screenH, isKeyboardWindow)
        }
    }

    private suspend fun dispatchTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 65L))
            .build()
        dispatchGestureSuspend(gesture)
    }

    private suspend fun dispatchSwipe(direction: SwipeDirection, width: Float, height: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val (sx, sy, ex, ey) = when (direction) {
            SwipeDirection.UP -> floatArrayOf(cx, height * 0.72f, cx, height * 0.28f)
            SwipeDirection.DOWN -> floatArrayOf(cx, height * 0.28f, cx, height * 0.72f)
            SwipeDirection.LEFT -> floatArrayOf(width * 0.80f, cy, width * 0.20f, cy)
            SwipeDirection.RIGHT -> floatArrayOf(width * 0.20f, cy, width * 0.80f, cy)
        }
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
            .build()
        dispatchGestureSuspend(gesture)
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            val ok = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
            if (!ok && cont.isActive) cont.resume(false)
        }

    private fun typeIntoFocused(text: String) {
        val root = rootInActiveWindow ?: return
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditable(root)
            ?: return

        val existing = target.text?.toString().orEmpty()
        val combined = if (existing.isEmpty() || target.textSelectionStart < 0) text else "$existing$text"
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, combined)
        }
        val setOk = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!setOk) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("stardive", text))
            target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }

    private fun performEnter() {
        val root = rootInActiveWindow ?: return
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findFirstEditable(root) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            findFirstEditable(node.getChild(i))?.let { return it }
        }
        return null
    }

    private fun openAppByName(name: String) {
        val target = name.trim().lowercase()
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)

        val best = apps.firstOrNull {
            it.loadLabel(pm).toString().equals(name.trim(), ignoreCase = true)
        } ?: apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(target)
        } ?: error("App \"$name\" not found")

        val launch = pm.getLaunchIntentForPackage(best.activityInfo.packageName)
            ?: error("Cannot launch \"$name\"")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launch)
    }

    private suspend fun captureScreenshotJpeg(): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { cont ->
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(result: ScreenshotResult) {
                            val bytes = runCatching {
                                val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                                    ?: return@runCatching null
                                val soft = hw.copy(Bitmap.Config.ARGB_8888, false)
                                val scale = (720f / maxOf(soft.width, soft.height)).coerceAtMost(1f)
                                val scaled = if (scale < 1f) {
                                    Bitmap.createScaledBitmap(
                                        soft,
                                        (soft.width * scale).toInt().coerceAtLeast(1),
                                        (soft.height * scale).toInt().coerceAtLeast(1),
                                        true,
                                    )
                                } else soft
                                val out = ByteArrayOutputStream()
                                scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
                                if (scaled !== soft) scaled.recycle()
                                soft.recycle()
                                hw.recycle()
                                result.hardwareBuffer.close()
                                out.toByteArray()
                            }.getOrNull()
                            if (cont.isActive) cont.resume(bytes)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                )
            }
        }
    }

    companion object {
        private val _instance = MutableStateFlow<StardiveAccessibilityService?>(null)
        val instance: StateFlow<StardiveAccessibilityService?> = _instance.asStateFlow()
    }
}
