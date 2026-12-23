package ir.pixelstudio.app.tts

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Checks that the sherpa-onnx 2.x Android AAR in app/libs/ is on the compile/test
 * classpath. Native libraries are only loaded on Android, so the class is not initialized.
 */
class SherpaOnnxDependencyTest {
    @Test
    fun `sherpa-onnx OfflineTts and config classes are on the classpath`() {
        val loader = javaClass.classLoader
        val names = listOf(
            "com.k2fsa.sherpa.onnx.OfflineTts",
            "com.k2fsa.sherpa.onnx.OfflineTtsConfig",
            "com.k2fsa.sherpa.onnx.OfflineTtsModelConfig",
            "com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig",
        )
        for (name in names) {
            val clazz = Class.forName(name, false, loader)
            assertEquals(name, clazz.name)
        }
    }
}
