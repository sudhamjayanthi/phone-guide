package app.phoneguide

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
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

@Composable private fun Microphone(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 32f
        val color = Color.White
        val stroke = Stroke(2.2f * unit, cap = StrokeCap.Round)
        drawRoundRect(color, Offset(12 * unit, 3 * unit), Size(8 * unit, 17 * unit),
            androidx.compose.ui.geometry.CornerRadius(4 * unit), style = stroke)
        drawArc(color, 0f, 180f, false, Offset(7 * unit, 6 * unit), Size(18 * unit, 18 * unit), style = stroke)
        drawLine(color, Offset(16 * unit, 24 * unit), Offset(16 * unit, 29 * unit), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(12 * unit, 29 * unit), Offset(20 * unit, 29 * unit), stroke.width, StrokeCap.Round)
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
        Microphone(Modifier.fillMaxSize(.27f))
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

@Composable internal fun GuideScreen(
    lang: String,
    goal: String,
    message: String,
    listening: Boolean,
    talk: () -> Unit,
    teach: () -> Unit,
    language: () -> Unit,
    setup: () -> Unit,
    typeRequest: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = Paper) {
        Column(Modifier.safeDrawingPadding().imePadding().fillMaxSize().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Phone Guide", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                TextButton(onClick = language) {
                    Text(lang.words("English", "తెలుగు", "हिन्दी"), fontSize = 17.sp)
                }
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Heading(lang.words("How can I help?", "ఏం చేద్దాం?", "क्या करना चाहेंगे?"))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TalkButton(lang, listening, talk)
                    TextButton(onClick = typeRequest) {
                        Text(if (goal.isBlank()) lang.words("Type instead", "టైప్ చేయండి", "लिखकर बताएँ")
                            else lang.words("Edit request", "అభ్యర్థన సవరించండి", "अनुरोध बदलें"), fontSize = 17.sp)
                    }
                }
                Notice(message)
                if (goal.isNotBlank()) {
                    Text(lang.words("Your request", "మీ అభ్యర్థన", "आपका अनुरोध"), color = Slate, fontSize = 16.sp)
                    Text(goal, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 24.sp, lineHeight = 32.sp)
                    Button(
                        onClick = teach, enabled = !listening, shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                    ) {
                        Text(lang.words("Teach me", "నాకు నేర్పించు", "मुझे सिखाएँ"), fontSize = 21.sp)
                    }
                }
                TextButton(onClick = setup) {
                    Text(lang.words("Accessibility setup", "ఆక్సెసిబిలిటీ ఏర్పాటు", "सुलभता सेटअप"), fontSize = 16.sp)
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

@Composable internal fun RequestDialog(lang: String, initial: String, dismiss: () -> Unit, submit: (String) -> Unit) {
    var phrase by remember(initial) { mutableStateOf(initial) }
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
