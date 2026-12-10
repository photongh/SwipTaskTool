package com.tjhost.app.swiptasktool.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tjhost.app.swiptasktool.data.model.ActionStep
import com.tjhost.app.swiptasktool.data.model.AppInfo
import com.tjhost.app.swiptasktool.data.repository.AppConfigRepository
import com.tjhost.app.swiptasktool.utils.AppListUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val steps: List<ActionStep> = emptyList(),
    val excludeSet: Set<String> = emptySet(),
    val excludeAppsList: List<AppInfo> = emptyList(),
    val systemOneKeyClean: Boolean = false
)

sealed interface SettingsUserAction {
    data class AddStep(val step: ActionStep) : SettingsUserAction
    data class SaveStep(val step: ActionStep) : SettingsUserAction
    data class DeleteStep(val index: Int) : SettingsUserAction
    data class MoveStep(val fromIndex: Int, val toIndex: Int) : SettingsUserAction
    data class RemoveExcludeApp(val packageName: String) : SettingsUserAction
    data class SetSystemOneKeyClean(val enabled: Boolean) : SettingsUserAction
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppConfigRepository.getInstance(application)

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repo.systemOneKeyCleanFlow.collect { enabled ->
                _uiState.update { it.copy(systemOneKeyClean = enabled) }
            }
        }
        viewModelScope.launch {
            combine(repo.eventSequenceFlow, repo.excludeListFlow) { steps, excludes ->
                Pair(steps, excludes)
            }.collect { (steps, excludes) ->
                val excludeApps = withContext(Dispatchers.IO) {
                    excludes.map { pkg ->
                        AppListUtils.getAppInfoForPackage(getApplication(), pkg)
                    }
                }
                _uiState.update {
                    it.copy(
                        steps = steps,
                        excludeSet = excludes,
                        excludeAppsList = excludeApps
                    )
                }
            }
        }
    }

    fun onAction(action: SettingsUserAction) {
        when (action) {
            is SettingsUserAction.AddStep -> {
                val current = _uiState.value.steps.toMutableList()
                current.add(action.step)
                repo.saveEventSequence(current)
            }
            is SettingsUserAction.SaveStep -> {
                val current = _uiState.value.steps.toMutableList()
                val idx = current.indexOfFirst { it.id == action.step.id }
                if (idx != -1) {
                    current[idx] = action.step
                    repo.saveEventSequence(current)
                }
            }
            is SettingsUserAction.DeleteStep -> {
                val current = _uiState.value.steps.toMutableList()
                if (action.index in current.indices) {
                    current.removeAt(action.index)
                    repo.saveEventSequence(current)
                }
            }
            is SettingsUserAction.MoveStep -> {
                val current = _uiState.value.steps.toMutableList()
                if (action.fromIndex in current.indices && action.toIndex in current.indices) {
                    val item = current.removeAt(action.fromIndex)
                    current.add(action.toIndex, item)
                    repo.saveEventSequence(current)
                }
            }
            is SettingsUserAction.RemoveExcludeApp -> {
                repo.removeExcludePackage(action.packageName)
            }
            is SettingsUserAction.SetSystemOneKeyClean -> {
                repo.setSystemOneKeyClean(action.enabled)
            }
        }
    }
}
