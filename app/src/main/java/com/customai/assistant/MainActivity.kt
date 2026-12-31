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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatItem(
    val fromUser: Boolean,
    val text: String,
    val sourceBadge: String? = null,
    val toolLog: String? = null
)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private lateinit var prefs: AssistantPreferences
    private lateinit var router: MultiAiRouter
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
        router = MultiAiRouter(DeviceActions(this))
        tts = TextToSpeech(this, this)

        requestRuntimePermissions()
        intent?.getStringExtra(WakeWordService.EXTRA_VOICE_COMMAND)?.takeIf { it.isNotBlank() }?.let {
            pendingVoiceCommand.value = it
        }

        setContent {
            val scheme = darkColorScheme(
                primary = Color(0xFF7CB2FF),
                secondary = Color(0xFF9F8CFF),
                background = Color(0xFF050608),
                surface = Color(0xFF0E1117),
                surfaceVariant = Color(0xFF171C26),
                onBackground = Color(0xFFF3F6FC),
                onSurface = Color(0xFFF3F6FC)
            )
            MaterialTheme(colorScheme = scheme) {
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
            tts?.language = Locale("en", "IN")
        }
    }

    private fun speak(text: String, config: AssistantConfig) {
        if (!config.autoSpeak) return
        val localeTag = LanguageCatalog.speechLocale(config.replyLanguageCode)
        tts?.language = Locale.forLanguageTag(localeTag)
        tts?.setSpeechRate(config.voiceSpeed)
        tts?.setPitch(config.voicePitch)
        tts?.speak(text.take(400), TextToSpeech.QUEUE_FLUSH, null, "nova_reply")
    }

    private fun toggleWakeService(enable: Boolean, config: AssistantConfig) {
        val intent = Intent(this, WakeWordService::class.java).apply {
            putExtra(WakeWordService.EXTRA_WAKE_WORD, config.wakeWord)
            putExtra(WakeWordService.EXTRA_LANG, config.inputLanguageCode)
        }
        if (enable) ContextCompat.startForegroundService(this, intent)
        else stopService(intent)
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
        var wakeActive by remember { mutableStateOf(WakeWordService.isRunning) }
        val listState = rememberLazyListState()

        val messages = remember {
            mutableStateListOf(
                ChatItem(
                    fromUser = false,
                    text = "Hey! I'm ready — try offline commands like \"battery\", \"notifications\", or \"open YouTube\", or ask me anything in 30+ languages.",
                    sourceBadge = "Nova v1.1"
                )
            )
        }

        fun sendPrompt(text: String) {
            val cleaned = text.trim()
            if (cleaned.isEmpty() || busy) return
            messages.add(ChatItem(true, cleaned))
            input = ""
            busy = true
            scope.launch {
                listState.animateScrollToItem(messages.lastIndex)
                val res = router.ask(cleaned, config)
                messages.add(ChatItem(false, res.reply, res.sourceBadge, res.toolLog))
                listState.animateScrollToItem(messages.lastIndex)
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
                NavigationBar(containerColor = Color(0xFF0A0D12), tonalElevation = 0.dp) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Default.AutoAwesome, null) },
                        label = { Text(config.assistantName) }
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Default.Tune, null) },
                        label = { Text("Customize") }
                    )
                }
            }
        ) { inner ->
            if (tab == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF0A0F1E), Color(0xFF050608), Color(0xFF050608))
                            )
                        )
                        .padding(inner)
                ) {
                    // Top header bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(Color(0xFF4F9CFF), Color(0xFF9F8CFF)))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${config.assistantName} AI", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            val inLang = LanguageCatalog.byCode(config.inputLanguageCode).label.substringBefore(" ")
                            val outLang = LanguageCatalog.byCode(config.replyLanguageCode).label.substringBefore(" ")
                            Text(
                                "Auto-Switch • $inLang → $outLang",
                                fontSize = 11.sp,
                                color = Color(0xFF9AA7C0)
                            )
                        }
                        // 1-tap Wake Word chip
                        FilterChip(
                            selected = wakeActive,
                            onClick = {
                                wakeActive = !wakeActive
                                toggleWakeService(wakeActive, config)
                                scope.launch { prefs.save(config.copy(wakeWordEnabled = wakeActive)) }
                            },
                            label = { Text(if (wakeActive) "Wake ON" else "Wake", fontSize = 11.sp) },
                            leadingIcon = {
                                Icon(
                                    if (wakeActive) Icons.Default.Hearing else Icons.Default.HearingDisabled,
                                    null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }

                    // Quick action chips row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Battery", "Notifications", "Read Screen", "Open YouTube", "Home").forEach { label ->
                            AssistChip(
                                onClick = { sendPrompt(label) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }

                    // Messages list
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(messages) { msg ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = if (msg.fromUser) Alignment.End else Alignment.Start
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 310.dp)
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = 18.dp,
                                                topEnd = 18.dp,
                                                bottomStart = if (msg.fromUser) 18.dp else 4.dp,
                                                bottomEnd = if (msg.fromUser) 4.dp else 18.dp
                                            )
                                        )
                                        .background(
                                            if (msg.fromUser) Color(0xFF1F4B8F) else Color(0xFF121722)
                                        )
                                        .border(
                                            width = 0.7.dp,
                                            color = if (msg.fromUser) Color(0xFF3E78D6) else Color(0xFF232C3F),
                                            shape = RoundedCornerShape(
                                                topStart = 18.dp,
                                                topEnd = 18.dp,
                                                bottomStart = if (msg.fromUser) 18.dp else 4.dp,
                                                bottomEnd = if (msg.fromUser) 4.dp else 18.dp
                                            )
                                        )
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Column {
                                        if (!msg.fromUser && !msg.sourceBadge.isNullOrBlank()) {
                                            Text(
                                                msg.sourceBadge,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF7CB2FF),
                                                modifier = Modifier.padding(bottom = 3.dp)
                                            )
                                        }
                                        Text(msg.text, color = Color.White, fontSize = 14.5.sp, lineHeight = 20.sp)
                                        if (!msg.toolLog.isNullOrBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(msg.toolLog, color = Color(0xFF8EE5B5), fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Animated thinking indicator
                    AnimatedVisibility(visible = busy) {
                        val inf = rememberInfiniteTransition(label = "pulse")
                        val alpha by inf.animateFloat(
                            0.35f, 1f,
                            infiniteRepeatable(tween(650), RepeatMode.Reverse),
                            label = "alpha"
                        )
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                null,
                                tint = Color(0xFF7CB2FF).copy(alpha = alpha),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Thinking...", color = Color(0xFF9AA7C0), fontSize = 12.sp)
                        }
                    }

                    // Floating pill input bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color(0xFF131924))
                            .border(1.dp, Color(0xFF263147), RoundedCornerShape(28.dp))
                            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("Ask ${config.assistantName}...", color = Color(0xFF7F8BA3)) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, LanguageCatalog.speechLocale(config.inputLanguageCode))
                            }
                            speechLauncher.launch(intent)
                        }) {
                            Icon(Icons.Default.Mic, contentDescription = "Voice", tint = Color(0xFF7CB2FF))
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(Color(0xFF4F9CFF), Color(0xFF9F8CFF)))
                                )
                                .clickable { sendPrompt(input) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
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
        var geminiKey by remember(config) { mutableStateOf(config.geminiApiKey) }
        var groqKey by remember(config) { mutableStateOf(config.groqApiKey) }
        var openRouterKey by remember(config) { mutableStateOf(config.openRouterApiKey) }
        var geminiModel by remember(config) { mutableStateOf(config.geminiModel) }
        var preferredProvider by remember(config) { mutableStateOf(config.preferredProvider) }
        var autoFailover by remember(config) { mutableStateOf(config.autoFailover) }
        var offlineFirst by remember(config) { mutableStateOf(config.offlineCommandsFirst) }
        var inputLang by remember(config) { mutableStateOf(config.inputLanguageCode) }
        var replyLang by remember(config) { mutableStateOf(config.replyLanguageCode) }
        var speed by remember(config) { mutableFloatStateOf(config.voiceSpeed) }
        var pitch by remember(config) { mutableFloatStateOf(config.voicePitch) }
        var autoSpeak by remember(config) { mutableStateOf(config.autoSpeak) }
        var blocked by remember(config) { mutableStateOf(config.blockedPackages) }
        var showKeys by remember { mutableStateOf(false) }
        var savedMsg by remember { mutableStateOf("") }

        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Nova AI v1.1 • Customize", fontSize = 20.sp, fontWeight = FontWeight.Bold)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (PhoneControlAccessibilityService.instance != null) "Screen: ON" else "Enable Screen")
                }
                Button(
                    onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (AssistantNotificationListener.isConnected) "Notifs: ON" else "Enable Notifs")
                }
            }

            // Provider Priority
            Text("AI Auto-Switch Mode", fontWeight = FontWeight.SemiBold, color = Color(0xFF7CB2FF))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("auto" to "Auto", "gemini" to "Gemini First", "groq" to "Groq Fast", "openrouter" to "OpenRouter").forEach { (id, label) ->
                    FilterChip(
                        selected = preferredProvider == id,
                        onClick = { preferredProvider = id },
                        label = { Text(label) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-failover to backup AI if limit hits", modifier = Modifier.weight(1f), fontSize = 14.sp)
                Switch(checked = autoFailover, onCheckedChange = { autoFailover = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Run phone commands offline first (instant)", modifier = Modifier.weight(1f), fontSize = 14.sp)
                Switch(checked = offlineFirst, onCheckedChange = { offlineFirst = it })
            }

            // API Keys
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Free API Keys (comma-separate multiple)", fontWeight = FontWeight.SemiBold, color = Color(0xFF7CB2FF), modifier = Modifier.weight(1f))
                TextButton(onClick = { showKeys = !showKeys }) {
                    Text(if (showKeys) "Hide" else "Show")
                }
            }
            val mask = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
            OutlinedTextField(value = geminiKey, onValueChange = { geminiKey = it }, label = { Text("Gemini API Key(s) — aistudio.google.com") }, modifier = Modifier.fillMaxWidth(), visualTransformation = mask, singleLine = true)
            OutlinedTextField(value = geminiModel, onValueChange = { geminiModel = it }, label = { Text("Gemini Model") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(value = groqKey, onValueChange = { groqKey = it }, label = { Text("Groq Key(s) — console.groq.com (Fast Free)") }, modifier = Modifier.fillMaxWidth(), visualTransformation = mask, singleLine = true)
            OutlinedTextField(value = openRouterKey, onValueChange = { openRouterKey = it }, label = { Text("OpenRouter Key(s) — openrouter.ai (Free Pool)") }, modifier = Modifier.fillMaxWidth(), visualTransformation = mask, singleLine = true)

            // 30+ Languages
            Text("Languages (34 Built-In)", fontWeight = FontWeight.SemiBold, color = Color(0xFF7CB2FF))
            LanguageDropdown("Voice Input Language", inputLang) { inputLang = it }
            LanguageDropdown("AI Reply & Speech Language", replyLang) { replyLang = it }

            // Identity & Wake Word
            Text("Identity & Wake Word", fontWeight = FontWeight.SemiBold, color = Color(0xFF7CB2FF))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Assistant Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = wake, onValueChange = { wake = it }, label = { Text("Wake Phrase (e.g. hey nova)") }, modifier = Modifier.fillMaxWidth())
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
                    val updated = config.copy(
                        assistantName = name,
                        wakeWord = wake,
                        systemPrompt = prompt,
                        geminiApiKey = geminiKey,
                        groqApiKey = groqKey,
                        openRouterApiKey = openRouterKey,
                        geminiModel = geminiModel,
                        preferredProvider = preferredProvider,
                        autoFailover = autoFailover,
                        offlineCommandsFirst = offlineFirst,
                        inputLanguageCode = inputLang,
                        replyLanguageCode = replyLang,
                        voiceSpeed = speed,
                        voicePitch = pitch,
                        autoSpeak = autoSpeak,
                        blockedPackages = blocked
                    )
                    scope.launch {
                        prefs.save(updated)
                        savedMsg = "Saved! v1.1 settings are live."
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Save Settings", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            if (savedMsg.isNotEmpty()) {
                Text(savedMsg, color = Color(0xFF4ADE80))
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun LanguageDropdown(label: String, selectedCode: String, onSelect: (String) -> Unit) {
        var expanded by remember { mutableStateOf(false) }
        val selectedLabel = LanguageCatalog.byCode(selectedCode).label
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(
                value = selectedLabel,
                onValueChange = {},
                readOnly = true,
                label = { Text(label) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                LanguageCatalog.all.forEach { lang ->
                    DropdownMenuItem(
                        text = { Text(lang.label) },
                        onClick = {
                            onSelect(lang.code)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
