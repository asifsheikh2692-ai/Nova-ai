package com.customai.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatItem(val fromUser: Boolean, val text: String, val toolLog: String? = null)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private lateinit var prefs: AssistantPreferences
    private lateinit var agent: GeminiAgentClient
    private val pendingVoiceCommand = mutableStateOf<String?>(null)

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            pendingVoiceCommand.value = spoken
        }
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = AssistantPreferences(this)
        agent = GeminiAgentClient(DeviceActions(this))
        tts = TextToSpeech(this, this)

        requestRuntimePermissions()
        intent?.getStringExtra(WakeWordService.EXTRA_VOICE_COMMAND)?.takeIf { it.isNotBlank() }?.let {
            pendingVoiceCommand.value = it
        }

        setContent {
            val amoled = darkColorScheme(
                primary = Color(0xFF4F9CFF),
                background = Color(0xFF000000),
                surface = Color(0xFF101216),
                surfaceVariant = Color(0xFF1A1D24),
                onBackground = Color.White,
                onSurface = Color.White
            )
            MaterialTheme(colorScheme = amoled) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NovaApp()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(WakeWordService.EXTRA_VOICE_COMMAND)?.takeIf { it.isNotBlank() }?.let {
            pendingVoiceCommand.value = it
        }
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
        }
    }

    private fun speak(text: String, config: AssistantConfig) {
        if (!config.autoSpeak) return
        tts?.setSpeechRate(config.voiceSpeed)
        tts?.setPitch(config.voicePitch)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nova_reply")
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    @Composable
    private fun NovaApp() {
        val config by prefs.configFlow.collectAsState(initial = AssistantConfig())
        val scope = rememberCoroutineScope()
        var tab by remember { mutableIntStateOf(0) }
        var input by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val messages = remember {
            mutableStateListOf(
                ChatItem(false, "Ready. Tap the mic, type a command, or enable Wake Word in Settings.")
            )
        }

        fun sendPrompt(text: String) {
            val cleaned = text.trim()
            if (cleaned.isEmpty() || busy) return
            messages.add(ChatItem(true, cleaned))
            input = ""
            busy = true
            scope.launch {
                val res = agent.ask(cleaned, config)
                messages.add(ChatItem(false, res.reply, res.toolLog))
                speak(res.reply, config)
                busy = false
            }
        }

        val voiceCmd = pendingVoiceCommand.value
        LaunchedEffect(voiceCmd) {
            if (!voiceCmd.isNullOrBlank()) {
                pendingVoiceCommand.value = null
                sendPrompt(voiceCmd)
            }
        }

        Scaffold(
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF0A0C10)) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Default.SmartToy, null) },
                        label = { Text(config.assistantName) }
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Default.Settings, null) },
                        label = { Text("Customize") }
                    )
                }
            }
        ) { inner ->
            if (tab == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .padding(12.dp)
                ) {
                    Text(
                        "${config.assistantName} AI",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(messages) { msg ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = if (msg.fromUser) Alignment.End else Alignment.Start
                            ) {
                                Surface(
                                    color = if (msg.fromUser) Color(0xFF1F4B8F) else Color(0xFF171A21),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(msg.text, color = Color.White, fontSize = 15.sp)
                                        if (!msg.toolLog.isNullOrBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text("Tool: ${msg.toolLog}", color = Color(0xFF8AB4F8), fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (busy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("Ask ${config.assistantName}...") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            }
                            speechLauncher.launch(intent)
                        }) {
                            Icon(Icons.Default.Mic, contentDescription = "Voice")
                        }
                        IconButton(onClick = { sendPrompt(input) }) {
                            Icon(Icons.Default.Send, contentDescription = "Send")
                        }
                    }
                }
            } else {
                SettingsScreen(config = config, modifier = Modifier.padding(inner))
            }
        }
    }

    @Composable
    private fun SettingsScreen(config: AssistantConfig, modifier: Modifier = Modifier) {
        val scope = rememberCoroutineScope()
        var name by remember(config) { mutableStateOf(config.assistantName) }
        var wake by remember(config) { mutableStateOf(config.wakeWord) }
        var prompt by remember(config) { mutableStateOf(config.systemPrompt) }
        var apiKey by remember(config) { mutableStateOf(config.geminiApiKey) }
        var speed by remember(config) { mutableFloatStateOf(config.voiceSpeed) }
        var pitch by remember(config) { mutableFloatStateOf(config.voicePitch) }
        var autoSpeak by remember(config) { mutableStateOf(config.autoSpeak) }
        var blocked by remember(config) { mutableStateOf(config.blockedPackages) }
        var savedMsg by remember { mutableStateOf("") }

        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Customize & Phone Control", fontSize = 20.sp, fontWeight = FontWeight.Bold)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }, modifier = Modifier.weight(1f)) {
                    Text(if (PhoneControlAccessibilityService.instance != null) "Screen: ON" else "Enable Screen")
                }
                Button(onClick = {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }, modifier = Modifier.weight(1f)) {
                    Text(if (AssistantNotificationListener.isConnected) "Notifs: ON" else "Enable Notifs")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val intent = Intent(this@MainActivity, WakeWordService::class.java).apply {
                        putExtra(WakeWordService.EXTRA_WAKE_WORD, wake)
                    }
                    ContextCompat.startForegroundService(this@MainActivity, intent)
                }, modifier = Modifier.weight(1f)) {
                    Text("Start Wake Word")
                }
                OutlinedButton(onClick = {
                    stopService(Intent(this@MainActivity, WakeWordService::class.java))
                }, modifier = Modifier.weight(1f)) {
                    Text("Stop Wake Word")
                }
            }

            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Assistant Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = wake, onValueChange = { wake = it }, label = { Text("Wake Phrase (e.g. hey nova)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Free Gemini API Key (AI Studio)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("Personality / System Prompt") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            OutlinedTextField(value = blocked, onValueChange = { blocked = it }, label = { Text("Blocked App Packages (Safety)") }, modifier = Modifier.fillMaxWidth())

            Text("Voice Speed: ${"%.2f".format(speed)}x")
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.6f..1.8f)

            Text("Voice Pitch: ${"%.2f".format(pitch)}x")
            Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.6f..1.5f)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speak replies aloud", modifier = Modifier.weight(1f))
                Switch(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
            }

            Button(
                onClick = {
                    scope.launch {
                        prefs.save(
                            config.copy(
                                assistantName = name,
                                wakeWord = wake,
                                systemPrompt = prompt,
                                geminiApiKey = apiKey,
                                voiceSpeed = speed,
                                voicePitch = pitch,
                                autoSpeak = autoSpeak,
                                blockedPackages = blocked
                            )
                        )
                        savedMsg = "Saved!"
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Settings")
            }
            if (savedMsg.isNotEmpty()) {
                Text(savedMsg, color = Color(0xFF4ADE80))
            }
        }
    }
}
