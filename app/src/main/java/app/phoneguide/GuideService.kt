package app.phoneguide

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class GuideService : AccessibilityService() {
    companion object {
        private var instance: GuideService? = null
        private var request: Request? = null
        val connected: Boolean get() = instance != null

        fun teach(goal: String, language: String) {
            request = Request(goal.trim().take(250), language)
            instance?.updateSession()
        }

        fun stop() {
            request = null
            instance?.updateSession()
        }
    }

    private data class Request(val goal: String, val language: String)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private lateinit var windows: WindowManager
    private var reader: GuideScreenReader? = null
    private var model: LocalGuideModel? = null
    private var speech: Speech? = null
    private var panel: LinearLayout? = null
    private var status: TextView? = null
    private var highlight: View? = null
    private var highlightedBounds: Rect? = null
    private var screen: GuideScreenReader.Screen? = null
    private var decision: GuideDecision? = null
    private var planning: Job? = null
    private var lastSeen = 0L
    private var waitingUntil = 0L
    private val refresh = Runnable { inspect() }

    override fun onServiceConnected() {
        windows = getSystemService(WINDOW_SERVICE) as WindowManager
        instance = this
        updateSession()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName?.toString() in reader?.packages.orEmpty()) {
            if (!handler.hasCallbacks(refresh)) handler.postDelayed(refresh, 120)
        }
    }

    override fun onInterrupt() = stop()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        removeOverlays()
        handler.post(refresh)
    }

    override fun onDestroy() {
        request = null
        instance = null
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        model?.close()
        speech?.close()
        removeOverlays()
        super.onDestroy()
    }

    private fun updateSession() {
        handler.removeCallbacks(refresh)
        planning?.cancel()
        planning = null
        screen = null
        decision = null
        lastSeen = 0L
        removeOverlays()
        reader = request?.let { GuideScreenReader(this, fontScale()) }
        serviceInfo = serviceInfo.apply {
            packageNames = reader?.packages?.takeIf { it.isNotEmpty() }?.toTypedArray() ?: arrayOf(packageName)
        }
        if (reader != null) {
            waitingUntil = SystemClock.uptimeMillis() + 8_000
            handler.postDelayed(refresh, 200)
        }
    }

    private fun inspect() {
        val current = request ?: return
        val latest = snapshot()
        val now = SystemClock.uptimeMillis()
        if (latest != null && screen?.snapshot != latest.snapshot) {
            Log.i("PhoneGuideScreen", "controls=${latest.snapshot.controls.size}; scroll=${latest.snapshot.canScroll}")
        }
        if (latest == null) {
            planning?.cancel()
            planning = null
            screen = null
            decision = null
            removeOverlays()
            if ((lastSeen > 0 && now - lastSeen > 1_200) || (lastSeen == 0L && now > waitingUntil)) {
                stop()
                return
            }
        } else {
            lastSeen = now
            if (panel == null) showPanel(current)
            val previous = screen
            screen = latest
            if (previous?.snapshot != latest.snapshot) plan(current, latest.snapshot)
            else decision?.let { showDecision(current, latest, it) }
        }
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh, 350)
    }

    private fun snapshot(): GuideScreenReader.Screen? {
        val active = reader ?: return null
        val root = rootInActiveWindow ?: return null
        return try {
            if (root.packageName?.toString() in active.packages) active.read(root, fontScale(), ::validBounds) else null
        } finally { root.recycle() }
    }

    private fun plan(current: Request, observed: GuideSnapshot) {
        planning?.cancel()
        decision = null
        setHighlight(null)
        speech?.stopSpeaking()
        showStatus(current, copy(current, R.string.guide_planning), false)
        planning = scope.launch {
            val result = try {
                val planner = model ?: LocalGuideModel(this@GuideService).also { model = it }
                planner.next(current.goal, current.language, observed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("PhoneGuideModel", "inference_error=${error.javaClass.simpleName}")
                null
            }
            val visible = snapshot()
            if (request !== current || visible?.snapshot != observed) return@launch
            if (result == null || result.instruction.isBlank() ||
                (result.controlId != null && observed.controls.none { it.id == result.controlId })) {
                showStatus(current, copy(current, R.string.guide_unavailable))
                return@launch
            }
            decision = result
            showDecision(current, visible, result)
        }
    }

    private fun showDecision(current: Request, latest: GuideScreenReader.Screen, plan: GuideDecision) {
        val index = latest.snapshot.controls.indexOfFirst { it.id == plan.controlId }
        val target = latest.controls.getOrNull(index)?.bounds
        panel?.let { card ->
            val occupied = Rect()
            card.getGlobalVisibleRect(occupied)
            if (target != null && Rect.intersects(target, occupied)) {
                val params = card.layoutParams as WindowManager.LayoutParams
                params.gravity = if (target.centerY() > resources.displayMetrics.heightPixels / 2) Gravity.TOP else Gravity.BOTTOM
                params.y = dp(24)
                windows.updateViewLayout(card, params)
            }
        }
        setHighlight(target)
        showStatus(current, plan.instruction.take(150))
    }

    private fun showPanel(current: Request) {
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(218, 220, 224))
            }
            elevation = dp(8).toFloat()
            status = TextView(this@GuideService).also {
                it.setTextColor(Color.rgb(24, 27, 32))
                it.textSize = 23f
                it.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                addView(it)
            }
            addView(LinearLayout(this@GuideService).apply {
                addView(control(current, R.string.guide_repeat) { speakStatus(current, true) })
                addView(control(current, R.string.guide_stop) { stop() })
            })
        }
        windows.addView(view, WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - dp(24), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
            y = dp(24)
            title = "Phone Guide instructions"
        })
        panel = view
    }

    private fun control(current: Request, label: Int, onClick: () -> Unit) = Button(this).apply {
        text = copy(current, label)
        isAllCaps = false
        minWidth = 0
        minHeight = dp(48)
        textSize = 16f
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { onClick() }
    }

    private fun showStatus(current: Request, text: String, speak: Boolean = true) {
        val view = status ?: return
        if (view.text.toString() == text) return
        view.text = text
        if (speak) speakStatus(current)
    }

    private fun speakStatus(current: Request, repeat: Boolean = false) {
        val message = status?.text ?: return
        val accessibility = getSystemService(AccessibilityManager::class.java)
        if (accessibility.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()) {
            if (repeat) status?.announceForAccessibility(message)
        } else {
            val speaker = speech ?: Speech(this).also { speech = it }
            speaker.speak(Locale.forLanguageTag(current.language.replace('_', '-')).language, message.toString()) {}
        }
    }

    private fun validBounds(bounds: Rect): Boolean {
        val display = resources.displayMetrics
        return bounds.width() >= dp(24) && bounds.height() >= dp(24) &&
            bounds.left >= 0 && bounds.top >= 0 && bounds.right <= display.widthPixels &&
            bounds.bottom <= display.heightPixels
    }

    private fun setHighlight(bounds: Rect?) {
        if (highlightedBounds == bounds) return
        highlight?.let(windows::removeView)
        highlight = null
        highlightedBounds = bounds
        if (bounds == null) return
        val ring = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 200, 40)
                style = Paint.Style.STROKE
                strokeWidth = dp(4).toFloat()
            }

            override fun onDraw(canvas: Canvas) {
                val inset = paint.strokeWidth
                val radius = dp(14).toFloat()
                canvas.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, paint)
            }
        }.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        windows.addView(ring, WindowManager.LayoutParams(
            bounds.width(), bounds.height(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = bounds.left
            y = bounds.top
            title = "Phone Guide highlight"
            if (android.os.Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        })
        highlight = ring
    }

    private fun removeOverlays() {
        speech?.stopSpeaking()
        setHighlight(null)
        panel?.let(windows::removeView)
        panel = null
        status = null
    }

    private fun fontScale(): Float = Settings.System.getFloat(
        contentResolver, Settings.System.FONT_SCALE, resources.configuration.fontScale
    )

    private fun copy(current: Request, text: Int): String {
        val config = Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(current.language.replace('_', '-')))
        }
        return createConfigurationContext(config).getString(text)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
