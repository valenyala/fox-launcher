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
        listedByFox: Boolean = false,
    ) = NavWindows.of(gesturesOn, dotOn, homeInFront, unlocked, systemButtonsByFox, listedByFox)

    @Test
    fun anotherAppGetsTheStripsAndTheVolumeDotAsSwitched() {
        assertEquals(NavWindows(strips = true, dot = null), of(gesturesOn = true))
        assertEquals(NavWindows(strips = false, dot = DotMenu.VOLUME), of(dotOn = true))
        assertEquals(NavWindows(strips = true, dot = DotMenu.VOLUME), of(gesturesOn = true, dotOn = true))
        assertEquals(NavWindows.NONE, of())
    }

    @Test
    fun aListedAppGetsTheNavigationDotAndNoStripsEvenWithTheSwitchesOff() {
        assertEquals(NavWindows(strips = false, dot = DotMenu.NAVIGATION), of(listedByFox = true))
        assertEquals(NavWindows(strips = false, dot = DotMenu.NAVIGATION), of(gesturesOn = true, dotOn = true, listedByFox = true))
    }

    @Test
    fun theHomeGetsOnlyTheVolumeDot() {
        assertEquals(NavWindows(strips = false, dot = DotMenu.VOLUME), of(gesturesOn = true, dotOn = true, homeInFront = true, listedByFox = true))
        assertEquals(NavWindows.NONE, of(gesturesOn = true, homeInFront = true, listedByFox = true))
    }

    @Test
    fun theLockScreenGetsNothing() {
        assertEquals(NavWindows.NONE, of(gesturesOn = true, dotOn = true, unlocked = false, listedByFox = true))
    }

    @Test
    fun systemButtonsAnOlderFoxShowedKeepTheStripsDownButNotTheDot() {
        assertEquals(NavWindows(strips = false, dot = DotMenu.VOLUME), of(gesturesOn = true, dotOn = true, systemButtonsByFox = true))
    }
}
