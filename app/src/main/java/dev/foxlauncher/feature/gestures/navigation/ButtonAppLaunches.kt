package dev.foxlauncher.feature.gestures.navigation

import dev.foxlauncher.core.common.ApplicationScope
import dev.foxlauncher.core.data.settings.FoxSettings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Finishes what the apps opened with the navigation buttons left (task 9.7, ADR-24): an older Fox
 * showed the system's buttons to open such an app and hid them again back home. Fox no longer
 * keeps that list: the floating dot has Back, Home and Recents in every app (ADR-31).
 */
@Singleton
class ButtonAppLaunches @Inject constructor(
    private val settings: FoxSettings,
    private val navigationButtons: NavigationButtons,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    /** One change at a time, so a quick return home cannot overtake the change before it. */
    private val mutex = Mutex()

    /**
     * From the home's `onStart`: the system's buttons hide again if an older Fox showed them for an
     * app (task 9.7); it tries again next time if it cannot now.
     */
    fun onHomeShown() {
        scope.launch {
            mutex.withLock {
                if (!settings.buttonsShownByFox.first()) return@withLock
                val hide = ButtonApps.hideOnHome(shownByFox = true, hiddenNow = navigationButtons.isHidden())
                if (!hide || navigationButtons.setHidden(true)) settings.setButtonsShownByFox(false)
            }
        }
    }

    /** The user set the buttons themselves with the switch: home leaves them as they are. */
    fun forget() {
        scope.launch {
            mutex.withLock { settings.setButtonsShownByFox(false) }
        }
    }
}
