package app.phoneguide

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Ink = Color(0xFF151518)
private val Paper = Color(0xFFFBFAF8)
private val Slate = Color(0xFF525258)
private val Mist = Color(0xFFECEBE8)
private val Curve = RoundedCornerShape(24.dp)
private val scheme = lightColorScheme(primary = Ink, onPrimary = Color.White, secondary = Slate,
    surface = Paper, background = Paper, onSurface = Ink, onBackground = Ink,
    surfaceContainerHigh = Paper, outline = Slate)
@Composable internal fun GuideTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)

private enum class Symbol { MIC, CAMERA, VIDEO, YOUTUBE, SEARCH, MESSAGE, BACK, DOWN, SOUND }
private fun GuideTask.symbol() = when (this) {
    GuideTask.PLAY_VIDEO -> Symbol.YOUTUBE
    GuideTask.SEARCH_YOUTUBE -> Symbol.SEARCH
    GuideTask.TAKE_PHOTO -> Symbol.CAMERA
    GuideTask.RECORD_VIDEO -> Symbol.VIDEO
    GuideTask.INCREASE_TEXT -> Symbol.SEARCH
    GuideTask.WHATSAPP_MESSAGE -> Symbol.MESSAGE
}

@Composable private fun Glyph(symbol: Symbol, color: Color = Ink, modifier: Modifier = Modifier.size(28.dp)) {
    Canvas(modifier) {
        val u = size.minDimension / 32f
        fun p(x: Int, y: Int) = Offset(x * u, y * u)
        fun line(x: Int, y: Int, x2: Int, y2: Int) = drawLine(color, p(x,y), p(x2,y2), 2.2f*u, StrokeCap.Round)
        val edge = Stroke(2.2f*u, cap = StrokeCap.Round)
        fun frame(x:Int,y:Int,w:Int,h:Int,r:Int) = drawRoundRect(color, p(x,y), Size(w*u,h*u), CornerRadius(r*u), style=edge)
        when (symbol) {
            Symbol.MIC -> { frame(12,3,8,17,4); drawArc(color,0f,180f,false,p(7,6),Size(18*u,18*u),style=edge); line(16,24,16,29); line(12,29,20,29) }
            Symbol.CAMERA -> { frame(3,9,26,19,4); line(9,9,11,5); line(11,5,20,5); line(20,5,23,9); drawCircle(color,5*u,p(16,18),style=edge) }
            Symbol.YOUTUBE -> { frame(2,6,28,20,6); drawPath(Path().apply { moveTo(13*u,11*u); lineTo(21*u,16*u); lineTo(13*u,21*u); close() },color) }
            Symbol.MESSAGE -> { frame(3,4,26,21,8); line(8,24,7,29); line(7,29,15,25); for (i in 0..2) drawCircle(color,1.35f*u,p(10+i*6,15)) }
            Symbol.VIDEO -> { frame(2,7,18,18,4); line(20,13,29,8); line(29,8,29,24); line(29,24,20,19) }
            Symbol.SEARCH -> { drawCircle(color, 8*u, p(13,13), style=edge); line(19,19,28,28) }
            Symbol.DOWN -> { line(8,13,16,20); line(16,20,24,13) }
            Symbol.BACK -> { line(26,16,6,16); line(6,16,14,8); line(6,16,14,24) }
            Symbol.SOUND -> { line(5,12,10,12); line(10,12,17,6); line(17,6,17,26); line(17,26,10,20); line(10,20,5,20); line(5,20,5,12); drawArc(color,-55f,110f,false,p(11,6),Size(17*u,20*u),style=edge) }
        }
    }
}

/** Nested translucent contours give the microphone a lit, tactile surround. */
@Composable private fun VoiceLight(active: Boolean, modifier: Modifier = Modifier) {
    val entry = remember { Animatable(0f) }
    val motion = ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(motion) { if (motion) entry.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) else entry.snapTo(1f) }
    val phase = if (active && motion) {
        val transition = rememberInfiniteTransition(label = "listening")
        transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "breath").value
    } else 0f
    val tones = remember { listOf(Color(0xFFACB9FF), Color(0xFF9B82E8), Color(0xFFF4B9C9),
        Color(0xFFE1F4F3), Color(0xFF7FCCD3), Color(0xFFACB9FF)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * (.397f + .016f * phase)
            val brush = Brush.sweepGradient(tones, Offset.Zero)
            translate(center.x, center.y) {
                for (layer in 0 until 12) {
                    val path = Path()
                    for (i in 0..84) {
                        val a = i * (2 * PI / 84)
                        val v = r * (1 + .095 * sin(3*a + layer*.12 + phase*.8 + entry.value) + .05*cos(2*a-layer*.14)) - layer*r*.022
                        val x = (v*cos(a)).toFloat()
                        val y = (v*sin(a)).toFloat()
                        if (i==0) path.moveTo(x,y) else path.lineTo(x,y)
                    }
                    path.close()
                    drawPath(path, brush, alpha = .32f + .05f*layer, style = Stroke((r*.032f).coerceAtLeast(1f)))
                }
            }
        }
        Glyph(Symbol.MIC, Color.White, Modifier.fillMaxSize(.27f))
    }
}

@Composable private fun Notice(text: String) {
    if (text.isNotBlank()) Text(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(Mist).semantics { liveRegion = LiveRegionMode.Polite }.padding(16.dp),
        fontSize = 18.sp, lineHeight = 27.sp)
}
@Composable private fun Heading(text: String) = Text(text, Modifier.semantics { heading() },
    fontSize = 42.sp, lineHeight = 48.sp, letterSpacing = (-1.7).sp, fontWeight = FontWeight.Bold)

@Composable private fun TalkButton(lang: String, listening: Boolean, talk: () -> Unit) {
    val label = if (listening) lang.words("Listening…", "వింటున్నాను…", "सुन रहा हूँ…")
        else lang.words("Tap to talk", "మాట్లాడండి", "बोलने के लिए दबाएँ")
    Row(Modifier.fillMaxWidth().clip(Curve).background(Ink).clickable(role = Role.Button, onClick = talk)
        .padding(vertical = 10.dp, horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VoiceLight(listening, Modifier.size(92.dp))
        Column(Modifier.weight(1f)) {
            Text(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White,
                fontSize = 27.sp, lineHeight = 35.sp, fontWeight = FontWeight.SemiBold)
            if (listening) Text(lang.words("Tap to stop", "ఆపడానికి నొక్కండి", "रोकने के लिए दबाएँ"), color = Color.White, fontSize = 16.sp)
        }
    }
}

@Composable private fun TaskRow(title: String, icon: Symbol, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 66.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Mist),
            contentAlignment = Alignment.Center) { Glyph(icon) }
        Text(title, Modifier.weight(1f), fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable internal fun GuideScreen(lang: String, task: GuideTask?, input: String, message: String,
    listening: Boolean, opening: Boolean, cameraGuide: Boolean, select: (GuideTask?) -> Unit,
    type: (String) -> Unit, talk: () -> Unit, open: (GuideTask) -> Unit,
    language: () -> Unit, guide: () -> Unit, typeRequest: () -> Unit, read: (GuideTask) -> Unit) {
    Surface(Modifier.fillMaxSize(), color = Paper) {
        Column(Modifier.safeDrawingPadding().imePadding().fillMaxSize().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                if (task == null) {
                    // The paired dots repeat the light and microphone at pocket size.
                    Canvas(Modifier.size(24.dp)) {
                        drawCircle(Ink, size.width*.3f, Offset(size.width*.35f,center.y))
                        drawCircle(Ink, size.width*.17f, Offset(size.width*.82f,center.y))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Phone Guide", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                } else {
                    TextButton(onClick = { select(null) }) {
                        Glyph(Symbol.BACK, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(lang.words("Back", "వెనక్కి", "वापस"), fontSize = 17.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = language) {
                    Text(lang.words("English", "తెలుగు", "हिन्दी"), fontSize = 17.sp)
                    Glyph(Symbol.DOWN, modifier = Modifier.size(16.dp))
                }
            }
            AnimatedContent(targetState = task, transitionSpec = { fadeIn(tween(210)) togetherWith fadeOut(tween(110)) },
                label = "task page") { current ->
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (current == null) {
                        Heading(lang.words("How can I help?", "ఏం చేద్దాం?", "क्या करना चाहेंगे?"))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            TalkButton(lang, listening, talk)
                            TextButton(onClick = typeRequest) {
                                Text(lang.words("Type instead", "టైప్ చేయండి", "लिखकर बताएँ"), fontSize = 17.sp)
                            }
                        }
                        Notice(message)
                        Column {
                            val tasks = listOf(GuideTask.TAKE_PHOTO, GuideTask.RECORD_VIDEO, GuideTask.PLAY_VIDEO,
                                GuideTask.SEARCH_YOUTUBE, GuideTask.WHATSAPP_MESSAGE)
                            for (action in tasks) {
                                TaskRow(action.title(lang), action.symbol(), !opening) { select(action) }
                                HorizontalDivider(color = Mist)
                            }
                        }
                        TextButton(onClick = guide) {
                            Text(lang.words("Tap guide", "మార్గదర్శి", "मार्गदर्शन"), fontSize = 16.sp)
                        }
                    } else {
                        Heading(current.title(lang))
                        if (current.inputLabel(lang) == null) Text(current.instruction(lang), fontSize = 21.sp, lineHeight = 30.sp, color = Slate)
                        val label = current.inputLabel(lang)
                        if (label != null) {
                            val focus = LocalFocusManager.current
                            OutlinedTextField(input, onValueChange = type, modifier = Modifier.fillMaxWidth(),
                                label = { Text(label) }, placeholder = { Text(current.hint(lang)) },
                                shape = RoundedCornerShape(16.dp), maxLines = 4,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                                trailingIcon = { IconButton(onClick = talk, modifier = Modifier.semantics {
                                    contentDescription = if (listening) lang.words("Stop listening","వినడం ఆపండి","सुनना रोकें")
                                        else lang.words("Dictate","చెప్పండి","बोलकर लिखें")
                                }) { Glyph(Symbol.MIC, modifier = Modifier.size(24.dp)) } })
                            if (listening) Text(lang.words("Listening…","వింటున్నాను…","सुन रहा हूँ…"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 18.sp)
                        }
                        Button(onClick = { open(current) }, enabled = !opening && (label == null || input.isNotBlank()),
                            shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                            Text(when (current) {
                                GuideTask.TAKE_PHOTO, GuideTask.RECORD_VIDEO -> lang.words("Open camera", "కెమెరా తెరవండి", "कैमरा खोलें")
                                GuideTask.INCREASE_TEXT -> if (cameraGuide) lang.words("Open Display settings", "డిస్‌ప్లే సెట్టింగ్‌లు తెరవండి", "डिस्प्ले सेटिंग खोलें") else lang.words("Enable tap guide", "మార్గదర్శిని ఆన్ చేయండి", "मार्गदर्शन चालू करें")
                                GuideTask.WHATSAPP_MESSAGE -> lang.words("Choose contact", "పరిచయాన్ని ఎంచుకోండి", "संपर्क चुनें")
                                else -> lang.words("Open YouTube", "YouTube తెరవండి", "YouTube खोलें")
                            }, fontSize = 21.sp)
                        }
                        Notice(message)
                        TextButton(onClick = { read(current) }) {
                            Glyph(Symbol.SOUND, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(8.dp))
                            Text(lang.words("Read aloud", "చదివి వినిపించు", "पढ़कर सुनाएँ"), fontSize = 18.sp)
                        }
                        if (current == GuideTask.TAKE_PHOTO || current == GuideTask.RECORD_VIDEO) {
                            HorizontalDivider(color = Mist)
                            TextButton(onClick = guide) { Text(if (cameraGuide) lang.words("Camera tap guide is on","కెమెరా మార్గదర్శి ఆన్‌లో ఉంది","कैमरा मार्गदर्शन चालू है")
                                else lang.words("Set up camera tap guide", "కెమెరా మార్గదర్శిని ఏర్పాటు చేయండి", "कैमरा मार्गदर्शन चालू करें"), fontSize = 17.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun LanguageDialog(lang: String, dismiss: () -> Unit, choose: (String) -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(lang.words("Language","భాష","भाषा")) },
        text = { Column { for ((tag,name) in listOf("te" to "తెలుగు", "hi" to "हिन्दी", "en" to "English")) {
            Row(Modifier.fillMaxWidth().clickable(role=Role.RadioButton) { choose(tag) }
                .heightIn(min=60.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = tag == lang, onClick = null); Spacer(Modifier.width(16.dp))
                Text(name, fontSize=22.sp)
            }
        } } }, confirmButton = { TextButton(onClick=dismiss) { Text(lang.words("Close","మూసివేయండి","बंद करें")) } })
}

@Composable internal fun RequestDialog(lang: String, dismiss: () -> Unit, submit: (String) -> Unit) {
    var phrase by remember { mutableStateOf("") }
    fun send() { if (phrase.isNotBlank()) submit(phrase.trim()) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(lang.words("What do you need?", "ఏం కావాలి?", "क्या करना है?")) },
        text = { OutlinedTextField(phrase, { phrase = it }, singleLine = true,
            label = { Text(lang.words("Your request", "మీ అభ్యర్థన", "आपका अनुरोध")) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { send() })) },
        confirmButton = { TextButton(onClick = ::send, enabled = phrase.isNotBlank()) {
            Text(lang.words("Continue", "కొనసాగించండి", "आगे बढ़ें"))
        } }, dismissButton = { TextButton(onClick = dismiss) { Text(lang.words("Close", "మూసివేయండి", "बंद करें")) } })
}
