package ir.pixelstudio.app.tts

import android.content.Context
import android.content.res.AssetManager

/**
 * Bundled offline Persian voice model: vits-piper-fa_IR-amir-medium (CC0, 22,050 Hz, 1 speaker).
 *
 * Decision: the model is bundled inside the APK under [ASSET_DIR] and read directly by
 * sherpa-onnx through [AssetManager]. The build stores `.onnx` and `.txt` assets uncompressed
 * (`androidResources.noCompress` in app/build.gradle.kts) because sherpa-onnx reads assets with
 * a single memory buffer. No download, no network and no extra copy on the device are needed.
 *
 * The `espeak-ng-data` folder of the upstream archive is not bundled: the app always passes
 * phoneme codepoints from [PersianG2p], so the espeak-ng text frontend is never used.
 */
object NeuralVoiceModel {
    /** Voice id used in project settings (`Project.voiceName`). */
    const val NEURAL_VOICE_ID = "neural:fa_IR-amir-medium"

    const val ASSET_DIR = "tts/fa_IR-amir-medium"
    const val MODEL_FILE = "fa_IR-amir-medium.onnx"
    const val TOKENS_FILE = "tokens.txt"
    const val MODEL_ASSET = "$ASSET_DIR/$MODEL_FILE"
    const val TOKENS_ASSET = "$ASSET_DIR/$TOKENS_FILE"

    const val MODEL_BYTES = 63_152_970L
    const val TOKENS_BYTES = 940L
    const val MODEL_SHA256 = "ec6cf5d89067fcf72c410206d42b83ebaf95ee8219ecd169c85c6868a2ab977c"
    const val TOKENS_SHA256 = "ef3a7e4a8d1af0c9d4dc45aaae1a6242ebe24a7ed6f3d025a49eb29682784c6d"

    const val SAMPLE_RATE = 22_050
    const val NUM_SPEAKERS = 1

    // Values from fa_IR-amir-medium.onnx.json (kept in assets for reference).
    const val NOISE_SCALE = 0.667f
    const val NOISE_SCALE_W = 0.8f
    const val LENGTH_SCALE = 1.0f
    const val SILENCE_SCALE = 0.2f

    /**
     * Returns true only when both model files exist as uncompressed asset entries with the
     * expected byte size. [AssetManager.openFd] fails for compressed assets, so this also
     * guarantees that sherpa-onnx can read them with a single buffer.
     */
    fun isAvailable(assets: AssetManager): Boolean =
        isAssetAvailable(assets, MODEL_ASSET, MODEL_BYTES) &&
            isAssetAvailable(assets, TOKENS_ASSET, TOKENS_BYTES)

    fun isAvailable(context: Context): Boolean = try {
        isAvailable(context.applicationContext.assets)
    } catch (_: Throwable) {
        false
    }

    private fun isAssetAvailable(assets: AssetManager, path: String, expectedBytes: Long): Boolean = try {
        assets.openFd(path).use { fd -> fd.length == expectedBytes }
    } catch (_: Throwable) {
        false
    }
}
