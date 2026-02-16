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

package org.unchiujar.umbra2.preferences

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.util.AttributeSet
import androidx.core.content.FileProvider
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.unchiujar.umbra2.R
import org.unchiujar.umbra2.backend.LocationRecorder
import org.unchiujar.umbra2.io.GpxExporter
import org.unchiujar.umbra2.testing.UmbraIdling
import java.io.File
import java.io.FileOutputStream

class ExportDataPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {
    private val logger = LoggerFactory.getLogger(ExportDataPreference::class.java)
    private val appContext = context

    init {
        onPreferenceClickListener = OnPreferenceClickListener {
            exportData()
            true
        }
    }

    private fun exportData() {
        val lifecycleOwner = appContext as? LifecycleOwner
        if (lifecycleOwner == null) {
            logger.warn("Context is not a LifecycleOwner; export aborted")
            return
        }

        UmbraIdling.increment()

        val progress = ProgressDialog(appContext).apply {
            setCancelable(false)
            setMax(100)
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            setMessage(appContext.getString(R.string.exporting_locations))
            show()
        }

        lifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val recorder = LocationRecorder(appContext)
                val locations = recorder.selectAll()
                val noOfLocations = locations.size
                logger.debug("Loaded {} locations from database .", noOfLocations)
                withContext(Dispatchers.Main) {
                    progress.max = noOfLocations
                }

                val exporter = GpxExporter()
                val exportDir = appContext.filesDir
                val exported = File(exportDir, "umbra_${System.currentTimeMillis()}_.gpx")
                exported.createNewFile()

                exporter.prepare(FileOutputStream(exported))
                exporter.writeHeader()
                if (noOfLocations > 0) {
                    exporter.writeBeginTrack(locations.first())
                    exporter.writeOpenSegment()
                    var written = 0
                    for (location in locations) {
                        exporter.writeLocation(location)
                        if (written % 5 == 0) {
                            withContext(Dispatchers.Main) {
                                progress.incrementProgressBy(1)
                            }
                        }
                        written++
                    }
                    exporter.writeCloseSegment()
                    exporter.writeEndTrack(locations.last())
                }
                exporter.writeFooter()
                exporter.close()

                withContext(Dispatchers.Main) {
                    progress.dismiss()
                    showExportDialog(exported)
                }
            } finally {
                UmbraIdling.decrement()
            }
        }
    }

    private fun showExportDialog(exported: File) {
        val exportPlace = "Data exported to ${exported.absolutePath}"
        AlertDialog.Builder(appContext)
            .setCancelable(true)
            .setIcon(android.R.drawable.ic_dialog_info)
            .setMessage("$exportPlace Do you want to share or send the exported file ?")
            .setTitle("Share exported data")
            .setPositiveButton(R.string.no) { dialog, _ -> dialog.dismiss() }
            .setNegativeButton(R.string.share_file) { dialog, _ ->
                dialog.dismiss()
                shareExportedFile(exported)
            }
            .setOnCancelListener { dialog -> dialog.dismiss() }
            .create()
            .show()
    }

    private fun shareExportedFile(exported: File) {
        val uri: Uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            exported
        )
        val intent = Intent(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, appContext.getString(R.string.share_data))
            .putExtra(Intent.EXTRA_TEXT, "Umbra data")
            .setType("application/gpx+xml")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

        appContext.startActivity(Intent.createChooser(intent, "Share Umbra data."))
    }
}
