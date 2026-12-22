package com.example.carwithin.core.session.port

import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.model.profile.StreamProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EncoderConfigTest {
    @Test
    fun buildsFromNegotiatedMediaSizeAndProfile() {
        val profile = StreamProfile.kymcoH150()
        val config = EncoderConfig.from(profile, MediaSize(800, 368))
        assertEquals(800, config.width)
        assertEquals(368, config.height)
        assertEquals(30, config.fps)
        assertEquals(4_000_000, config.bitrate)
        assertEquals(StreamProfile.avcLevel(800, 368, 30), config.avcLevel)
    }

    @Test
    fun levelMappingFollowsProfileAvcLevel() {
        // 848x480@30 -> macroblocks 53*30=1590, 1590*30 > 40500 -> Level 3.1
        assertEquals(31, EncoderConfig.from(StreamProfile.kymcoH150(), MediaSize(848, 480)).avcLevel)
        // 1600x700@30 -> 100*44=4400 macroblocks -> Level 4.0
        assertEquals(40, EncoderConfig.from(StreamProfile.kymcoH150(), MediaSize(1600, 700)).avcLevel)
    }

    @Test
    fun rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException::class.java) {
            EncoderConfig(801, 480, 30, 4_000_000, 40)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EncoderConfig(800, 480, 60, 4_000_000, 40)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EncoderConfig(800, 480, 30, 100_000, 40)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EncoderConfig(800, 480, 30, 4_000_000, 42)
        }
    }
}
