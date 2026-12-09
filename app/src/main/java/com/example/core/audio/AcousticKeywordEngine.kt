package com.example.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin Offline Acoustic Keyword Spotting Engine using:
 * - Pre-emphasis + Hamming window
 * - 512-point Radix-2 Cooley-Tukey FFT
 * - 26-channel Mel Filterbank + DCT-II (13 MFCC coefficients per 10ms frame)
 * - Adaptive noise-floor Voice Activity Detection (VAD) + Zero-Crossing Rate (ZCR)
 * - Cepstral Mean Normalization (CMN) + Dynamic Time Warping (DTW) template matching
 *
 * Operates 100% offline on raw 16kHz 16-bit PCM audio from AudioRecord without SpeechRecognizer
 * and without transmitting any audio data off-device.
 */
object AcousticKeywordEngine {

    const val SAMPLE_RATE = 16_000
    const val FRAME_SIZE = 400      // 25 ms
    const val HOP_SIZE = 160        // 10 ms
    const val FFT_SIZE = 512
    const val NUM_MEL_BANDS = 26
    const val NUM_MFCC = 13

    private val hammingWindow = FloatArray(FRAME_SIZE) { i ->
        (0.54 - 0.46 * cos(2.0 * PI * i / (FRAME_SIZE - 1))).toFloat()
    }

    private val melFilterbank: Array<FloatArray> by lazy { buildMelFilterbank() }
    private val dctMatrix: Array<FloatArray> by lazy { buildDctMatrix() }

    data class EnrollmentResult(
        val success: Boolean,
        val frames: List<FloatArray>,
        val durationMs: Int,
        val peakEnergyDb: Float,
        val qualityScore: Int,
        val failureReason: EnrollmentFailure? = null
    )

    enum class EnrollmentFailure {
        TOO_QUIET,
        TOO_SHORT,
        NO_SPEECH_DETECTED
    }

    data class DetectionMatch(
        val matched: Boolean,
        val confidence: Float,
        val normalizedDistance: Float,
        val rmsDb: Float
    )

    /**
     * Extracts voice-active MFCC feature vectors from a recorded PCM enrollment clip,
     * trimming silence and applying Cepstral Mean Normalization (CMN).
     */
    fun extractTemplateFromPcm(pcm: ShortArray): EnrollmentResult {
        if (pcm.size < FRAME_SIZE * 15) {
            return EnrollmentResult(false, emptyList(), 0, -90f, 0, EnrollmentFailure.TOO_SHORT)
        }

        val frameEnergies = mutableListOf<Float>()
        val rawFrames = mutableListOf<FloatArray>()
        var peakDb = -90f

        var pos = 0
        while (pos + FRAME_SIZE <= pcm.size) {
            val frame = FloatArray(FRAME_SIZE)
            var sumSq = 0.0
            for (i in 0 until FRAME_SIZE) {
                val s = pcm[pos + i] / 32768f
                frame[i] = s
                sumSq += s * s
            }
            val rms = sqrt(sumSq / FRAME_SIZE).toFloat().coerceAtLeast(1e-7f)
            val db = 20f * log10(rms)
            if (db > peakDb) peakDb = db
            frameEnergies.add(db)
            rawFrames.add(computeMfccFrame(frame))
            pos += HOP_SIZE
        }

        if (peakDb < -44f) {
            return EnrollmentResult(false, emptyList(), 0, peakDb, 0, EnrollmentFailure.TOO_QUIET)
        }

        // Dynamic speech boundary detection: keep frames within 22 dB of peak or above -40 dB
        val speechThresholdDb = max(-42f, peakDb - 22f)
        var startIdx = -1
        var endIdx = -1
        for (i in frameEnergies.indices) {
            if (frameEnergies[i] >= speechThresholdDb) {
                if (startIdx == -1) startIdx = i
                endIdx = i
            }
        }

        if (startIdx == -1 || endIdx - startIdx < 16) {
            return EnrollmentResult(false, emptyList(), 0, peakDb, 0, EnrollmentFailure.NO_SPEECH_DETECTED)
        }

        val trimmedStart = max(0, startIdx - 2)
        val trimmedEnd = min(rawFrames.lastIndex, endIdx + 2)
        val activeFrames = rawFrames.subList(trimmedStart, trimmedEnd + 1)

        if (activeFrames.size < 18) {
            return EnrollmentResult(false, emptyList(), activeFrames.size * 10, peakDb, 0, EnrollmentFailure.TOO_SHORT)
        }

        val normalized = applyCepstralMeanNormalization(activeFrames)
        val durationMs = normalized.size * 10
        val snrApprox = (peakDb - (-55f)).coerceIn(0f, 45f)
        val quality = ((snrApprox / 45f) * 70f + (min(normalized.size, 80) / 80f) * 30f)
            .toInt()
            .coerceIn(10, 100)

        return EnrollmentResult(
            success = true,
            frames = normalized,
            durationMs = durationMs,
            peakEnergyDb = peakDb,
            qualityScore = quality
        )
    }

    /**
     * Evaluates a rolling window of live audio MFCC frames against one or more enrolled templates
     * using Subsequence/Normalized Dynamic Time Warping (DTW) + energy/ZCR speech gating.
     */
    fun matchAgainstTemplates(
        liveWindowFrames: List<FloatArray>,
        liveWindowDb: List<Float>,
        templates: List<List<FloatArray>>,
        sensitivity: Int,
        noiseFloorDb: Float
    ): DetectionMatch {
        if (templates.isEmpty() || liveWindowFrames.size < 20) {
            return DetectionMatch(false, 0f, Float.MAX_VALUE, -90f)
        }

        val clampedSens = sensitivity.coerceIn(5, 100)
        val maxWindowDb = liveWindowDb.maxOrNull() ?: -90f
        // Far-field friendly gate: the voice only has to rise a few dB above the adaptive noise floor
        // (relative SNR gate) instead of an absolute loudness, so a distant/quiet voice is still heard.
        val snrMarginDb = (11f - clampedSens * 0.055f).coerceAtLeast(5f)
        val minRequiredDb = max(-68f, noiseFloorDb + snrMarginDb)
        if (maxWindowDb < minRequiredDb) {
            return DetectionMatch(false, 0f, Float.MAX_VALUE, maxWindowDb)
        }

        // Extract active speech slice from the trailing window
        val activeGateDb = max(minRequiredDb - 6f, maxWindowDb - 20f)
        val activeIndices = liveWindowDb.indices.filter { liveWindowDb[it] >= activeGateDb }
        if (activeIndices.size < 14) {
            return DetectionMatch(false, 0f, Float.MAX_VALUE, maxWindowDb)
        }
        val sliceStart = max(0, activeIndices.first() - 2)
        val sliceEnd = min(liveWindowFrames.lastIndex, activeIndices.last() + 2)
        val candidate = applyCepstralMeanNormalization(liveWindowFrames.subList(sliceStart, sliceEnd + 1))

        if (candidate.size < 16) {
            return DetectionMatch(false, 0f, Float.MAX_VALUE, maxWindowDb)
        }

        // Threshold scales smoothly with sensitivity: higher sensitivity = allows slightly higher DTW distance
        // Typical cosine-normalized DTW distance for matching spoken keyword is ~0.18..0.42; non-matching speech is ~0.55..1.10
        // A distant voice is noisier/reverberant, so allow a small extra tolerance when the SNR is low.
        val snrDb = maxWindowDb - noiseFloorDb
        val farFieldBonus = 0.03f * ((20f - snrDb) / 14f).coerceIn(0f, 1f)
        val distanceThreshold = 0.24f + (clampedSens / 100f) * 0.24f + farFieldBonus

        var bestDist = Float.MAX_VALUE
        for (template in templates) {
            if (template.isEmpty()) continue
            // Reject wild duration mismatches (>2.4x difference) to reduce false positives on long chatter
            val lenRatio = candidate.size.toFloat() / template.size.toFloat()
            if (lenRatio < 0.45f || lenRatio > 2.3f) continue

            val dist = computeNormalizedDtwDistance(template, candidate)
            if (dist < bestDist) bestDist = dist
        }

        val confidence = if (bestDist == Float.MAX_VALUE) {
            0f
        } else {
            (1f - (bestDist / 0.85f)).coerceIn(0f, 1f)
        }

        return DetectionMatch(
            matched = bestDist <= distanceThreshold,
            confidence = confidence,
            normalizedDistance = bestDist,
            rmsDb = maxWindowDb
        )
    }

    /**
     * Ambient noise-floor tracker shared by the listening service and the live sensitivity test.
     * It drops quickly when the room gets quieter but rises very slowly, so a distant (quiet)
     * voice is never "learned" as background noise.
     */
    fun updateNoiseFloor(current: Float, rmsDb: Float): Float {
        val next = when {
            rmsDb < current -> current + 0.06f * (rmsDb - current)
            rmsDb < current + 6f -> current + 0.002f * (rmsDb - current)
            else -> current + 0.0003f * (rmsDb - current)
        }
        return next.coerceIn(-80f, -28f)
    }

    /**
     * Computes 13 MFCC coefficients for a single 400-sample audio frame.
     */
    fun computeMfccFrame(samples: FloatArray): FloatArray {
        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)

        // Pre-emphasis (0.97) + Hamming window
        for (i in 0 until FRAME_SIZE) {
            val prev = if (i > 0) samples[i - 1] else 0f
            val preEmph = samples[i] - 0.97f * prev
            real[i] = preEmph * hammingWindow[i]
        }

        fftInPlace(real, imag)

        // Power spectrum (first N/2 + 1 bins)
        val numBins = FFT_SIZE / 2 + 1
        val powerSpec = FloatArray(numBins)
        for (k in 0 until numBins) {
            val re = real[k]
            val im = imag[k]
            powerSpec[k] = (re * re + im * im) / FFT_SIZE
        }

        // Mel filterbank log energies
        val logMel = FloatArray(NUM_MEL_BANDS)
        for (m in 0 until NUM_MEL_BANDS) {
            var energy = 0.0
            val weights = melFilterbank[m]
            for (k in 0 until numBins) {
                energy += powerSpec[k] * weights[k]
            }
            logMel[m] = ln(max(energy, 1e-10)).toFloat()
        }

        // DCT-II to obtain 13 MFCCs
        val mfcc = FloatArray(NUM_MFCC)
        for (c in 0 until NUM_MFCC) {
            var sum = 0.0
            val row = dctMatrix[c]
            for (m in 0 until NUM_MEL_BANDS) {
                sum += logMel[m] * row[m]
            }
            mfcc[c] = sum.toFloat()
        }
        return mfcc
    }

    fun computeFrameRmsDb(pcm: ShortArray, offset: Int = 0, length: Int = pcm.size): Float {
        if (length <= 0) return -90f
        var sumSq = 0.0
        val end = min(pcm.size, offset + length)
        for (i in offset until end) {
            val s = pcm[i] / 32768.0
            sumSq += s * s
        }
        val rms = sqrt(sumSq / max(1, end - offset)).toFloat().coerceAtLeast(1e-7f)
        return 20f * log10(rms)
    }

    fun computeZeroCrossingRate(pcm: ShortArray, offset: Int = 0, length: Int = pcm.size): Float {
        if (length <= 1) return 0f
        var crossings = 0
        val end = min(pcm.size, offset + length)
        for (i in (offset + 1) until end) {
            if ((pcm[i] >= 0 && pcm[i - 1] < 0) || (pcm[i] < 0 && pcm[i - 1] >= 0)) {
                crossings++
            }
        }
        return crossings.toFloat() / (end - offset).toFloat()
    }

    private fun applyCepstralMeanNormalization(frames: List<FloatArray>): List<FloatArray> {
        if (frames.isEmpty()) return emptyList()
        val mean = FloatArray(NUM_MFCC)
        val std = FloatArray(NUM_MFCC)
        for (f in frames) {
            for (c in 0 until NUM_MFCC) mean[c] += f[c]
        }
        for (c in 0 until NUM_MFCC) mean[c] /= frames.size

        for (f in frames) {
            for (c in 0 until NUM_MFCC) {
                val d = f[c] - mean[c]
                std[c] += d * d
            }
        }
        for (c in 0 until NUM_MFCC) {
            std[c] = sqrt(std[c] / frames.size).coerceAtLeast(1e-4f)
        }

        // Skip c0 (DC energy) in shape comparison by weighting c1..c12
        return frames.map { f ->
            FloatArray(NUM_MFCC) { c ->
                if (c == 0) 0f else (f[c] - mean[c]) / std[c]
            }
        }
    }

    /**
     * Length-normalized DTW using cosine distance between normalized MFCC vectors.
     */
    fun computeNormalizedDtwDistance(seqA: List<FloatArray>, seqB: List<FloatArray>): Float {
        val n = seqA.size
        val m = seqB.size
        if (n == 0 || m == 0) return Float.MAX_VALUE

        val band = max(6, abs(n - m) + max(n, m) / 3)
        var prev = FloatArray(m + 1) { Float.POSITIVE_INFINITY }
        var curr = FloatArray(m + 1) { Float.POSITIVE_INFINITY }
        prev[0] = 0f

        for (i in 1..n) {
            curr.fill(Float.POSITIVE_INFINITY)
            val jStart = max(1, i - band)
            val jEnd = min(m, i + band)
            val vecA = seqA[i - 1]
            for (j in jStart..jEnd) {
                val cost = cosineDistance(vecA, seqB[j - 1])
                val bestPrev = min(prev[j], min(curr[j - 1], prev[j - 1]))
                curr[j] = cost + bestPrev
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }

        val total = prev[m]
        if (!total.isFinite()) return Float.MAX_VALUE
        return total / (n + m).toFloat() * 2f
    }

    private fun cosineDistance(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in 1 until min(a.size, b.size)) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom < 1e-6f) return 1f
        val sim = (dot / denom).coerceIn(-1f, 1f)
        return 1f - sim
    }

    private fun fftInPlace(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wlenRe = cos(ang).toFloat()
            val wlenIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val uRe = real[i + k]
                    val uIm = imag[i + k]
                    val vRe = real[i + k + half] * wRe - imag[i + k + half] * wIm
                    val vIm = real[i + k + half] * wIm + imag[i + k + half] * wRe
                    real[i + k] = uRe + vRe
                    imag[i + k] = uIm + vIm
                    real[i + k + half] = uRe - vRe
                    imag[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wlenRe - wIm * wlenIm
                    wIm = wRe * wlenIm + wIm * wlenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

    private fun buildMelFilterbank(): Array<FloatArray> {
        val numBins = FFT_SIZE / 2 + 1
        val lowMel = hzToMel(80.0)
        val highMel = hzToMel(SAMPLE_RATE / 2.0)
        val melPoints = DoubleArray(NUM_MEL_BANDS + 2) { i ->
            lowMel + (highMel - lowMel) * i / (NUM_MEL_BANDS + 1)
        }
        val binIndices = IntArray(NUM_MEL_BANDS + 2) { i ->
            ((FFT_SIZE + 1) * melToHz(melPoints[i]) / SAMPLE_RATE).toInt().coerceIn(0, numBins - 1)
        }
        return Array(NUM_MEL_BANDS) { m ->
            FloatArray(numBins).apply {
                val left = binIndices[m]
                val center = binIndices[m + 1]
                val right = binIndices[m + 2]
                for (k in left until center) {
                    if (center > left) this[k] = (k - left).toFloat() / (center - left)
                }
                for (k in center..right) {
                    if (right > center) this[k] = (right - k).toFloat() / (right - center)
                }
            }
        }
    }

    private fun buildDctMatrix(): Array<FloatArray> {
        val scale = sqrt(2.0 / NUM_MEL_BANDS)
        return Array(NUM_MFCC) { c ->
            FloatArray(NUM_MEL_BANDS) { m ->
                (scale * cos(PI * c * (m + 0.5) / NUM_MEL_BANDS)).toFloat()
            }
        }
    }
}
