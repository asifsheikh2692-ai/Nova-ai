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
    val toolLog: String? = null
)

class GeminiAgentClient(
    private val deviceActions: DeviceActions
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private val model = "gemini-3.5-flash-lite"

    suspend fun ask(userMessage: String, config: AssistantConfig): AgentResult = withContext(Dispatchers.IO) {
        if (config.geminiApiKey.isBlank()) {
            return@withContext AgentResult(
                "Add your free Gemini API key (from aistudio.google.com) in the Settings tab first."
            )
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${config.geminiApiKey}"
        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
        )

        val tools = JSONArray().put(
            JSONObject().put("functionDeclarations", buildToolDeclarations())
        )

        val payload = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", config.systemPrompt))))
            .put("contents", contents)
            .put("tools", tools)

        val firstJson = postJson(url, payload) ?: return@withContext AgentResult("Network error calling Gemini API.")
        val candidate = firstJson.optJSONArray("candidates")?.optJSONObject(0)
            ?: return@withContext AgentResult("No response from model: ${firstJson.optString("error", "unknown")}")

        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            ?: return@withContext AgentResult("Empty response.")

        var functionCall: JSONObject? = null
        val textReply = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            if (part.has("functionCall")) functionCall = part.getJSONObject("functionCall")
            if (part.has("text")) textReply.append(part.getString("text"))
        }

        if (functionCall == null) {
            return@withContext AgentResult(textReply.toString().ifBlank { "Done." })
        }

        val fnName = functionCall.getString("name")
        val fnArgs = functionCall.optJSONObject("args") ?: JSONObject()
        val toolOutput = executeTool(fnName, fnArgs, config)

        // Feed tool result back to Gemini for a natural spoken reply.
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

        val secondJson = postJson(url, JSONObject().put("contents", contents).put("tools", tools))
        val finalText = secondJson
            ?.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text")
            .orEmpty()
            .ifBlank { toolOutput }

        AgentResult(reply = finalText, toolLog = "$fnName -> $toolOutput")
    }

    private fun executeTool(name: String, args: JSONObject, config: AssistantConfig): String {
        val acc = PhoneControlAccessibilityService.instance
        val blocked = config.blockedPackages.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val activePkg = acc?.getCurrentPackage().orEmpty()
        val isUiMutation = name in setOf("tap_text", "type_text", "scroll_down")

        if (isUiMutation && blocked.any { it.equals(activePkg, ignoreCase = true) }) {
            return "Blocked by safety rule: AI cannot tap/type inside $activePkg."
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

    private fun buildToolDeclarations(): JSONArray = JSONArray()
        .put(decl("get_battery", "Check phone battery level and charging state."))
        .put(decl("read_notifications", "Read recent phone notifications."))
        .put(decl("read_screen", "Read visible text and buttons on the current phone screen."))
        .put(decl("press_back", "Press the Android Back button."))
        .put(decl("press_home", "Press the Android Home button."))
        .put(decl("scroll_down", "Scroll down on the current screen."))
        .put(decl("open_notification_shade", "Pull down the notification shade."))
        .put(
            decl("open_app", "Open an installed app by name.",
                JSONObject().put("app_name", strProp("App name such as WhatsApp, YouTube, Camera")),
                listOf("app_name")
            )
        )
        .put(
            decl("tap_text", "Tap a button or item on screen containing the given text.",
                JSONObject().put("text", strProp("Visible label or text to tap")),
                listOf("text")
            )
        )
        .put(
            decl("type_text", "Type text into the active input field.",
                JSONObject().put("text", strProp("Text to type")),
                listOf("text")
            )
        )
        .put(
            decl("set_volume", "Set media volume percentage (0-100).",
                JSONObject().put("percent", JSONObject().put("type", "INTEGER").put("description", "0 to 100")),
                listOf("percent")
            )
        )
        .put(
            decl("set_alarm", "Set an alarm on the phone.",
                JSONObject()
                    .put("hour", JSONObject().put("type", "INTEGER").put("description", "Hour 0-23"))
                    .put("minute", JSONObject().put("type", "INTEGER").put("description", "Minute 0-59"))
                    .put("label", strProp("Optional alarm label")),
                listOf("hour", "minute")
            )
        )

    private fun decl(name: String, desc: String, props: JSONObject? = null, required: List<String> = emptyList()): JSONObject {
        val obj = JSONObject().put("name", name).put("description", desc)
        if (props != null) {
            obj.put(
                "parameters", JSONObject()
                    .put("type", "OBJECT")
                    .put("properties", props)
                    .put("required", JSONArray(required))
            )
        }
        return obj
    }

    private fun strProp(desc: String) = JSONObject().put("type", "STRING").put("description", desc)

    private fun postJson(url: String, body: JSONObject): JSONObject? {
        return try {
            val req = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (text.isBlank()) null else JSONObject(text)
            }
        } catch (_: Exception) {
            null
        }
    }
}
