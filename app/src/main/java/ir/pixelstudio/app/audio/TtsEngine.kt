package ir.pixelstudio.app.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import ir.pixelstudio.app.core.RangeSpan
import ir.pixelstudio.app.core.WavAudio
import ir.pixelstudio.app.core.WavPcm
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val TTS_ENGINE_MISSING_HELP =
    "موتور تبدیل متن به گفتار در دسترس نیست. برنامه «Speech Recognition & Synthesis» (Google Speech Services) را از Play Store نصب یا به‌روزرسانی کنید. سپس: تنظیمات ← زبان و ورودی ← تبدیل متن به گفتار ← موتور Google ← نصب داده صوتی ← فارسی."

const val TTS_FA_VOICE_MISSING_HELP =
    "صدای فارسی (fa-IR) روی گوشی فعال نیست. برنامه «Speech Recognition & Synthesis» (Google Speech Services) را به‌روزرسانی کنید و از تنظیمات ← زبان و ورودی ← تبدیل متن به گفتار ← موتور Google ← نصب داده صوتی، فارسی را دانلود کنید. یا با برچسب صریح، صدای زبان دیگری را انتخاب کنید (تلفظ فارسی درست نخواهد بود)."

class TtsException(message: String) : Exception(message)

/** Result of synthesizing one sentence: decoded WAV audio and optional engine word ranges. */
data class TtsClip(val wav: WavAudio, val ranges: List<RangeSpan>)

/**
 * Thin wrapper around android.speech.tts.TextToSpeech.
 * Local only: uses the phone engine/voice. Device behaviour (engine availability, fa voice,
 * synthesizeToFile, onRangeStart frames) is NOT verified on a real phone.
 */
class AndroidTtsEngine(context: Context) : NarrationSynth {
    private val appContext = context.applicationContext

    override val engineId: String get() = NarrationEngines.SYSTEM_ENGINE_ID
    private var tts: TextToSpeech? = null
    private val waiters = ConcurrentHashMap<String, CancellableContinuation<Unit>>()
    private val rangeMap = ConcurrentHashMap<String, MutableList<RangeSpan>>()
    private val counter = AtomicInteger(0)

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            val cont = waiters.remove(utteranceId) ?: return
            if (cont.isActive) cont.resume(Unit)
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            fail(utteranceId, -1)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            fail(utteranceId, errorCode)
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            val list = rangeMap[utteranceId] ?: return
            synchronized(list) { list.add(RangeSpan(start, end, frame)) }
        }
    }

    private fun fail(utteranceId: String?, errorCode: Int) {
        val cont = waiters.remove(utteranceId) ?: return
        if (cont.isActive) {
            cont.resumeWithException(
                TtsException("موتور صدا برای این جمله خطا داد (کد $errorCode). $TTS_FA_VOICE_MISSING_HELP"),
            )
        }
    }

    /** Connects to the default TTS engine. Returns true only when onInit reports SUCCESS. */
    suspend fun connect(): Boolean = withContext(Dispatchers.Main) {
        if (tts != null) return@withContext true
        var ok = false
        val connected = withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val engine = try {
                    TextToSpeech(appContext) { status ->
                        ok = status == TextToSpeech.SUCCESS
                        if (cont.isActive) cont.resume(ok)
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(false)
                    null
                }
                tts = engine
            }
        } ?: false
        if (!connected || !ok) {
            try { tts?.shutdown() } catch (_: Exception) {}
            tts = null
            return@withContext false
        }
        try {
            tts?.setOnUtteranceProgressListener(listener)
        } catch (_: Exception) {
        }
        true
    }

    fun faLocale(): Locale = Locale.forLanguageTag("fa-IR")

    fun isFaAvailable(): Boolean {
        val t = tts ?: return false
        return try {
            t.isLanguageAvailable(faLocale()) >= TextToSpeech.LANG_AVAILABLE
        } catch (_: Exception) {
            false
        }
    }

    fun voices(): List<Voice> = try {
        tts?.voices?.toList().orEmpty()
    } catch (_: Exception) {
        emptyList()
    }

    /** Applies the selected voice. Empty [voiceName] means the engine default voice for fa-IR. */
    fun applyVoice(voiceName: String): Boolean {
        val t = tts ?: return false
        if (voiceName.isBlank()) {
            if (!isFaAvailable()) return false
            return try {
                t.setLanguage(faLocale()) >= TextToSpeech.LANG_AVAILABLE
            } catch (_: Exception) {
                false
            }
        }
        val v = voices().firstOrNull { it.name == voiceName } ?: return false
        return try {
            t.setLanguage(v.locale)
            t.setVoice(v) == TextToSpeech.SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    override fun setSpeechRate(rate: Float) {
        try {
            tts?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
        } catch (_: Exception) {
        }
    }

    /**
     * Synthesizes [text] into a local WAV file with synthesizeToFile, waits for onDone,
     * reads the WAV PCM data and returns the real duration. Must be called on the main thread.
     * Each call gets a 30 s timeout (long sentences at slow rate still finish).
     */
    suspend fun synthesizeToFile(text: String, outputFile: File): TtsClip {
        val t = tts ?: throw TtsException(TTS_ENGINE_MISSING_HELP)
        if (text.isBlank()) throw TtsException("متن جمله روایت خالی است.")
        val id = "ps_${counter.incrementAndGet()}"
        val ranges = mutableListOf<RangeSpan>()
        rangeMap[id] = ranges
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()
        var spans: List<RangeSpan> = emptyList()
        try {
            val completed = withTimeoutOrNull(30_000) {
                suspendCancellableCoroutine<Unit> { cont ->
                    waiters[id] = cont
                    cont.invokeOnCancellation { waiters.remove(id) }
                    val params = Bundle().apply {
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                    }
                    val res = try {
                        t.synthesizeToFile(text, params, outputFile, id)
                    } catch (e: Exception) {
                        waiters.remove(id)
                        if (cont.isActive) {
                            cont.resumeWithException(
                                TtsException("شروع ساخت فایل صدا ناموفق بود: ${e.message ?: e.javaClass.simpleName}"),
                            )
                        }
                        TextToSpeech.ERROR
                    }
                    if (res != TextToSpeech.SUCCESS) {
                        waiters.remove(id)
                        if (cont.isActive) {
                            cont.resumeWithException(
                                TtsException("موتور صدا ساخت فایل جمله را نپذیرفت. $TTS_FA_VOICE_MISSING_HELP"),
                            )
                        }
                    }
                }
            }
            if (completed == null) {
                throw TtsException("ساخت صدای جمله بیش از حد طول کشید (Timeout). $TTS_FA_VOICE_MISSING_HELP")
            }
            spans = synchronized(ranges) { ranges.toList() }
        } finally {
            waiters.remove(id)
            rangeMap.remove(id)
        }
        if (!outputFile.exists() || outputFile.length() < 44L) {
            throw TtsException("موتور صدا فایل WAV نساخت. $TTS_FA_VOICE_MISSING_HELP")
        }
        val wav = WavPcm.parse(outputFile.readBytes())
            ?: throw TtsException("صدای ساخته‌شده WAV PCM 16-bit معتبر نیست. $TTS_FA_VOICE_MISSING_HELP")
        return TtsClip(wav, spans)
    }

    override suspend fun synthesize(text: String, outputFile: File): TtsClip = synthesizeToFile(text, outputFile)

    /** Plays a short sample with the current language/voice/rate. */
    fun speak(text: String) {
        val t = tts ?: return
        try {
            t.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "ps_say_${counter.incrementAndGet()}")
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try { tts?.stop() } catch (_: Exception) {}
    }

    override fun shutdown() {
        val t = tts
        tts = null
        try { t?.stop() } catch (_: Exception) {}
        try { t?.shutdown() } catch (_: Exception) {}
        waiters.values.forEach { if (it.isActive) it.cancel() }
        waiters.clear()
        rangeMap.clear()
    }
}
