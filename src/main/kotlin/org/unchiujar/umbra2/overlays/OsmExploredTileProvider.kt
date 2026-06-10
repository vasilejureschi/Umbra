package org.unchiujar.umbra2.overlays

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.tileprovider.modules.IFilesystemCache
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex

class OsmExploredTileProvider(
    context: Context,
    private val exploredProvider: ExploredTileProvider
) : MapTileProviderBase(TileSourceFactory.DEFAULT_TILE_SOURCE) {
    private val resources = context.resources
    private val tileWriter = NoopFilesystemCache

    override fun getMapTile(pMapTileIndex: Long): Drawable? {
        val zoom = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val bitmap = exploredProvider.getBitmapTile(x, y, zoom, allowAsync = true)
        return BitmapDrawable(resources, bitmap)
    }

    override fun getMinimumZoomLevel(): Int = getTileSource().minimumZoomLevel

    override fun getMaximumZoomLevel(): Int = getTileSource().maximumZoomLevel

    override fun getTileWriter(): IFilesystemCache = tileWriter

    override fun getQueueSize(): Long = 0L

    override fun setTileSource(pTileSource: ITileSource) {
        super.setTileSource(pTileSource)
    }

    private object NoopFilesystemCache : IFilesystemCache {
        override fun saveFile(
            pTileSource: ITileSource,
            pMapTileIndex: Long,
            pTileStream: java.io.InputStream,
            pExpirationTime: Long?
        ): Boolean = false

        override fun exists(pTileSource: ITileSource, pMapTileIndex: Long): Boolean = false

        override fun onDetach() {
            // NO-OP
        }

        override fun remove(pTileSource: ITileSource, pMapTileIndex: Long): Boolean = false

        override fun getExpirationTimestamp(pTileSource: ITileSource, pMapTileIndex: Long): Long? = null

        override fun loadTile(pTileSource: ITileSource, pMapTileIndex: Long): Drawable? = null
    }
}
