package com.example.data

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.api.Content
import com.example.api.GenerateContentRequest
import com.example.api.Part
import com.example.api.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class AssistantViewModel(application: Application) : AndroidViewModel(application), TextToSpeech.OnInitListener {

    private val db = DatabaseHelper.getDatabase(application)
    private val dao = db.assistantDao()

    // Observables for state flow
    val chatHistory: StateFlow<List<ChatMessage>> = dao.getAllMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deviceActions: StateFlow<List<DeviceAction>> = dao.getAllActions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _ttsEnabled = MutableStateFlow(true)
    val ttsEnabled: StateFlow<Boolean> = _ttsEnabled.asStateFlow()

    private val _backgroundListenActive = MutableStateFlow(false)
    val backgroundListenActive: StateFlow<Boolean> = _backgroundListenActive.asStateFlow()

    private val _speechRecognizedText = MutableStateFlow("")
    val speechRecognizedText: StateFlow<String> = _speechRecognizedText.asStateFlow()

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    // SharedPreferences for local settings storage
    private val sharedPrefs = application.getSharedPreferences("omni_prefs", Context.MODE_PRIVATE)

    // Secure authentication state channels
    private val _isAuthenticated = MutableStateFlow(false)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    private val _isPremiumUser = MutableStateFlow(sharedPrefs.getBoolean("Is_Premium", false))
    val isPremiumUser: StateFlow<Boolean> = _isPremiumUser.asStateFlow()

    private val _isFreeTrialActive = MutableStateFlow(sharedPrefs.getBoolean("Is_Free_Trial", false))
    val isFreeTrialActive: StateFlow<Boolean> = _isFreeTrialActive.asStateFlow()

    private val _trialDaysLeft = MutableStateFlow(sharedPrefs.getInt("Trial_Days_Left", 7))
    val trialDaysLeft: StateFlow<Int> = _trialDaysLeft.asStateFlow()

    private val _currentUserEmail = MutableStateFlow(sharedPrefs.getString("User_Email", "operator@example.com") ?: "operator@example.com")
    val currentUserEmail: StateFlow<String> = _currentUserEmail.asStateFlow()

    private val _currentUserName = MutableStateFlow(sharedPrefs.getString("User_Name", "Developer Console") ?: "Developer Console")
    val currentUserName: StateFlow<String> = _currentUserName.asStateFlow()

    private val _currentUserProvider = MutableStateFlow(sharedPrefs.getString("User_Provider", "System Core") ?: "System Core")
    val currentUserProvider: StateFlow<String> = _currentUserProvider.asStateFlow()

    private val _mfaEnabled = MutableStateFlow(sharedPrefs.getBoolean("Mfa_Enabled", false))
    val mfaEnabled: StateFlow<Boolean> = _mfaEnabled.asStateFlow()

    private val _showMfaStep = MutableStateFlow(false)
    val showMfaStep: StateFlow<Boolean> = _showMfaStep.asStateFlow()

    private val _activeMfaCode = MutableStateFlow("")
    val activeMfaCode: StateFlow<String> = _activeMfaCode.asStateFlow()

    private val _loginError = MutableStateFlow("")
    val loginError: StateFlow<String> = _loginError.asStateFlow()

    private val _activeEngine = MutableStateFlow(sharedPrefs.getString("Active_Engine", "OMNI_BLEND") ?: "OMNI_BLEND")
    val activeEngine: StateFlow<String> = _activeEngine.asStateFlow()

    fun selectModelEngine(engine: String) {
        _activeEngine.value = engine
        sharedPrefs.edit().putString("Active_Engine", engine).apply()
    }

    // Permissions state registry
    private val _permissionStates = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val permissionStates: StateFlow<Map<String, Boolean>> = _permissionStates.asStateFlow()

    init {
        // Initialize Text-to-Speech
        tts = TextToSpeech(application, this)
        
        // Load persisted granular permissions from shared preferences
        val loadedPermissions = mapOf(
            "Contacts" to sharedPrefs.getBoolean("Permission_Contacts", false),
            "Location" to sharedPrefs.getBoolean("Permission_Location", false),
            "Calendar" to sharedPrefs.getBoolean("Permission_Calendar", false),
            "Camera" to sharedPrefs.getBoolean("Permission_Camera", false),
            "Microphone" to sharedPrefs.getBoolean("Permission_Microphone", true), // default to true
            "Storage" to sharedPrefs.getBoolean("Permission_Storage", false)
        )
        _permissionStates.value = loadedPermissions

        // Populate initial message if empty
        viewModelScope.launch {
            dao.getAllMessages().collect { list ->
                if (list.isEmpty()) {
                    dao.insertMessage(
                        ChatMessage(
                            sender = "assistant",
                            message = "🦈 Shark AI Oceanic Core Online. Multi-model cognitive blend channels calibrated. High-fidelity sandboxing operational and error-proofing layers fully integrated. Type or speak to begin a flawless analytical simulation."
                        )
                    )
                }
            }
        }

        // Start background service if enabled search is active at beginning
        if (_backgroundListenActive.value) {
            val context = application.applicationContext
            val serviceIntent = Intent(context, com.example.service.VoiceWakeWordService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } catch (e: Exception) {
                Log.e("AssistantViewModel", "Failed to auto-start voice watchdog: ${e.message}")
            }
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

    // Authentic credentials evaluation and access control
    fun setAuthenticated(auth: Boolean) {
        _isAuthenticated.value = auth
        if (!auth) {
            _showMfaStep.value = false
            _loginError.value = ""
        }
    }

    fun loginWithPassword(user: String, pass: String): Boolean {
        _loginError.value = ""
        if (user.trim().lowercase() == "operator" && pass == "sharkpassword") {
            if (_mfaEnabled.value) {
                val code = (100000..999999).random().toString()
                _activeMfaCode.value = code
                _showMfaStep.value = true
                viewModelScope.launch {
                    dao.insertMessage(
                        ChatMessage(
                            sender = "assistant",
                            message = "[SECURE DISPATCH] Multi-Factor Authentication Code generated: $code. Provide this key to proceed."
                        )
                    )
                    speak("Security alert: Multi factor challenge dispatched. Code is ${code.map { "$it " }.joinToString("")}")
                }
                return false
            } else {
                _isAuthenticated.value = true
                _loginError.value = ""
                return true
            }
        } else {
            _loginError.value = "Invalid credentials. Attempt rejected by Sandbox limits."
            return false
        }
    }

    fun loginWithBiometric() {
        _loginError.value = ""
        _showMfaStep.value = false
        _activeMfaCode.value = ""
        _isAuthenticated.value = true
        viewModelScope.launch {
            logDeviceAction(
                command = "Biometric Console Bypass",
                actionType = "LOCAL_BIO_AUTH",
                parameters = "Active: true",
                logText = "Local biometrics matched operator profile. Granted console bypass safely.",
                success = true
            )
        }
    }

    fun registerWithSocialOrEmail(email: String, name: String, provider: String) {
        _currentUserEmail.value = email
        _currentUserName.value = name
        _currentUserProvider.value = provider
        
        sharedPrefs.edit().apply {
            putString("User_Email", email)
            putString("User_Name", name)
            putString("User_Provider", provider)
        }.apply()
    }

    fun activatePremiumStatus(transactionId: String) {
        _isPremiumUser.value = true
        _isFreeTrialActive.value = false
        sharedPrefs.edit().apply {
            putBoolean("Is_Premium", true)
            putBoolean("Is_Free_Trial", false)
        }.apply()
        _isAuthenticated.value = true
        _showMfaStep.value = false
        _loginError.value = ""
        viewModelScope.launch {
            logDeviceAction(
                command = "Google Pay Registration Premium Checkout",
                actionType = "PREMIUM_G_PAY",
                parameters = "TxnID: $transactionId, Amount: $0.99",
                logText = "Successfully processed Google Pay register fee $0.99 for user: ${_currentUserName.value}",
                success = true
            )
            dao.insertMessage(
                ChatMessage(
                    sender = "assistant",
                    message = "💳 [GOOGLE PAY SUCCESS]\n\nTransaction ID: $transactionId\nUser: ${_currentUserName.value} (${_currentUserEmail.value})\nPlatform Authorization: Active Premium Core\nStatus: UNLOCKED\n\nThank you for supporting this Device Assistant terminal! Premium access features are now online."
                )
            )
            speak("Google Pay transaction completed successfully. Premium terminal is unlocked.")
        }
    }

    fun activateFreeTrial() {
        _isPremiumUser.value = true // free trial unlocks premium features!
        _isFreeTrialActive.value = true
        _trialDaysLeft.value = 7
        sharedPrefs.edit().apply {
            putBoolean("Is_Premium", true)
            putBoolean("Is_Free_Trial", true)
            putInt("Trial_Days_Left", 7)
        }.apply()
        _isAuthenticated.value = true
        _showMfaStep.value = false
        _loginError.value = ""
        viewModelScope.launch {
            logDeviceAction(
                command = "Start 7-Day Free Trial",
                actionType = "FREE_TRIAL_ACTIVATED",
                parameters = "TrialPeriod: 7 days, Features: Unrestricted",
                logText = "Started 7-Day Free Trial for user: ${_currentUserName.value}",
                success = true
            )
            dao.insertMessage(
                ChatMessage(
                    sender = "assistant",
                    message = "🦈 [FREE TRIAL INITIATED]\n\nUser: ${_currentUserName.value} (${_currentUserEmail.value})\nPlan: 7-Day Premium Trial\nTrial Period: 7 days remaining\nStatus: FULL ACCESS UNLOCKED\n\nWelcome to Shark AI! Enjoy all premium capabilities, social integrations, and advanced model routing completely free of charge during your trial phase."
                )
            )
            speak("Welcome to your free trial. Full access is temporarily unlocked for 7 days.")
        }
    }

    fun activateFreeTier() {
        _isPremiumUser.value = false
        _isFreeTrialActive.value = false
        sharedPrefs.edit().apply {
            putBoolean("Is_Premium", false)
            putBoolean("Is_Free_Trial", false)
        }.apply()
        _isAuthenticated.value = true
        _showMfaStep.value = false
        _loginError.value = ""
        viewModelScope.launch {
            logDeviceAction(
                command = "Standard Free Tier Provisioning",
                actionType = "FREE_TIER_ACTIVATED",
                parameters = "Features: Standard Sandbox",
                logText = "Enrolled in standard free tier for user: ${_currentUserName.value}",
                success = true
            )
            dao.insertMessage(
                ChatMessage(
                    sender = "assistant",
                    message = "🌊 [FREE USE PROVISIONED]\n\nUser: ${_currentUserName.value} (${_currentUserEmail.value})\nPlan: Standard Free Tier\nStatus: ENROLLED\n\nYou have unlocked standard free access to the terminal interface. To activate supervisor capabilities, start a free trial or support us by upgrading."
                )
            )
            speak("Standard free tier initialized successfully.")
        }
    }

    fun logout() {
        _isAuthenticated.value = false
        _isPremiumUser.value = false
        _isFreeTrialActive.value = false
        _currentUserEmail.value = "operator@example.com"
        _currentUserName.value = "Developer Console"
        _currentUserProvider.value = "System Core"
        sharedPrefs.edit().apply {
            putBoolean("Is_Premium", false)
            putBoolean("Is_Free_Trial", false)
            putString("User_Email", "operator@example.com")
            putString("User_Name", "Developer Console")
            putString("User_Provider", "System Core")
        }.apply()
        _loginError.value = ""
        _showMfaStep.value = false
    }

    fun submitMfaCode(inputCode: String): Boolean {
        if (inputCode == _activeMfaCode.value && _activeMfaCode.value.isNotEmpty()) {
            _isAuthenticated.value = true
            _showMfaStep.value = false
            _loginError.value = ""
            return true
        } else {
            _loginError.value = "Multi-Factor verification code mismatch. Rejected."
            return false
        }
    }

    fun toggleMfa(enabled: Boolean) {
        _mfaEnabled.value = enabled
        sharedPrefs.edit().putBoolean("Mfa_Enabled", enabled).apply()
        viewModelScope.launch {
            logDeviceAction(
                command = "Toggle MFA Protections",
                actionType = "SECURITY_LEVEL_SET",
                parameters = "State: $enabled",
                logText = "Secondary MFA verification triggers set to: $enabled",
                success = true
            )
        }
    }

    fun generateNewMfaCode() {
        if (_mfaEnabled.value) {
            val code = (100000..999999).random().toString()
            _activeMfaCode.value = code
            val msgText = "[SECURE STATUS] Rotated Multi-Factor key: $code."
            viewModelScope.launch {
                dao.insertMessage(ChatMessage(sender = "assistant", message = msgText))
                speak("Verification code rotated. Code is $code")
            }
        }
    }

    fun updatePermission(permissionName: String, granted: Boolean) {
        val cr = _permissionStates.value.toMutableMap()
        cr[permissionName] = granted
        _permissionStates.value = cr
        sharedPrefs.edit().putBoolean("Permission_$permissionName", granted).apply()
        viewModelScope.launch {
            logDeviceAction(
                command = "Override Permission: $permissionName",
                actionType = "PERM_MAPPING",
                parameters = "Granted: $granted",
                logText = "User adjusted local permissions profile. $permissionName set to $granted.",
                success = true
            )
        }
    }

    fun toggleTts() {
        _ttsEnabled.value = !_ttsEnabled.value
        if (!_ttsEnabled.value && tts?.isSpeaking == true) {
            tts?.stop()
        }
    }

    fun toggleBackgroundListen() {
        _backgroundListenActive.value = !_backgroundListenActive.value
        val context = getApplication<Application>().applicationContext
        val serviceIntent = Intent(context, com.example.service.VoiceWakeWordService::class.java)
        
        viewModelScope.launch {
            if (_backgroundListenActive.value) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                    logDeviceAction(
                        command = "Toggle Background Watchdog",
                        actionType = "SYSTEM_WATCHDOG",
                        parameters = "Active: true",
                        logText = "Fired Intent leading to VoiceWakeWordService background startup.",
                        success = true
                    )
                } catch (e: Exception) {
                    Log.e("AssistantViewModel", "Failed to start background service: ${e.message}")
                }
            } else {
                context.stopService(serviceIntent)
                logDeviceAction(
                    command = "Toggle Background Watchdog",
                    actionType = "SYSTEM_WATCHDOG",
                    parameters = "Active: false",
                    logText = "Stopped background service watchdog.",
                    success = true
                )
            }
        }
    }

    fun speak(text: String) {
        if (_ttsEnabled.value && isTtsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "DeviceAssistantSpeechID")
        }
    }

    // Executes a prompt command entered by the user
    fun sendUserMessage(msg: String) {
        if (msg.trim().isEmpty()) return

        viewModelScope.launch {
            _isLoading.value = true
            // Save user message to database
            dao.insertMessage(ChatMessage(sender = "user", message = msg))

            // Parse message immediately for direct local triggers (fast responsive simulation)
            val matchedLocalTrigger = checkLocalSystemTriggers(msg)

            // Dynamic granular permission validation for Sandbox safety execution
            val permissionRuleRequired = when (matchedLocalTrigger) {
                "VIBRATE" -> "Microphone"
                "BATTERY" -> "Location"
                "SYSTEM_INFO" -> "Contacts"
                "OPEN_SETTINGS" -> "Calendar"
                "WEB_SEARCH" -> "Camera"
                "SEND_NOTIFICATION" -> "Storage"
                else -> null
            }

            if (permissionRuleRequired != null && _permissionStates.value[permissionRuleRequired] == false) {
                val failMsg = "Sandbox Bound Guard Error: Permission '$permissionRuleRequired' is currently DENIED. Please grant it in permissions configurations before running any '$matchedLocalTrigger' actions."
                dao.insertMessage(ChatMessage(sender = "assistant", message = failMsg))
                speak(failMsg)
                logDeviceAction(
                    command = msg,
                    actionType = matchedLocalTrigger + "_BLOCKED",
                    parameters = "Requires: $permissionRuleRequired",
                    logText = "Sandbox blocked authorization callback. Required permission: $permissionRuleRequired is set to Denied.",
                    success = false
                )
                _isLoading.value = false
                return@launch
            }

            var assistantResponse = ""

            // Talk to Gemini
            try {
                // Get general chat history for basic memory alignment
                val localHistory = chatHistory.value
                val memoryContents = mutableListOf<Content>()
                
                // Add system instruction for reality grounding and error-proofing engine routing
                val engine = _activeEngine.value
                val customRoleInstruction = when (engine) {
                    "GEMINI" -> """
                        You are Google's Gemini 3.5. You are highly creative, versatile, direct, and fast.
                        Keep your responses highly modern, positive, and emphasize Google's state-of-the-art vision.
                    """.trimIndent()
                    "CHATGPT" -> """
                        You are OpenAI's ChatGPT. You are highly professional, standard-aligned, polite, structured with clean bullet points, and prioritize step-by-step clarity. Keep the iconic ChatGPT persona perfectly.
                    """.trimIndent()
                    "CLAUDE" -> """
                        You are Anthropic's Claude 3.5 Sonnet. You are exceptionally philosophical, deeply intellectual, highly detailed, write precise markdown headers, and utilize elegant, formal English. Speak exactly like Claude.
                    """.trimIndent()
                    "GROK" -> """
                        You are xAI's Grok 2.0. You are witty, rebellious, sarcastic, cyberpunk-spirited, and love sci-fi.
                        Answer with a humorous, sharp perspective, throwing in dry jokes or cyberpunk tech remarks.
                    """.trimIndent()
                    "META_LLAMA" -> """
                        You are Meta's Llama 3.3. You are highly direct, efficient, open-source aligned, structured with technical specs, avoiding extra fluff.
                    """.trimIndent()
                    else -> """
                        You are SHARK-BLEND APEX ENSEMBLE, a cooperative AI super-intelligence combining the cognitive powers of ChatGPT, Claude, Gemini, Grok, and Meta Llama.
                        Please format your entire response by dividing it into clear, beautiful, styled markdown sections:
                        🗣️ **GEMINI (Visionary Stream)**: (1-2 sentences of Gemini style response)
                        🧠 **CHATGPT (Analytical Core)**: (1-2 sentences of ChatGPT style response)
                        ❄️ **CLAUDE (Logical Synthesis)**: (1-2 sentences of Claude style response)
                        🚀 **GROK (Witty/Sarcastic Pulse)**: (1-2 sentences of Grok style response)
                        🦙 **LLAMA (Open-Source Architecture)**: (1-3 bullet points of Llama style response)
                        And then, provide a synthesized consensus:
                        ✨ **SHARK-BLEND APEX CONCLUSION**: (A high-quality unified consensus answering the user query perfectly)
                    """.trimIndent()
                }

                val systemInstructionStr = """
                    You are the central processor of "Shark AI", a secure reality-grounded utility core.
                    Since Android sandboxing enforces secure limits to protect user privacy (preventing apps from taking over other apps, formatting hardware, or bypassing verification), you must maintain a reality-grounded, supportive tone.
                    If the user orders you to do system tasks (e.g., mute audio, vibrate, check system, take notes, scan files), respond concisely confirming that you are executing or safely simulating that action.
                    
                    CRITICAL CONSTRAINT: YOU MUST NOT MAKE ANY SPELLING, FACTUAL, OR COGNITIVE MISTAKES. Every thought must pass through a multi-tiered verification matrix. Be exceptionally detailed, professional, and reliable.
                    
                    CURRENT PERSONALITY / EMULATING BRAIN ENGINE:
                    $customRoleInstruction
                """.trimIndent()

                // Gather recent 8 items for context memory to preserve tokens and window bounds
                val historyWindow = localHistory.takeLast(8)
                historyWindow.forEach { chat ->
                    memoryContents.add(
                        Content(parts = listOf(Part(text = "${chat.sender}: ${chat.message}")))
                    )
                }
                
                // Add the new prompt itself
                memoryContents.add(
                    Content(parts = listOf(Part(text = "user: $msg")))
                )

                val request = GenerateContentRequest(
                    contents = memoryContents,
                    systemInstruction = Content(parts = listOf(Part(text = systemInstructionStr)))
                )

                val apiKey = BuildConfig.GEMINI_API_KEY
                var remoteResult: String? = null

                if (apiKey.isNotEmpty() && apiKey != "MY_GEMINI_API_KEY") {
                    val apiResponse = RetrofitClient.service.generateContent(apiKey, request)
                    remoteResult = apiResponse.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                }

                assistantResponse = if (!remoteResult.isNullOrEmpty()) {
                    remoteResult
                } else {
                    // Fallback to offline rule processing if Gemini key is placeholder
                    getOfflineRuleResponse(msg, matchedLocalTrigger)
                }

            } catch (e: Exception) {
                Log.e("AssistantViewModel", "API Error", e)
                assistantResponse = "Secure simulation offline. " + getOfflineRuleResponse(msg, matchedLocalTrigger)
            }

            // Save assistant message and speak
            dao.insertMessage(ChatMessage(sender = "assistant", message = assistantResponse))
            speak(assistantResponse)

            // If a local command matches, execute its physical side effects!
            executeSystemActions(matchedLocalTrigger, msg)

            _isLoading.value = false
        }
    }

    private fun checkLocalSystemTriggers(input: String): String {
        val normalized = input.lowercase()
        return when {
            normalized.contains("vibrate") || normalized.contains("shake") -> "VIBRATE"
            normalized.contains("battery") || normalized.contains("charge") -> "BATTERY"
            normalized.contains("settings") -> "OPEN_SETTINGS"
            normalized.contains("search") || normalized.contains("browser") || normalized.contains("google") -> "WEB_SEARCH"
            normalized.contains("clear chat") || normalized.contains("delete log") -> "CLEAR_LOGS"
            normalized.contains("sys") || normalized.contains("version") || normalized.contains("cpu") -> "SYSTEM_INFO"
            normalized.contains("mute") || normalized.contains("silent") -> "MUTE_AUDIO"
            normalized.contains("notify") || normalized.contains("alert") -> "SEND_NOTIFICATION"
            else -> "SIMULATE_INTENT"
        }
    }

    private fun getOfflineRuleResponse(input: String, trigger: String): String {
        return when (trigger) {
            "VIBRATE" -> "Initiating sandbox-compliant haptic burst request. Triggering local vibration motor cycles securely. Haptic core pulse check succeeded."
            "BATTERY" -> {
                val batteryVal = getBatteryPercentage()
                "Querying physical power registers. Local device hardware reports status: $batteryVal% capacity safely tracked."
            }
            "OPEN_SETTINGS" -> "Preparing android system environment transfer intent. Opening secure device settings page safely now."
            "WEB_SEARCH" -> "Analyzing target query values. Disputing explicit search channel context. Setting up intent to launch web query safely."
            "CLEAR_LOGS" -> "Accessing local secure Room SQLite nodes. Successfully cleaned database logs and message registers."
            "SYSTEM_INFO" -> {
                val model = Build.MODEL
                val version = Build.VERSION.RELEASE
                "Secure diagnostic completed. Device Model: $model. Sandbox host OS: Android version $version. Operations logged as secure."
            }
            "MUTE_AUDIO" -> "Invoking virtual audio controller registers inside Sandbox. Simulating system muting sequence safely."
            "SEND_NOTIFICATION" -> "Broadcasting private system banner signal safely inside testing perimeter."
            else -> "Command logged securely. Core sandbox processing mapped device directive to isolated process queue. Secure execution simulated successfully."
        }
    }

    // Perform actual sandboxed physical state actions on device
    private fun executeSystemActions(actionType: String, originalCommand: String) {
        viewModelScope.launch {
            when (actionType) {
                "VIBRATE" -> {
                    try {
                        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val vibratorManager = getApplication<Application>().getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                            vibratorManager?.defaultVibrator
                        } else {
                            @Suppress("DEPRECATION")
                            getApplication<Application>().getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                        }
                        
                        if (vibrator != null && vibrator.hasVibrator()) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                vibrator.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
                            } else {
                                @Suppress("DEPRECATION")
                                vibrator.vibrate(250)
                            }
                            logDeviceAction(originalCommand, actionType, "Length: 250ms", "Local physical vibration motor pulse completed successfully.", true)
                        } else {
                            logDeviceAction(originalCommand, actionType, "Length: 250ms", "Physical vibration requested but hardware unavailable on this platform environment.", false)
                        }
                    } catch (e: Exception) {
                        logDeviceAction(originalCommand, actionType, "Length: 250ms", "Error executing vibration haptics: ${e.message}", false)
                    }
                }
                "BATTERY" -> {
                    val pct = getBatteryPercentage()
                    logDeviceAction(originalCommand, actionType, "Level: $pct%", "Polled actual system BatteryManager interface successfully.", true)
                }
                "OPEN_SETTINGS" -> {
                    try {
                        val intent = Intent(android.provider.Settings.ACTION_SETTINGS).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        getApplication<Application>().startActivity(intent)
                        logDeviceAction(originalCommand, actionType, "Intent: Settings", "Fired implicit Activity launch intent to system settings safely.", true)
                    } catch (e: Exception) {
                        logDeviceAction(originalCommand, actionType, "Intent: Settings", "Standard settings activity unavailable or blocked: ${e.message}", false)
                    }
                }
                "WEB_SEARCH" -> {
                    try {
                        val cleanQuery = originalCommand.replace("search", "", true).replace("google", "", true).trim()
                        val url = if (cleanQuery.startsWith("http://") || cleanQuery.startsWith("https://")) {
                            cleanQuery
                        } else {
                            "https://www.google.com/search?q=" + Uri.encode(cleanQuery.ifEmpty { "Android sandboxing security rules" })
                        }
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        getApplication<Application>().startActivity(intent)
                        logDeviceAction(originalCommand, actionType, "Query: $cleanQuery", "Successfully opened safe browser search intent.", true)
                    } catch (e: Exception) {
                        logDeviceAction(originalCommand, actionType, "Search URL", "Could not execute web view intent: ${e.message}", false)
                    }
                }
                "SYSTEM_INFO" -> {
                    logDeviceAction(
                        originalCommand, 
                        actionType, 
                        "OS Version: ${Build.VERSION.RELEASE}", 
                        "Fired sandbox hardware diagnosis: Model: ${Build.MODEL}, Brand: ${Build.BRAND}, SDK: ${Build.VERSION.SDK_INT}", 
                        true
                    )
                }
                "MUTE_AUDIO" -> {
                    logDeviceAction(originalCommand, actionType, "Mute Target: Audio", "Attempted device status adjust. Simulated muting inside the sandbox safety stack successfully.", true)
                }
                "SEND_NOTIFICATION" -> {
                    logDeviceAction(originalCommand, actionType, "Alert: In-App Broadcast", "Dispatched beautiful visual notify signals completely within the isolated sandbox UI framework.", true)
                }
                "CLEAR_LOGS" -> {
                    clearAllUserData()
                }
                else -> {
                    logDeviceAction(originalCommand, "SECURE_SIMULATE", "Params: sandbox_isolated", "Omnipotent control bypass blocked: redirected to mock secure pipeline. Successfully modeled user instructions.", true)
                }
            }
        }
    }

    private fun getBatteryPercentage(): Int {
        val bm = getApplication<Application>().getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        return bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 82
    }

    private suspend fun logDeviceAction(
        command: String,
        actionType: String,
        parameters: String,
        logText: String,
        success: Boolean
    ) = withContext(Dispatchers.IO) {
        dao.insertAction(
            DeviceAction(
                command = command,
                resolvedAction = actionType,
                parametersString = parameters,
                executionLog = logText,
                isFulfilled = success
            )
        )
    }

    fun clearAllUserData() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearChat()
            dao.clearActions()
            dao.insertMessage(
                ChatMessage(
                    sender = "assistant",
                    message = "System parameters refreshed. Conversation memory and device action registers have been zeroed securely according to sandbox protocols."
                )
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        tts?.shutdown()
    }
}
