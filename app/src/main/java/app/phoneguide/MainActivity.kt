package app.phoneguide

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

class MainActivity : ComponentActivity() {
    private lateinit var speech: Speech
    private val capture by lazy { ViewModelProvider(this)[CaptureState::class.java] }
    private var resumed by mutableIntStateOf(0)
    private var listening by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        speech = Speech(this)
        setContent { GuideTheme { GuideApp() } }
    }

    override fun onResume() { super.onResume(); resumed++ }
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
        var task by rememberSaveable { mutableStateOf<GuideTask?>(null) }
        var input by remember(task) { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        var typingRequest by rememberSaveable { mutableStateOf(false) }
        var languageOpen by rememberSaveable { mutableStateOf(false) }
        var guideDisclosure by rememberSaveable { mutableStateOf(false) }
        var opening by remember { mutableStateOf(false) }
        var awaitingAudio by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        val cameraGuide = remember(resumed, task) { GuideService.connected }
        fun select(next: GuideTask?) {
            speech.cancelListening()
            listening = false
            speech.stopSpeaking()
            capture.clearNotice()
            task = next
            message = ""
        }
        fun interpret(phrase: String) {
            val match = taskFromSpeech(phrase)
            if (match != null) select(match) else message = lang.words(
                "Which task did you mean? Try other words or choose below.", "ఏ పని చేయాలి? మరోలా చెప్పండి లేదా కింద ఎంచుకోండి.", "कौन सा काम करना है? दूसरे शब्दों में कहें या नीचे चुनें।")
        }
        fun listen() {
            message = ""
            listening = true
            speech.listen(lang) { phrase ->
                listening = false
                if (phrase == null) {
                    message = lang.words("I couldn’t hear you on this phone. Try again or tap a task.",
                        "ఈ ఫోన్‌లో మీ మాట వినిపించలేదు. మళ్లీ ప్రయత్నించండి లేదా ఒక పని ఎంచుకోండి.",
                        "इस फ़ोन पर आपकी बात सुनाई नहीं दी। फिर बोलें या कोई काम चुनें।")
                } else if (task != null) {
                    input = listOf(input.trimEnd(), phrase).filter(String::isNotEmpty).joinToString(" ")
                } else interpret(phrase)
            }
        }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (awaitingAudio && granted) listen()
            else if (awaitingAudio) message = lang.words("You can tap a task or type instead.", "ఒక పని ఎంచుకోండి లేదా టైప్ చేయండి.", "आप कोई काम चुन सकते हैं या लिख सकते हैं।")
            awaitingAudio = false
        }
        fun talk() {
            if (listening) { speech.cancelListening(); listening = false }
            else if (!speech.canListen) message = lang.words(
                "Offline voice input is unavailable on this phone. You can still tap or type.",
                "ఈ ఫోన్‌లో ఆఫ్‌లైన్ వాయిస్ అందుబాటులో లేదు. నొక్కండి లేదా టైప్ చేయండి.",
                "इस फ़ोन पर ऑफ़लाइन आवाज़ से लिखना उपलब्ध नहीं है। आप टैप कर सकते हैं या लिख सकते हैं।")
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
            else { awaitingAudio = true; permission.launch(Manifest.permission.RECORD_AUDIO) }
        }
        val external = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            GuideService.stop()
            capture.finish(result.resultCode)
        }
        fun open(current: GuideTask) {
            if (current == GuideTask.INCREASE_TEXT && !GuideService.connected) {
                guideDisclosure = true
                return
            }
            if (opening || capture.saving || capture.output != null) return
            opening = true
            message = ""
            capture.clearNotice()
            focus.clearFocus()
            speech.stopSpeaking()
            speech.cancelListening()
            listening = false
            val origin = task
            val draft = input
            scope.launch {
                var plan: LaunchPlan? = null
                var handedOff = false
                try {
                    // Keep ownership of any new MediaStore row even if a rotation cancels this scope.
                    withContext(Dispatchers.IO) { plan = WorkflowLauncher.prepare(applicationContext, current, draft) }
                    val ready = requireNotNull(plan)
                    if (task != origin || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@launch
                    capture.output = ready.output?.toString()
                    GuideService.prepare(current.id, ready.packageName, lang)
                    external.launch(ready.intent)
                    handedOff = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: WorkflowFailure) {
                    message = failure.text(lang)
                } catch (_: RuntimeException) {
                    message = lang.words("Couldn’t open that app. Please try again.", "యాప్ తెరవలేకపోయాము. మళ్లీ ప్రయత్నించండి.", "ऐप नहीं खुला। फिर कोशिश करें।")
                } finally {
                    if (!handedOff && plan != null) {
                        GuideService.stop()
                        capture.output = null
                        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                            WorkflowLauncher.abandon(applicationContext, plan?.output)
                        }
                    }
                    opening = false
                }
            }
        }
        val notice = when (capture.saved) {
            true -> lang.words("Saved to your gallery.", "మీ గ్యాలరీలో సేవ్ అయింది.", "आपकी गैलरी में सहेजा गया।")
            false -> lang.words("Nothing was saved. You can try again.", "ఏదీ సేవ్ కాలేదు. మళ్లీ ప్రయత్నించండి.", "कुछ सहेजा नहीं गया। फिर कोशिश कर सकते हैं।")
            null -> ""
        }
        BackHandler(enabled = task != null || listening) { if (listening) talk() else select(null) }
        GuideScreen(lang, task, input, message.ifBlank { notice }, listening, opening || capture.saving, cameraGuide,
            select = { next ->
                if (next != null && next.inputLabel(lang) == null) open(next) else select(next)
            }, type = { input = it; message = "" }, talk = ::talk, open = ::open,
            typeRequest = { speech.cancelListening(); listening = false; typingRequest = true },
            language = { speech.cancelListening(); listening = false; languageOpen = true },
            guide = { speech.cancelListening(); listening = false; guideDisclosure = true },
            read = { current -> speech.cancelListening(); listening = false; speech.speak(lang, current.instruction(lang)) {
                message = lang.words("An offline voice for this language is unavailable.", "ఈ భాషకు ఆఫ్‌లైన్ వాయిస్ అందుబాటులో లేదు.", "इस भाषा के लिए ऑफ़लाइन आवाज़ उपलब्ध नहीं है।")
            } })
        if (typingRequest) RequestDialog(lang, dismiss = { typingRequest = false }) { phrase ->
            typingRequest = false
            interpret(phrase)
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
                "To highlight a button, Phone Guide uses Android accessibility access to check the current camera or Display settings screen. You do every tap. You can turn access off in Settings.",
                "కెమెరా లేదా డిస్‌ప్లే సెట్టింగ్‌లలో బటన్‌ను గుర్తించి చూపించడానికి ఆక్సెసిబిలిటీ అనుమతి అవసరం. నొక్కేది మీరే. సెట్టింగ్‌లలో ఎప్పుడైనా ఆపవచ్చు.",
                "कैमरे या डिस्प्ले सेटिंग में सही बटन दिखाने के लिए सुलभता की अनुमति चाहिए। हर टैप आप करते हैं। सेटिंग में इसे कभी भी बंद कर सकते हैं।")) },
            confirmButton = { TextButton(onClick = {
                guideDisclosure = false
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.onFailure {
                    message = lang.words("Open Accessibility in phone settings.", "సెట్టింగ్‌లలో ఆక్సెసిబిలిటీ తెరవండి.", "फ़ोन की सेटिंग में सुलभता खोलें।")
                }
            }) { Text(lang.words("Open settings", "సెట్టింగ్‌లు తెరవండి", "सेटिंग खोलें")) } },
            dismissButton = { TextButton(onClick = { guideDisclosure = false }) { Text(lang.words("Close", "మూసివేయండి", "बंद करें")) } })
    }
}
