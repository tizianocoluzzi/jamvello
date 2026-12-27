package com.jamvello.data.playback

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private const val SAMPLE_RATE = 22_050
private const val BYTES_PER_SAMPLE = 2
private const val HEADER_SIZE = 44
private const val NOTE_SAMPLES = SAMPLE_RATE * 2 / 5
private const val LOWEST_HZ = 220.0
private const val VOLUME = 0.3
private val PENTATONIC = listOf(0, 2, 4, 7, 9, 12, 14, 16)

/**
 * A WAV file with a simple melody, different for every song. Any part of it is computed when it is read, so it can be
 * as long as the song without using memory.
 */
class TestMelody(songId: String, durationSeconds: Int) {
    private val dataSize = durationSeconds * SAMPLE_RATE * BYTES_PER_SAMPLE
    private val header = wavHeader(dataSize)
    private val frequencies = Random(songId.hashCode()).let { random ->
        List(16) { LOWEST_HZ * 2.0.pow(PENTATONIC.random(random) / 12.0) }
    }

    /** In bytes. */
    val size: Long = HEADER_SIZE + dataSize.toLong()

    /** Copies up to [length] bytes from [position], and returns how many. Zero at the end. */
    fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        val count = min(length.toLong(), size - position).toInt()
        for (i in 0 until count) buffer[offset + i] = byteAt((position + i).toInt())
        return count
    }

    private fun byteAt(position: Int): Byte {
        if (position < HEADER_SIZE) return header[position]
        val index = position - HEADER_SIZE
        val sample = sampleAt(index / BYTES_PER_SAMPLE)
        return (if (index % 2 == 0) sample else sample shr 8).toByte()
    }

    private fun sampleAt(index: Int): Int {
        val time = index % NOTE_SAMPLES / SAMPLE_RATE.toDouble()
        val angle = 2 * PI * frequencies[index / NOTE_SAMPLES % frequencies.size] * time
        // Fades in for 5 ms and then out, like a plucked string, so that notes don't click.
        val loudness = min(time / 0.005, 1.0) * exp(-6 * time)
        return ((sin(angle) + 0.3 * sin(2 * angle)) / 1.3 * loudness * VOLUME * Short.MAX_VALUE).toInt()
    }
}

private fun wavHeader(dataSize: Int): ByteArray {
    fun number(value: Int, bytes: Int) = ByteArray(bytes) { (value shr (8 * it)).toByte() }
    return "RIFF".encodeToByteArray() + number(HEADER_SIZE - 8 + dataSize, 4) +
        "WAVEfmt ".encodeToByteArray() + number(16, 4) +
        number(1, 2) + // PCM
        number(1, 2) + // mono
        number(SAMPLE_RATE, 4) + number(SAMPLE_RATE * BYTES_PER_SAMPLE, 4) +
        number(BYTES_PER_SAMPLE, 2) + number(8 * BYTES_PER_SAMPLE, 2) +
        "data".encodeToByteArray() + number(dataSize, 4)
}
