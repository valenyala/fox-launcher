package dev.foxlauncher.feature.settings

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.foxlauncher.core.apps.AppRepository
import dev.foxlauncher.core.data.settings.FoxSettings
import dev.foxlauncher.core.model.AppEntry
import dev.foxlauncher.core.model.AppShortcut
import dev.foxlauncher.core.model.GestureAction
import dev.foxlauncher.core.model.GestureType
import dev.foxlauncher.feature.gestures.AccessibilityStatus
import dev.foxlauncher.feature.gestures.SystemActions
import dev.foxlauncher.feature.gestures.system.AccessibilityRepair
import dev.foxlauncher.feature.gestures.system.FoxAccessibilityService
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class GestureRow(val type: GestureType, val action: GestureAction)

@Immutable
data class GesturesUiState(
    val rows: ImmutableList<GestureRow> = persistentListOf(),
    /** The catalog, sorted, for naming apps and choosing one. */
    val apps: ImmutableList<AppEntry> = persistentListOf(),
    /** Fox's accessibility service: system actions work only while it is [AccessibilityStatus.ON]. */
    val accessibility: AccessibilityStatus = AccessibilityStatus.ON,
    /** The user granted WRITE_SECURE_SETTINGS, so Fox restarts a stopped service by itself (ADR-18). */
    val autoRestart: Boolean = false,
    /** A Xiaomi phone, whose "clear recent apps" closes Fox unless it is locked (PLATFORM-NOTES G). */
    val showMiuiLockHint: Boolean = false,
    /** Back, Home and Recents from the screen edges in other apps (task 3.8). */
    val navigationGestures: Boolean = false,
    /** How many installed apps keep the edge gestures off (task 9.12). */
    val edgeGestureAppsOff: Int = 0,
    /** The floating dot in other apps (task 9.9). */
    val navDot: Boolean = false,
    val navDotSizeDp: Int = FoxSettings.DEFAULT_NAV_DOT_SIZE_DP,
    val navDotIdlePercent: Int = FoxSettings.DEFAULT_NAV_DOT_IDLE_PERCENT,
)

/** Gesture settings (task 3.5): every gesture with its action, editable. */
@HiltViewModel
class GesturesViewModel @Inject constructor(
    private val settings: FoxSettings,
    private val appRepository: AppRepository,
    private val systemActions: SystemActions,
    private val accessibilityRepair: AccessibilityRepair,
) : ViewModel() {

    /** Bumped to re-read the status: the settings change it while this screen is away. */
    private val statusChecks = MutableStateFlow(0)

    val uiState: StateFlow<GesturesUiState> = combine(
        settings.gestureMap,
        combine(appRepository.apps, settings.appsWithoutEdgeGestures) { apps, without -> apps to EdgeGestureApps.count(apps, without) },
        statusChecks,
        FoxAccessibilityService.connected,
        combine(settings.navigationGestures, settings.navDot, settings.navDotSizeDp, settings.navDotIdlePercent) { gestures, dot, size, idle ->
            NavSwitches(gestures, dot, size, idle)
        },
    ) { map, (apps, edgeOff), _, _, nav ->
        GesturesUiState(
            rows = EDITABLE_GESTURES.map { GestureRow(it, map[it] ?: GestureAction.None) }.toImmutableList(),
            apps = apps,
            accessibility = systemActions.status,
            autoRestart = accessibilityRepair.isAvailable,
            showMiuiLockHint = IS_XIAOMI,
            navigationGestures = nav.gestures,
            edgeGestureAppsOff = edgeOff,
            navDot = nav.dot,
            navDotSizeDp = nav.dotSizeDp,
            navDotIdlePercent = nav.dotIdlePercent,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), GesturesUiState())

    /** Coming back from the system settings: the service may have been turned on or off there. */
    fun refreshAccessibility() {
        statusChecks.value++
    }

    fun restartService() {
        viewModelScope.launch {
            accessibilityRepair.repairIfStopped()
            refreshAccessibility()
        }
    }

    fun setGesture(type: GestureType, action: GestureAction) {
        viewModelScope.launch { settings.setGesture(type, action) }
    }

    fun setNavigationGestures(enabled: Boolean) {
        viewModelScope.launch { settings.setNavigationGestures(enabled) }
    }

    fun setNavDot(enabled: Boolean) {
        viewModelScope.launch { settings.setNavDot(enabled) }
    }

    fun setNavDotSize(sizeDp: Int) {
        viewModelScope.launch { settings.setNavDotSizeDp(sizeDp) }
    }

    fun setNavDotIdle(percent: Int) {
        viewModelScope.launch { settings.setNavDotIdlePercent(percent) }
    }

    fun resetGestures() {
        viewModelScope.launch { settings.resetGestures() }
    }

    suspend fun shortcutsFor(entry: AppEntry): List<AppShortcut> = appRepository.shortcutsFor(entry, max = MAX_SHORTCUTS)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val MAX_SHORTCUTS = 20

        /** Xiaomi, Redmi and POCO phones all report Xiaomi. */
        val IS_XIAOMI = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

        val EDITABLE_GESTURES = GestureType.entries
    }
}

private data class NavSwitches(val gestures: Boolean, val dot: Boolean, val dotSizeDp: Int, val dotIdlePercent: Int)
