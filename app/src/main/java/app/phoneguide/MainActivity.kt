package app.phoneguide

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalFocusManager

class MainActivity : ComponentActivity() {
    private lateinit var speech: Speech
    private var listening by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        speech = Speech(this)
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            Log.d("PhoneGuideSpeech", "onDeviceAvailable=${speech.canListen}")
        }
        setContent { GuideTheme { GuideApp() } }
    }

    override fun onPause() {
        listening = false
        speech.cancelListening()
        speech.stopSpeaking()
        super.onPause()
    }
    override fun onDestroy() { speech.close(); super.onDestroy() }

    @Composable private fun GuideApp() {
        val prefs = remember { getSharedPreferences("guide", Context.MODE_PRIVATE) }
        var lang by remember { mutableStateOf(prefs.getString("language", null) ?: resources.configuration.locales[0].language.takeIf { it in setOf("te", "hi") } ?: "en") }
        var goal by rememberSaveable { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        var typingRequest by rememberSaveable { mutableStateOf(false) }
        var languageOpen by rememberSaveable { mutableStateOf(false) }
        var guideDisclosure by rememberSaveable { mutableStateOf(false) }
        var awaitingAudio by rememberSaveable { mutableStateOf(false) }
        val focus = LocalFocusManager.current
        fun listen() {
            message = ""
            listening = true
            speech.listen(lang, processing = {
                message = lang.words("Transcribing on this phone…", "ఈ ఫోన్‌లో మాటలను రాస్తున్నాను…", "इसी फ़ोन पर आपकी बात लिख रहा हूँ…")
            }) { phrase ->
                listening = false
                message = ""
                if (phrase.isNullOrBlank()) {
                    message = lang.words("Voice input could not transcribe that. Try again or type your request.",
                        "మాటలు గుర్తించలేకపోయాను. మళ్లీ ప్రయత్నించండి లేదా టైప్ చేయండి.",
                        "आपकी बात समझ नहीं आई। फिर बोलें या अपना अनुरोध लिखें।")
                } else {
                    goal = phrase.trim()
                }
            }
        }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (awaitingAudio && granted) listen()
            else if (awaitingAudio) message = lang.words("You can type your request instead.", "మీ అభ్యర్థనను టైప్ చేయండి.", "आप अपना अनुरोध लिख सकते हैं।")
            awaitingAudio = false
        }
        fun talk() {
            if (listening) { speech.cancelListening(); listening = false; message = "" }
            else if (!speech.canListen) message = lang.words(
                "Offline voice input is unavailable on this phone. You can type your request instead.",
                "ఈ ఫోన్‌లో ఆఫ్‌లైన్ వాయిస్ అందుబాటులో లేదు. మీ అభ్యర్థనను టైప్ చేయండి.",
                "इस फ़ोन पर ऑफ़लाइन आवाज़ से लिखना उपलब्ध नहीं है। आप अपना अनुरोध लिख सकते हैं।")
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
            else { awaitingAudio = true; permission.launch(Manifest.permission.RECORD_AUDIO) }
        }
        fun stopListening() {
            speech.cancelListening()
            listening = false
            message = ""
        }
        fun startTeaching() {
            if (goal.isBlank()) return
            if (!GuideService.connected) {
                guideDisclosure = true
                return
            }
            focus.clearFocus()
            stopListening()
            speech.stopSpeaking()
            GuideService.teach(goal, lang)
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }
        BackHandler(enabled = listening) { stopListening() }
        GuideScreen(lang, goal, message, listening, talk = ::talk, teach = ::startTeaching,
            typeRequest = { stopListening(); typingRequest = true },
            language = { stopListening(); languageOpen = true },
            setup = { stopListening(); guideDisclosure = true })
        if (typingRequest) RequestDialog(lang, goal, dismiss = { typingRequest = false }) { phrase ->
            typingRequest = false
            goal = phrase
            message = ""
        }
        if (languageOpen) LanguageDialog(lang, dismiss = { languageOpen = false }) {
            lang = it
            prefs.edit().putString("language", it).apply()
            speech.stopSpeaking()
            message = ""
            languageOpen = false
        }
        if (guideDisclosure) AlertDialog(onDismissRequest = { guideDisclosure = false },
            title = { Text(lang.words("Show where to tap", "ఎక్కడ నొక్కాలో చూపించు", "कहाँ टैप करें")) },
            text = { Text(lang.words(
                "Phone Guide reads visible screen controls to suggest and highlight the next step. You make every tap. Turn access off anytime in Settings.",
                "తెరపై ఉన్న బటన్‌లను గుర్తించి తదుపరి దశను చూపడానికి ఆక్సెసిబిలిటీ అనుమతి అవసరం. నొక్కేది మీరే. సెట్టింగ్‌లలో ఎప్పుడైనా ఆపవచ్చు.",
                "स्क्रीन के बटन देखकर अगला कदम दिखाने के लिए सुलभता की अनुमति चाहिए। हर टैप आप करते हैं। सेटिंग में इसे कभी भी बंद कर सकते हैं।")) },
            confirmButton = { TextButton(onClick = {
                guideDisclosure = false
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.onFailure {
                    message = lang.words("Open Accessibility in phone settings.", "సెట్టింగ్‌లలో ఆక్సెసిబిలిటీ తెరవండి.", "फ़ोन की सेटिंग में सुलभता खोलें।")
                }
            }) { Text(lang.words("Open settings", "సెట్టింగ్‌లు తెరవండి", "सेटिंग खोलें")) } },
            dismissButton = { TextButton(onClick = { guideDisclosure = false }) { Text(lang.words("Close", "మూసివేయండి", "बंद करें")) } })
    }
}
