package dev.foxlauncher.feature.gestures.navigation

import dev.foxlauncher.core.common.ApplicationScope
import dev.foxlauncher.core.data.settings.FoxSettings
import dev.foxlauncher.feature.gestures.system.FoxAccessibilityService
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Opens the apps the user listed with the navigation buttons while they are hidden elsewhere (task
 * 9.7, user request, ADR-24): Fox puts its own button bar over the app (task 9.8, ADR-29), drawn
 * by its accessibility service, and takes it down when its home shows. The system's navigation is
 * never switched for an app any more: that delayed the launch and relaunched apps. Only Fox's own
 * launches count (home, dock, folders, drawer, gestures); an app opened from a notification or
 * Recents gets no bar. Without the accessibility service every app opens as usual, with gestures.
 */
@Singleton
class ButtonAppLaunches @Inject constructor(
    private val settings: FoxSettings,
    private val navigationButtons: NavigationButtons,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val apps: StateFlow<Set<String>> = settings.buttonApps.stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** One change at a time, so a quick return home cannot overtake the change before it. */
    private val mutex = Mutex()

    /**
     * Runs [open] for [packageName]'s app or shortcut, at once. For a listed app, while the system's
     * buttons are hidden and the service is bound, it records first that the bar is owed: the
     * service puts it up as the home leaves. The record is written off the main thread, and the
     * app opened after it, which works from any thread.
     */
    fun open(packageName: String, userSerial: Long, open: () -> Unit) {
        if (!FoxAccessibilityService.connected.value || !ButtonApps.isListed(apps.value, packageName, userSerial)) {
            open()
            return
        }
        scope.launch {
            mutex.withLock {
                if (ButtonApps.showBeforeOpening(listed = true, hiddenNow = navigationButtons.isHidden())) settings.setButtonBarByFox(true)
            }
            open()
        }
    }

    /**
     * From the home's `onStart`: the bar comes down. The system's buttons hide again if an older Fox
     * showed them for an app (task 9.7); it tries again next time if it cannot now.
     */
    fun onHomeShown() {
        scope.launch {
            mutex.withLock {
                if (settings.buttonBarByFox.first()) settings.setButtonBarByFox(false)
                if (!settings.buttonsShownByFox.first()) return@withLock
                val hide = ButtonApps.hideOnHome(shownByFox = true, hiddenNow = navigationButtons.isHidden())
                if (!hide || navigationButtons.setHidden(true)) settings.setButtonsShownByFox(false)
            }
        }
    }

    /** The user set the buttons themselves with the switch: home leaves them as they are, and the bar comes down. */
    fun forget() {
        scope.launch {
            mutex.withLock {
                settings.setButtonsShownByFox(false)
                settings.setButtonBarByFox(false)
            }
        }
    }
}
