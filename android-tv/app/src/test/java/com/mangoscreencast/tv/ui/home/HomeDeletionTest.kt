package com.mangoscreencast.tv.ui.home

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Remove Apps deletes each picked tile as Delete App would: the uninstaller, the TV's shell, or off Home. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HomeDeletionTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Before
    fun apps() {
        fun install(name: String, flags: Int) = shadowOf(context.packageManager).installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply { packageName = name; this.flags = flags }
        })
        install("com.example.app", 0)
        install("com.example.builtin", ApplicationInfo.FLAG_SYSTEM)
    }

    private val keys = listOf("page:SPORTS", "pkg:com.example.app", "pkg:com.example.builtin", "pkg:com.example.gone")

    @Test
    fun beforePairingAnAppGoesThroughTheUninstallerAndABuiltInOnePairsFirst() {
        assertEquals(
            listOf(
                HomeDeletion.Step.OffHome("page:SPORTS"),
                HomeDeletion.Step.Uninstaller("pkg:com.example.app", "com.example.app"),
                HomeDeletion.Step.PairFirst("pkg:com.example.builtin", "com.example.builtin"),
                HomeDeletion.Step.OffHome("pkg:com.example.gone"),
            ),
            HomeDeletion.steps(context, keys, paired = false),
        )
    }

    @Test
    fun pairedTheTvsShellDeletesEveryApp() {
        assertEquals(
            listOf(
                HomeDeletion.Step.OffHome("page:SPORTS"),
                HomeDeletion.Step.Shell("pkg:com.example.app", "com.example.app"),
                HomeDeletion.Step.Shell("pkg:com.example.builtin", "com.example.builtin"),
                HomeDeletion.Step.OffHome("pkg:com.example.gone"),
            ),
            HomeDeletion.steps(context, keys, paired = true),
        )
    }
}
