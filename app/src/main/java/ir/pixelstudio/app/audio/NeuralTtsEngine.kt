package ir.pixelstudio.app.audio

import android.content.Context
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import ir.pixelstudio.app.core.WavAudio
import ir.pixelstudio.app.core.WavPcm
import ir.pixelstudio.app.tts.NeuralVoiceModel
import ir.pixelstudio.app.tts.PersianG2p
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

const val NEURAL_ENGINE_UNAVAILABLE_HELP =
    "مدل صدای فارسی آفلاین در این نسخه در دسترس نیست. برنامه را دوباره نصب کنید یا از صدای گوشی استفاده کنید."

/**
 * Offline Persian narration with sherpa-onnx 2.0.4 [OfflineTts] and the bundled
 * vits-piper-fa_IR-amir-medium model.
 *
 * Path: text -> [PersianG2p.phonemize] -> Unicode codepoints in
 * [GenerationConfig.phonemeCodepoints] -> VITS/Piper model -> float samples -> mono 16-bit
 * PCM WAV written with [WavPcm.encode] -> [WavPcm.parse], so the rest of the pipeline
 * (timeline, subtitles, preview, export) receives the same [TtsClip] as Android system TTS.
 *
 * Running this engine on a real Android device is UNVERIFIED (no device or emulator in the
 * build environment). The model path itself was proven with tools/persian_g2p_tts_proof.py
 * and tools/generate_voice_samples.py.
 */
class NeuralTtsEngine(context: Context) : NarrationSynth {
    private val appContext = context.applicationContext
    private var tts: OfflineTts? = null
    private var speed: Float = 1.0f

    override val engineId: String get() = NarrationEngines.NEURAL_ENGINE_ID

    /** Loads the model from assets on a background thread. Returns true only when it is usable. */
    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        if (tts != null) return@withContext true
        if (!NeuralVoiceModel.isAvailable(appContext)) return@withContext false
        try {
            tts = OfflineTts(assetManager = appContext.assets, config = buildConfig())
            true
        } catch (_: Throwable) {
            tts = null
            false
        }
    }

    override fun setSpeechRate(rate: Float) {
        speed = rate.coerceIn(0.5f, 2.0f)
    }

    override suspend fun synthesize(text: String, outputFile: File): TtsClip = withContext(Dispatchers.Default) {
        val engine = tts ?: throw TtsException(NEURAL_ENGINE_UNAVAILABLE_HELP)
        if (text.isBlank()) throw TtsException("متن جمله روایت خالی است.")
        val phonemes = PersianG2p.phonemize(text)
        if (phonemes.isBlank()) throw TtsException("متن فارسی برای ساخت روایت پیدا نشد.")
        if (!PersianG2p.isValidPhonemeString(phonemes)) {
            throw TtsException("تلفظ این جمله با مدل صدای فارسی سازگار نیست.")
        }
        val genConfig = GenerationConfig().apply {
            sid = 0
            speed = this@NeuralTtsEngine.speed
            silenceScale = NeuralVoiceModel.SILENCE_SCALE
            phonemeCodepoints = arrayOf(phonemeCodepoints(phonemes))
        }
        val audio = try {
            engine.generateWithConfig("", genConfig)
        } catch (e: Throwable) {
            throw TtsException("ساخت صدای آفلاین ناموفق بود: ${e.message ?: e.javaClass.simpleName}")
        }
        if (audio.samples.isEmpty() || audio.sampleRate <= 0) {
            throw TtsException("صدای آفلاین برای این جمله خالی بود.")
        }
        val wav = WavAudio(audio.sampleRate, 1, WavPcm.pcm16(audio.samples))
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()
        outputFile.writeBytes(WavPcm.encode(wav))
        val parsed = WavPcm.parse(outputFile.readBytes())
            ?: throw TtsException("صدای ساخته‌شده WAV PCM 16-bit معتبر نیست.")
        TtsClip(parsed, emptyList())
    }

    override fun shutdown() {
        val t = tts
        tts = null
        try {
            t?.release()
        } catch (_: Throwable) {
        }
    }

    companion object {
        /** One codepoint per phoneme; sherpa-onnx adds BOS/PAD/EOS itself. */
        fun phonemeCodepoints(phonemes: String): IntArray = IntArray(phonemes.length) { phonemes[it].code }

        fun buildConfig(
            modelPath: String = NeuralVoiceModel.MODEL_ASSET,
            tokensPath: String = NeuralVoiceModel.TOKENS_ASSET,
        ): OfflineTtsConfig = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = modelPath,
                    tokens = tokensPath,
                    noiseScale = NeuralVoiceModel.NOISE_SCALE,
                    noiseScaleW = NeuralVoiceModel.NOISE_SCALE_W,
                    lengthScale = NeuralVoiceModel.LENGTH_SCALE,
                ),
                numThreads = numThreads(),
                debug = false,
                provider = "cpu",
            ),
            maxNumSentences = 1,
            silenceScale = NeuralVoiceModel.SILENCE_SCALE,
        )

        /** VITS is CPU heavy; two threads are a good balance on phones. */
        fun numThreads(): Int = Runtime.getRuntime().availableProcessors().coerceIn(1, 2)
    }
}
