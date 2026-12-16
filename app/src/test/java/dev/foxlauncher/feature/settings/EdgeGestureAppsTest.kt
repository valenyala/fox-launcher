package dev.foxlauncher.feature.settings

import dev.foxlauncher.core.model.AppEntry
import kotlin.test.assertEquals
import org.junit.Test

class EdgeGestureAppsTest {

    private fun app(pkg: String, activity: String = "Main", work: Boolean = false) = AppEntry(
        component = "$pkg/.$activity",
        userSerial = if (work) 10 else 0,
        label = pkg,
        packageName = pkg,
        isWorkProfile = work,
        isSuspended = false,
        isAvailable = true,
        versionCode = 1,
    )

    @Test
    fun aPackageIsOneRowThePersonalOneFirst() {
        val personal = app("com.chat")
        val apps = listOf(app("com.chat", work = true), personal, app("com.game"), app("com.game", activity = "Editor"))
        val entries = EdgeGestureApps.entries(apps)
        assertEquals(listOf("com.chat", "com.game"), entries.map { it.packageName })
        assertEquals(personal, entries.first())
    }

    @Test
    fun anAppOnlyInTheWorkProfileStillHasItsRow() {
        val work = app("com.mail", work = true)
        assertEquals(listOf(work), EdgeGestureApps.entries(listOf(work)))
    }

    @Test
    fun theCountLeavesOutUninstalledApps() {
        val apps = listOf(app("com.game"), app("com.game", activity = "Editor"), app("com.chat"))
        assertEquals(1, EdgeGestureApps.count(apps, setOf("com.game", "com.gone")))
        assertEquals(0, EdgeGestureApps.count(apps, emptySet()))
    }
}
