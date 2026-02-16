package org.unchiujar.umbra2

import android.content.Intent
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.unchiujar.umbra2.activities.FogOfExplore
import org.unchiujar.umbra2.testing.UmbraTestHooks
import org.robolectric.fakes.RoboMenuItem

@RunWith(RobolectricTestRunner::class)
class FogOfExploreMenuTest {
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
    fun shareAppMenuLaunchesSendIntent() {
        val activity = Robolectric.buildActivity(FogOfExplore::class.java).create().get()
        activity.onOptionsItemSelected(RoboMenuItem(R.id.share_app))

        val intent = shadowOf(activity).nextStartedActivity
        assertThat(intent, notNullValue())
        assertThat(intent.action, equalTo(Intent.ACTION_SEND))
        assertThat(intent.type, equalTo("text/plain"))
    }
}
