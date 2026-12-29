package com.parkpilot.calm

import com.parkpilot.calm.media.cacheBudgetBytes
import com.parkpilot.calm.media.canStartEarly
import com.parkpilot.calm.media.crossfadeGains
import com.parkpilot.calm.media.isPermanentHttpFailure
import com.parkpilot.calm.media.nightDim
import com.parkpilot.calm.media.pixelDrift
import com.parkpilot.calm.media.retryDelayMs
import com.parkpilot.calm.media.showsEvenly
import com.parkpilot.calm.media.sleepFade
import com.parkpilot.calm.media.stillFade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PoliciesTest {
    private val mb = 1024L * 1024
    private val minute = 60_000L

    @Test fun `starts early only when the download outruns playback with margin`() {
        // 40 MB, 16 s loop, 10 MB in hand: 30 MB to go.
        assertTrue(canStartEarly(10 * mb, 40 * mb, 4 * mb, 16_000))
        assertFalse(canStartEarly(10 * mb, 40 * mb, 2 * mb, 16_000))
        assertFalse("rate unknown", canStartEarly(10 * mb, 40 * mb, 0, 16_000))
        assertFalse("too little in hand", canStartEarly(1 * mb, 40 * mb, 50 * mb, 16_000))
        assertTrue("complete", canStartEarly(40 * mb, 40 * mb, 1, 16_000))
    }

    @Test fun `crossfade keeps constant power`() {
        for (i in 0..20) {
            val (a, b) = crossfadeGains(i / 20f)
            assertEquals(1f, a * a + b * b, 1e-4f)
        }
        assertEquals(1f, crossfadeGains(-1f).first, 1e-6f)
        assertEquals(1f, crossfadeGains(2f).second, 1e-6f)
    }

    @Test fun `sleep timer fades over its last minute only`() {
        assertEquals(1f, sleepFade(5 * minute), 0f)
        assertEquals(0.5f, sleepFade(30_000), 1e-4f)
        assertEquals(0f, sleepFade(0), 0f)
    }

    @Test fun `a playing picture dims gently and a still one goes black`() {
        assertEquals(1f, nightDim(9 * minute), 0f)
        assertEquals(0.6f, nightDim(8 * 60 * minute), 1e-4f)
        assertEquals(1f, stillFade(4 * minute), 0f)
        assertEquals(0f, stillFade(6 * minute), 0f)
    }

    @Test fun `picture drifts but stays inside its margin all night`() {
        val positions = (0..8 * 60).map { pixelDrift(it * minute) }
        assertTrue(positions.all { (x, y) -> x in -1f..1f && y in -1f..1f })
        assertTrue(positions.maxOf { it.first } > 0.95f && positions.minOf { it.first } < -0.95f)
    }

    @Test fun `retries back off to a minute and give up only on dead links`() {
        assertEquals(2_000, retryDelayMs(0))
        assertEquals(60_000, retryDelayMs(500))
        assertTrue(isPermanentHttpFailure(404))
        listOf(408, 429, 500, 503).forEach { assertFalse(isPermanentHttpFailure(it)) }
    }

    @Test fun `25 fps suits 50 Hz and not 60`() {
        assertTrue(showsEvenly(25, 50f))
        assertTrue(showsEvenly(30, 59.94f))
        listOf(23.976f, 24f, 30f, 59.94f, 60f).forEach { assertFalse("$it", showsEvenly(25, it)) }
    }

    @Test fun `cache leaves half of the free space alone`() {
        val gb = 1024 * mb
        assertEquals(4 * gb, cacheBudgetBytes(6 * gb, 2 * gb))
        assertEquals(6 * gb, cacheBudgetBytes(400 * gb, 0))
        assertEquals(1536 * mb, cacheBudgetBytes(0, 0))
    }
}
