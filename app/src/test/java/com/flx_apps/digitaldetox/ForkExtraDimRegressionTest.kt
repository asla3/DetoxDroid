package com.flx_apps.digitaldetox

import android.Manifest
import android.app.Application
import android.provider.Settings
import android.os.Looper
import com.flx_apps.digitaldetox.features.EXTRA_DIM
import com.flx_apps.digitaldetox.feature_types.AppExceptionListType
import com.flx_apps.digitaldetox.features.DISPLAY_DALTONIZER
import com.flx_apps.digitaldetox.features.DISPLAY_DALTONIZER_ENABLED
import com.flx_apps.digitaldetox.features.GrayscaleAppsFeature
import com.flx_apps.digitaldetox.features.ScreenFilterMode
import com.flx_apps.digitaldetox.rules.RuleGroup
import com.flx_apps.digitaldetox.rules.RuleGroups
import com.flx_apps.digitaldetox.util.AccessibilityEventUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// A plain Application: DetoxDroid's own hands the display filters back on a thread of its own when
// the service is off, which it is here, and that thread would race the test for the same settings.
@Config(application = Application::class, sdk = [34], shadows = [RefusingExtraDimSecure::class])
class ForkExtraDimRegressionTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val resolver get() = context.contentResolver
    private val listed = "com.example.feed"
    private val unlisted = "com.example.maps"
    private lateinit var group: RuleGroup

    private val pending = java.util.ArrayDeque<Pair<String, (Boolean, String) -> Unit>>()
    private var shellAvailable = true
    private lateinit var originalAvailable: () -> Boolean
    private lateinit var originalExecute: (String, (Boolean, String) -> Unit) -> Unit

    @Before
    fun setUp() {
        DetoxDroidApplication.appContext = context
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        Settings.Secure.putInt(resolver, DISPLAY_DALTONIZER_ENABLED, 0)
        Settings.Secure.putInt(resolver, DISPLAY_DALTONIZER, -1)
        GrayscaleAppsFeature.screenFilterMode = ScreenFilterMode.OFF
        GrayscaleAppsFeature.systemGrayscale = true
        GrayscaleAppsFeature.extraDimRefusedOnBuild = ""
        GrayscaleAppsFeature.extraDim = true
        originalAvailable = GrayscaleAppsFeature.extraDimShellAvailable
        originalExecute = GrayscaleAppsFeature.extraDimShellExecute
        GrayscaleAppsFeature.extraDimShellAvailable = { shellAvailable }
        GrayscaleAppsFeature.extraDimShellExecute = { command, callback -> pending.add(command to callback) }
        group = RuleGroups.create {
            name = "Gray"
            appExceptions = setOf(listed)
            appExceptionListType = AppExceptionListType.ONLY_LIST
            grayAfterMs = 0L
        }
    }

    @After
    fun tearDown() {
        GrayscaleAppsFeature.onPause(context)
        while (pending.isNotEmpty()) completeNext()
        GrayscaleAppsFeature.extraDimShellAvailable = originalAvailable
        GrayscaleAppsFeature.extraDimShellExecute = originalExecute
        RuleGroups.delete(group.id)
        GrayscaleAppsFeature.screenFilterMode = ScreenFilterMode.AUTO
        GrayscaleAppsFeature.extraDim = true
        GrayscaleAppsFeature.extraDimRefusedOnBuild = ""
    }

    private fun open(packageName: String) =
        GrayscaleAppsFeature.onAppOpened(context, packageName, AccessibilityEventUtil.createEvent())

    private fun filterEnabled() = Settings.Secure.getInt(resolver, DISPLAY_DALTONIZER_ENABLED, 0)
    private fun filterMode() = Settings.Secure.getInt(resolver, DISPLAY_DALTONIZER, -1)

    private fun completeNext(success: Boolean = true): String {
        val (command, callback) = pending.removeFirst()
        callback(success, if (success) "" else "simulated failure")
        shadowOf(Looper.getMainLooper()).idle()
        return command
    }

    @Test
    fun hiddenSettingUsesShizukuAndRestoresGrayscaleAndDimOnExit() {
        GrayscaleAppsFeature.onStart(context)
        assertEquals("settings put secure $EXTRA_DIM 0", completeNext())
        assertFalse(GrayscaleAppsFeature.isExtraDimRefused)
        open(listed)
        assertEquals(1, filterEnabled())
        assertEquals(0, filterMode())
        assertEquals("settings put secure $EXTRA_DIM 1", completeNext())
        open(unlisted)
        assertEquals(0, filterEnabled())
        assertEquals("settings put secure $EXTRA_DIM 0", completeNext())
        assertTrue(pending.isEmpty())
    }

    @Test
    fun leavingWhileShellEnableIsPendingQueuesDisable() {
        GrayscaleAppsFeature.onStart(context)
        completeNext()
        open(listed)
        open(unlisted)
        assertEquals(0, filterEnabled())
        assertEquals(1, pending.size)
        assertEquals("settings put secure $EXTRA_DIM 1", completeNext())
        assertEquals("settings put secure $EXTRA_DIM 0", completeNext())
        assertTrue(pending.isEmpty())
    }

    @Test
    fun unavailableShizukuDoesNotPreventGrayscale() {
        shellAvailable = false
        GrayscaleAppsFeature.onStart(context)
        open(listed)
        assertTrue(GrayscaleAppsFeature.isExtraDimRefused)
        assertEquals(1, filterEnabled())
        assertTrue(pending.isEmpty())
        open(unlisted)
        assertEquals(0, filterEnabled())
    }
}
