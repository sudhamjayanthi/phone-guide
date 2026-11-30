package app.phoneguide

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech

internal fun String.words(en: String, te: String, hi: String) = when (this) {
    "te" -> te
    "hi" -> hi
    else -> en
}

internal class Speech(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private var speaker: TextToSpeech? = null
    private var speakerReady = false
    private var closed = false
    private var pendingSpeech: Pair<String, String>? = null
    private var speechFailure: (() -> Unit)? = null

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private class Recording {
        val cancelled = AtomicBoolean(false)
        var recorder: AudioRecord? = null
        var handle: Long = 0
    }
    private var recording: Recording? = null
    val canListen: Boolean get() = OfflineVoice.available(context) ||
        (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
    val engineName: String get() = OfflineVoice.model(context)?.name ?: "Android offline voice"

    private fun recordOffline(language: String, processing: () -> Unit, received: (String?) -> Unit) {
        val session = Recording()
        recording = session
        worker.execute {
            var result: String? = null
            try {
                val minimum = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                require(minimum > 0)
                val audio = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum * 2, 6400))
                synchronized(session) { session.recorder = audio }
                check(audio.state == AudioRecord.STATE_INITIALIZED)
                if (!session.cancelled.get()) audio.startRecording()
                val all = FloatArray(16000 * 15)
                val chunk = ShortArray(1600)
                var count = 0
                var lastVoice = 0
                var voiced = 0
                while (!session.cancelled.get() && count < all.size) {
                    val read = audio.read(chunk, 0, minOf(chunk.size, all.size - count))
                    check(read > 0)
                    var energy = 0.0
                    for (i in 0 until read) { val v = chunk[i].toInt(); energy += v.toDouble() * v }
                    if (kotlin.math.sqrt(energy / read) > 220) { lastVoice = count + read; voiced += read }
                    for (i in 0 until read) all[count + i] = chunk[i] / 32768f
                    count += read
                    if (voiced >= 3200 && count - lastVoice >= 19200) break
                    if (voiced == 0 && count >= 16000 * 6) break
                }
                synchronized(session) {
                    if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop()
                    audio.release()
                    session.recorder = null
                }
                if (!session.cancelled.get() && voiced >= 3200) {
                    main.post { if (recording === session && !closed) processing() }
                    val model = checkNotNull(OfflineVoice.model(context))
                    val handle = OfflineVoice.load(model.absolutePath)
                    check(handle != 0L)
                    synchronized(session) { session.handle = handle }
                    if (!session.cancelled.get()) result = OfflineVoice.transcribe(handle, all.copyOf(count), language).trim().takeIf { it.isNotBlank() }
                }
            } catch (_: Exception) {
                result = null
            } finally {
                synchronized(session) {
                    session.recorder?.let { audio -> runCatching { audio.stop() }; audio.release() }
                    session.recorder = null
                    if (session.handle != 0L) OfflineVoice.free(session.handle)
                    session.handle = 0
                }
                main.post {
                    if (recording === session && !session.cancelled.get() && !closed) {
                        recording = null
                        received(result)
                    }
                }
            }
        }
    }

    fun listen(language: String, processing: () -> Unit = {}, received: (String?) -> Unit) {
        cancelListening()
        stopSpeaking()
        if (OfflineVoice.available(context)) {
            recordOffline(language, processing, received)
            return
        }
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            received(null)
            return
        }
        try {
            val current = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = current
            fun finish(value: String?) {
                if (recognizer !== current) return
                cancelListening()
                received(value)
            }
            current.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) =
                    finish(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                override fun onError(error: Int) = finish(null)
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            current.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "$language-IN")
            })
        } catch (_: RuntimeException) {
            cancelListening()
            received(null)
        }
    }

    fun cancelListening() {
        val session = recording
        recording = null
        if (session != null) synchronized(session) {
            session.cancelled.set(true)
            session.recorder?.let { runCatching { it.stop() } }
            if (session.handle != 0L) OfflineVoice.cancel(session.handle)
        }
        val current = recognizer
        recognizer = null
        current?.destroy()
    }

    fun speak(language: String, text: String, unavailable: () -> Unit) {
        pendingSpeech = language to text
        speechFailure = unavailable
        if (speakerReady) readPending()
        else if (speaker == null) {
            speaker = TextToSpeech(context) { status ->
                if (!closed) {
                    speakerReady = status == TextToSpeech.SUCCESS
                    if (speakerReady) readPending() else {
                        speechFailure?.invoke()
                        stopSpeaking()
                        speaker?.shutdown()
                        speaker = null
                    }
                }
            }
        }
    }

    private fun readPending() {
        val (language, text) = pendingSpeech ?: return
        pendingSpeech = null
        val engine = speaker ?: return
        val voice = engine.voices.orEmpty().filter {
            it.locale.language == language && !it.isNetworkConnectionRequired &&
                !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }.maxByOrNull { it.quality + if (it.locale.country == "IN") 1000 else 0 }
        if (voice == null || engine.setVoice(voice) == TextToSpeech.ERROR ||
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "guide") == TextToSpeech.ERROR) speechFailure?.invoke()
        speechFailure = null
    }

    fun stopSpeaking() {
        pendingSpeech = null
        speechFailure = null
        speaker?.stop()
    }

    fun close() {
        closed = true
        cancelListening()
        stopSpeaking()
        speaker?.shutdown()
        worker.shutdown()
    }
}
