package com.tjhost.app.swiptasktool.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors

class CleanScopeTrackerTest {
    @Test
    fun recordsOnlyWithinScopeAndDeduplicatesPackages() {
        val tracker = CleanScopeTracker<Int>()
        tracker.record("outside", 1)
        val previous = tracker.enter(true)
        tracker.record("app", 2)
        tracker.record("app", 3)
        val result = tracker.exit(previous)!!

        assertTrue(result.systemClearAll)
        assertEquals(mapOf("app" to 2), result.removedPackages)
        assertFalse(tracker.isActive())
    }

    @Test
    fun nestedUnrecognizedCleanDoesNotLeakIntoOuterScope() {
        val tracker = CleanScopeTracker<Int>()
        val outer = tracker.enter(false)
        tracker.record("before", 1)
        val inner = tracker.enter(null)
        tracker.record("ignored", 2)
        assertNull(tracker.exit(inner))
        tracker.record("after", 3)
        val result = tracker.exit(outer)!!

        assertFalse(result.systemClearAll)
        assertEquals(mapOf("before" to 1, "after" to 3), result.removedPackages)
    }

    @Test
    fun scopesAreThreadLocal() {
        val tracker = CleanScopeTracker<Int>()
        val previous = tracker.enter(false)
        val executor = Executors.newSingleThreadExecutor()
        try {
            executor.submit { tracker.record("other-thread", 1) }.get()
            assertTrue(tracker.exit(previous)!!.removedPackages.isEmpty())
        } finally {
            executor.shutdown()
        }
    }
}
