package org.unchiujar.umbra2.testing

import androidx.test.espresso.IdlingResource

class UmbraIdlingResource : IdlingResource {
    private var callback: IdlingResource.ResourceCallback? = null

    override fun getName(): String = "UmbraIdlingResource"

    override fun isIdleNow(): Boolean {
        val idle = UmbraIdling.isIdle()
        if (idle) {
            callback?.onTransitionToIdle()
        }
        return idle
    }

    override fun registerIdleTransitionCallback(callback: IdlingResource.ResourceCallback) {
        this.callback = callback
    }
}
