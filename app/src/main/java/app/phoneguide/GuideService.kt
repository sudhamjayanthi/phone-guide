package app.phoneguide

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/** Offers read-only guidance for the selected camera or system Settings task. */
class GuideService : AccessibilityService() {
    companion object {
        private const val CAMERA_PACKAGE = "com.android.camera2"
        private const val CAMERA_VERSION = 20_002_000L
        private const val DONE = "com.android.camera2:id/done_button"
        private const val SHUTTER = "com.android.camera2:id/shutter_button"
        private const val RECORDING_TIME = "com.android.camera2:id/recording_time"

        private var instance: GuideService? = null
        private var request: Request? = null
        val connected: Boolean get() = instance != null

        fun prepare(task: String, packageName: String?, language: String) {
            request = when {
                task == "larger_text" && packageName == SettingsGuide.PACKAGE ->
                    Request(task, packageName, language)
                task in setOf("photo", "video") && packageName != null ->
                    Request(task, packageName, language)
                else -> null
            }
            instance?.updateSession()
        }

        fun stop() {
            request = null
            instance?.updateSession()
        }
    }

    private data class Request(val task: String, val packageName: String, val language: String)
    private data class Target(val bounds: Rect, val instruction: Int)

    private val handler = Handler(Looper.getMainLooper())
    private val idlePackage = "app.phoneguide"
    private lateinit var windows: WindowManager
    private var panel: LinearLayout? = null
    private var status: TextView? = null
    private var highlight: View? = null
    private var target: Target? = null
    private var currentInstruction = 0
    private var help = false
    private var speech: Speech? = null
    private var verifiedCamera = false
    private var settingsGuide: SettingsGuide? = null
    private var lastSettingsScreen: Long? = null
    private var settingsInstruction: Int? = null
    private val refresh = Runnable { inspectScreen() }

    override fun onServiceConnected() {
        windows = getSystemService(WINDOW_SERVICE) as WindowManager
        instance = this
        updateSession()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val current = request ?: return
        if (event?.packageName?.toString() != current.packageName) return
        // Run on the next loop so the active root and its layout reflect the event.
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    override fun onInterrupt() { stop() }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (panel != null) {
            removeOverlays()
            handler.post(refresh)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        removeOverlays()
        speech?.close()
        speech = null
        instance = null
        request = null
        super.onDestroy()
    }

    private fun updateSession() {
        handler.removeCallbacks(refresh)
        removeOverlays()
        verifiedCamera = request?.packageName == CAMERA_PACKAGE && isVerifiedCamera()
        settingsGuide = if (request?.task == "larger_text") SettingsGuide(this, fontScale()) else null
        lastSettingsScreen = null
        settingsInstruction = null
        serviceInfo = serviceInfo.apply {
            // Keep Android from delivering other applications' events to the service.
            packageNames = arrayOf(request?.packageName ?: idlePackage)
        }
    }

    private fun inspectScreen() {
        val current = request ?: return
        val root = rootInActiveWindow
        try {
            val settings = settingsGuide
            if (settings != null) {
                inspectSettings(current, settings, root?.takeIf { it.packageName?.toString() == current.packageName })
            } else if (root == null || root.packageName?.toString() != current.packageName) {
                removeOverlays()
            } else {
                if (panel == null) showPanel(current)
                updateTarget(findTarget(current, root))
            }
        } finally {
            root?.recycle()
        }
        // A system dialog or another app may take focus without a matching event.
        handler.removeCallbacks(refresh)
        if (panel != null || lastSettingsScreen != null) handler.postDelayed(refresh, 350)
    }

    private fun inspectSettings(current: Request, guide: SettingsGuide, root: AccessibilityNodeInfo?) {
        val step = root?.let { guide.inspect(it, fontScale()) }
        val now = SystemClock.uptimeMillis()
        if (step == null) {
            removeOverlays()
            val last = lastSettingsScreen ?: return
            if (now - last >= 800) stop()
            return
        }
        lastSettingsScreen = now
        if (panel == null) showPanel(current)
        val bounds = step.bounds?.takeIf(::validBounds)
        settingsInstruction = if (bounds == null) step.fallback else step.instruction
        updateTarget(bounds?.let { Target(it, step.instruction) })
    }

    private fun fontScale(): Float = Settings.System.getFloat(
        contentResolver, Settings.System.FONT_SCALE, resources.configuration.fontScale
    )

    private fun showPanel(current: Request) {
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setBackgroundColor(Color.rgb(25, 33, 48))
            status = TextView(this@GuideService).also {
                it.setTextColor(Color.WHITE)
                it.textSize = 16f
                it.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                addView(it)
            }
            addView(LinearLayout(this@GuideService).apply {
                addView(control(current, R.string.guide_repeat) {
                    readInstruction(current, repeat = true)
                })
                addView(control(current, R.string.guide_help) {
                    help = !help
                    updateInstruction()
                })
                addView(control(current, R.string.guide_stop) { stop() })
            })
        }
        windows.addView(panel, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP })
    }

    private fun control(current: Request, label: Int, onClick: () -> Unit) = Button(this).apply {
        text = localized(current, label)
        isAllCaps = false
        minWidth = 0
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { onClick() }
    }

    @Suppress("DEPRECATION")
    private fun isVerifiedCamera(): Boolean = try {
        val camera = packageManager.getPackageInfo(CAMERA_PACKAGE, 0)
        camera.longVersionCode == CAMERA_VERSION &&
            (camera.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun findTarget(current: Request, root: AccessibilityNodeInfo): Target? {
        if (!verifiedCamera) return null
        controlBounds(root, DONE)?.let { return Target(it, R.string.guide_camera_save) }
        val shutter = controlBounds(root, SHUTTER) ?: return null
        val instruction = when {
            current.task == "photo" -> R.string.guide_photo_tap
            recording(root) -> R.string.guide_video_stop
            else -> R.string.guide_video_tap
        }
        return Target(shutter, instruction)
    }

    private fun recording(root: AccessibilityNodeInfo): Boolean {
        // Camera2 displays this node only during recording. Its text is never read.
        val indicators = root.findAccessibilityNodeInfosByViewId(RECORDING_TIME)
        try {
            return indicators.any { it.isVisibleToUser }
        } finally {
            indicators.forEach { it.recycle() }
        }
    }

    private fun controlBounds(root: AccessibilityNodeInfo, id: String): Rect? {
        val candidates = root.findAccessibilityNodeInfosByViewId(id)
        try {
            val node = candidates.singleOrNull { it.isVisibleToUser && it.isEnabled && it.isClickable }
                ?: return null
            val bounds = Rect().also(node::getBoundsInScreen)
            return bounds.takeIf(::validBounds)
        } finally {
            candidates.forEach { it.recycle() }
        }
    }

    private fun validBounds(bounds: Rect): Boolean {
        val panelBounds = Rect()
        panel?.getGlobalVisibleRect(panelBounds)
        return bounds.width() >= dp(24) && bounds.height() >= dp(24) &&
            !Rect.intersects(bounds, panelBounds)
    }

    private fun updateTarget(newTarget: Target?) {
        if (target == newTarget) {
            updateInstruction()
            return
        }
        target = newTarget
        highlight?.let(windows::removeView)
        highlight = null
        newTarget?.let { showHighlight(it.bounds) }
        updateInstruction()
    }

    private fun updateInstruction() {
        val current = request ?: return
        val instruction = when {
            help && current.task == "larger_text" -> R.string.guide_text_help
            help -> R.string.guide_camera_help
            current.task == "larger_text" -> settingsInstruction ?: return
            else -> target?.instruction ?: if (current.task == "photo") R.string.guide_photo_manual
                else R.string.guide_video_manual
        }
        if (currentInstruction != instruction) {
            currentInstruction = instruction
            status?.text = localized(current, instruction)
            readInstruction(current)
        }
    }

    private fun readInstruction(current: Request, repeat: Boolean = false) {
        val message = status?.text ?: return
        val accessibility = getSystemService(AccessibilityManager::class.java)
        if (accessibility.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()) {
            if (repeat) status?.announceForAccessibility(message)
        } else {
            val speaker = speech ?: Speech(this).also { speech = it }
            speaker.speak(Locale.forLanguageTag(current.language.replace('_', '-')).language, message.toString()) {}
        }
    }

    private fun showHighlight(bounds: Rect) {
        highlight = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 200, 40)
                style = Paint.Style.STROKE
                strokeWidth = dp(4).toFloat()
            }
            override fun onDraw(canvas: Canvas) {
                val inset = paint.strokeWidth
                canvas.drawRoundRect(inset, inset, width - inset, height - inset, dp(14).toFloat(),
                    dp(14).toFloat(), paint)
            }
        }.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        windows.addView(highlight, WindowManager.LayoutParams(
            bounds.width(), bounds.height(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = bounds.left
            y = bounds.top
            if (android.os.Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        })
    }

    private fun removeOverlays() {
        speech?.stopSpeaking()
        highlight?.let(windows::removeView)
        panel?.let(windows::removeView)
        highlight = null
        panel = null
        status = null
        target = null
        currentInstruction = 0
        help = false
    }

    private fun localized(current: Request, text: Int): String {
        val config = Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(current.language.replace('_', '-')))
        }
        return createConfigurationContext(config).getString(text)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
