package app.phoneguide

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Debug-only fixture runner. It never records audio or reads a user-selected recording. */
class VoiceBenchmarkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        VoiceFixture.write(context, JSONObject().put("phase", "received"))
        val pending = goAsync()
        Thread { try { VoiceFixture.run(context, intent) } finally { pending.finish() } }.start()
    }
}

/** Foreground runner avoids broadcast execution limits when benchmarking larger ASR models. */
class VoiceBenchmarkActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val label = TextView(this).apply { text = "Running offline speech fixture…"; textSize = 24f; setPadding(32, 64, 32, 32) }
        setContentView(label)
        VoiceFixture.write(this, JSONObject().put("phase", "activity_started"))
        Thread {
            val result = VoiceFixture.run(applicationContext, intent)
            runOnUiThread { if (!isDestroyed) label.text = result.toString(2) }
        }.start()
    }
}

private object VoiceFixture {
    fun write(context: Context, result: JSONObject) = File(context.filesDir, "asr-benchmark.json").writeText(result.toString())

    @Synchronized fun run(context: Context, intent: Intent): JSONObject {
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
            output.put("model", name).put("audioMs", samples.size / 16).put("phase", "loading")
            write(context, output)
            val start = SystemClock.elapsedRealtime()
            handle = OfflineVoice.load(model.absolutePath)
            check(handle != 0L) { "Model load failed" }
            val loaded = SystemClock.elapsedRealtime()
            output.put("loadMs", loaded - start).put("phase", "decoding")
            write(context, output)
            val text = OfflineVoice.transcribe(handle, samples, intent.getStringExtra("language") ?: "en")
            val done = SystemClock.elapsedRealtime()
            output.put("decodeMs", done - loaded).put("fixtureTranscript", text).put("phase", "done")
        } catch (failure: Throwable) {
            output.put("phase", "failed").put("error", failure.javaClass.simpleName + ": " + failure.message)
        } finally {
            if (handle != 0L) OfflineVoice.free(handle)
            write(context, output)
        }
        return output
    }
}
