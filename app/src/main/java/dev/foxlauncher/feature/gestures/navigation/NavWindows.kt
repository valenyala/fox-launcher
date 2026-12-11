package dev.foxlauncher.feature.gestures.navigation

/**
 * Which of Fox's windows over other apps are up: the edge strips (task 3.8, ADR-20) and the
 * floating dot (task 9.9, ADR-30), with what the dot opens into, or null when it is down. Pure, so
 * it is unit tested.
 */
data class NavWindows(val strips: Boolean, val dot: DotMenu?) {

    companion object {
        val NONE = NavWindows(strips = false, dot = null)

        /**
         * [gesturesOn]: the user's switch for the edge gestures. [dotOn]: the user's switch for the
         * dot. [homeInFront]: Fox's home is in front, with gestures of its own, so no strips; the
         * volume dot shows there too (user, 2026-12-11).
         * [systemButtonsByFox]: the system's buttons are showing because an older Fox turned them on
         * for a listed app (task 9.7): the user asked for buttons there, not gestures.
         * [listedByFox]: Fox opened a listed app, which gets the dot with Back, Home and Recents,
         * switch or not, and no strips (task 9.8, ADR-29).
         */
        fun of(
            gesturesOn: Boolean,
            dotOn: Boolean,
            homeInFront: Boolean,
            unlocked: Boolean,
            systemButtonsByFox: Boolean,
            listedByFox: Boolean,
        ): NavWindows = when {
            !unlocked -> NONE
            homeInFront -> NavWindows(strips = false, dot = if (dotOn) DotMenu.VOLUME else null)
            listedByFox -> NavWindows(strips = false, dot = DotMenu.NAVIGATION)
            else -> NavWindows(strips = gesturesOn && !systemButtonsByFox, dot = if (dotOn) DotMenu.VOLUME else null)
        }
    }
}
