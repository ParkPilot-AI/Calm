package com.parkpilot.calm

import com.parkpilot.calm.data.Aquarium
import com.parkpilot.calm.playback.AquariumViewModel
import com.parkpilot.calm.playback.neighbour
import com.parkpilot.calm.playback.next
import com.parkpilot.calm.ui.timerLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AquariumTest {
    private val bundled = File("src/main/assets/aquarium.json").readText()

    @Test fun `bundled aquarium is valid and credits every source`() {
        val aquarium = Aquarium.parse(bundled)
        assertEquals(8, aquarium.clips.size)
        assertTrue(aquarium.clips.all { it.credit.isNotBlank() && it.durationMs > 4_000 })
        assertTrue(aquarium.water.isNotEmpty() && aquarium.whales.isNotEmpty())
        assertTrue((aquarium.water + aquarium.whales).all { it.credit.isNotBlank() && it.gain > 0 })
    }

    @Test fun `plain http is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            Aquarium.parse(bundled.replaceFirst("\"video\": \"https://", "\"video\": \"http://"))
        }
    }

    @Test fun `buttons wrap round and the d-pad stops at the ends`() {
        val levels = AquariumViewModel.BRIGHTNESS_LEVELS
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
