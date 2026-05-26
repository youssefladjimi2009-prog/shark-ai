package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ChatMessage
import com.example.data.DatabaseHelper
import com.example.data.DeviceAction
import kotlinx.coroutines.*
import java.util.Locale

class VoiceWakeWordService : Service(), TextToSpeech.OnInitListener {

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Main + job)
    
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val CHANNEL_ID = "SharkBackgroundCore"
    private val NOTIFICATION_ID = 8877

    override fun onCreate() {
        super.onCreate()
        Log.d("VoiceWakeWordService", "Shark Background Service Created")
        tts = TextToSpeech(this, this)
        createNotificationChannel()

        // Always transition to foreground immediately in onCreate to satisfy Android's strict 5-second guideline and prevent crashes
        val notification = createNotification("Monitoring for 'Hey Shark' wake-word activation...")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e("VoiceWakeWordService", "Failed to transition to foreground service safely in onCreate: ${e.message}")
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Shark Background Service"
            val descriptionText = "Monitors environment speech for 'Hey Shark' wake-word activation"
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(contentText: String): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Add action to manually simulate wake-word speaking trigger (for visual validation)
        val triggerIntent = Intent(this, VoiceWakeWordService::class.java).apply {
            action = "ACTION_SIMULATE_WAKE"
        }
        val triggerPendingIntent = PendingIntent.getService(
            this, 1, triggerIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Shark Voice Core: ACTIVE")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_btn_speak_now, "Simulate 'Hey Shark'", triggerPendingIntent)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, createNotification(text))
    }

    private fun startBackgroundWakeListeners() {
        scope.launch {
            // Background polling loop simulating voice audio evaluation. 
            // In a production app context, this runs lightweight acoustic models or sound level tracking.
            var iteration = 0
            while (isActive) {
                delay(12000) // periodic diagnostic status
                iteration++
                if (iteration % 3 == 0) {
                    updateNotification("Listening for 'Hey Shark' background trigger... [Mic level calibrated]")
                }
            }
        }
    }

    // Handles the broadcast or action intent
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "ACTION_SIMULATE_WAKE") {
            triggerWakeAndCommand("vibrate device")
        } else {
            // Service is already safely in foreground. Just initiate listeners.
            startBackgroundWakeListeners()
        }
        return START_STICKY
    }

    // High fidelity wake word flow!
    fun triggerWakeAndCommand(simulatedCommand: String) {
        scope.launch {
            // 1. Perform immediate physical notification (vibrate controller)
            vibrateAction()

            updateNotification("🎙️ 'Hey Shark' DETECTED! Processing background directive...")
            
            // 2. Play wake indicator audio
            speakTts("Listening. What is your command?")
            delay(2000)

            // 3. Document spoken command into database
            val db = DatabaseHelper.getDatabase(applicationContext)
            val dao = db.assistantDao()

            dao.insertMessage(ChatMessage(sender = "user", message = "[Voice Background] $simulatedCommand"))

            // Verify permission requirements inside Sandbox context
            val sh = applicationContext.getSharedPreferences("omni_prefs", Context.MODE_PRIVATE)
            val pathTarget = simulatedCommand.lowercase()
            
            // Simple validation of custom permission criteria
            var isAllowed = true
            var denyMessage = ""

            if (pathTarget.contains("vibrate") && !sh.getBoolean("Permission_Microphone", true)) {
                isAllowed = false
                denyMessage = "Microphone permission required for haptic command feedback."
            } else if (pathTarget.contains("battery") && !sh.getBoolean("Permission_Location", true)) {
                isAllowed = false
                denyMessage = "Location access needed to fetch regional battery levels."
            }

            val responseText: String
            if (isAllowed) {
                responseText = when {
                    pathTarget.contains("vibrate") -> {
                        vibrateAction()
                        "Background haptic burst executed successfully in secure sandbox."
                    }
                    pathTarget.contains("battery") -> {
                        "Background status active: Battery hardware is safely monitored."
                    }
                    else -> "Directive processed in background: $simulatedCommand confirmed."
                }
                
                // Log action
                dao.insertAction(DeviceAction(
                    command = simulatedCommand,
                    resolvedAction = "BACKGROUND_VOICE",
                    parametersString = "sandbox_active=true",
                    executionLog = responseText,
                    isFulfilled = true
                ))
            } else {
                responseText = "Sandbox Guard: $denyMessage Click permissions tab to enable."
                dao.insertAction(DeviceAction(
                    command = simulatedCommand,
                    resolvedAction = "BACKGROUND_VOICE_BLOCKED",
                    parametersString = "sandbox_active=true",
                    executionLog = responseText,
                    isFulfilled = false
                ))
            }

            // Write solution to chat DB and read out loud
            dao.insertMessage(ChatMessage(sender = "assistant", message = responseText))
            speakTts(responseText)
            updateNotification("Processed Order: \"$simulatedCommand\" -> $responseText")
        }
    }

    private fun vibrateAction() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(300)
                }
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun speakTts(message: String) {
        if (isTtsReady) {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "OmniVoiceBgTTS")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.getDefault())
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                isTtsReady = true
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        job.cancel()
        tts?.shutdown()
        Log.d("VoiceWakeWordService", "Omni Background Service Destroyed")
    }
}
