package dev.foxlauncher.feature.gestures.navigation

/** What the floating dot opens into (task 9.9, ADR-30). */
enum class DotMenu(val items: List<DotItem>) {
    /** An app the user listed with buttons, opened from Fox. */
    NAVIGATION(listOf(DotItem.BACK, DotItem.HOME, DotItem.RECENTS)),

    /** Every other app. */
    VOLUME(listOf(DotItem.VOLUME_DOWN, DotItem.VOLUME_UP)),
}

enum class DotItem { BACK, HOME, RECENTS, VOLUME_DOWN, VOLUME_UP }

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
 * The open dot is a row of cells, the dot's own at the edge it rests on and [menu]'s items in
 * their order beside it, so the row grows away from the edge. Pure, so it is unit tested.
 */
object NavDotCells {

    fun count(menu: DotMenu): Int = menu.items.size + 1

    /** The dot's own cell. */
    fun dotCell(menu: DotMenu, right: Boolean): Int = if (right) menu.items.size else 0

    /** The item in [cell], or null for the dot's own cell or a cell outside the row. */
    fun itemAt(menu: DotMenu, right: Boolean, cell: Int): DotItem? {
        if (cell !in 0 until count(menu) || cell == dotCell(menu, right)) return null
        return menu.items[if (right) cell else cell - 1]
    }
}
