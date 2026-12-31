package com.gregmking.modemade.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Silero VAD, a small neural network that tells speech from other sound, for one recording at a time. It runs here instead of in
 * its usual runtime, which is several times the size of this app. `SpeechDetectorTest` compares it with the original.
 *
 * A piece of sound becomes 4 spectra, 4 convolutions make 128 numbers of those, and an LSTM remembers what came before.
 */
internal class SpeechDetector {
    private val context = FloatArray(CONTEXT)
    private var hidden = FloatArray(CELLS)
    private var cell = FloatArray(CELLS)

    /** How likely it is, from 0 to 1, that there is speech in the next [FRAME] samples: [pcm] from [at], 16-bit little-endian. */
    fun next(pcm: ByteArray, at: Int = 0): Float {
        val padded = FloatArray(CONTEXT + FRAME + PADDING)
        context.copyInto(padded)
        for (i in 0 until FRAME) {
            val low = at + i * 2
            if (low + 1 < pcm.size) padded[CONTEXT + i] = ((pcm[low + 1].toInt() shl 8) or (pcm[low].toInt() and 0xff)) / 32768f
        }
        val end = CONTEXT + FRAME
        padded.copyInto(context, 0, end - CONTEXT, end)
        for (i in 0 until PADDING) padded[end + i] = padded[end - 2 - i]

        var sound = spectra(padded)
        for (layer in Weights.layers) sound = layer.of(sound)
        remember(sound)

        var sum = Weights.outBias[0]
        for (i in 0 until CELLS) sum += maxOf(hidden[i], 0f) * Weights.out[i]
        return sigmoid(sum)
    }

    /** For each frequency, how strong it is at each of the [SPECTRA] times. */
    private fun spectra(sound: FloatArray): FloatArray {
        val result = FloatArray(BINS * SPECTRA)
        for (time in 0 until SPECTRA) for (bin in 0 until BINS) {
            val real = dot(Weights.waves, bin * WINDOW, sound, time * HOP, WINDOW)
            val imaginary = dot(Weights.waves, (bin + BINS) * WINDOW, sound, time * HOP, WINDOW)
            result[bin * SPECTRA + time] = sqrt(real * real + imaginary * imaginary)
        }
        return result
    }

    private fun remember(sound: FloatArray) {
        val gates = FloatArray(4 * CELLS) {
            Weights.inBias[it] + Weights.againBias[it] + dot(Weights.input, it * CELLS, sound, 0, CELLS) + dot(Weights.again, it * CELLS, hidden, 0, CELLS)
        }
        cell = FloatArray(CELLS) { sigmoid(gates[CELLS + it]) * cell[it] + sigmoid(gates[it]) * tanh(gates[2 * CELLS + it]) }
        hidden = FloatArray(CELLS) { sigmoid(gates[3 * CELLS + it]) * tanh(cell[it]) }
    }

    /** A convolution over 3 moments, with silence before and after, that keeps what is above zero. */
    private class Layer(private val from: Int, private val to: Int, private val stride: Int, private val weights: FloatArray, private val bias: FloatArray) {
        fun of(sound: FloatArray): FloatArray {
            val times = sound.size / from
            val after = (times - 1) / stride + 1
            val result = FloatArray(to * after)
            for (channel in 0 until to) for (time in 0 until after) {
                var sum = bias[channel]
                for (k in 0..2) {
                    val moment = time * stride + k - 1
                    if (moment !in 0 until times) continue
                    var weight = channel * from * 3 + k
                    var value = moment
                    repeat(from) {
                        sum += weights[weight] * sound[value]
                        weight += 3
                        value += times
                    }
                }
                result[channel * after + time] = maxOf(sum, 0f)
            }
            return result
        }
    }

    /** Written by `tools/silero-weights.py`, in this order. Read once, when the first recording needs it. */
    private object Weights {
        private val file = ByteBuffer.wrap(checkNotNull(SpeechDetector::class.java.getResourceAsStream("/silero_vad_16k.bin")).use { it.readBytes() })
            .order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()

        private fun read(count: Int) = FloatArray(count).also(file::get)
        private fun layer(from: Int, to: Int, stride: Int) = Layer(from, to, stride, read(from * to * 3), read(to))

        val waves = read(2 * BINS * WINDOW)
        val layers = listOf(layer(BINS, 128, 1), layer(128, 64, 2), layer(64, 64, 2), layer(64, CELLS, 1))
        val input = read(4 * CELLS * CELLS)
        val inBias = read(4 * CELLS)
        val again = read(4 * CELLS * CELLS)
        val againBias = read(4 * CELLS)
        val out = read(CELLS)
        val outBias = read(1)

        init { check(!file.hasRemaining()) }
    }

    companion object {
        /** In samples: 32 milliseconds. */
        const val FRAME = 512
        private const val CONTEXT = 64
        private const val PADDING = 64
        private const val WINDOW = 256
        private const val HOP = 128
        private const val BINS = WINDOW / 2 + 1
        private const val SPECTRA = 4
        private const val CELLS = 128

        private fun sigmoid(x: Float) = 1 / (1 + exp(-x))

        private fun dot(a: FloatArray, fromA: Int, b: FloatArray, fromB: Int, count: Int): Float {
            var sum = 0f
            for (i in 0 until count) sum += a[fromA + i] * b[fromB + i]
            return sum
        }
    }
}
