package org.unchiujar.umbra2.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.preference.PreferenceManager
import androidx.core.content.ContextCompat
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.activities.FogOfExplore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LOGGER.info("Umbra boot receiver called {}", intent)
        if (Intent.ACTION_BOOT_COMPLETED == intent.action) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val startAtBoot = prefs.getBoolean("org.unchiujar.umbra.settings.boot_start", false)
            LOGGER.debug("Starting at boot {}", startAtBoot)
            if (!startAtBoot) {
                return
            }
            val serviceIntent = Intent(context, LocationService::class.java).apply {
                action = FogOfExplore.SERVICE_INTENT_NAME
            }
            ContextCompat.startForegroundService(context, serviceIntent)
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(BootReceiver::class.java)
    }
}
