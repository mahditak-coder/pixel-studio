package ir.pixelstudio.app.audio

import ir.pixelstudio.app.tts.NeuralVoiceModel
import ir.pixelstudio.app.tts.PersianG2p
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** Unit tests for the voice selection rules and the bundled neural model description. */
class NarrationEnginesTest {
    @Test
    fun `default and explicit neural selections prefer the neural voice only when available`() {
        assertTrue(NarrationVoices.prefersNeural("", neuralAvailable = true))
        assertFalse(NarrationVoices.prefersNeural("", neuralAvailable = false))
        assertTrue(NarrationVoices.prefersNeural(NarrationVoices.NEURAL, neuralAvailable = true))
        assertFalse(NarrationVoices.prefersNeural(NarrationVoices.NEURAL, neuralAvailable = false))
        assertFalse(NarrationVoices.prefersNeural(NarrationVoices.SYSTEM_DEFAULT, neuralAvailable = true))
        assertFalse(NarrationVoices.prefersNeural("fa-ir-x-xyz", neuralAvailable = true))
    }

    @Test
    fun `isNeuralSelection treats empty and explicit neural ids as neural`() {
        assertTrue(NarrationVoices.isNeuralSelection(""))
        assertTrue(NarrationVoices.isNeuralSelection("   "))
        assertTrue(NarrationVoices.isNeuralSelection(NarrationVoices.NEURAL))
        assertFalse(NarrationVoices.isNeuralSelection(NarrationVoices.SYSTEM_DEFAULT))
        assertFalse(NarrationVoices.isNeuralSelection("fa-ir-x-xyz"))
    }

    @Test
    fun `androidVoiceName maps system default to the engine default and keeps other names`() {
        assertEquals("", NarrationVoices.androidVoiceName(NarrationVoices.SYSTEM_DEFAULT))
        assertEquals("", NarrationVoices.androidVoiceName(""))
        assertEquals("fa-ir-x-xyz", NarrationVoices.androidVoiceName("fa-ir-x-xyz"))
        assertEquals(NarrationVoices.NEURAL, NarrationVoices.androidVoiceName(NarrationVoices.NEURAL))
    }

    @Test
    fun `displayLabel uses the neural label for default and explicit neural`() {
        assertEquals(NarrationVoices.NEURAL_LABEL, NarrationVoices.displayLabel(""))
        assertEquals(NarrationVoices.NEURAL_LABEL, NarrationVoices.displayLabel(NarrationVoices.NEURAL))
        assertEquals(NarrationVoices.SYSTEM_DEFAULT_LABEL, NarrationVoices.displayLabel(NarrationVoices.SYSTEM_DEFAULT))
        assertEquals("fa-ir-x-xyz", NarrationVoices.displayLabel("fa-ir-x-xyz"))
    }

    @Test
    fun `engine ids and explicit neural voice id are stable`() {
        assertEquals("neural:fa_IR-amir-medium", NeuralVoiceModel.NEURAL_VOICE_ID)
        assertEquals("neural:fa_IR-amir-medium", NarrationVoices.NEURAL)
        assertEquals("sherpa-onnx-vits-fa_IR-amir-medium", NarrationEngines.NEURAL_ENGINE_ID)
        assertEquals("android-tts", NarrationEngines.SYSTEM_ENGINE_ID)
    }

    @Test
    fun `phonemeCodepoints converts each phoneme to its unicode code and adds nothing else`() {
        val phonemes = PersianG2p.phonemize("سلام دنیا")
        assertEquals("salˈ\u0251m donjˈ\u0251", phonemes)
        val expected = IntArray(phonemes.length) { phonemes[it].code }
        assertArrayEquals(expected, NeuralTtsEngine.phonemeCodepoints(phonemes))
        assertArrayEquals(IntArray(0), NeuralTtsEngine.phonemeCodepoints(""))
    }

    @Test
    fun `bundled model assets exist with the recorded size and sha256`() {
        val assetsDir = listOf(
            File("src/main/assets"),
            File("app/src/main/assets"),
        ).firstOrNull { it.isDirectory }
        assertTrue("assets directory not found", assetsDir != null)
        val model = File(assetsDir, NeuralVoiceModel.MODEL_ASSET)
        val tokens = File(assetsDir, NeuralVoiceModel.TOKENS_ASSET)
        assertTrue("missing model asset", model.isFile)
        assertTrue("missing tokens asset", tokens.isFile)
        assertEquals(NeuralVoiceModel.MODEL_BYTES, model.length())
        assertEquals(NeuralVoiceModel.TOKENS_BYTES, tokens.length())
        assertEquals(NeuralVoiceModel.MODEL_SHA256, sha256(model))
        assertEquals(NeuralVoiceModel.TOKENS_SHA256, sha256(tokens))
    }

    @Test
    fun `bundled model config matches the model json`() {
        val assetsDir = listOf(
            File("src/main/assets"),
            File("app/src/main/assets"),
        ).firstOrNull { it.isDirectory }
        assertTrue("assets directory not found", assetsDir != null)
        val json = File(assetsDir, "${NeuralVoiceModel.ASSET_DIR}/fa_IR-amir-medium.onnx.json").readText()
        assertTrue(json.contains("\"sample_rate\": 22050"))
        assertTrue(json.contains("\"noise_scale\": 0.667"))
        assertTrue(json.contains("\"noise_w\": 0.8"))
        assertTrue(json.contains("\"num_speakers\": 1"))
        assertEquals(22_050, NeuralVoiceModel.SAMPLE_RATE)
        assertEquals(1, NeuralVoiceModel.NUM_SPEAKERS)
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
