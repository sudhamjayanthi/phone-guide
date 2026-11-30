package app.phoneguide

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

internal fun taskFromSpeech(phrase: String): GuideTask? = LocalIntentClassifier.classify(phrase)

internal class Speech(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private var speaker: TextToSpeech? = null
    private var speakerReady = false
    private var closed = false
    private var pendingSpeech: Pair<String, String>? = null
    private var speechFailure: (() -> Unit)? = null

    val canListen: Boolean get() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    fun listen(language: String, received: (String?) -> Unit) {
        cancelListening()
        stopSpeaking()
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
    }
}
