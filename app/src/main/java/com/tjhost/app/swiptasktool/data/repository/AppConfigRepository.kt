package com.tjhost.app.swiptasktool.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tjhost.app.swiptasktool.data.model.ActionStep
import com.tjhost.app.swiptasktool.data.provider.ConfigContentProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppConfigRepository private constructor(private val context: Context) {

    private val prefs: SharedPreferences by lazy {
        try {
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        } catch (e: Exception) {
            try {
                context.createDeviceProtectedStorageContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            } catch (_: Exception) {
                context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            }
        }
    }
    private val gson: Gson by lazy { Gson() }

    private val _excludeListFlow = MutableStateFlow<Set<String>>(emptySet())
    val excludeListFlow: StateFlow<Set<String>> = _excludeListFlow.asStateFlow()

    private val _eventSequenceFlow = MutableStateFlow<List<ActionStep>>(emptyList())
    val eventSequenceFlow: StateFlow<List<ActionStep>> = _eventSequenceFlow.asStateFlow()

    private val _showSystemAppsFlow = MutableStateFlow<Boolean>(false)
    val showSystemAppsFlow: StateFlow<Boolean> = _showSystemAppsFlow.asStateFlow()

    private val _systemOneKeyCleanFlow = MutableStateFlow(false)
    val systemOneKeyCleanFlow: StateFlow<Boolean> = _systemOneKeyCleanFlow.asStateFlow()

    init {
        _excludeListFlow.value = getExcludeList()
        _eventSequenceFlow.value = getEventSequence()
        _showSystemAppsFlow.value = getShowSystemApps()
        _systemOneKeyCleanFlow.value = getSystemOneKeyClean()
    }

    fun getExcludeList(): Set<String> {
        return prefs.getStringSet(KEY_EXCLUDE_LIST, emptySet()) ?: emptySet()
    }

    fun setExcludeList(set: Set<String>) {
        prefs.edit().putStringSet(KEY_EXCLUDE_LIST, set).apply()
        _excludeListFlow.value = set
        notifyChange()
    }

    fun addExcludePackage(pkg: String) {
        val current = getExcludeList().toMutableSet()
        current.add(pkg)
        setExcludeList(current)
    }

    fun removeExcludePackage(pkg: String) {
        val current = getExcludeList().toMutableSet()
        current.remove(pkg)
        setExcludeList(current)
    }

    fun toggleExcludePackage(pkg: String) {
        if (getExcludeList().contains(pkg)) {
            removeExcludePackage(pkg)
        } else {
            addExcludePackage(pkg)
        }
    }

    fun getEventSequence(): List<ActionStep> {
        val json = prefs.getString(KEY_EVENT_SEQUENCE, null)
        if (json.isNullOrEmpty()) {
            val defaultList = ActionStep.createDefaultSequence()
            val defaultJson = gson.toJson(defaultList)
            prefs.edit().putString(KEY_EVENT_SEQUENCE, defaultJson).apply()
            return defaultList
        }
        return try {
            val type = object : TypeToken<List<ActionStep>>() {}.type
            gson.fromJson(json, type) ?: ActionStep.createDefaultSequence()
        } catch (e: Exception) {
            ActionStep.createDefaultSequence()
        }
    }

    fun saveEventSequence(sequence: List<ActionStep>) {
        val json = gson.toJson(sequence)
        prefs.edit().putString(KEY_EVENT_SEQUENCE, json).apply()
        _eventSequenceFlow.value = sequence
        notifyChange()
    }

    fun getShowSystemApps(): Boolean {
        return prefs.getBoolean(KEY_SHOW_SYSTEM_APPS, false)
    }

    fun setShowSystemApps(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SYSTEM_APPS, show).apply()
        _showSystemAppsFlow.value = show
        notifyChange()
    }

    fun getSystemOneKeyClean(): Boolean = prefs.getBoolean(KEY_SYSTEM_ONE_KEY_CLEAN, false)

    fun setSystemOneKeyClean(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SYSTEM_ONE_KEY_CLEAN, enabled).apply()
        _systemOneKeyCleanFlow.value = enabled
        notifyChange()
    }

    private fun notifyChange() {
        try {
            context.contentResolver.notifyChange(ConfigContentProvider.CONTENT_URI, null)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    companion object {
        const val PREF_NAME = "swip_task_tool_prefs"
        const val KEY_EXCLUDE_LIST = "key_exclude_list"
        const val KEY_EVENT_SEQUENCE = "key_event_sequence"
        const val KEY_SHOW_SYSTEM_APPS = "key_show_system_apps"
        const val KEY_SYSTEM_ONE_KEY_CLEAN = "key_system_one_key_clean"

        @Volatile
        private var INSTANCE: AppConfigRepository? = null

        fun getInstance(context: Context): AppConfigRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppConfigRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
