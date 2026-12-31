package com.customai.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AgentResult(
    val reply: String,
    val sourceBadge: String = "Nova",
    val toolLog: String? = null
)

/**
 * Multi-AI Router with automatic provider failover + key rotation + offline phone commands.
 * Supports:
 * 1) Offline Instant Commands (zero API, zero latency)
 * 2) Google Gemini (free AI Studio keys, comma-separated rotation + tool calling)
 * 3) Groq (ultra-fast Llama free tier, comma-separated rotation)
 * 4) OpenRouter (free :free models pool, comma-separated rotation)
 */
class MultiAiRouter(private val deviceActions: DeviceActions) {

    private val offline = OfflineCommandEngine(deviceActions)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    suspend fun ask(userMessage: String, config: AssistantConfig): AgentResult {
        if (config.offlineCommandsFirst) {
            offline.tryExecute(userMessage, config)?.let { return it }
        }

        return withContext(Dispatchers.IO) {
            val langInstruction = LanguageCatalog.byCode(config.replyLanguageCode).instruction
            val fullSystem = "${config.systemPrompt} $langInstruction"

            val order = buildProviderOrder(config)
            if (order.isEmpty()) {
                return@withContext AgentResult(
                    reply = "No API key added yet. Tip: offline commands like 'battery', 'open YouTube', 'notifications', and 'alarm 7:30' still work right now! Add a free Gemini, Groq, or OpenRouter key in Customize for full AI chat.",
                    sourceBadge = "No Key"
                )
            }

            val errors = mutableListOf<String>()
            for ((provider, key) in order) {
                val res = when (provider) {
                    "gemini" -> callGemini(userMessage, fullSystem, key, config)
                    "groq" -> callOpenAiCompatible(
                        url = "https://api.groq.com/openai/v1/chat/completions",
                        model = "llama-3.3-70b-versatile",
                        apiKey = key,
                        systemPrompt = fullSystem,
                        userMessage = userMessage,
                        badge = "Groq • Llama 3.3"
                    )
                    "openrouter" -> callOpenAiCompatible(
                        url = "https://openrouter.ai/api/v1/chat/completions",
                        model = "meta-llama/llama-3.3-70b-instruct:free",
                        apiKey = key,
                        systemPrompt = fullSystem,
                        userMessage = userMessage,
                        badge = "OpenRouter • Free"
                    )
                    else -> null
                }

                if (res != null && res.first != null) {
                    return@withContext res.first!!
                }
                val err = res?.second ?: "$provider failed"
                errors.add(err)
                if (!config.autoFailover) break
            }

            AgentResult(
                reply = "All configured AI providers failed. Check your keys in Customize.\n\nDetails:\n" + errors.joinToString("\n") { "- $it" },
                sourceBadge = "Failover Error"
            )
        }
    }

    private fun buildProviderOrder(config: AssistantConfig): List<Pair<String, String>> {
        val geminiKeys = splitKeys(config.geminiApiKey).map { "gemini" to it }
        val groqKeys = splitKeys(config.groqApiKey).map { "groq" to it }
        val openRouterKeys = splitKeys(config.openRouterApiKey).map { "openrouter" to it }

        return when (config.preferredProvider) {
            "groq" -> groqKeys + geminiKeys + openRouterKeys
            "openrouter" -> openRouterKeys + geminiKeys + groqKeys
            "gemini" -> geminiKeys + groqKeys + openRouterKeys
            else -> geminiKeys + groqKeys + openRouterKeys
        }
    }

    private fun splitKeys(raw: String): List<String> =
        raw.split(",", "\n", ";").map { it.trim() }.filter { it.isNotEmpty() }

    private fun callGemini(
        userMessage: String,
        systemPrompt: String,
        apiKey: String,
        config: AssistantConfig
    ): Pair<AgentResult?, String?> {
        val model = config.geminiModel.ifBlank { "gemini-3.5-flash-lite" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
        )
        val tools = JSONArray().put(JSONObject().put("functionDeclarations", buildGeminiTools()))
        val payload = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("tools", tools)

        val (status, json) = postJson(url, payload)
        if (status !in 200..299 || json == null) {
            val msg = json?.optJSONObject("error")?.optString("message").orEmpty().ifBlank { "HTTP $status" }
            return null to "Gemini ($model): $msg"
        }

        val candidate = json.optJSONArray("candidates")?.optJSONObject(0)
            ?: return null to "Gemini ($model): empty candidate"
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            ?: return null to "Gemini ($model): empty parts"

        var functionCall: JSONObject? = null
        val textReply = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            if (part.has("functionCall")) functionCall = part.getJSONObject("functionCall")
            if (part.has("text")) textReply.append(part.getString("text"))
        }

        if (functionCall == null) {
            return AgentResult(textReply.toString().ifBlank { "Done." }, "Gemini • $model") to null
        }

        val fnName = functionCall.getString("name")
        val fnArgs = functionCall.optJSONObject("args") ?: JSONObject()
        val toolOutput = executeTool(fnName, fnArgs, config)

        contents.put(candidate.getJSONObject("content"))
        contents.put(
            JSONObject()
                .put("role", "function")
                .put(
                    "parts", JSONArray().put(
                        JSONObject().put(
                            "functionResponse", JSONObject()
                                .put("name", fnName)
                                .put("response", JSONObject().put("result", toolOutput))
                        )
                    )
                )
        )

        val (_, secondJson) = postJson(url, JSONObject().put("contents", contents).put("tools", tools))
        val finalText = secondJson
            ?.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text")
            .orEmpty()
            .ifBlank { toolOutput }

        return AgentResult(finalText, "Gemini • $model", "$fnName → $toolOutput") to null
    }

    private fun callOpenAiCompatible(
        url: String,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userMessage: String,
        badge: String
    ): Pair<AgentResult?, String?> {
        val body = JSONObject()
            .put("model", model)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userMessage))
            )
            .put("temperature", 0.6)

        val (status, json) = postJson(
            url, body,
            headers = mapOf("Authorization" to "Bearer $apiKey")
        )
        if (status !in 200..299 || json == null) {
            val msg = json?.optJSONObject("error")?.optString("message").orEmpty().ifBlank { "HTTP $status" }
            return null to "$badge: $msg"
        }

        val reply = json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
            .trim()
        if (reply.isBlank()) return null to "$badge: empty reply"
        return AgentResult(reply, badge) to null
    }

    private fun executeTool(name: String, args: JSONObject, config: AssistantConfig): String {
        val acc = PhoneControlAccessibilityService.instance
        val blocked = config.blockedPackages.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val activePkg = acc?.getCurrentPackage().orEmpty()
        val isUiMutation = name in setOf("tap_text", "type_text", "scroll_down")
        if (isUiMutation && blocked.any { it.equals(activePkg, ignoreCase = true) }) {
            return "Blocked by safety rule inside $activePkg."
        }
        return when (name) {
            "get_battery" -> deviceActions.getBatteryStatus()
            "open_app" -> deviceActions.openApp(args.optString("app_name"))
            "set_alarm" -> deviceActions.setAlarm(args.optInt("hour", 7), args.optInt("minute", 0), args.optString("label", "Alarm"))
            "set_volume" -> deviceActions.setMediaVolumePercent(args.optInt("percent", 50))
            "read_notifications" -> AssistantNotificationListener.getSummary(10)
            "read_screen" -> acc?.readScreenText() ?: "Accessibility Service is not enabled."
            "tap_text" -> if (acc?.tapByText(args.optString("text")) == true) "Tapped." else "Element not found."
            "type_text" -> if (acc?.typeIntoFocusedField(args.optString("text")) == true) "Typed text." else "No editable field found."
            "scroll_down" -> if (acc?.scrollForward() == true) "Scrolled down." else "Nothing scrollable."
            "press_back" -> if (acc?.pressBack() == true) "Went back." else "Accessibility Service is not enabled."
            "press_home" -> if (acc?.pressHome() == true) "Went home." else "Accessibility Service is not enabled."
            "open_notification_shade" -> if (acc?.openNotifications() == true) "Opened notifications." else "Accessibility Service is not enabled."
            else -> "Unknown tool: $name"
        }
    }

    private fun buildGeminiTools(): JSONArray = JSONArray()
        .put(decl("get_battery", "Check phone battery level and charging state."))
        .put(decl("read_notifications", "Read recent phone notifications."))
        .put(decl("read_screen", "Read visible text and buttons on the current phone screen."))
        .put(decl("press_back", "Press the Android Back button."))
        .put(decl("press_home", "Press the Android Home button."))
        .put(decl("scroll_down", "Scroll down on the current screen."))
        .put(decl("open_notification_shade", "Pull down the notification shade."))
        .put(decl("open_app", "Open an installed app by name.",
            JSONObject().put("app_name", strProp("App name such as WhatsApp, YouTube, Camera")), listOf("app_name")))
        .put(decl("tap_text", "Tap a button or item on screen containing the given text.",
            JSONObject().put("text", strProp("Visible label or text to tap")), listOf("text")))
        .put(decl("type_text", "Type text into the active input field.",
            JSONObject().put("text", strProp("Text to type")), listOf("text")))
        .put(decl("set_volume", "Set media volume percentage (0-100).",
            JSONObject().put("percent", JSONObject().put("type", "INTEGER").put("description", "0 to 100")), listOf("percent")))
        .put(decl("set_alarm", "Set an alarm on the phone.",
            JSONObject()
                .put("hour", JSONObject().put("type", "INTEGER").put("description", "Hour 0-23"))
                .put("minute", JSONObject().put("type", "INTEGER").put("description", "Minute 0-59"))
                .put("label", strProp("Optional alarm label")),
            listOf("hour", "minute")))

    private fun decl(name: String, desc: String, props: JSONObject? = null, required: List<String> = emptyList()): JSONObject {
        val obj = JSONObject().put("name", name).put("description", desc)
        if (props != null) {
            obj.put("parameters", JSONObject().put("type", "OBJECT").put("properties", props).put("required", JSONArray(required)))
        }
        return obj
    }

    private fun strProp(desc: String) = JSONObject().put("type", "STRING").put("description", desc)

    private fun postJson(
        url: String,
        body: JSONObject,
        headers: Map<String, String> = emptyMap()
    ): Pair<Int, JSONObject?> {
        return try {
            val builder = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
            headers.forEach { (k, v) -> builder.addHeader(k, v) }
            client.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                resp.code to if (text.isBlank()) null else JSONObject(text)
            }
        } catch (e: Exception) {
            -1 to JSONObject().put("error", JSONObject().put("message", e.message ?: "Network error"))
        }
    }
}
