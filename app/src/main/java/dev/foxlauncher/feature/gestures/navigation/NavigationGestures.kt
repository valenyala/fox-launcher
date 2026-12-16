package dev.foxlauncher.feature.gestures.navigation

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dev.foxlauncher.core.common.MainDispatcher
import dev.foxlauncher.core.data.settings.FoxSettings
import dev.foxlauncher.feature.home.HomeVisibility
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * Puts the [NavigationOverlay] up while it is wanted (task 3.8): the user turned navigation
 * gestures on, another app, one of Fox's settings screens or the open drawer is in front (the home
 * has its own gestures), and the screen is on and unlocked (the lock screen keeps its edges to itself).
 * The dot with Back, Home, Recents and volume shows over every app when the user turned it on (task
 * 9.9, ADR-30, ADR-31); [NavWindows] decides. Where Fox can change the system's navigation buttons,
 * the dot also switches full-screen gestures on and off (task 9.11, ADR-32).
 */
class NavigationGestures @Inject constructor(
    private val settings: FoxSettings,
    private val homeVisibility: HomeVisibility,
    private val navigationButtons: NavigationButtons,
    private val buttonApps: ButtonAppLaunches,
    @param:MainDispatcher private val main: CoroutineDispatcher,
) {

    /** Runs for [service] until the returned job is cancelled, which takes the overlay down. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(service: AccessibilityService): Job {
        val scope = CoroutineScope(main)
        // One switch at a time: a tap while one is under way does nothing.
        val switching = Mutex()
        val overlay = NavigationOverlay(
            context = service,
            perform = { action -> service.performGlobalAction(action.globalAction) },
            onDotMoved = { position -> scope.launch { settings.setNavDotPosition(position.encode()) } },
            onFullScreenGestures = { on ->
                scope.launch {
                    if (!switching.tryLock()) return@launch
                    try {
                        // The user's own choice, as with the switch in settings: the home leaves it.
                        buttonApps.forget()
                        navigationButtons.setHidden(on)
                    } finally {
                        switching.unlock()
                    }
                }
            },
        )
        return scope.launch {
            try {
                launch {
                    navigationButtons.switchable().collect { overlay.fullScreenGestures(it) }
                }
                launch {
                    combine(settings.navDotSizeDp, settings.navDotIdlePercent) { size, idle -> size to idle }
                        .collect { (size, idle) -> overlay.styleDot(size, idle) }
                }
                launch {
                    settings.navDotPosition.collect { overlay.moveDot(NavDotPosition.decode(it) ?: NavDotPosition.DEFAULT) }
                }
                combine(
                    combine(settings.navigationGestures, settings.navDot) { gestures, dot -> gestures to dot },
                    homeVisibility.homeGesturesInFront,
                    screenUnlocked(service),
                    settings.buttonsShownByFox,
                ) { (gestures, dot), homeInFront, unlocked, systemButtons ->
                    NavWindows.of(gestures, dot, homeInFront, unlocked, systemButtons)
                }
                    // The home pauses and resumes around each new intent (a Home press on the home):
                    // only a pause that lasts puts the strips up. Taking them down is immediate, and
                    // the dot, shown on the home too, never waits.
                    .transformLatest { windows ->
                        if (windows.strips) delay(SHOW_DELAY_MS)
                        emit(windows)
                    }
                    .distinctUntilChanged()
                    .collect { windows -> overlay.show(windows) }
            } finally {
                overlay.release()
            }
        }
    }

    private val NavAction.globalAction: Int
        get() = when (this) {
            NavAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            NavAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            NavAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
        }

    private companion object {
        const val SHOW_DELAY_MS = 150L
    }

    /**
     * Screen on and no lock screen showing. `SCREEN_ON`/`OFF` reach only runtime receivers;
     * `USER_PRESENT` comes from SystemUI's uid, which a not-exported receiver refuses (as in
     * `FoxApp`). All three are protected broadcasts, so no app can fake them.
     */
    private fun screenUnlocked(context: Context): Flow<Boolean> = callbackFlow {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(
                    when (intent.action) {
                        Intent.ACTION_SCREEN_OFF -> false
                        Intent.ACTION_USER_PRESENT -> true
                        else -> power.isInteractive && !keyguard.isKeyguardLocked
                    },
                )
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        trySend(power.isInteractive && !keyguard.isKeyguardLocked)
        awaitClose { context.unregisterReceiver(receiver) }
    }
}
