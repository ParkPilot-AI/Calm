package com.parkpilot.calm

import com.parkpilot.calm.data.Aquarium
import com.parkpilot.calm.data.OwnMusic
import com.parkpilot.calm.playback.AquariumViewModel
import com.parkpilot.calm.playback.neighbour
import com.parkpilot.calm.playback.next
import com.parkpilot.calm.ui.timerLabel
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AquariumTest {
    private val bundled = File("src/main/assets/aquarium.json").readText()

    @Test fun `bundled aquarium is valid and credits every source`() {
        val aquarium = Aquarium.parse(bundled)
        assertTrue(aquarium.film.credit.isNotBlank())
        assertEquals(13, aquarium.film.chapters.size)
        assertTrue((aquarium.water + aquarium.whales).all { it.credit.isNotBlank() && it.gain > 0 })
    }

    @Test fun `chapters are found by position`() {
        val film = Aquarium.parse(bundled).film
        assertEquals(0, film.chapterAt(0))
        assertEquals(0, film.chapterAt(film.chapters[1].startMs - 1))
        assertEquals(1, film.chapterAt(film.chapters[1].startMs))
        assertEquals(12, film.chapterAt(film.durationMs))
    }

    @Test fun `plain http is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            Aquarium.parse(bundled.replaceFirst("\"video\": \"https://", "\"video\": \"http://"))
        }
    }

    @Test fun `only real audio files count as music, in name order`() {
        val folder = createTempDirectory().toFile()
        listOf("b.mp3", "A.FLAC", "notes.txt", ".hidden.mp3").forEach { File(folder, it).writeText("x") }
        File(folder, "empty.mp3").createNewFile()
        assertEquals(listOf("A.FLAC", "b.mp3"), OwnMusic.playable(folder.listFiles()!!.toList()).map { it.name })
        folder.deleteRecursively()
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
