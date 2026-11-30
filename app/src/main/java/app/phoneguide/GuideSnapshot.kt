package app.phoneguide

internal data class GuideControl(val id: Int, val resourceId: String, val label: String)

internal data class GuideSnapshot(
    val surface: String,
    val controls: List<GuideControl>,
    val canScroll: Boolean,
    val canOpenAppDrawer: Boolean,
    val fontScale: Float,
    val startingFontScale: Float
)

internal data class GuideDecision(val controlId: Int?, val instruction: String)
