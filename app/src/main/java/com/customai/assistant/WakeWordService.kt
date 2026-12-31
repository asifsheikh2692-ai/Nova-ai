package com.customai.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WakeWordService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wakePhrase: String = "hey nova"
    private var langCode: String = "en-IN"
    private var isListening = false
    private var isDestroyedFlag = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannel()
        val notification = buildNotification("Listening for wake phrase...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        scope.launch {
            val prefs = AssistantPreferences(this@WakeWordService)
            val cfg = prefs.configFlow.first()
            wakePhrase = cfg.wakeWord.lowercase()
            langCode = LanguageCatalog.speechLocale(cfg.inputLanguageCode)
            updateNotification("Say \"$wakePhrase\"")
            startListeningLoop()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_WAKE_WORD)?.let {
            wakePhrase = it.trim().lowercase()
            updateNotification("Say \"$wakePhrase\"")
        }
        intent?.getStringExtra(EXTRA_LANG)?.let {
            langCode = LanguageCatalog.speechLocale(it)
        }
        return START_STICKY
    }

    private fun startListeningLoop() {
        if (isDestroyedFlag || isListening) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        isListening = false
                        scheduleRestart(500L)
                    }
                    override fun onResults(results: Bundle?) {
                        isListening = false
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val heard = matches.firstOrNull()?.lowercase().orEmpty()
                        if (heard.contains(wakePhrase)) {
                            val command = heard.substringAfter(wakePhrase).trim()
                            launchAssistant(command)
                        }
                        scheduleRestart(350L)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.lowercase().orEmpty()
                        if (partial.contains(wakePhrase)) {
                            recognizer?.stopListening()
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langCode)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        isListening = true
        try {
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            isListening = false
            scheduleRestart(1000L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isDestroyedFlag) return
        mainHandler.postDelayed({ startListeningLoop() }, delayMs)
    }

    private fun launchAssistant(command: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_VOICE_COMMAND, command)
        }
        startActivity(intent)
    }

    private fun createChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Nova Wake Word", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Nova AI • Hands-Free Active")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text))
    }

    override fun onDestroy() {
        isRunning = false
        isDestroyedFlag = true
        mainHandler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile
        var isRunning: Boolean = false
        const val CHANNEL_ID = "nova_wake_word_channel"
        const val NOTIF_ID = 1001
        const val EXTRA_WAKE_WORD = "extra_wake_word"
        const val EXTRA_LANG = "extra_lang"
        const val EXTRA_VOICE_COMMAND = "extra_voice_command"
    }
}
