package dev.foxlauncher.feature.gestures.navigation

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class ButtonAppsTest {

    @Test
    fun homeHidesThemOnlyWhenFoxShowedThem() {
        assertTrue(ButtonApps.hideOnHome(shownByFox = true, hiddenNow = false))
        assertTrue(ButtonApps.hideOnHome(shownByFox = true, hiddenNow = null))
        assertFalse(ButtonApps.hideOnHome(shownByFox = true, hiddenNow = true))
        assertFalse(ButtonApps.hideOnHome(shownByFox = false, hiddenNow = false))
    }
}
