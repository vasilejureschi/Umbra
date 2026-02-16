package org.unchiujar.umbra2

import androidx.preference.CheckBoxPreference
import androidx.preference.PreferenceManager
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.unchiujar.umbra2.activities.Preferences
import org.unchiujar.umbra2.testing.UmbraTestHooks

@RunWith(RobolectricTestRunner::class)
class PreferencesActivityTest {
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
    fun fullscreenPreferenceTogglesValue() {
        val activity = Robolectric.buildActivity(Preferences::class.java).create().get()
        activity.supportFragmentManager.executePendingTransactions()
        val fragment = activity.supportFragmentManager.findFragmentById(R.id.preference_container)
            as Preferences.PreferencesFragment
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        val fullscreen = fragment.findPreference<CheckBoxPreference>(Preferences.FULLSCREEN)

        assertThat(prefs.getBoolean(Preferences.FULLSCREEN, false), equalTo(false))
        fullscreen?.performClick()
        assertThat(prefs.getBoolean(Preferences.FULLSCREEN, false), equalTo(true))
    }
}
