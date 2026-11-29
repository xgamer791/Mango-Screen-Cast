package com.mangoscreencast.tv.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Mango asks the TV's shell to delete an app or put one back, and how it reads what the shell says. */
class RemovalCommandsTest {
    @Test
    fun anUpdatedAppTheTvCameWithLosesItsUpdatesThenGoesForThisUser() {
        assertEquals(listOf("pm uninstall-system-updates com.google.android.youtube.tv", "pm uninstall --user 0 com.google.android.youtube.tv"),
            RemovalCommands.delete("com.google.android.youtube.tv", builtIn = true, updated = true, user = 0))
    }

    @Test
    fun oneNeverUpdatedJustGoesForThisUser() {
        assertEquals(listOf("pm uninstall --user 10 com.vt.tv.tvcenter"),
            RemovalCommands.delete("com.vt.tv.tvcenter", builtIn = true, updated = false, user = 10))
    }

    @Test
    fun anyOtherAppIsUninstalled() {
        assertEquals(listOf("pm uninstall com.hulu.livingroomplus"), RemovalCommands.delete("com.hulu.livingroomplus", builtIn = false, updated = false, user = 0))
    }

    @Test
    fun puttingBackInstallsTheTvsOwnCopy() {
        assertEquals("cmd package install-existing --user 0 com.netflix.ninja", RemovalCommands.putBack("com.netflix.ninja", 0))
    }

    @Test
    fun onlyPackageNamesGoIntoACommand() {
        for (name in listOf("com.x; reboot", "com.x && rm -rf /", "com", "com.x\nreboot", "\$(reboot).x", "com.x y")) {
            assertFalse(name, RemovalCommands.isPackage(name))
            assertTrue(name, runCatching { RemovalCommands.delete(name, builtIn = false, updated = false, user = 0) }.isFailure)
            assertTrue(name, runCatching { RemovalCommands.putBack(name, 0) }.isFailure)
        }
        assertTrue(RemovalCommands.isPackage("com.google.android.youtube.tv"))
        assertTrue(RemovalCommands.isPackage("com.retroarch.ra32"))
    }

    @Test
    fun readingTheShell() {
        assertTrue(RemovalCommands.deleted("Success"))
        assertFalse(RemovalCommands.deleted("Failure [DELETE_FAILED_INTERNAL_ERROR]"))
        assertEquals("DELETE_FAILED_INTERNAL_ERROR", RemovalCommands.why("Failure [DELETE_FAILED_INTERNAL_ERROR]"))
        assertTrue(RemovalCommands.putBack("Package com.netflix.ninja installed for user: 0"))
        assertFalse(RemovalCommands.putBack("Package com.netflix.ninja doesn't exist"))
        assertEquals("Package com.x doesn't exist", RemovalCommands.why("Package com.x doesn't exist\n"))
        assertEquals("no answer", RemovalCommands.why(""))
    }
}
