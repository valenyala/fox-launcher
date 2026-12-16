package dev.foxlauncher.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.foxlauncher.R
import dev.foxlauncher.core.apps.AppRepository
import dev.foxlauncher.core.data.settings.FoxSettings
import dev.foxlauncher.core.model.AppEntry
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The apps where the edge gestures stay off (task 9.12, ADR-33). Fox tells them by package, so a
 * package is one row: the personal profile's entry when there is one. Pure, so it is unit tested.
 */
object EdgeGestureApps {

    fun entries(apps: List<AppEntry>): List<AppEntry> {
        val personal = apps.filterNot { it.isWorkProfile }.mapTo(HashSet()) { it.packageName }
        return apps.filter { !it.isWorkProfile || it.packageName !in personal }.distinctBy { it.packageName }
    }

    /** How many installed apps are listed; an uninstalled one still in the list does not count. */
    fun count(apps: List<AppEntry>, without: Set<String>): Int =
        apps.mapTo(HashSet()) { it.packageName }.count { it in without }
}

@HiltViewModel
class EdgeGestureAppsViewModel @Inject constructor(
    appRepository: AppRepository,
    private val settings: FoxSettings,
) : ViewModel() {

    val rows: StateFlow<ImmutableList<AppCheckRow>> =
        combine(appRepository.apps, settings.appsWithoutEdgeGestures) { apps, without ->
            EdgeGestureApps.entries(apps).map { AppCheckRow(it, it.packageName in without) }.toImmutableList()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), persistentListOf())

    fun onCheckedChange(entry: AppEntry, without: Boolean) {
        viewModelScope.launch { settings.setAppWithoutEdgeGestures(entry.packageName, without) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Every app with a checkbox; checked means no edge gestures in it. */
@Composable
fun EdgeGestureAppsScreen(viewModel: EdgeGestureAppsViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    AppChecklistContent(
        title = stringResource(R.string.edge_gesture_apps_title),
        explainer = stringResource(R.string.edge_gesture_apps_explainer),
        rows = rows,
        onCheckedChange = viewModel::onCheckedChange,
        onBack = onBack,
        modifier = modifier,
    )
}
