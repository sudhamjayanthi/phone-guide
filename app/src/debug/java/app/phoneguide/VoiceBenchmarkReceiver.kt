package app.phoneguide

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Debug-only fixture runner. It never records audio or reads a user-selected recording. */
class VoiceBenchmarkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            val output = JSONObject()
            var handle = 0L
            try {
                val name = intent.getStringExtra("model") ?: "ggml-base-q5_1.bin"
                require(name in setOf("ggml-base-q5_1.bin", "ggml-small-q5_1.bin", "ggml-dragonfly-q5_0.bin"))
                val model = File(context.filesDir, "models/$name")
                val bytes = File(context.filesDir, "asr-fixture.pcm").readBytes()
                require(bytes.size in 6400..960000 && bytes.size % 2 == 0)
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val samples = FloatArray(buffer.remaining()) { buffer.get() / 32768f }
                val start = SystemClock.elapsedRealtime()
                handle = OfflineVoice.load(model.absolutePath)
                check(handle != 0L) { "Model load failed" }
                val loaded = SystemClock.elapsedRealtime()
                val text = OfflineVoice.transcribe(handle, samples, intent.getStringExtra("language") ?: "en")
                val done = SystemClock.elapsedRealtime()
                output.put("model", name).put("audioMs", samples.size / 16).put("loadMs", loaded - start)
                    .put("decodeMs", done - loaded).put("fixtureTranscript", text)
            } catch (failure: Throwable) {
                output.put("error", failure.javaClass.simpleName + ": " + failure.message)
            } finally {
                if (handle != 0L) OfflineVoice.free(handle)
                File(context.filesDir, "asr-benchmark.json").writeText(output.toString())
                pending.finish()
            }
        }.start()
    }
}
