package com.fba.betterzone

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Bytes from the band, and the sound files with silence in front. */
class BytesTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test fun readsAnOrdinaryHeartRate() = assertEquals(142, parseHeartRate(bytes(0x00, 142)))
    @Test fun readsAboveTheSignedByteRange() = assertEquals(200, parseHeartRate(bytes(0x16, 200, 1, 2)))
    @Test fun readsTheTwoByteFormat() = assertEquals(300, parseHeartRate(bytes(0x01, 0x2C, 0x01)))
    @Test fun ignoresTheNumberWhenTheBandIsOff() {
        assertEquals(0, parseHeartRate(bytes(0x04, 75)))
        assertEquals(0, parseHeartRate(bytes(0x14, 75, 1, 2)))
        assertEquals(75, parseHeartRate(bytes(0x06, 75)))   // On the wrist
        assertEquals(75, parseHeartRate(bytes(0x02, 75)))   // Can't tell
    }
    @Test fun noticesAFrozenBand() {
        val check = FrozenCheck()
        fun feed(bpm: Int, seconds: IntRange) = seconds.map { check.isFrozen(bpm, it * 1000L) }
        assertEquals(List(30) { false }, feed(75, 0..29))      // A steady heart rate is fine for a while.
        assertEquals(listOf(false), feed(76, 30..30))
        assertEquals(List(30) { false } + true, feed(75, 31..61))
        assertEquals(listOf(true), feed(75, 90..90))           // Still off after a dropped link
        assertEquals(listOf(false), feed(80, 91..91))          // Back on the wrist
        assertEquals(listOf(false), feed(80, 200..200))        // An ordinary gap starts over.
    }
    @Test fun rejectsShortData() {
        assertNull(parseHeartRate(bytes()))
        assertNull(parseHeartRate(bytes(0x00)))
        assertNull(parseHeartRate(bytes(0x01, 0x2C)))
    }

    private fun wav(format: Int = 1, dataLength: Int = 4): ByteArray = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(40).put("WAVE".toByteArray())
        .put("fmt ".toByteArray()).putInt(16).putShort(format.toShort()).putShort(1).putInt(1000).putInt(2000).putShort(2).putShort(16)
        .put("data".toByteArray()).putInt(dataLength).put(bytes(1, 2, 3, 4)).array()

    @Test fun addsSilenceInFront() {
        val out = withLeadingSilence(wav(), 100)   // 100 ms at 2000 bytes a second = 200 bytes
        val read = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(248, out.size)
        assertEquals(240, read.getInt(4))
        assertEquals(204, read.getInt(40))
        assertArrayEquals(ByteArray(200) + bytes(1, 2, 3, 4), out.copyOfRange(44, 248))
    }

    @Test fun copesWithAMissingLength() = assertEquals(204, ByteBuffer.wrap(withLeadingSilence(wav(dataLength = 0), 100)).order(ByteOrder.LITTLE_ENDIAN).getInt(40))
    @Test fun leavesOtherFormatsAlone() {
        assertArrayEquals(wav(format = 3), withLeadingSilence(wav(format = 3), 100))
        assertArrayEquals(bytes(1, 2, 3), withLeadingSilence(bytes(1, 2, 3), 100))
    }
}
