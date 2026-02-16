package org.unchiujar.umbra2.testing

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

class UmbraTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: android.os.Bundle?) {
        setTestHooks()
        super.onCreate(arguments)
    }

    override fun newApplication(cl: ClassLoader?, className: String?, context: Context?): Application {
        setTestHooks()
        return super.newApplication(cl, className, context)
    }

    private fun setTestHooks() {
        UmbraTestHooks.skipMapInit = true
        UmbraTestHooks.skipLocationService = true
        UmbraTestHooks.skipRateDialog = true
        UmbraTestHooks.skipLocationUpdates = true
    }
}
