package org.unchiujar.umbra2.debug

import android.util.Log

object MethodTimingLogger {
    private const val TAG = "UmbraMethodTiming"

    @JvmStatic
    fun log(className: String, methodName: String, elapsedNanos: Long) {
        val micros = elapsedNanos / 1000
        val threadName = Thread.currentThread().name
        Log.i(TAG, "$threadName $className#$methodName ${micros}us")
    }
}
