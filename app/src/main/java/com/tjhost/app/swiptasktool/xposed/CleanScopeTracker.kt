package com.tjhost.app.swiptasktool.xposed

internal class CleanScopeTracker<T> {
    class Scope<T>(val systemClearAll: Boolean) {
        // 一次清理中同一包可能对应多个任务，只执行一次序列。
        val removedPackages = linkedMapOf<String, T>()
    }

    // 系统场景方法和其同步任务移除发生在同一线程，避免将其他线程的移除归入当前清理。
    private val current = ThreadLocal<Scope<T>>()

    // null 表示暂时屏蔽当前范围；返回值供退出嵌套调用时恢复。
    fun enter(systemClearAll: Boolean?): Scope<T>? {
        val previous = current.get()
        if (systemClearAll == null) current.remove() else current.set(Scope(systemClearAll))
        return previous
    }

    fun isActive(): Boolean = current.get() != null

    fun record(packageName: String, value: T) {
        current.get()?.removedPackages?.putIfAbsent(packageName, value)
    }

    fun exit(previous: Scope<T>?): Scope<T>? {
        val completed = current.get()
        if (previous == null) current.remove() else current.set(previous)
        return completed
    }
}
