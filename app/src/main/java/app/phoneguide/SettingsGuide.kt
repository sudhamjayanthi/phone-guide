package app.phoneguide

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** The verified Display → Display size and text → Font size path on Android Settings. */
internal class SettingsGuide(context: Context, private val startingScale: Float) {
    companion object {
        const val PACKAGE = "com.android.settings"
        private const val TOOLBAR = "$PACKAGE:id/collapsing_toolbar"
        private const val TITLE = "android:id/title"
        private const val SEEKBAR = "android:id/seekbar"
        private const val SEEKBAR_FRAME = "$PACKAGE:id/seekbar_frame"
        private const val PLUS = "$PACKAGE:id/icon_end_frame"
    }

    data class Step(val instruction: Int, val bounds: Rect? = null, val fallback: Int = instruction)

    private val settingsResources = try {
        context.packageManager.getResourcesForApplication(PACKAGE)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
    private var sawFontControl = false
    private var complete = false

    fun inspect(root: AccessibilityNodeInfo, fontScale: Float): Step? {
        if (root.packageName?.toString() != PACKAGE) return null
        val display = label("display_settings") ?: return null
        val text = label("accessibility_text_reading_options_title") ?: return null
        return when (toolbarTitle(root)) {
            display -> if (complete) Step(R.string.guide_text_complete) else displayStep(root, text)
            text -> fontStep(root, fontScale)
            else -> null
        }
    }

    private fun toolbarTitle(root: AccessibilityNodeInfo): String? =
        root.withId(TOOLBAR) { nodes ->
            nodes.singleOrNull { it.isVisibleToUser }?.contentDescription?.toString()
        }

    private fun displayStep(root: AccessibilityNodeInfo, label: String): Step {
        val bounds = root.withId(TITLE) { nodes ->
            nodes.singleOrNull {
                it.isVisibleToUser && it.className == "android.widget.TextView" && it.text?.toString() == label
            }?.let(::clickableRow)
        }
        return if (bounds == null) Step(R.string.guide_text_scroll)
        else Step(R.string.guide_text_display, bounds, R.string.guide_text_display_manual)
    }

    private fun clickableRow(title: AccessibilityNodeInfo): Rect? {
        val parent = title.parent ?: return null
        try {
            if (parent.isActionable()) return parent.bounds()
            val row = parent.parent ?: return null
            try {
                return row.takeIf { it.isActionable() }?.bounds()
            } finally {
                row.recycle()
            }
        } finally {
            parent.recycle()
        }
    }

    private fun fontStep(root: AccessibilityNodeInfo, fontScale: Float): Step {
        if (sawFontControl && fontScale > startingScale + 0.001f) complete = true
        if (complete) return Step(R.string.guide_text_complete)
        val font = label("title_font_size") ?: return Step(R.string.guide_text_increase_manual)
        val larger = label("font_size_make_larger_desc") ?: return Step(R.string.guide_text_increase_manual)
        return root.withId(SEEKBAR) { nodes ->
            nodes.singleOrNull {
                it.isVisibleToUser && it.className == "android.widget.SeekBar" &&
                    it.contentDescription?.toString() == font
            }?.let { fontControl(it, larger) }
        } ?: Step(R.string.guide_text_increase_manual)
    }

    private fun fontControl(seekbar: AccessibilityNodeInfo, larger: String): Step? {
        val frame = seekbar.parent ?: return null
        try {
            if (frame.viewIdResourceName != SEEKBAR_FRAME) return null
            return frame.withId(PLUS) { nodes ->
                val plus = nodes.singleOrNull { it.isVisibleToUser && it.contentDescription?.toString() == larger }
                    ?: return@withId null
                sawFontControl = true
                val range = seekbar.rangeInfo
                when {
                    plus.isActionable() -> Step(
                        R.string.guide_text_increase, plus.bounds(), R.string.guide_text_increase_manual
                    )
                    !plus.isEnabled && range != null && range.current >= range.max -> Step(R.string.guide_text_limit)
                    else -> null
                }
            }
        } finally {
            frame.recycle()
        }
    }

    private fun label(name: String): String? {
        val resources = settingsResources ?: return null
        val id = resources.getIdentifier(name, "string", PACKAGE)
        return try {
            if (id == 0) null else resources.getString(id)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

    private fun AccessibilityNodeInfo.isActionable() = isVisibleToUser && isEnabled && isClickable
    private fun AccessibilityNodeInfo.bounds() = Rect().also(::getBoundsInScreen)

    private inline fun <T> AccessibilityNodeInfo.withId(id: String, use: (List<AccessibilityNodeInfo>) -> T): T {
        val nodes = findAccessibilityNodeInfosByViewId(id)
        try {
            return use(nodes)
        } finally {
            nodes.forEach { it.recycle() }
        }
    }
}
