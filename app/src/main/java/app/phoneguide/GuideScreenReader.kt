package app.phoneguide

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.provider.MediaStore
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo

/** Exposes only visible controls with verified public labels from supported system surfaces. */
internal class GuideScreenReader(private val context: Context, private val startingFontScale: Float) {
    private val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    private val settingsIntent = Intent(Settings.ACTION_SETTINGS)
    private val cameraIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    private val launcher = resolve(homeIntent)
    private val settings = resolve(settingsIntent)
    private val camera = resolve(cameraIntent)
    val packages = listOfNotNull(launcher, settings, camera).distinct()

    data class Control(val resourceId: String, val label: String, val bounds: Rect)
    data class Screen(val snapshot: GuideSnapshot, val controls: List<Control>)

    fun read(root: AccessibilityNodeInfo, fontScale: Float, canHighlight: (Rect) -> Boolean): Screen? {
        val pkg = root.packageName?.toString() ?: return null
        if (pkg !in packages) return null
        val controls = mutableListOf<Control>()
        var scrolling = false
        var allApps = false
        var title: String? = null
        var remaining = 550

        fun visit(node: AccessibilityNodeInfo, actionableParent: Rect? = null, depth: Int = 0) {
            if (--remaining < 0 || depth > 26 || !node.isVisibleToUser || node.isPassword) return
            val id = node.viewIdResourceName.orEmpty()
            val kind = node.className?.toString().orEmpty().substringAfterLast('.')
            val nodeBounds = Rect().also(node::getBoundsInScreen)
            val clickable = node.isEnabled && node.isClickable
            val nextParent = if (clickable) nodeBounds else actionableParent
            if (node.isScrollable) scrolling = true
            if (pkg == launcher && listOf("apps_view", "apps_list_view", "apps_list", "apps_grid", "apps_grid_view")
                    .any { id.endsWith("/$it") }) allApps = true

            if (node.isEditable) {
                if (node.isEnabled && canHighlight(nodeBounds)) controls.add(Control(id, "Search", nodeBounds))
                return
            }
            if (id.substringAfterLast('/') in setOf("summary", "message", "subtitle", "preview_label", "search_src_text", "account_name", "account_email", "user_name")) return

            if (kind in setOf("TextView", "Button", "ImageButton", "ImageView", "Switch", "SeekBar") ||
                node.isClickable || node.isHeading || id.endsWith("/collapsing_toolbar")) {
                val label = sequenceOf(node.contentDescription, node.text).filterNotNull()
                    .map(CharSequence::toString).map { it.trim() }.firstOrNull { it.length in 1..80 && '\n' !in it && '@' !in it }
                if (label != null) {
                    if (title == null && (node.isHeading || id.endsWith("/collapsing_toolbar"))) title = label
                    if (nextParent != null && (clickable || kind == "TextView")) {
                        val contextLabel = if (clickable && pkg == settings) neighboringSlider(node) else null
                        val description = contextLabel?.let { "$it: $label" } ?: label
                        controls.add(Control(id, description, nextParent))
                    }
                }
            }
            for (index in 0 until node.childCount) {
                if (remaining < 0) break
                val child = node.getChild(index) ?: continue
                try { visit(child, nextParent, depth + 1) } finally { child.recycle() }
            }
        }
        visit(root)
        val name = when (pkg) {
            launcher -> if (allApps) "Android Launcher, All apps drawer" else "Android Launcher, Home screen"
            settings -> title?.let { "Android Settings, $it" } ?: "Android Settings"
            else -> title?.let { "Android Camera, $it" } ?: "Android Camera"
        }
        val deduplicated = controls.distinctBy { it.label to it.bounds }
        val unique = deduplicated.groupBy { it.label }.values.mapNotNull { it.singleOrNull() }
            .filter { canHighlight(it.bounds) }.sortedWith(compareBy({ it.resourceId }, { it.label })).take(60)
        val snapshot = GuideSnapshot(
            name, unique.mapIndexed { index, it -> GuideControl(index + 1, it.resourceId, it.label) },
            scrolling, pkg == launcher && !allApps, fontScale, startingFontScale
        )
        return Screen(snapshot, unique)
    }

    private fun neighboringSlider(node: AccessibilityNodeInfo): String? {
        val parent = node.parent ?: return null
        try {
            if (parent.childCount > 8) return null
            for (index in 0 until parent.childCount) {
                val child = parent.getChild(index) ?: continue
                try {
                    if (child.className?.toString()?.endsWith("SeekBar") == true) {
                        child.contentDescription?.toString()?.takeIf { it.length in 1..64 }?.let { return it }
                    }
                } finally { child.recycle() }
            }
            return null
        } finally { parent.recycle() }
    }

    private fun resolve(intent: Intent): String? =
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.takeIf { it.packageName != "android" }?.packageName

}
