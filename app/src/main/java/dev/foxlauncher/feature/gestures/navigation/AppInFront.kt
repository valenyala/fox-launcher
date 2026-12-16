package dev.foxlauncher.feature.gestures.navigation

/**
 * Which app is in front, from the packages of the windows the accessibility service hears come up
 * while the user lists apps without edge gestures (task 9.12, ADR-33). Pure, so it is unit tested.
 */
object AppInFront {

    /**
     * After a window of [windowPackage] came up: that app when it has a launcher icon ([launchable])
     * or is Fox itself ([self]); otherwise still [current]. SystemUI's shade and volume panel, a
     * keyboard and a permission dialog come up over an app without taking its place, and nothing
     * says when they go.
     */
    fun next(current: String?, windowPackage: String?, launchable: Set<String>, self: String): String? = when {
        windowPackage == null -> current
        windowPackage == self || windowPackage in launchable -> windowPackage
        else -> current
    }
}
