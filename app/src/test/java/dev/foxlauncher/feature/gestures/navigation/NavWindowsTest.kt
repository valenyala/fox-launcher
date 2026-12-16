package dev.foxlauncher.feature.gestures.navigation

import kotlin.test.assertEquals
import org.junit.Test

class NavWindowsTest {

    private fun of(
        gesturesOn: Boolean = false,
        dotOn: Boolean = false,
        homeInFront: Boolean = false,
        unlocked: Boolean = true,
        systemButtonsByFox: Boolean = false,
        appWithoutStrips: Boolean = false,
    ) = NavWindows.of(gesturesOn, dotOn, homeInFront, unlocked, systemButtonsByFox, appWithoutStrips)

    @Test
    fun anotherAppGetsTheStripsAndTheDotAsSwitched() {
        assertEquals(NavWindows(strips = true, dot = false), of(gesturesOn = true))
        assertEquals(NavWindows(strips = false, dot = true), of(dotOn = true))
        assertEquals(NavWindows(strips = true, dot = true), of(gesturesOn = true, dotOn = true))
        assertEquals(NavWindows.NONE, of())
    }

    @Test
    fun theHomeGetsOnlyTheDot() {
        assertEquals(NavWindows(strips = false, dot = true), of(gesturesOn = true, dotOn = true, homeInFront = true))
        assertEquals(NavWindows.NONE, of(gesturesOn = true, homeInFront = true))
    }

    @Test
    fun theLockScreenGetsNothing() {
        assertEquals(NavWindows.NONE, of(gesturesOn = true, dotOn = true, unlocked = false))
    }

    @Test
    fun anAppListedWithoutEdgeGesturesKeepsTheStripsDownButNotTheDot() {
        assertEquals(NavWindows(strips = false, dot = true), of(gesturesOn = true, dotOn = true, appWithoutStrips = true))
        assertEquals(NavWindows.NONE, of(gesturesOn = true, appWithoutStrips = true))
    }

    @Test
    fun systemButtonsAnOlderFoxShowedKeepTheStripsDownButNotTheDot() {
        assertEquals(NavWindows(strips = false, dot = true), of(gesturesOn = true, dotOn = true, systemButtonsByFox = true))
    }
}
