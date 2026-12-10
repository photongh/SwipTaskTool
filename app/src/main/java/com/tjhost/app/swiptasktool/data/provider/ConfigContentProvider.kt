package com.tjhost.app.swiptasktool.data.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.tjhost.app.swiptasktool.data.repository.AppConfigRepository

class ConfigContentProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val bundle = Bundle()
        val context = context ?: return bundle
        val repo = AppConfigRepository.getInstance(context)

        when (method) {
            METHOD_GET_EXCLUDE_LIST -> {
                val list = ArrayList(repo.getExcludeList())
                bundle.putStringArrayList(RESULT_EXCLUDE_LIST, list)
            }
            METHOD_GET_EVENT_SEQUENCE -> {
                val json = com.google.gson.Gson().toJson(repo.getEventSequence())
                bundle.putString(RESULT_EVENT_SEQUENCE_JSON, json)
            }
            METHOD_IS_EXCLUDED -> {
                val isExcluded = if (arg != null) repo.getExcludeList().contains(arg) else false
                bundle.putBoolean(RESULT_IS_EXCLUDED, isExcluded)
            }
            METHOD_GET_SHOW_SYSTEM_APPS -> {
                bundle.putBoolean(RESULT_SHOW_SYSTEM_APPS, repo.getShowSystemApps())
            }
            METHOD_GET_SYSTEM_ONE_KEY_CLEAN -> {
                bundle.putBoolean(RESULT_SYSTEM_ONE_KEY_CLEAN, repo.getSystemOneKeyClean())
            }
        }
        return bundle
    }

    companion object {
        const val AUTHORITY = "com.tjhost.app.swiptasktool.config"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY")

        const val METHOD_GET_EXCLUDE_LIST = "get_exclude_list"
        const val METHOD_GET_EVENT_SEQUENCE = "get_event_sequence"
        const val METHOD_IS_EXCLUDED = "is_excluded"
        const val METHOD_GET_SHOW_SYSTEM_APPS = "get_show_system_apps"
        const val METHOD_GET_SYSTEM_ONE_KEY_CLEAN = "get_system_one_key_clean"

        const val RESULT_EXCLUDE_LIST = "result_exclude_list"
        const val RESULT_EVENT_SEQUENCE_JSON = "result_event_sequence_json"
        const val RESULT_IS_EXCLUDED = "result_is_excluded"
        const val RESULT_SHOW_SYSTEM_APPS = "result_show_system_apps"
        const val RESULT_SYSTEM_ONE_KEY_CLEAN = "result_system_one_key_clean"
    }
}
