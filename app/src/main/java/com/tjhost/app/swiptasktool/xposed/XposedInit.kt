package com.tjhost.app.swiptasktool.xposed

import android.content.Context
import android.content.ComponentName
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tjhost.app.swiptasktool.data.model.ActionStep
import com.tjhost.app.swiptasktool.data.provider.ConfigContentProvider
import com.tjhost.app.swiptasktool.engine.EventExecutor
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import java.util.concurrent.Executors

class XposedInit : IXposedHookLoadPackage {

    private val executor = Executors.newSingleThreadExecutor()
    private val gson = Gson()

    override fun handleLoadPackage(lpparam: LoadPackageParam) {
        if (lpparam.packageName != "android") {
            return
        }

        XposedBridge.log("[SwipTaskTool] LSPosed module successfully loaded into system_server.")

        hookActivityTaskManagerService(lpparam.classLoader)
        hookRecentTasks(lpparam.classLoader)
        //hookContentCatcher(lpparam.classLoader)
        //hookTask(lpparam.classLoader)
    }

    private fun hookActivityTaskManagerService(classLoader: ClassLoader) {
        val atmsClass = try {
            XposedHelpers.findClass("com.android.server.wm.ActivityTaskManagerService", classLoader)
        } catch (e: Exception) {
            XposedBridge.log("[SwipTaskTool] ATMS class not found: ${e.message}")
            null
        } ?: return

        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    val taskId = param.args.getOrNull(0) as? Int ?: return
                    val service = param.thisObject
                    val context = getContextFromService(service) ?: return

                    val pkgName = getPackageNameFromTaskId(service, taskId)
                    if (!pkgName.isNullOrEmpty()) {
                        XposedBridge.log("[SwipTaskTool] Task removed in ATMS for package: $pkgName (taskId=$taskId)")
                        onTaskRemoved(context, pkgName)
                    }
                } catch (t: Throwable) {
                    XposedBridge.log("[SwipTaskTool] Error in ATMS removeTask hook: ${t.message}")
                }
            }
        }

        try {
            val unhooks = XposedBridge.hookAllMethods(atmsClass, "removeTask", hook)
            XposedBridge.log("[SwipTaskTool] Hooked ATMS removeTask (methods count: ${unhooks.size})")
        } catch (t: Throwable) {
            XposedBridge.log("[SwipTaskTool] Failed to hook ATMS removeTask: ${t.message}")
        }
    }

    private fun hookRecentTasks(classLoader: ClassLoader) {
        val recentTasksClass = try {
            XposedHelpers.findClass("com.android.server.wm.RecentTasks", classLoader)
        } catch (e: Exception) {
            null
        } ?: return

        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    val arg0 = param.args.getOrNull(0) ?: return
                    val pkgName = when (arg0) {
                        is Int -> getPackageNameFromTaskId(param.thisObject, arg0)
                        else -> extractPackageNameFromTask(arg0)
                    }
                    val service = try {
                        XposedHelpers.getObjectField(param.thisObject, "mService")
                    } catch (e: Exception) {
                        null
                    }
                    val context = getContextFromService(service) ?: return

                    if (!pkgName.isNullOrEmpty()) {
                        XposedBridge.log("[SwipTaskTool] Task removed in RecentTasks for package: $pkgName")
                        onTaskRemoved(context, pkgName)
                    }
                } catch (t: Throwable) {
                    XposedBridge.log("[SwipTaskTool] Error in RecentTasks hook: ${t.message}")
                }
            }
        }

        try {
            XposedBridge.hookAllMethods(recentTasksClass, "remove", hook)
            XposedBridge.hookAllMethods(recentTasksClass, "removeTask", hook)
            XposedBridge.hookAllMethods(recentTasksClass, "removeTaskById", hook)
            XposedBridge.log("[SwipTaskTool] Hooked RecentTasks remove/removeTask/removeTaskById")
        } catch (ignored: Throwable) {
        }
    }

    private fun hookTask(classLoader: ClassLoader) {
        val taskClass = try {
            XposedHelpers.findClass("com.android.server.wm.Task", classLoader)
        } catch (e: Exception) {
            null
        } ?: return

        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    val task = param.thisObject
                    val pkgName = extractPackageNameFromTask(task)
                    val atmService = try {
                        XposedHelpers.getObjectField(task, "mAtmService")
                    } catch (e: Exception) {
                        null
                    }
                    val context = getContextFromService(atmService) ?: return

                    if (!pkgName.isNullOrEmpty()) {
                        XposedBridge.log("[SwipTaskTool] Task removeTask called for package: $pkgName")
                        onTaskRemoved(context, pkgName)
                    }
                } catch (t: Throwable) {
                    XposedBridge.log("[SwipTaskTool] Error in Task removeTask hook: ${t.message}")
                }
            }
        }

        try {
            XposedBridge.hookAllMethods(taskClass, "removeTask", hook)
            XposedBridge.hookAllMethods(taskClass, "removeImmediately", hook)
            XposedBridge.log("[SwipTaskTool] Hooked Task removeTask/removeImmediately")
        } catch (ignored: Throwable) {
        }
    }

    private fun getContextFromService(service: Any?): Context? {
        if (service == null) return null
        return try {
            XposedHelpers.callMethod(service, "getUiContext") as? Context
                ?: XposedHelpers.getObjectField(service, "mContext") as? Context
                ?: XposedHelpers.callMethod(service, "getContext") as? Context
        } catch (e: Exception) {
            null
        }
    }

    private fun getPackageNameFromTaskId(service: Any, taskId: Int): String? {
        return try {
            val mRootWindowContainer = XposedHelpers.getObjectField(service, "mRootWindowContainer")
            val task = XposedHelpers.callMethod(mRootWindowContainer, "anyTaskForId", taskId)
            if (task != null) {
                extractPackageNameFromTask(task)
            } else {
                null
            }
        } catch (e: Exception) {
            try {
                val mRecentTasks = XposedHelpers.getObjectField(service, "mRecentTasks")
                val task = XposedHelpers.callMethod(mRecentTasks, "getTask", taskId)
                if (task != null) extractPackageNameFromTask(task) else null
            } catch (ex: Exception) {
                null
            }
        }
    }

    private fun extractPackageNameFromTask(task: Any?): String? {
        if (task == null) return null
        return try {
            val realActivity = XposedHelpers.getObjectField(task, "realActivity") as? ComponentName
                ?: XposedHelpers.getObjectField(task, "origActivity") as? ComponentName
            if (realActivity != null) {
                return realActivity.packageName
            }

            val affinity = XposedHelpers.getObjectField(task, "affinity") as? String
            if (!affinity.isNullOrEmpty() && !affinity.contains(":")) {
                return affinity
            }

            val callingPackage = XposedHelpers.getObjectField(task, "mCallingPackage") as? String
                ?: XposedHelpers.getObjectField(task, "callingPackage") as? String
            return callingPackage
        } catch (e: Exception) {
            null
        }
    }

    private fun onTaskRemoved(context: Context, packageName: String) {
        executor.execute {
            try {
                val uri = ConfigContentProvider.CONTENT_URI
                val isExcludedBundle = context.contentResolver.call(
                    uri,
                    ConfigContentProvider.METHOD_IS_EXCLUDED,
                    packageName,
                    null
                )
                val isExcluded = isExcludedBundle?.getBoolean(ConfigContentProvider.RESULT_IS_EXCLUDED, false) ?: false

                if (isExcluded) {
                    XposedBridge.log("[SwipTaskTool] Package $packageName is in exclude list, skipping.")
                    return@execute
                }

                val seqBundle = context.contentResolver.call(
                    uri,
                    ConfigContentProvider.METHOD_GET_EVENT_SEQUENCE,
                    null,
                    null
                )
                val json = seqBundle?.getString(ConfigContentProvider.RESULT_EVENT_SEQUENCE_JSON)
                if (!json.isNullOrEmpty()) {
                    val type = object : TypeToken<List<ActionStep>>() {}.type
                    val steps: List<ActionStep> = gson.fromJson(json, type) ?: emptyList()

                    XposedBridge.log("[SwipTaskTool] Executing event sequence (${steps.size} steps) for $packageName")
                    EventExecutor.executeSequenceBlocking(context, packageName, steps)
                }
            } catch (t: Throwable) {
                XposedBridge.log("[SwipTaskTool] Error executing sequence for $packageName: ${t.message}")
            }
        }
    }

    private fun hookContentCatcher(classLoader: ClassLoader) {
        try {
            val classClass = XposedHelpers.findClass("java.lang.Class", classLoader)
            val hook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val fieldName = param.args.getOrNull(0) as? String
                    if (fieldName == "mContentExtensionEnabled") {
                        try {
                            val dummyField = DummyInterceptorConfig::class.java.getDeclaredField("mContentExtensionEnabled")
                            param.result = dummyField
                        } catch (e: Throwable) {
                            // ignore
                        }
                    }
                }
            }
            XposedBridge.hookAllMethods(classClass, "getDeclaredField", hook)
            XposedBridge.hookAllMethods(classClass, "getField", hook)
            XposedBridge.log("[SwipTaskTool] Hooked Class.getDeclaredField/getField for mContentExtensionEnabled")
        } catch (t: Throwable) {
            XposedBridge.log("[SwipTaskTool] Failed to hook Class.getDeclaredField: ${t.message}")
        }
    }

    class DummyInterceptorConfig {
        companion object {
            @Suppress("unused")
            @JvmField
            var mContentExtensionEnabled: Boolean = false
        }
    }
}
