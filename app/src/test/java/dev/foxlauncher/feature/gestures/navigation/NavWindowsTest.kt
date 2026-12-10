package dev.foxlauncher.feature.gestures.navigation

import kotlin.test.assertEquals
import org.junit.Test

class NavWindowsTest {

    private val strips = NavWindows(strips = true, bar = false)
    private val bar = NavWindows(strips = false, bar = true)

    @Test
    fun anotherAppGetsTheStripsWhenGesturesAreOn() {
        assertEquals(strips, NavWindows.of(gesturesOn = true, homeInFront = false, unlocked = true, systemButtonsByFox = false, barWanted = false))
        assertEquals(NavWindows.NONE, NavWindows.of(gesturesOn = false, homeInFront = false, unlocked = true, systemButtonsByFox = false, barWanted = false))
    }

    @Test
    fun aListedAppGetsTheBarInsteadOfTheStrips() {
        assertEquals(bar, NavWindows.of(gesturesOn = true, homeInFront = false, unlocked = true, systemButtonsByFox = false, barWanted = true))
        assertEquals(bar, NavWindows.of(gesturesOn = false, homeInFront = false, unlocked = true, systemButtonsByFox = false, barWanted = true))
    }

    @Test
    fun theHomeAndTheLockScreenGetNothing() {
        assertEquals(NavWindows.NONE, NavWindows.of(gesturesOn = true, homeInFront = true, unlocked = true, systemButtonsByFox = false, barWanted = true))
        assertEquals(NavWindows.NONE, NavWindows.of(gesturesOn = true, homeInFront = false, unlocked = false, systemButtonsByFox = false, barWanted = true))
    }

    @Test
    fun systemButtonsAnOlderFoxShowedKeepTheStripsDown() {
        assertEquals(NavWindows.NONE, NavWindows.of(gesturesOn = true, homeInFront = false, unlocked = true, systemButtonsByFox = true, barWanted = false))
    }
}
