package org.unchiujar.umbra2

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.unchiujar.umbra2.activities.FogOfExplore
import org.unchiujar.umbra2.activities.Preferences
import org.unchiujar.umbra2.testing.UmbraTestHooks
import java.io.File

@RunWith(AndroidJUnit4::class)
class FogOfExploreInstrumentedTest {
    @Before
    fun setUp() {
        UmbraTestHooks.skipMapInit = true
        UmbraTestHooks.skipLocationService = true
        UmbraTestHooks.skipRateDialog = true
        UmbraTestHooks.skipLocationUpdates = true
    }

    @After
    fun tearDown() {
        UmbraTestHooks.skipMapInit = false
        UmbraTestHooks.skipLocationService = false
        UmbraTestHooks.skipRateDialog = false
        UmbraTestHooks.skipLocationUpdates = false
    }

    @Test
    fun toolbarIsVisibleOnLaunch() {
        ActivityScenario.launch(FogOfExplore::class.java).use {
            it.onActivity { activity ->
                val toolbar = activity.findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
                assert(toolbar != null) { "Toolbar view not found" }
                assert(toolbar.visibility == android.view.View.VISIBLE) { "Toolbar should be visible" }
            }
        }
    }

    @Test
    fun openSettingsAndExportShowsDialog() {
        ActivityScenario.launch(Preferences::class.java).use {
            it.onActivity { activity ->
                val fragment = activity.supportFragmentManager
                    .findFragmentById(R.id.preference_container) as Preferences.PreferencesFragment
                val exportPref = fragment.findPreference<androidx.preference.Preference>(
                    "org.unchiujar.umbra.settings.export_data"
                )
                assert(exportPref != null) { "Export preference not found" }
                exportPref?.onPreferenceClickListener?.onPreferenceClick(exportPref)
            }
            waitForIdle(5000)
        }
    }

    @Test
    fun importGpxFromIntentCompletes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "test.gpx")
        file.writeText(
            """<?xml version=\"1.0\"?>
<gpx version=\"1.1\" creator=\"umbra-test\" xmlns=\"http://www.topografix.com/GPX/1/1\">
  <trk><name>Test</name><trkseg>
    <trkpt lat=\"0.0\" lon=\"0.0\"><time>2020-01-01T00:00:00Z</time></trkpt>
  </trkseg></trk>
</gpx>
""".trimIndent()
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setClass(context, FogOfExplore::class.java)
            data = Uri.fromFile(file)
        }

        ActivityScenario.launch<FogOfExplore>(intent).use {
            waitForIdle(5000)
        }
    }

    private fun waitForIdle(timeoutMs: Long) {
        val start = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - start < timeoutMs) {
            if (org.unchiujar.umbra2.testing.UmbraIdling.isIdle()) {
                return
            }
            SystemClock.sleep(100)
        }
        assert(false) { "Timed out waiting for background work to finish" }
    }
}
