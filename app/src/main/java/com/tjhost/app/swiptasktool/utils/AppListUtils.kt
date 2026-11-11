package com.tjhost.app.swiptasktool.utils

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.tjhost.app.swiptasktool.data.model.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppListUtils {

    suspend fun getRunningApps(
        context: Context,
        showSystemApps: Boolean,
        excludeList: Set<String>
    ): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val appMap = LinkedHashMap<String, AppInfo>()

        // Query launcher apps that are NOT in force-stopped state (FLAG_STOPPED is not set)
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, 0)
        for (info in resolveInfos) {
            val pkg = info.activityInfo.packageName
            if (pkg == selfPackage) continue
            if (appMap.containsKey(pkg)) continue

            val appInfo = info.activityInfo.applicationInfo
            // Check if force stopped (FLAG_STOPPED)
            val isStopped = (appInfo.flags and ApplicationInfo.FLAG_STOPPED) != 0
            if (isStopped) continue

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem && !showSystemApps) continue

            val appName = info.loadLabel(pm).toString()
            val icon = try {
                info.loadIcon(pm)
            } catch (e: Exception) {
                null
            }

            val isExcluded = excludeList.contains(pkg)

            appMap[pkg] = AppInfo(
                packageName = pkg,
                appName = appName,
                icon = icon,
                isSystemApp = isSystem,
                isExcluded = isExcluded
            )
        }

        // Also check installed applications to include any non-launcher apps that are not stopped
        try {
            val installedApps = pm.getInstalledApplications(0)
            for (appInfo in installedApps) {
                val pkg = appInfo.packageName
                if (pkg == selfPackage) continue
                if (appMap.containsKey(pkg)) continue

                val isStopped = (appInfo.flags and ApplicationInfo.FLAG_STOPPED) != 0
                if (isStopped) continue

                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (isSystem && !showSystemApps) continue

                val appName = try {
                    pm.getApplicationLabel(appInfo).toString()
                } catch (e: Exception) {
                    pkg
                }
                val icon = try {
                    pm.getApplicationIcon(appInfo)
                } catch (e: Exception) {
                    null
                }

                val isExcluded = excludeList.contains(pkg)

                appMap[pkg] = AppInfo(
                    packageName = pkg,
                    appName = appName,
                    icon = icon,
                    isSystemApp = isSystem,
                    isExcluded = isExcluded
                )
            }
        } catch (e: Exception) {
            // ignore
        }

        return@withContext appMap.values.sortedWith(
            compareBy<AppInfo> { it.isExcluded }.thenBy { it.appName.lowercase() }
        )
    }

    fun getAppInfoForPackage(context: Context, packageName: String): AppInfo {
        val pm = context.packageManager
        return try {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val appName = pm.getApplicationLabel(appInfo).toString()
            val icon = pm.getApplicationIcon(appInfo)
            AppInfo(
                packageName = packageName,
                appName = appName,
                icon = icon,
                isSystemApp = isSystem,
                isExcluded = true
            )
        } catch (e: Exception) {
            AppInfo(
                packageName = packageName,
                appName = packageName,
                icon = null,
                isSystemApp = false,
                isExcluded = true
            )
        }
    }
}
