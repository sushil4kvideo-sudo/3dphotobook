package com.example.audio

import android.content.Context
import android.media.SoundPool
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesizes realistic, tactile paper-turn rustle, page-lift whisper,
 * and hardcover open/close thud sounds using low-latency AudioTrack PCM audio.
 */
class BookSoundEngine(context: Context) {

    private val soundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    @Volatile
    private var pageFlipLoaded = false
    private var pageFlipSoundId = 0

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (sampleId == pageFlipSoundId && status == 0) {
                pageFlipLoaded = true
            }
        }
        pageFlipSoundId = soundPool.load(context.applicationContext, com.example.R.raw.page_turn, 1)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isMuted: Boolean = false

    private val sampleRate = 22050
    private val flipPcm: ShortArray by lazy { generatePageFlipPcm(durationMs = 340) }
    private val liftPcm: ShortArray by lazy { generatePageLiftPcm(durationMs = 130) }
    private val coverThudPcm: ShortArray by lazy { generateHardcoverThudPcm(durationMs = 220) }

    fun playPageLift() {
        if (isMuted) return
        playBufferAsync(liftPcm, volume = 0.45f)
    }

    /** Play the uploaded page-turn recording with SoundPool's low-latency mixer. */
    fun playPageFlip() {
        if (isMuted) return
        if (pageFlipLoaded) {
            soundPool.play(pageFlipSoundId, 0.82f, 0.82f, 1, 0, 1.0f)
        } else {
            // Avoid a silent first flip while Android decodes the bundled MP3.
            playBufferAsync(flipPcm, volume = 0.78f)
        }
    }

    fun release() {
        pageFlipLoaded = false
        soundPool.release()
    }

    fun playCoverClose() {
        if (isMuted) return
        playBufferAsync(coverThudPcm, volume = 0.70f)
    }

    private fun playBufferAsync(samples: ShortArray, volume: Float) {
        scope.launch {
            runCatching {
                val byteCount = samples.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(byteCount)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.setVolume(volume)
                track.play()
                val durationMs = (samples.size * 1000L) / sampleRate + 60L
                kotlinx.coroutines.delay(durationMs)
                track.stop()
                track.release()
            }
        }
    }

    private fun generatePageFlipPcm(durationMs: Int): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        val rng = Random(42)
        var lp1 = 0f
        var lp2 = 0f
        var prev = 0f

        for (i in 0 until count) {
            val t = i.toFloat() / count.toFloat()
            val white = rng.nextFloat() * 2f - 1f
            // Sweeping bandpass filter simulating paper sliding & flexing through air
            val cutoff = 0.14f + 0.34f * sin(PI.toFloat() * t)
            lp1 += cutoff * (white - lp1)
            lp2 += 0.08f * (lp1 - lp2)
            val band = lp1 - lp2 * 0.65f
            val crisp = (band - prev) * 0.45f + band * 0.85f
            prev = band

            // Two-stage envelope: initial crisp rustle + soft landing flutter
            val mainEnv = sin(PI.toFloat() * t) * exp(-1.6f * (t - 0.35f) * (t - 0.35f))
            val settle = if (t > 0.72f) {
                val u = (t - 0.72f) / 0.28f
                0.35f * sin(PI.toFloat() * u) * exp(-2.5f * u)
            } else 0f

            val sample = ((crisp * mainEnv + band * settle) * 18500f)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = sample.toShort()
        }
        return out
    }

    private fun generatePageLiftPcm(durationMs: Int): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        val rng = Random(17)
        var lp = 0f
        for (i in 0 until count) {
            val t = i.toFloat() / count.toFloat()
            val white = rng.nextFloat() * 2f - 1f
            lp += 0.28f * (white - lp)
            val hp = white - lp
            val env = sin(PI.toFloat() * t) * (1f - 0.35f * t)
            val s = (hp * env * 9500f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = s.toShort()
        }
        return out
    }

    private fun generateHardcoverThudPcm(durationMs: Int): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        val rng = Random(99)
        var lp = 0f
        for (i in 0 until count) {
            val t = i.toFloat() / count.toFloat()
            val sec = i.toFloat() / sampleRate.toFloat()
            val thump = sin(2f * PI.toFloat() * 92f * sec) * exp(-18f * sec)
            val white = rng.nextFloat() * 2f - 1f
            lp += 0.16f * (white - lp)
            val rustle = lp * exp(-14f * sec) * 0.35f
            val s = ((thump * 0.75f + rustle) * 19000f)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = s.toShort()
        }
        return out
    }
}
