package dev.foxlauncher.feature.gestures.navigation

/**
 * Which of Fox's windows over other apps are up: the edge strips (task 3.8, ADR-20) and the
 * floating dot with Back, Home, Recents and volume (task 9.9, ADR-30, ADR-31). Pure, so it is unit
 * tested.
 */
data class NavWindows(val strips: Boolean, val dot: Boolean) {

    companion object {
        val NONE = NavWindows(strips = false, dot = false)

        /**
         * [gesturesOn]: the user's switch for the edge gestures. [dotOn]: the user's switch for the
         * dot. [homeInFront]: Fox's home is in front, with gestures of its own, so no strips; the
         * dot shows there too (user, 2026-12-11).
         * [systemButtonsByFox]: the system's buttons are showing because an older Fox turned them on
         * for a listed app (task 9.7): the user asked for buttons there, not gestures.
         * [appWithoutStrips]: the app in front is one the user listed without edge gestures (task
         * 9.12, ADR-33); the dot stays.
         */
        fun of(
            gesturesOn: Boolean,
            dotOn: Boolean,
            homeInFront: Boolean,
            unlocked: Boolean,
            systemButtonsByFox: Boolean,
            appWithoutStrips: Boolean = false,
        ): NavWindows = when {
            !unlocked -> NONE
            homeInFront -> NavWindows(strips = false, dot = dotOn)
            else -> NavWindows(strips = gesturesOn && !systemButtonsByFox && !appWithoutStrips, dot = dotOn)
        }
    }
}
