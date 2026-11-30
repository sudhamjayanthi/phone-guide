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
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private var engine: Engine? = null

    suspend fun next(goal: String, language: String, snapshot: GuideSnapshot): GuideDecision? =
        withContext(dispatcher) {
            val controls = snapshot.controls
            val current = engine ?: initialize()
            val config = ConversationConfig(
                systemInstruction = Contents.of(systemPrompt),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                automaticToolCalling = false,
            )
            val ids = controls.map(GuideControl::id).toSet()
            val started = SystemClock.uptimeMillis()
            current.createConversation(config).use { conversation ->
                val response = conversation.sendMessage(
                    prompt(goal, language, snapshot, controls),
                    maxOutputToken = 140,
                )
                val answer = response.toString()
                parseGuideDecision(answer, ids).also { decision ->
                    if (debug) Log.d("PhoneGuideModel",
                        "step_ms=${SystemClock.uptimeMillis() - started} valid=${decision != null} controls=${controls.size} selected_id=${decision?.controlId}")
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
