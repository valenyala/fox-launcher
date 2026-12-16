package dev.foxlauncher.feature.gestures.navigation

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import dev.foxlauncher.core.apps.AppRepository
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Puts the [NavigationOverlay] up while it is wanted (task 3.8): the user turned navigation
 * gestures on, another app, one of Fox's settings screens or the open drawer is in front (the home
 * has its own gestures), and the screen is on and unlocked (the lock screen keeps its edges to itself).
 * The dot with Back, Home, Recents and volume shows over every app when the user turned it on (task
 * 9.9, ADR-30, ADR-31); [NavWindows] decides. The dot also turns the edge gestures on and off
 * (task 9.11, ADR-32). While the user lists apps without edge gestures, the service hears which
 * app comes to the front, and the strips stay down in those (task 9.12, ADR-33).
 */
class NavigationGestures @Inject constructor(
    private val settings: FoxSettings,
    private val homeVisibility: HomeVisibility,
    private val appRepository: AppRepository,
    @param:MainDispatcher private val main: CoroutineDispatcher,
) {
    /** The app in front, while the service hears window events; null before the first or while it does not. */
    private val appInFront = MutableStateFlow<String?>(null)

    /** Packages with a launcher icon: only their windows take the front ([AppInFront]). Main thread. */
    private var launchable: Set<String> = emptySet()
    private var self = ""

    /** From the service, on the main thread: a window of [packageName] came up. */
    fun onWindowStateChanged(packageName: String?) {
        appInFront.value = AppInFront.next(appInFront.value, packageName, launchable, self)
    }

    /** Runs for [service] until the returned job is cancelled, which takes the overlay down. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(service: AccessibilityService): Job {
        val scope = CoroutineScope(main)
        self = service.packageName
        val overlay = NavigationOverlay(
            context = service,
            perform = { action -> service.performGlobalAction(action.globalAction) },
            onDotMoved = { position -> scope.launch { settings.setNavDotPosition(position.encode()) } },
            onEdgeGestures = { on -> scope.launch { settings.setNavigationGestures(on) } },
        )
        return scope.launch {
            try {
                launch {
                    settings.navigationGestures.collect { overlay.edgeGestures(it) }
                }
                launch {
                    appRepository.apps.collect { apps -> launchable = apps.mapTo(HashSet()) { it.packageName } }
                }
                launch {
                    // Whatever the edge gestures' switch, so the app in front is known when it turns on.
                    settings.appsWithoutEdgeGestures.map { it.isNotEmpty() }
                        .distinctUntilChanged()
                        .collect { watch -> watchWindows(service, watch) }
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
                    combine(appInFront, settings.appsWithoutEdgeGestures) { app, without -> app != null && app in without },
                ) { (gestures, dot), homeInFront, unlocked, systemButtons, appWithoutStrips ->
                    NavWindows.of(gestures, dot, homeInFront, unlocked, systemButtons, appWithoutStrips)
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

    /**
     * Window events only while some app is listed without edge gestures (task 9.12, ADR-33): the
     * package of each window that comes up, nothing of its content (canRetrieveWindowContent stays
     * false). Each one at once, so the strips are down before the first swipe in a listed app.
     */
    private fun watchWindows(service: AccessibilityService, watch: Boolean) {
        if (!watch) appInFront.value = null
        val info = service.serviceInfo ?: return
        info.eventTypes = if (watch) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED else 0
        if (watch) info.notificationTimeout = 0
        service.serviceInfo = info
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
