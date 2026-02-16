package org.unchiujar.umbra2.testing

import java.util.concurrent.atomic.AtomicInteger

object UmbraTestHooks {
    @Volatile
    var skipMapInit: Boolean = false

    @Volatile
    var skipLocationService: Boolean = false

    @Volatile
    var skipRateDialog: Boolean = false

    @Volatile
    var skipLocationUpdates: Boolean = false
}

object UmbraIdling {
    private val counter = AtomicInteger(0)

    fun increment() {
        counter.incrementAndGet()
    }

    fun decrement() {
        val current = counter.decrementAndGet()
        if (current < 0) {
            counter.set(0)
        }
    }

    fun isIdle(): Boolean = counter.get() == 0
}
