package app.phoneguide

import android.content.Context
import java.io.File

internal object OfflineVoice {
    private val loaded = runCatching { System.loadLibrary("phoneguide_voice") }.isSuccess
    fun model(context: Context): File? = listOf("ggml-dragonfly-q5_0.bin", "ggml-small-q5_1.bin", "ggml-base-q5_1.bin")
        .map { File(context.filesDir, "models/$it") }.firstOrNull { it.isFile && it.length() > 10_000_000 }
    fun available(context: Context) = loaded && model(context) != null
    external fun load(path: String): Long
    external fun transcribe(handle: Long, samples: FloatArray, language: String): String
    external fun cancel(handle: Long)
    external fun free(handle: Long)
}
