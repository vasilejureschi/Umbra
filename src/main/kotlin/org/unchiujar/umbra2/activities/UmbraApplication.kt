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

import android.app.Application
import android.content.Context
import org.unchiujar.umbra2.backend.ExploredProvider
import org.unchiujar.umbra2.backend.LocationVolatileRecorder
import org.unchiujar.umbra2.backend.VisitedAreaCache
import org.unchiujar.umbra2.testing.UmbraTestHooks

class UmbraApplication : Application() {
    lateinit var cache: ExploredProvider
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(wrapWithPackageNameTripwire(base))
    }

    override fun onCreate() {
        super.onCreate()
        cache = if (UmbraTestHooks.skipLocationService) {
            LocationVolatileRecorder.getInstance()
        } else {
            VisitedAreaCache(this)
        }
    }

    fun setCache(cache: ExploredProvider) {
        this.cache = cache
    }
}
