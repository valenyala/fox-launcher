package dev.foxlauncher.feature.gestures.navigation

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class AppInFrontTest {

    private val launchable = setOf("com.android.chrome", "com.example.game")
    private val self = "dev.foxlauncher"

    @Test
    fun anAppWithALauncherIconTakesThePlace() {
        assertEquals("com.example.game", AppInFront.next(null, "com.example.game", launchable, self))
        assertEquals("com.android.chrome", AppInFront.next("com.example.game", "com.android.chrome", launchable, self))
    }

    @Test
    fun aWindowOverTheAppKeepsTheApp() {
        // The shade, a keyboard, a permission dialog.
        for (over in listOf("com.android.systemui", "com.google.android.inputmethod.latin", "com.android.permissioncontroller")) {
            assertEquals("com.example.game", AppInFront.next("com.example.game", over, launchable, self), over)
        }
        assertNull(AppInFront.next(null, "com.android.systemui", launchable, self))
    }

    @Test
    fun foxItselfTakesThePlaceWithoutALauncherIcon() {
        assertEquals(self, AppInFront.next("com.example.game", self, launchable, self))
    }

    @Test
    fun anEventWithoutAPackageChangesNothing() {
        assertEquals("com.example.game", AppInFront.next("com.example.game", null, launchable, self))
    }
}
