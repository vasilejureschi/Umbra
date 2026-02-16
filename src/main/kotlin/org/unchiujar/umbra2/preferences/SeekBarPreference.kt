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

import android.content.Context
import android.content.res.TypedArray
import android.util.AttributeSet
import android.util.Log
import android.view.ViewGroup
import android.view.ViewParent
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.SeekBar
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import org.unchiujar.umbra2.R

class SeekBarPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs),
    SeekBar.OnSeekBarChangeListener {
    private val maxValue = attrs?.getAttributeIntValue(ANDROIDNS, "max", 255) ?: 255
    private var currentValue = DEFAULT_VALUE
    private val seekBar = SeekBar(context, attrs).apply {
        max = maxValue
        setOnSeekBarChangeListener(this@SeekBarPreference)
    }
    private var image: ImageView? = null

    init {
        layoutResource = R.layout.seek_transparency
        Log.d(TAG, "Fog transparency seek bar initialized.$seekBar")
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        Log.d(TAG, "Binding view...")
        val newContainer = holder.itemView.findViewById(R.id.seekBarPrefBarContainer) as ViewGroup
        val oldContainer: ViewParent? = seekBar.parent

        if (oldContainer != newContainer) {
            if (oldContainer != null) {
                (oldContainer as ViewGroup).removeView(seekBar)
            }
            newContainer.removeAllViews()
            newContainer.addView(
                seekBar,
                ViewGroup.LayoutParams(-1, -2)
            )
        }
        updateView(holder.itemView)
    }

    private fun updateView(view: android.view.View) {
        Log.d(TAG, "Updating view, transparency value is $currentValue")
        val layout = view as RelativeLayout
        image = layout.findViewById(R.id.transparency) as ImageView
        @Suppress("DEPRECATION")
        image?.setAlpha(currentValue)
        seekBar.progress = currentValue
    }

    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        Log.d(TAG, "Progress changed...")
        currentValue = progress
        @Suppress("DEPRECATION")
        image?.setAlpha(progress)
        persistInt(progress)
    }

    override fun onStartTrackingTouch(seekBar: SeekBar) {
        // NO-OP
    }

    override fun onStopTrackingTouch(seekBar: SeekBar) {
        notifyChanged()
    }

    override fun onGetDefaultValue(a: TypedArray, index: Int): Any {
        return a.getInt(index, DEFAULT_VALUE)
    }

    override fun onSetInitialValue(defaultValue: Any?) {
        currentValue = if (defaultValue is Int) {
            if (getPersistedInt(DEFAULT_VALUE) == DEFAULT_VALUE) {
                persistInt(defaultValue)
                defaultValue
            } else {
                getPersistedInt(DEFAULT_VALUE)
            }
        } else {
            getPersistedInt(DEFAULT_VALUE)
        }
    }

    companion object {
        private val TAG = SeekBarPreference::class.java.name
        private const val ANDROIDNS = "http://schemas.android.com/apk/res/android"
        private const val DEFAULT_VALUE = 50
    }
}
