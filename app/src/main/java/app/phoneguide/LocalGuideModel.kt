package app.phoneguide

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.Strictness
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

internal class LocalGuideModel(context: Context) : AutoCloseable {
    private val model = modelFile(context)
    private val cache = context.cacheDir
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val systemPrompt by lazy {
        context.assets.open("guide_prompt.txt").bufferedReader().use { it.readText() }
    }
    private val goalPrompt by lazy {
        context.assets.open("guide_goal_prompt.txt").bufferedReader().use { it.readText() }
    }
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private var engine: Engine? = null
    private var interpretedGoal: Pair<String, GuideGoal>? = null

    suspend fun next(goal: String, language: String, snapshot: GuideSnapshot): GuideDecision? =
        withContext(dispatcher) {
            val controls = snapshot.controls
            val current = engine ?: initialize()
            val intent = interpretedGoal?.takeIf { it.first == goal }?.second
                ?: interpret(current, goal)?.also { interpretedGoal = goal to it }
                ?: return@withContext null
            if (intent is GuideGoal.Unclear) {
                return@withContext GuideDecision(null, language.words(
                    "What would you like to change or do?",
                    "మీరు ఏమి మార్చాలని లేదా చేయాలని అనుకుంటున్నారు?",
                    "आप क्या बदलना या करना चाहते हैं?",
                ))
            }
            val config = ConversationConfig(
                systemInstruction = Contents.of(systemPrompt),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                automaticToolCalling = false,
                thinkingConfig = ThinkingConfig(enableThinking = false),
            )
            val ids = controls.map(GuideControl::id).toSet()
            val started = SystemClock.uptimeMillis()
            current.createConversation(config).use { conversation ->
                val response = conversation.sendMessage(
                    prompt((intent as GuideGoal.Objective).text, language, snapshot, controls),
                    maxOutputToken = 140,
                )
                val answer = response.toString()
                parseGuideDecision(answer, ids).also { decision ->
                    if (debug) Log.d("PhoneGuideModel",
                        "step_ms=${SystemClock.uptimeMillis() - started} valid=${decision != null} controls=${controls.size} selected_id=${decision?.controlId}")
                }
            }
        }

    private fun interpret(current: Engine, goal: String): GuideGoal? {
        val started = SystemClock.uptimeMillis()
        val config = ConversationConfig(
            systemInstruction = Contents.of(goalPrompt),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            automaticToolCalling = false,
            thinkingConfig = ThinkingConfig(enableThinking = false),
        )
        return current.createConversation(config).use { conversation ->
            parseGuideGoal(conversation.sendMessage(goal.take(500), maxOutputToken = 45).toString())
                .also { intent ->
                    if (debug) Log.d("PhoneGuideModel",
                        "goal_ms=${SystemClock.uptimeMillis() - started} valid=${intent != null} unclear=${intent is GuideGoal.Unclear}")
                }
        }
    }

    private fun initialize(): Engine {
        check(model.isFile) { "No offline guide model is installed." }
        val newEngine = Engine(EngineConfig(model.absolutePath, Backend.CPU(), cacheDir = cache.absolutePath))
        val started = SystemClock.uptimeMillis()
        try {
            newEngine.initialize()
        } catch (error: Exception) {
            runCatching { newEngine.close() }
            throw error
        }
        if (debug) Log.d("PhoneGuideModel", "initialize_ms=${SystemClock.uptimeMillis() - started}")
        engine = newEngine
        return newEngine
    }

    override fun close() {
        if (executor.isShutdown) return
        executor.execute { engine?.close() }
        dispatcher.close()
    }

    private fun prompt(goal: String, language: String, snapshot: GuideSnapshot, controls: List<GuideControl>): String {
        val screen = JsonObject().apply {
            addProperty("goal", goal.take(500))
            addProperty("answer_language", language.words("English", "Telugu", "Hindi"))
            addProperty("surface", snapshot.surface)
            addProperty("can_scroll", snapshot.canScroll)
            addProperty("can_open_app_drawer", snapshot.canOpenAppDrawer)
            addProperty("font_scale", snapshot.fontScale)
            addProperty("initial_font_scale", snapshot.startingFontScale)
            add("visible_controls", JsonArray().apply {
                for (control in controls) add(JsonObject().apply {
                    addProperty("id", control.id)
                    addProperty("label", control.label.take(80))
                    addProperty("resource", control.resourceId.substringAfterLast('/').take(60))
                })
            })
        }
        return "Current screen and goal:\n$screen\n\nNext step as one JSON object with candidate_id, instruction, and done:"
    }

    companion object {
        fun isInstalled(context: Context): Boolean = modelFile(context).let { it.isFile && it.length() > 0 }
        private fun modelFile(context: Context) = File(context.filesDir, "guidemodel.litertlm")
    }
}

private val strictJson = GsonBuilder().setStrictness(Strictness.STRICT).create()

internal sealed interface GuideGoal {
    data class Objective(val text: String) : GuideGoal
    data object Unclear : GuideGoal
}

internal fun parseGuideGoal(answer: String): GuideGoal? {
    val text = answer.trim()
    if (text == "UNCLEAR") return GuideGoal.Unclear
    if (text.isEmpty() || text.length > 220 || '\n' in text || '\r' in text) return null
    return GuideGoal.Objective(text)
}

internal fun parseGuideDecision(answer: String, visibleIds: Set<Int>): GuideDecision? {
    val response = try {
        strictJson.fromJson(answer, JsonObject::class.java) ?: return null
    } catch (_: JsonParseException) {
        return null
    }
    if (response.keySet() != setOf("candidate_id", "instruction", "done")) return null
    val instruction = response["instruction"].takeIf { it.isJsonPrimitive }?.asJsonPrimitive
        ?.takeIf { it.isString }?.asString?.trim()?.takeIf { it.isNotEmpty() && it.length <= 220 } ?: return null
    val done = response["done"].takeIf { it.isJsonPrimitive }?.asJsonPrimitive
        ?.takeIf { it.isBoolean }?.asBoolean ?: return null
    val candidate = response["candidate_id"]
    val id = if (candidate.isJsonNull) null else candidate.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
        ?.takeIf { it.isNumber }?.asString?.toIntOrNull()?.takeIf { it in visibleIds } ?: return null
    if (done && id != null) return null
    return GuideDecision(id, instruction)
}
