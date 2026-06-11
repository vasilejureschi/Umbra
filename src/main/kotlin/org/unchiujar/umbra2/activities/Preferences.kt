/*
 * This file is part of Umbra.
 *
 *     Umbra is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Umbra is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with Umbra.  If not, see <http://www.gnu.org/licenses/>.
 *
 *     Copyright (c) 2011 Vasile Jureschi <vasile.jureschi@gmail.com>.
 *     All rights reserved. This program and the accompanying materials
 *     are made available under the terms of the GNU Public License v3.0
 *     which accompanies this distribution, and is available at
 *
 *    http://www.gnu.org/licenses/gpl-3.0.html
 *
 *     Contributors:
 *        Vasile Jureschi <vasile.jureschi@gmail.com> - initial API and implementation
 *        Yen-Liang, Shen - Simplified Chinese and Traditional Chinese translations
 */

package org.unchiujar.umbra2.activities

import android.app.ProgressDialog
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.R
import org.unchiujar.umbra2.databinding.ActivityPreferencesBinding
import org.unchiujar.umbra2.io.GpxImporter
import org.unchiujar.umbra2.testing.UmbraIdling
import org.xml.sax.SAXException
import java.io.IOException
import javax.xml.parsers.ParserConfigurationException

class Preferences : AppCompatActivity() {
    private lateinit var binding: ActivityPreferencesBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPreferencesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyEdgeToEdgeInsets(binding.root)

        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.preference_container, PreferencesFragment())
                .commit()
        }
    }

    class PreferencesFragment : PreferenceFragmentCompat() {
        private val logger = LoggerFactory.getLogger(Preferences::class.java)

        private val openDocumentLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            if (uri != null) {
                importGpx(uri)
            }
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.preferences, rootKey)
            val preference = findPreference<Preference>(IMPORT_DATA)
            preference?.onPreferenceClickListener = Preference.OnPreferenceClickListener {
                openDocumentLauncher.launch(arrayOf("application/gpx+xml", "application/octet-stream", "*/*"))
                true
            }
        }

        private fun importGpx(uri: Uri) {
            UmbraIdling.increment()
            val progress = ProgressDialog(requireContext()).apply {
                setCancelable(false)
                setProgressStyle(ProgressDialog.STYLE_SPINNER)
                setMessage(getString(R.string.importing_locations))
                show()
            }

            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                val cache = (requireActivity().application as UmbraApplication).cache
                try {
                    requireContext().contentResolver.openInputStream(uri)?.use { inputStream ->
                        cache.insert(GpxImporter.importGPXFile(inputStream))
                    }
                } catch (e: ParserConfigurationException) {
                    logger.error("Error parsing file", e)
                } catch (e: SAXException) {
                    logger.error("Error parsing file", e)
                } catch (e: IOException) {
                    logger.error("Error reading file", e)
                } finally {
                    withContext(Dispatchers.Main) {
                        progress.dismiss()
                    }
                    UmbraIdling.decrement()
                }
            }
        }
    }

    companion object {
        const val TRANSPARENCY = "org.unchiujar.umbra.settings.transparency"
        const val UMBRA_PREFS = "org.unchiujar.umbra.settings"
        const val MEASUREMENT_SYSTEM = "org.unchiujar.umbra.settings.measurement"
        const val ANIMATE = "org.unchiujar.umbra.settings.animate"
        const val DRIVE_MODE = "org.unchiujar.umbra.settings.update_mode"
        const val IMPORT_DATA = "org.unchiujar.umbra.settings.import_data"
        const val FULLSCREEN = "org.unchiujar.umbra.settings.fullscreen"
        const val NOTIFICATION = "org.unchiujar.umbra.settings.notification"
    }
}
