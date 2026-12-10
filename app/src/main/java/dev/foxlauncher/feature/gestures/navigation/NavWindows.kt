package dev.foxlauncher.feature.gestures.navigation

/**
 * Which of Fox's windows over other apps are up: the edge strips (task 3.8, ADR-20) or the button
 * bar Fox draws over an app the user listed with buttons (task 9.8, ADR-29), never both. Pure, so
 * it is unit tested.
 */
data class NavWindows(val strips: Boolean, val bar: Boolean) {

    companion object {
        val NONE = NavWindows(strips = false, bar = false)

        /**
         * [gesturesOn]: the user's switch for the edge gestures. [homeInFront]: Fox's home is in
         * front, with gestures of its own. [systemButtonsByFox]: the system's buttons are showing
         * because an older Fox turned them on for a listed app (task 9.7): the user asked for
         * buttons there, not gestures. [barWanted]: Fox opened a listed app and owes it the bar.
         */
        fun of(gesturesOn: Boolean, homeInFront: Boolean, unlocked: Boolean, systemButtonsByFox: Boolean, barWanted: Boolean): NavWindows {
            if (homeInFront || !unlocked) return NONE
            if (barWanted) return NavWindows(strips = false, bar = true)
            return NavWindows(strips = gesturesOn && !systemButtonsByFox, bar = false)
        }
    }
}
