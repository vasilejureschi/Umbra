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
 */

package org.unchiujar.umbra2.activities

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger

/**
 * Temporary diagnostic for the high-frequency getPackageName() ("Kumiho") log
 * spam: counts getPackageName() calls made through our contexts and logs one
 * caller stack trace per second under the tag "PkgNameTripwire". Debug builds
 * only; release builds get the original context back untouched.
 */
fun wrapWithPackageNameTripwire(base: Context): Context {
    val debuggable = base.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    if (!debuggable) {
        return base
    }
    return object : ContextWrapper(base) {
        private val count = AtomicInteger()

        @Volatile
        private var lastLogMs = 0L

        override fun getPackageName(): String {
            val calls = count.incrementAndGet()
            val now = SystemClock.elapsedRealtime()
            if (now - lastLogMs > 1000) {
                lastLogMs = now
                Log.w("PkgNameTripwire", "getPackageName calls so far: $calls", Throwable())
            }
            return super.getPackageName()
        }
    }
}
