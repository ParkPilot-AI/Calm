package com.parkpilot.calm

import com.parkpilot.calm.data.SceneCatalog
import com.parkpilot.calm.playback.NightViewModel
import com.parkpilot.calm.playback.neighbour
import com.parkpilot.calm.playback.next
import com.parkpilot.calm.ui.timerLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogAndControlsTest {
    private val bundled = File("src/main/assets/scenes.json").readText()

    @Test fun `bundled catalogue is valid and credits every source`() {
        val scenes = SceneCatalog.parse(bundled)
        assertEquals(6, scenes.size)
        assertTrue(scenes.all { it.credit.isNotBlank() && it.videoDurationMs > 4_000 })
    }

    @Test fun `plain http is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            SceneCatalog.parse(bundled.replaceFirst("\"video\": \"https://", "\"video\": \"http://"))
        }
    }

    @Test fun `buttons wrap round and the d-pad stops at the ends`() {
        val levels = NightViewModel.BRIGHTNESS_LEVELS
        assertEquals(levels.first(), levels.next(levels.last()))
        assertEquals(levels.last(), levels.neighbour(levels.last(), 1))
        assertEquals(levels.first(), levels.neighbour(levels.first(), -1))
    }

    @Test fun `timer labels read naturally`() {
        assertEquals("Off", timerLabel(0))
        assertEquals("90 min", timerLabel(90))
        assertEquals("8 h", timerLabel(480))
    }
}
