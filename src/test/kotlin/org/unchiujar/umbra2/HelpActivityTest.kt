package org.unchiujar.umbra2

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.arrayContaining
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.unchiujar.umbra2.activities.Help
import org.unchiujar.umbra2.testing.UmbraTestHooks

@RunWith(RobolectricTestRunner::class)
class HelpActivityTest {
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
    fun feedbackButtonLaunchesChooserWithEmailIntent() {
        val activity = Robolectric.buildActivity(Help::class.java).create().get()
        val feedbackButton = activity.findViewById<android.widget.Button>(R.id.feedback_btn)
        feedbackButton.performClick()

        val chooser = shadowOf(activity).nextStartedActivity
        assertThat(chooser, notNullValue())
        assertThat(chooser.action, equalTo(Intent.ACTION_CHOOSER))

        val inner = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertThat(inner, notNullValue())
        assertThat(inner?.action, equalTo(Intent.ACTION_SEND))
        assertThat(
            inner?.getStringArrayExtra(Intent.EXTRA_EMAIL),
            arrayContaining(
                ApplicationProvider.getApplicationContext<android.content.Context>()
                    .getString(R.string.feedback_email)
            )
        )
    }
}
