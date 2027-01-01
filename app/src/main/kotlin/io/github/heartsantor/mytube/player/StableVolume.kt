package io.github.heartsantor.mytube.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Makes quiet parts louder and loud parts quieter, like a hand on the volume control. It works on the sound
 * itself, because the effects built into Android differ from device to device and are missing on some.
 */
@OptIn(UnstableApi::class)
internal class StableVolume : BaseAudioProcessor() {
    /** Can be changed while the sound plays. */
    @Volatile var enabled = false

    private var level: VolumeLevel? = null
    private var levelFormat = AudioProcessor.AudioFormat.NOT_SET

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        // Surround sound in other formats passes unchanged.
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        // Also called after each jump, and the volume should not have to settle again then.
        if (inputAudioFormat == levelFormat) return
        levelFormat = inputAudioFormat
        level = levelFormat.takeIf { it.sampleRate > 0 }?.let { VolumeLevel(it.sampleRate, it.channelCount) }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val level = level
        if (!enabled || level == null) {
            output.put(inputBuffer)
        } else {
            val samples = inputBuffer.asShortBuffer()
            while (samples.hasRemaining()) output.putShort(level.adjust(samples.get()))
            inputBuffer.position(inputBuffer.limit())
        }
        output.flip()
    }
}

/** The arithmetic behind [StableVolume]. Gets the samples of all channels one after another. */
internal class VolumeLevel(sampleRate: Int, channels: Int) {
    private val blockSize = (sampleRate * channels * BLOCK_SEC).toInt().coerceAtLeast(1)
    private var inBlock = 0
    private var blockEnergy = 0.0
    private var blockPeak = 0f
    /** Average energy of the last seconds. */
    private var energy = TARGET * TARGET
    private var gain = 1f
    private var gainStep = 0f

    fun adjust(sample: Short): Short {
        val value = sample / FULL_SCALE
        blockEnergy += value * value
        blockPeak = maxOf(blockPeak, abs(value))
        if (++inBlock == blockSize) endBlock()
        gain += gainStep
        // The soft end of the scale hides what would otherwise crackle.
        return (soften(value * gain) * FULL_SCALE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    private fun endBlock() {
        val rms = sqrt(blockEnergy / blockSize)
        // Silence says nothing about how loud the next words are.
        if (rms > SILENCE) energy += (rms * rms - energy) * (if (rms * rms > energy) FALL else RISE)
        val wanted = (TARGET / sqrt(energy)).pow(STRENGTH).coerceIn(MIN_GAIN, MAX_GAIN).toFloat()
        // Moves over a whole block, because a jump would be heard as a click.
        gainStep = (minOf(wanted, 1f / blockPeak.coerceAtLeast(1e-3f) * HEADROOM).coerceAtLeast(MIN_GAIN.toFloat()) - gain) / blockSize
        inBlock = 0
        blockEnergy = 0.0
        blockPeak = 0f
    }

    private fun soften(value: Float): Float {
        val size = abs(value)
        if (size <= KNEE) return value
        val over = KNEE + (1 - KNEE) * (1 - exp(-(size - KNEE) / (1 - KNEE)))
        return if (value < 0) -over else over
    }

    private companion object {
        const val FULL_SCALE = 32768f
        const val BLOCK_SEC = 0.02
        /** About -18 dB, the level of ordinary speech. */
        const val TARGET = 0.126
        const val SILENCE = 0.003
        /** Loud parts are turned down within half a second, quiet ones up within about four. */
        const val FALL = 0.05
        const val RISE = 0.005
        /** Less than 1 keeps some of the difference between whispering and shouting. */
        const val STRENGTH = 0.7
        const val MIN_GAIN = 0.25
        const val MAX_GAIN = 4.0
        const val HEADROOM = 1.2f
        const val KNEE = 0.8f
    }
}
