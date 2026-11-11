package com.tjhost.app.swiptasktool.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import android.widget.Toast
import com.tjhost.app.swiptasktool.R
import com.tjhost.app.swiptasktool.data.repository.AppConfigRepository
import com.tjhost.app.swiptasktool.engine.EventExecutor
import com.tjhost.app.swiptasktool.utils.AppListUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CleanWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_ONE_KEY_CLEAN) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = AppConfigRepository.getInstance(context)
                    val showSystemApps = repo.getShowSystemApps()
                    val excludeList = repo.getExcludeList()
                    val sequence = repo.getEventSequence()

                    val runningApps = AppListUtils.getRunningApps(context, showSystemApps, excludeList)
                    val targetApps = runningApps.filter { !it.isExcluded }

                    if (targetApps.isEmpty()) {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(context, context.getString(R.string.widget_no_apps_to_clean), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(context, context.getString(R.string.widget_start_cleaning, targetApps.size), Toast.LENGTH_SHORT).show()
                        }
                        for (app in targetApps) {
                            EventExecutor.executeSequenceBlocking(context, app.packageName, sequence)
                        }
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(context, context.getString(R.string.widget_cleaning_completed), Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (t: Throwable) {
                    t.printStackTrace()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_ONE_KEY_CLEAN = "com.tjhost.app.swiptasktool.ACTION_ONE_KEY_CLEAN"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_clean)

            val intent = Intent(context, CleanWidgetProvider::class.java).apply {
                action = ACTION_ONE_KEY_CLEAN
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            views.setOnClickPendingIntent(R.id.widget_container, pendingIntent)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val thisWidget = ComponentName(context, CleanWidgetProvider::class.java)
            val allWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)
            for (id in allWidgetIds) {
                updateAppWidget(context, appWidgetManager, id)
            }
        }
    }
}
