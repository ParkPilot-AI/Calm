package com.parkpilot.calm.media

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadataMutations
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

sealed interface DownloadState {
    data class Progress(val bytes: Long, val total: Long, val bytesPerSecond: Long) : DownloadState
    /** The connection dropped; another attempt is coming. */
    data object Retrying : DownloadState
    data object Complete : DownloadState
    data class Failed(val reason: String) : DownloadState
}

/** Gets one complete file onto disk, resuming whatever is already there. */
@OptIn(UnstableApi::class)
class LoopDownloader(private val media: MediaStack) {

    /** Emits progress, then one final Complete or Failed. Network trouble is retried indefinitely. */
    fun download(url: String): Flow<DownloadState> = channelFlow {
        var attempt = 0
        while (true) {
            try {
                if (!media.isFullyCached(url)) fetch(url)
                if (media.isFullyCached(url)) {
                    send(DownloadState.Complete)
                    return@channelFlow
                }
                throw IOException("Download ended early")
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Attempt ${attempt + 1} failed for $url", e)
                val status = generateSequence<Throwable>(e) { it.cause }
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()?.responseCode
                if (status != null && isPermanentHttpFailure(status)) {
                    send(DownloadState.Failed("The server answered $status"))
                    return@channelFlow
                }
                send(DownloadState.Retrying)
                delay(retryDelayMs(attempt++))
            }
        }
    }.conflate().flowOn(Dispatchers.IO)

    private suspend fun ProducerScope<DownloadState>.fetch(url: String) {
        val total = resolveLength(url)
        // The index of a WebM or MP4 is often at the end of the file, and the player reads it
        // first. Fetching the tail before the body lets playback begin while the body downloads.
        if (total > 2 * TAIL_BYTES) write(url, total - TAIL_BYTES, TAIL_BYTES) { }

        val alreadyCached = media.cache.getCachedBytes(url, 0, total)
        val startedAt = SystemClock.elapsedRealtime()
        var fresh = 0L
        trySend(DownloadState.Progress(alreadyCached, total, 0))
        write(url, 0, total) { newBytes ->
            fresh += newBytes
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1)
            // Ignore the first second, when the rate mostly reflects connection setup.
            val rate = if (elapsed < 1_000) 0 else fresh * 1_000 / elapsed
            trySend(DownloadState.Progress((alreadyCached + fresh).coerceAtMost(total), total, rate))
        }
    }

    private suspend fun resolveLength(url: String): Long {
        media.knownLength(url).takeIf { it > 0 }?.let { return it }
        val length = runInterruptible {
            val source = media.http.createDataSource()
            try {
                source.open(DataSpec(Uri.parse(url)))
            } finally {
                source.close()
            }
        }
        if (length <= 0) throw IOException("The server did not report a file size")
        media.cache.applyContentMetadataMutations(
            url,
            ContentMetadataMutations().also { ContentMetadataMutations.setContentLength(it, length) },
        )
        return length
    }

    private suspend fun write(url: String, position: Long, length: Long, onNewBytes: (Long) -> Unit) = coroutineScope {
        val spec = DataSpec.Builder().setUri(url).setPosition(position).setLength(length).build()
        val writer = CacheWriter(media.cached.createDataSourceForDownloading(), spec, null) { _, _, newBytes ->
            onNewBytes(newBytes)
        }
        // Interrupting frees a thread waiting on the cache; cancel() stops one reading the network.
        val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                writer.cancel()
            }
        }
        runInterruptible { writer.cache() }
        canceller.cancel()
    }

    private companion object {
        const val TAG = "LoopDownloader"
        const val TAIL_BYTES = 1024L * 1024
    }
}
