@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.padesco.downloader

import android.content.Context
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

object ShortsCache {
    private const val LIMIT = 80L * 1024L * 1024L
    private const val WARM_BYTES = 700L * 1024L

    private var cache: SimpleCache? = null

    @Synchronized
    private fun get(context: Context): SimpleCache {
        cache?.let { return it }
        val app = context.applicationContext
        val made = SimpleCache(File(app.cacheDir, "shorts"), LeastRecentlyUsedCacheEvictor(LIMIT), StandaloneDatabaseProvider(app))
        cache = made
        return made
    }

    fun factory(context: Context): CacheDataSource.Factory {
        val upstream = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10000)
            .setReadTimeoutMs(15000)
        return CacheDataSource.Factory()
            .setCache(get(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun warm(context: Context, url: String) {
        if (url.contains(".m3u8")) return
        try {
            val source = factory(context).createDataSource()
            CacheWriter(source, DataSpec(Uri.parse(url), 0L, WARM_BYTES), null, null).cache()
        } catch (e: Exception) {
        } catch (e: LinkageError) {
        }
    }
}
