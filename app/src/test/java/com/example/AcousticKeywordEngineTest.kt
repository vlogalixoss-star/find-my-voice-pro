package com.example

import com.example.core.audio.AcousticKeywordEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AcousticKeywordEngineTest {

    private fun synthesizeSyllabicSpeech(
        freqStartHz: Double,
        freqEndHz: Double,
        durationMs: Int,
        amplitude: Double
    ): ShortArray {
        val sr = AcousticKeywordEngine.SAMPLE_RATE
        val total = (sr * durationMs) / 1000
        val out = ShortArray(total)
        var phase1 = 0.0
        var phase2 = 0.0
        for (i in 0 until total) {
            val t = i.toDouble() / total.coerceAtLeast(1)
            // Dynamic contour like a two-syllable wake word ("Ya-sin")
            val f1 = freqStartHz + (freqEndHz - freqStartHz) * t
            val f2 = f1 * 2.15 + 140.0 * sin(2.0 * PI * 3.0 * t)
            phase1 += 2.0 * PI * f1 / sr
            phase2 += 2.0 * PI * f2 / sr
            val env = sin(PI * t) * (0.65 + 0.35 * sin(2.0 * PI * 2.0 * t))
            val sample = (0.65 * sin(phase1) + 0.35 * sin(phase2)) * env * amplitude
            out[i] = (sample * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    @Test
    fun extractTemplateAndMatch_succeedsForDynamicVoicedWakeWordAndRejectsSilenceOrNoise() {
        val enrollPcm = synthesizeSyllabicSpeech(
            freqStartHz = 240.0,
            freqEndHz = 880.0,
            durationMs = 680,
            amplitude = 0.45
        )
        val enrollRes = AcousticKeywordEngine.extractTemplateFromPcm(enrollPcm)
        assertTrue("Enrollment should succeed on clear voiced PCM", enrollRes.success)
        assertTrue(enrollRes.frames.isNotEmpty())
        assertEquals(AcousticKeywordEngine.NUM_MFCC, enrollRes.frames.first().size)
        assertTrue(enrollRes.qualityScore >= 40)

        // Build sliding live frames from a matching utterance
        val liveFrames = mutableListOf<FloatArray>()
        val liveDb = mutableListOf<Float>()
        var pos = 0
        while (pos + AcousticKeywordEngine.FRAME_SIZE <= enrollPcm.size) {
            val f = FloatArray(AcousticKeywordEngine.FRAME_SIZE) { idx -> enrollPcm[pos + idx] / 32768f }
            liveFrames.add(AcousticKeywordEngine.computeMfccFrame(f))
            liveDb.add(AcousticKeywordEngine.computeFrameRmsDb(enrollPcm, pos, AcousticKeywordEngine.FRAME_SIZE))
            pos += AcousticKeywordEngine.HOP_SIZE
        }

        val positiveMatch = AcousticKeywordEngine.matchAgainstTemplates(
            liveWindowFrames = liveFrames,
            liveWindowDb = liveDb,
            templates = listOf(enrollRes.frames),
            sensitivity = 70,
            noiseFloorDb = -54f
        )
        assertTrue("Expected positive match on enrolled acoustic contour", positiveMatch.matched)
        assertTrue(positiveMatch.confidence > 0.5f)

        // Quiet background should never trigger
        val quietPcm = ShortArray(enrollPcm.size) { 5 }
        val quietResult = AcousticKeywordEngine.extractTemplateFromPcm(quietPcm)
        assertFalse(quietResult.success)
        assertEquals(AcousticKeywordEngine.EnrollmentFailure.TOO_QUIET, quietResult.failureReason)

        // Very different spectral burst should fail matching at strict sensitivity
        val differentPcm = synthesizeSyllabicSpeech(
            freqStartHz = 3600.0,
            freqEndHz = 1200.0,
            durationMs = 680,
            amplitude = 0.45
        )
        val diffFrames = mutableListOf<FloatArray>()
        val diffDb = mutableListOf<Float>()
        pos = 0
        while (pos + AcousticKeywordEngine.FRAME_SIZE <= differentPcm.size) {
            val f = FloatArray(AcousticKeywordEngine.FRAME_SIZE) { idx -> differentPcm[pos + idx] / 32768f }
            diffFrames.add(AcousticKeywordEngine.computeMfccFrame(f))
            diffDb.add(AcousticKeywordEngine.computeFrameRmsDb(differentPcm, pos, AcousticKeywordEngine.FRAME_SIZE))
            pos += AcousticKeywordEngine.HOP_SIZE
        }

        val negativeMatch = AcousticKeywordEngine.matchAgainstTemplates(
            liveWindowFrames = diffFrames,
            liveWindowDb = diffDb,
            templates = listOf(enrollRes.frames),
            sensitivity = 45,
            noiseFloorDb = -54f
        )
        assertFalse("Unrelated spectral contour should be rejected", negativeMatch.matched)
    }
}
