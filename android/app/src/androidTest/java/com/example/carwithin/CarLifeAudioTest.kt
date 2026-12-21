package com.example.carwithin

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CarLifeAudioTest {
    @Test fun singlePacketNavigationStartsAndEndMarkerReleasesWorker() {
        val audio = CarLifeAudio(navigation = true)
        try {
            audio.configure(16000, 1, 16)
            audio.accept(ByteArray(2560), false)
            val player = field(audio, "track")
            val track = field(player, "track") as android.media.AudioTrack
            val worker = field(player, "worker") as Thread
            val until = android.os.SystemClock.elapsedRealtime() + 1500
            while (track.playbackHeadPosition == 0 && android.os.SystemClock.elapsedRealtime() < until)
                Thread.sleep(10)
            org.junit.Assert.assertTrue("short prompt did not advance", track.playbackHeadPosition > 0)
            audio.endPrompt()
            worker.join(1500)
            org.junit.Assert.assertFalse(worker.isAlive)
        } finally { audio.close() }
    }

    @Test fun deadPlayerRebuiltAndValidRepeatedFormatReused() {
        val audio = CarLifeAudio(navigation = false)
        val frame = ByteArray(4096)
        try {
            audio.configure(44100, 2, 16)
            repeat(10) { audio.accept(frame, false) }
            val first = field(audio, "track")
            audio.configure(44100, 2, 16)
            org.junit.Assert.assertSame(first, field(audio, "track"))
            val worker = field(first, "worker") as Thread
            worker.interrupt()
            worker.join(1500)
            org.junit.Assert.assertFalse(worker.isAlive)
            audio.accept(frame, false)
            val second = field(audio, "track")
            org.junit.Assert.assertNotSame(first, second)
            audio.pause()
            audio.accept(frame, false)
            org.junit.Assert.assertNotSame(second, field(audio, "track"))
        } finally { audio.close() }
    }

    @Test
    fun invalidFormatDiscardsPcmUntilValidFormatRecovers() {
        val audio = CarLifeAudio(navigation = false)
        try {
            audio.configure(44100, 2, 8)
            audio.accept(byteArrayOf(1, 2, 3, 4), aac = false)
            assertNull(field(audio, "track"))
            audio.configure(16000, 1, 16)
            audio.accept(ByteArray(320), aac = false)
            assertNotNull(field(audio, "track"))
        } finally { audio.close() }
    }

    private fun field(value: Any, key: String): Any =
        checkNotNull(value.javaClass.getDeclaredField(key).apply { isAccessible = true }.get(value))
}
