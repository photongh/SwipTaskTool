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

/*
 * 实机调用栈记录：小米 14，HyperOS 4，Hook RecentTasks.remove(Task) 时采集。
 * 以下按调用栈从当前方法向调用方排列，省略诊断代码和 LSPosed 桥接帧；
 * 系统方法及行号只代表本次测试的系统版本，不保证其他版本相同。
 *
 * 1. 最近任务中手动划掉应用（普通应用和加锁应用均观察到此路径）：
 *    RecentTasks.remove(Task)
 *    ActivityTaskSupervisor.cleanUpRemovedTask(ActivityTaskSupervisor.java:2101)
 *    ActivityTaskSupervisor.removeTask(ActivityTaskSupervisor.java:2074)
 *    ActivityTaskSupervisor.removeTask(ActivityTaskSupervisor.java:2021)
 *    WindowProcessUtils.removeTaskLocked(WindowProcessUtils.java:393)
 *    WindowProcessUtils.removeTask(WindowProcessUtils.java:380)
 *    ProcessCleanerBase.removeTaskIfNeeded(ProcessCleanerBase.java:198)
 *    ProcessSceneCleaner.handleSwipeKill(ProcessSceneCleaner.java:221)
 *    ProcessSceneCleaner.-$$Nest$mhandleSwipeKill(ProcessSceneCleaner.java:0)
 *    ProcessSceneCleaner$H.handleMessage(ProcessSceneCleaner.java:134)
 *    Handler.dispatchMessageImpl(Handler.java:146)
 *    Handler.dispatchMessage(Handler.java:129)
 *    Looper.loopOnce(Looper.java:324)
 *    Looper.loop(Looper.java:435)
 *    HandlerThread.run(HandlerThread.java:139)
 *
 * 2. 最近任务中使用系统一键清理（每个被移除的 Task 分别经过此路径）：
 *    RecentTasks.remove(Task)
 *    ActivityTaskSupervisor.cleanUpRemovedTask(ActivityTaskSupervisor.java:2101)
 *    ActivityTaskSupervisor.removeTask(ActivityTaskSupervisor.java:2074)
 *    ActivityTaskSupervisor.removeTask(ActivityTaskSupervisor.java:2021)
 *    WindowProcessUtils.removeTaskLocked(WindowProcessUtils.java:393)
 *    WindowProcessUtils.removeTasks(WindowProcessUtils.java:345)
 *    ProcessCleanerBase.removeTasksIfNeeded(ProcessCleanerBase.java:188)
 *    ProcessCleanerBase.removeTasksIfNeeded(ProcessCleanerBase.java:382)
 *    ProcessSceneCleaner.handleKillAll(ProcessSceneCleaner.java:172)
 *    ProcessSceneCleaner.-$$Nest$mhandleKillAll(ProcessSceneCleaner.java:0)
 *    ProcessSceneCleaner$H.handleMessage(ProcessSceneCleaner.java:128)
 *    Handler.dispatchMessageImpl(Handler.java:146)
 *    Handler.dispatchMessage(Handler.java:129)
 *    Looper.loopOnce(Looper.java:324)
 *    Looper.loop(Looper.java:435)
 *    HandlerThread.run(HandlerThread.java:139)
 *
 * 3. 微信分享页点击“用 App 打开”拼多多（普通 Activity/Task 销毁，非用户划除）：
 *    RecentTasks.remove(Task)
 *    Task.cleanUpResourcesForDestroy(Task.java:1156)
 *    Task.onParentChanged(Task.java:1627)
 *    WindowContainer.setParent(WindowContainer.java:721)
 *    WindowContainer.removeChild(WindowContainer.java:953)
 *    TaskDisplayArea.removeChildTask(TaskDisplayArea.java:336)
 *    TaskDisplayArea.removeChild(TaskDisplayArea.java:327)
 *    WindowContainer.removeImmediately(WindowContainer.java:1018)
 *    TaskFragment.removeImmediately(TaskFragment.java:3681)
 *    Task.removeImmediately(Task.java:3908)
 *    Task.removeIfPossible(Task.java:1200)
 *    Task.removeChild(Task.java:2278)
 *    Task.removeChild(Task.java:2218)
 *    WindowContainer.removeImmediately(WindowContainer.java:1018)
 *    WindowToken.removeImmediately(WindowToken.java:383)
 *    ActivityRecord.removeImmediately(ActivityRecord.java:5670)
 *    WindowToken.removeIfPossible(WindowToken.java:284)
 *    ActivityRecord.onRemovedFromDisplay(ActivityRecord.java:5746)
 *    DisplayContent.removeAppToken(DisplayContent.java:2084)
 *    ActivityRecord.removeFromHistory(ActivityRecord.java:5146)
 *    ActivityRecord.destroyed(ActivityRecord.java:5263)
 *    ActivityClientController.activityDestroyed(ActivityClientController.java:373)
 *    IActivityClientController$Stub.onTransact(IActivityClientController.java:752)
 *    ActivityClientController.onTransact(ActivityClientController.java:201)
 *    Binder.execTransactInternal(Binder.java:1389)
 *    Binder.execTransact(Binder.java:1343)
 *
 * 三种路径都会调用 RecentTasks.remove，不能单独据此判断用户意图。
 * 当前实现仅收集已识别的系统清理调用内同步移除的任务；系统一键清理还需用户启用。
 */
class XposedInit : IXposedHookLoadPackage {

    private val executor = Executors.newSingleThreadExecutor()
    private val gson = Gson()
    private val cleanScopes = CleanScopeTracker<Context>()

    override fun handleLoadPackage(lpparam: LoadPackageParam) {
        if (lpparam.packageName != "android") {
            return
        }

        XposedBridge.log("[SwipTaskTool] LSPosed module successfully loaded into system_server.")

        hookRecentTasks(lpparam.classLoader)
        //hookContentCatcher(lpparam.classLoader)
        // 通用 Task 销毁并不代表用户划除，不能与场景 Hook 同时启用。
        //hookTask(lpparam.classLoader)
    }

    private fun hookRecentTasks(classLoader: ClassLoader) {
        val unhooks = mutableListOf<XC_MethodHook.Unhook>()
        try {
            val cleaner = XposedHelpers.findClass("com.android.server.am.ProcessSceneCleaner", classLoader)
            val config = XposedHelpers.findClass("miui.process.ProcessConfig", classLoader)
            val recentTasks = XposedHelpers.findClass("com.android.server.wm.RecentTasks", classLoader)
            val task = XposedHelpers.findClass("com.android.server.wm.Task", classLoader)
            val swipePolicy = XposedHelpers.getStaticIntField(config, "POLICY_SWIPE_UP_CLEAN")
            val clearAllPolicy = XposedHelpers.getStaticIntField(config, "POLICY_ONE_KEY_CLEAN")

            fun sceneHook(systemClearAll: Boolean, expectedPolicy: Int) = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    // 先隔离外层上下文，避免嵌套的其他清理策略被误归入外层。
                    val previous = cleanScopes.enter(null)
                    param.setObjectExtra("previousScope", previous)
                    try {
                        val policy = XposedHelpers.callMethod(param.args[0], "getPolicy") as Int
                        if (policy == expectedPolicy) {
                            cleanScopes.enter(systemClearAll)
                        } else {
                            XposedBridge.log("[SwipTaskTool] Ignoring unrelated clean policy $policy")
                        }
                    } catch (t: Throwable) {
                        XposedBridge.log("[SwipTaskTool] Cannot identify clean policy: $t")
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    // 系统清理方法返回后恢复外层范围，再异步处理本次实际移除的包。
                    @Suppress("UNCHECKED_CAST")
                    val previous = param.getObjectExtra("previousScope") as? CleanScopeTracker.Scope<Context>
                    val scope = cleanScopes.exit(previous)
                    if (param.hasThrowable()) {
                        XposedBridge.log("[SwipTaskTool] System clean failed: ${param.throwable}")
                        return
                    }
                    scope?.removedPackages?.forEach { (packageName, context) ->
                        XposedBridge.log("[SwipTaskTool] User clean: package=$packageName systemClearAll=${scope.systemClearAll}")
                        onTaskRemoved(context, packageName, scope.systemClearAll)
                    }
                }
            }

            unhooks += XposedBridge.hookMethod(
                XposedHelpers.findMethodExact(cleaner, "handleSwipeKill", config),
                sceneHook(false, swipePolicy)
            )
            unhooks += XposedBridge.hookMethod(
                XposedHelpers.findMethodExact(cleaner, "handleKillAll", config),
                sceneHook(true, clearAllPolicy)
            )
            unhooks += XposedBridge.hookMethod(
                XposedHelpers.findMethodExact(recentTasks, "remove", task),
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        // 只接受同线程中已识别清理场景内的移除；普通任务销毁直接忽略。
                        if (!cleanScopes.isActive()) return
                        try {
                            val pkgName = extractPackageNameFromTask(param.args[0]) ?: return
                            val service = XposedHelpers.getObjectField(param.thisObject, "mService")
                            val context = getContextFromService(service) ?: return
                            param.setObjectExtra("package", pkgName)
                            param.setObjectExtra("context", context)
                        } catch (t: Throwable) {
                            XposedBridge.log("[SwipTaskTool] Cannot identify removed task: $t")
                        }
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        // 仅在 remove 正常返回后记录，避免异常时执行清理序列。
                        if (param.hasThrowable()) return
                        val pkgName = param.getObjectExtra("package") as? String ?: return
                        val context = param.getObjectExtra("context") as? Context ?: return
                        cleanScopes.record(pkgName, context)
                    }
                }
            )
            XposedBridge.log("[SwipTaskTool] Hooked HyperOS swipe and clear-all task removal")
        } catch (t: Throwable) {
            // 三个 Hook 必须配套生效；不支持的系统不得退回宽泛的任务移除监听。
            unhooks.forEach { it.unhook() }
            XposedBridge.log("[SwipTaskTool] Unsupported system clean hooks; automatic cleanup disabled: $t")
        }
    }

    // 历史备选 Hook，覆盖普通任务销毁，目前有意保持禁用。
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

    private fun onTaskRemoved(context: Context, packageName: String, systemClearAll: Boolean = false) {
        // 配置读取和事件序列可能阻塞，不在系统清理线程执行。
        executor.execute {
            try {
                val uri = ConfigContentProvider.CONTENT_URI
                if (systemClearAll) {
                    // 仅影响系统一键清理；读取失败时跳过，避免意外执行。
                    val settings = context.contentResolver.call(
                        uri, ConfigContentProvider.METHOD_GET_SYSTEM_ONE_KEY_CLEAN, null, null
                    )
                    if (settings == null || !settings.containsKey(ConfigContentProvider.RESULT_SYSTEM_ONE_KEY_CLEAN)) {
                        XposedBridge.log("[SwipTaskTool] Cannot read system clear-all setting; skipping $packageName")
                        return@execute
                    }
                    if (!settings.getBoolean(ConfigContentProvider.RESULT_SYSTEM_ONE_KEY_CLEAN)) {
                        XposedBridge.log("[SwipTaskTool] System clear-all sequence disabled; skipping $packageName")
                        return@execute
                    }
                }
                val isExcludedBundle = context.contentResolver.call(
                    uri,
                    ConfigContentProvider.METHOD_IS_EXCLUDED,
                    packageName,
                    null
                )
                if (isExcludedBundle == null || !isExcludedBundle.containsKey(ConfigContentProvider.RESULT_IS_EXCLUDED)) {
                    XposedBridge.log("[SwipTaskTool] Cannot read exclusion for $packageName; skipping")
                    return@execute
                }
                val isExcluded = isExcludedBundle.getBoolean(ConfigContentProvider.RESULT_IS_EXCLUDED)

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

    // 历史兼容性 Hook，当前未启用，也不参与清理事件的识别。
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
