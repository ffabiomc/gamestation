package com.gamestation.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.gamestation.app.data.Settings
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Sons de console gerados por código: abertura, mover e confirmar. */
object SoundFx {
    private const val RATE = 22050
    private var boot: AudioTrack? = null
    private var tick: AudioTrack? = null
    private var select: AudioTrack? = null

    private class Note(val freq: Double, val ms: Int, val gain: Double = 1.0)

    fun init() {
        if (boot != null) return
        runCatching {
            boot = track(synth(listOf(Note(523.25, 130), Note(659.25, 130), Note(783.99, 130), Note(1046.5, 520, 1.1))))
            tick = track(synth(listOf(Note(1250.0, 28, 0.6))))
            select = track(synth(listOf(Note(880.0, 55), Note(1320.0, 110))))
        }
    }

    fun boot() = play(boot)
    fun tick() = play(tick)
    fun select() = play(select)

    private fun play(t: AudioTrack?) {
        if (!Settings.soundOn || t == null) return
        runCatching {
            t.stop()
            t.setPlaybackHeadPosition(0)
            t.play()
        }
    }

    private fun synth(notes: List<Note>): ShortArray {
        val total = notes.sumOf { RATE * it.ms / 1000 }
        val out = ShortArray(total)
        var pos = 0
        for (note in notes) {
            val n = RATE * note.ms / 1000
            for (i in 0 until n) {
                val t = i.toDouble() / RATE
                val attack = min(1.0, i / (RATE * 0.004))
                val env = (1.0 - i.toDouble() / n).pow(1.6) * attack
                val wave = sin(2 * PI * note.freq * t) * 0.75 + sin(2 * PI * note.freq * 2 * t) * 0.2
                out[pos++] = (wave * env * note.gain * 0.45 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }

    private fun track(data: ShortArray): AudioTrack =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(data.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
            .also { it.write(data, 0, data.size) }
}
