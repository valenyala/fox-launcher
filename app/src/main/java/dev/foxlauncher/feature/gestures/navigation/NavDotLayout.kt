package dev.foxlauncher.feature.gestures.navigation

/**
 * What the floating dot opens into, in this order, in every app (task 9.9, ADR-30, ADR-31); the
 * full-screen gestures switch only where Fox can change them (task 9.11, ADR-32).
 */
enum class DotItem { BACK, HOME, RECENTS, VOLUME_DOWN, VOLUME_UP, FULL_SCREEN_GESTURES }

/**
 * Where the dot rests: against the left or right edge, at [yFraction] of the height it may use, so
 * it keeps its place across rotations and screen sizes. Pure, so it is unit tested.
 */
data class NavDotPosition(val right: Boolean, val yFraction: Float) {

    fun encode(): String = "${if (right) "R" else "L"}:$yFraction"

    /** The dot's top in pixels, between [minTop] and [bottomMargin] above the bottom of a [screenHeight] screen. */
    fun top(screenHeight: Int, dotSize: Int, minTop: Int, bottomMargin: Int): Int {
        val range = (screenHeight - bottomMargin - dotSize - minTop).coerceAtLeast(0)
        return minTop + (range * yFraction.coerceIn(0f, 1f)).toInt()
    }

    companion object {
        /** Right edge, a little below the middle: under the right thumb. */
        val DEFAULT = NavDotPosition(right = true, yFraction = 0.6f)

        fun decode(encoded: String?): NavDotPosition? {
            val side = encoded?.substringBefore(':', "") ?: return null
            val fraction = encoded.substringAfter(':', "").toFloatOrNull() ?: return null
            if (side != "L" && side != "R" || fraction !in 0f..1f) return null
            return NavDotPosition(right = side == "R", yFraction = fraction)
        }

        /** A drag let go with the dot's top-left at [left], [top]: the nearer side, the height kept. */
        fun snap(left: Int, top: Int, screenWidth: Int, screenHeight: Int, dotSize: Int, minTop: Int, bottomMargin: Int): NavDotPosition {
            val range = screenHeight - bottomMargin - dotSize - minTop
            val fraction = if (range <= 0) 0f else ((top - minTop).toFloat() / range).coerceIn(0f, 1f)
            return NavDotPosition(right = left + dotSize / 2 > screenWidth / 2, yFraction = fraction)
        }
    }
}

/**
 * The open dot is a row of cells, the dot's own at the edge it rests on and its [DotItem]s in
 * their order beside it, so the row grows away from the edge. Pure, so it is unit tested.
 */
class NavDotCells private constructor(private val items: List<DotItem>) {

    val count: Int = items.size + 1

    /** The dot's own cell. */
    fun dotCell(right: Boolean): Int = if (right) items.size else 0

    /** The item in [cell], or null for the dot's own cell or a cell outside the row. */
    fun itemAt(right: Boolean, cell: Int): DotItem? {
        if (cell !in 0 until count || cell == dotCell(right)) return null
        return items[if (right) cell else cell - 1]
    }

    /**
     * A cell's width in the open row: the dot's [size], narrower only when the row would not fit
     * [available], the screen's width less the margins, as at the largest size on a narrow phone.
     */
    fun width(size: Int, available: Int): Int = minOf(size, available / count).coerceAtLeast(1)

    companion object {
        private val withSwitch = NavDotCells(DotItem.entries)
        private val withoutSwitch = NavDotCells(DotItem.entries - DotItem.FULL_SCREEN_GESTURES)

        /** Back, Home, Recents and volume, then the full-screen gestures switch when Fox can change them. */
        fun of(fullScreenGesturesSwitch: Boolean): NavDotCells = if (fullScreenGesturesSwitch) withSwitch else withoutSwitch
    }
}
