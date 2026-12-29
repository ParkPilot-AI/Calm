package com.parkpilot.calm.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.parkpilot.calm.BuildConfig
import java.io.File

/**
 * The one disk cache in the process (SimpleCache allows only one instance per folder), and the
 * data sources that read through it.
 *
 * Loops live in noBackupFilesDir rather than cacheDir, because Android may empty cacheDir at any
 * time, including at 3 a.m. while a loop is playing from it.
 */
@OptIn(UnstableApi::class)
class MediaStack(context: Context) {

    val cache: SimpleCache = File(context.noBackupFilesDir, "loops").let { dir ->
        dir.mkdirs()
        val alreadyUsed = dir.walkBottomUp().filter(File::isFile).sumOf(File::length)
        val budget = cacheBudgetBytes(freeBytes = dir.usableSpace, alreadyUsedBytes = alreadyUsed)
        SimpleCache(dir, LeastRecentlyUsedCacheEvictor(budget), StandaloneDatabaseProvider(context))
    }

    val http: DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent("Calm/${BuildConfig.VERSION_NAME} (Android TV; https://github.com/ParkPilot-AI/Calm)")
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)

    /**
     * Used by both the downloader and the players. BLOCK_ON_CACHE is what prevents double
     * downloads: a player that reaches bytes the downloader is still fetching waits for them on
     * disk instead of opening a second connection.
     */
    val cached: CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(http)
        .setCacheWriteDataSinkFactory(
            // Small fragments, because a waiting player can only read a fragment once it is complete.
            CacheDataSink.Factory().setCache(cache).setFragmentSize(FRAGMENT_BYTES),
        )
        .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)

    /** Frees the space of anything the app no longer shows. */
    fun keepOnly(urls: Set<String>) = (cache.keys - urls).forEach(cache::removeResource)

    fun knownLength(url: String): Long = ContentMetadata.getContentLength(cache.getContentMetadata(url))

    fun isFullyCached(url: String): Boolean {
        val length = knownLength(url)
        return length > 0 && cache.isCached(url, 0, length)
    }

}

private const val FRAGMENT_BYTES = 2L * 1024 * 1024
private const val MAX_CACHE_BYTES = 6L * 1024 * 1024 * 1024
private const val MIN_CACHE_BYTES = 1536L * 1024 * 1024

/**
 * Half of what is free, up to 6 GB, because a stock Shield Pro has only 16 GB. The floor leaves room
 * for the whole film: a smaller cache would evict its beginning while saving its end.
 */
internal fun cacheBudgetBytes(freeBytes: Long, alreadyUsedBytes: Long): Long =
    ((freeBytes + alreadyUsedBytes) / 2).coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES)
