package com.tjhost.app.swiptasktool.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tjhost.app.swiptasktool.R
import com.tjhost.app.swiptasktool.data.model.AppInfo
import com.tjhost.app.swiptasktool.data.repository.AppConfigRepository
import com.tjhost.app.swiptasktool.engine.EventExecutor
import com.tjhost.app.swiptasktool.utils.AppListUtils
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val runningApps: List<AppInfo> = emptyList(),
    val showSystemApps: Boolean = false,
    val excludeList: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val isExecutingAll: Boolean = false
)

sealed interface MainUserAction {
    data object Refresh : MainUserAction
    data class ToggleSystemApps(val show: Boolean) : MainUserAction
    data class ToggleExcludeApp(val packageName: String) : MainUserAction
    data object ExecuteOneKeyClean : MainUserAction
}

sealed interface MainUiEvent {
    data class ShowSnackbar(val message: String) : MainUiEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppConfigRepository.getInstance(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _uiEvent = MutableSharedFlow<MainUiEvent>()
    val uiEvent: SharedFlow<MainUiEvent> = _uiEvent.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(repo.showSystemAppsFlow, repo.excludeListFlow) { showSys, excludes ->
                Pair(showSys, excludes)
            }.collect { (showSys, excludes) ->
                _uiState.update {
                    it.copy(showSystemApps = showSys, excludeList = excludes)
                }
                loadRunningApps()
            }
        }
    }

    fun onAction(action: MainUserAction) {
        when (action) {
            MainUserAction.Refresh -> loadRunningApps()
            is MainUserAction.ToggleSystemApps -> {
                repo.setShowSystemApps(action.show)
            }
            is MainUserAction.ToggleExcludeApp -> {
                repo.toggleExcludePackage(action.packageName)
            }
            MainUserAction.ExecuteOneKeyClean -> executeOneKeyClean()
        }
    }

    private fun loadRunningApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val apps = AppListUtils.getRunningApps(
                context = getApplication(),
                showSystemApps = _uiState.value.showSystemApps,
                excludeList = _uiState.value.excludeList
            )
            _uiState.update {
                it.copy(runningApps = apps, isLoading = false)
            }
        }
    }

    private fun executeOneKeyClean() {
        if (_uiState.value.isExecutingAll) return
        viewModelScope.launch {
            val activeApps = _uiState.value.runningApps.filter { !it.isExcluded }
            if (activeApps.isEmpty()) {
                _uiEvent.emit(MainUiEvent.ShowSnackbar(getApplication<Application>().getString(R.string.msg_no_apps_to_clean)))
                return@launch
            }

            _uiState.update { it.copy(isExecutingAll = true) }
            _uiEvent.emit(MainUiEvent.ShowSnackbar(getApplication<Application>().getString(R.string.msg_start_cleaning, activeApps.size)))

            val sequence = repo.getEventSequence()
            for (app in activeApps) {
                EventExecutor.executeSequence(
                    context = getApplication(),
                    packageName = app.packageName,
                    steps = sequence,
                    onSnackbarMessage = { msg ->
                        viewModelScope.launch {
                            _uiEvent.emit(MainUiEvent.ShowSnackbar(msg))
                        }
                    }
                )
            }

            _uiEvent.emit(MainUiEvent.ShowSnackbar(getApplication<Application>().getString(R.string.msg_cleaning_completed)))
            _uiState.update { it.copy(isExecutingAll = false) }
            loadRunningApps()
        }
    }
}
