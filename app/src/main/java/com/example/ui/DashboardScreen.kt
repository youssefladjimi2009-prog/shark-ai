package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.os.VibrationEffect
import kotlinx.coroutines.delay
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AssistantViewModel
import com.example.data.ChatMessage
import com.example.ui.theme.*
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: AssistantViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val chatList by viewModel.chatHistory.collectAsStateWithLifecycle()
    val actionList by viewModel.deviceActions.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val ttsEnabled by viewModel.ttsEnabled.collectAsStateWithLifecycle()
    val bgListenActive by viewModel.backgroundListenActive.collectAsStateWithLifecycle()

    val currentUserName by viewModel.currentUserName.collectAsStateWithLifecycle()
    val currentUserEmail by viewModel.currentUserEmail.collectAsStateWithLifecycle()
    val currentUserProvider by viewModel.currentUserProvider.collectAsStateWithLifecycle()
    val isPremiumUser by viewModel.isPremiumUser.collectAsStateWithLifecycle()

    val isAuthenticated by viewModel.isAuthenticated.collectAsStateWithLifecycle()
    val mfaEnabled by viewModel.mfaEnabled.collectAsStateWithLifecycle()
    val showMfaStep by viewModel.showMfaStep.collectAsStateWithLifecycle()
    val activeMfaCode by viewModel.activeMfaCode.collectAsStateWithLifecycle()
    val loginError by viewModel.loginError.collectAsStateWithLifecycle()
    val permissionStates by viewModel.permissionStates.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf("ASSISTANT") } // "ASSISTANT", "LOGS", "SECURITY"
    var inputText by remember { mutableStateOf("") }
    var isListeningVoice by remember { mutableStateOf(false) }
    var voiceFeedbackText by remember { mutableStateOf("") }

    // Speech Recognizer setup
    val speechRecognizer = remember {
        try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (e: Exception) {
            null
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            Toast.makeText(context, "Voice capture channels calibrated.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Record Audio permission missing. Standard text console enabled.", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                speechRecognizer?.destroy()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    // Scrolling helper
    val listState = rememberLazyListState()
    LaunchedEffect(chatList.size, isLoading) {
        if (chatList.isNotEmpty()) {
            listState.animateScrollToItem(chatList.size - 1)
        }
    }

    fun startVoiceRecognition() {
        val permissionCheck = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
        if (permissionCheck != PackageManager.PERMISSION_GRANTED) {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        if (speechRecognizer == null) {
            Toast.makeText(context, "System speech engine offline.", Toast.LENGTH_SHORT).show()
            return
        }

        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        }

        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {
                isListeningVoice = true
                voiceFeedbackText = "Calibrating mic sensors..."
            }
            override fun onBeginningOfSpeech() {
                voiceFeedbackText = "Analyzing audio frequencies..."
            }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isListeningVoice = false
            }
            override fun onError(error: Int) {
                isListeningVoice = false
                val errorMsg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Mic hardware error"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech matching criteria found"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Google Speech Core busy"
                    else -> "Core parsing exception"
                }
                Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
            }
            override fun onResults(results: android.os.Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val textMatched = matches?.firstOrNull() ?: ""
                if (textMatched.isNotEmpty()) {
                    inputText = textMatched
                    viewModel.sendUserMessage(textMatched)
                    inputText = ""
                }
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })

        speechRecognizer.startListening(speechIntent)
    }

    // Sleek deep background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SleekBg)
    ) {
        if (!isAuthenticated) {
            LoginPortal(viewModel = viewModel)
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeContent)
            ) {
            // 1. Sleek Top App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (isPremiumUser) CyberGreen else SleekPrimary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = currentUserName.take(1).uppercase(),
                            color = SleekEggplant,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = currentUserName,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SleekOnBg
                            )
                            if (isPremiumUser) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .background(CyberGreen, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "PREMIUM",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black,
                                        color = SleekEggplant
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (isPremiumUser) "SUPERVISOR CORE ACTIVE" else "SANDBOX ACCESS ONLY",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPremiumUser) CyberGreen else SleekPrimary,
                            letterSpacing = 1.sp
                        )
                    }
                }

                // Sandbox protection status badge
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = SleekCard,
                        border = BorderStroke(1.dp, SleekBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(CyberGreen)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "SANDBOX ENFORCED",
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = CyberGreen
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    IconButton(
                        onClick = { viewModel.logout() },
                        modifier = Modifier
                            .size(36.dp)
                            .background(SleekCard, CircleShape)
                            .border(1.dp, SleekBorder, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Log Out Operator",
                            tint = SleekPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // 1b. Subtle watchdog and battery indicator row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (bgListenActive) CyberGreen else SleekDullText)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (bgListenActive) "DAEMON WATCHDOG: ACTIVE" else "DAEMON WATCHDOG: PASSIVE",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (bgListenActive) SleekOnBg else SleekDullText
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "🔋",
                        fontSize = 14.sp,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    Text(
                        text = "BATTERY LIVE",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = SleekOnBg
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 2. Tab Navigation Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Assistant Chat tab
                FilterChip(
                    selected = activeTab == "ASSISTANT",
                    onClick = { activeTab = "ASSISTANT" },
                    label = { 
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Face, "Chat Hub", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("CORE CONSOLE") 
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SleekPrimary,
                        selectedLabelColor = SleekEggplant,
                        containerColor = SleekCard,
                        labelColor = SleekDullText
                    ),
                    border = BorderStroke(1.dp, if (activeTab == "ASSISTANT") SleekPrimary else SleekBorder)
                )

                // Device Execution Logs tab
                FilterChip(
                    selected = activeTab == "LOGS",
                    onClick = { activeTab = "LOGS" },
                    label = { 
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Build, "Device Command Registry", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("EXEC REGISTRY") 
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SleekPrimary,
                        selectedLabelColor = SleekEggplant,
                        containerColor = SleekCard,
                        labelColor = SleekDullText
                    ),
                    border = BorderStroke(1.dp, if (activeTab == "LOGS") SleekPrimary else SleekBorder)
                )

                // Safety manifesto tab
                FilterChip(
                    selected = activeTab == "SECURITY",
                    onClick = { activeTab = "SECURITY" },
                    label = { 
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, "Sandbox Rules details", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("OS BOUNDS") 
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SleekPrimary,
                        selectedLabelColor = SleekEggplant,
                        containerColor = SleekCard,
                        labelColor = SleekDullText
                    ),
                    border = BorderStroke(1.dp, if (activeTab == "SECURITY") SleekPrimary else SleekBorder)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Main Workspace Container (Dynamic rendering based on tab selection)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (activeTab) {
                    "ASSISTANT" -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Model Brain Selector Row
                            Text(
                                text = "🦈 SHARK APEX REINFORCED COGNITIVE CORE",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = SleekPrimary,
                                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp)
                            )
                            
                            val activeEngine by viewModel.activeEngine.collectAsStateWithLifecycle()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 2.dp)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val engines = listOf(
                                    "OMNI_BLEND" to "🦈 Shark-Blend",
                                    "GEMINI" to "🪐 Gemini 3.5",
                                    "CHATGPT" to "🧠 ChatGPT-4o",
                                    "CLAUDE" to "❄️ Claude 3.5",
                                    "GROK" to "🚀 Grok 2",
                                    "META_LLAMA" to "🦙 Llama 3"
                                )
                                engines.forEach { (key, label) ->
                                    val isSelected = activeEngine == key
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) SleekPrimary else SleekCard)
                                            .clickable { viewModel.selectModelEngine(key) }
                                            .border(1.dp, if (isSelected) CyberGreen else SleekBorder, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            color = if (isSelected) SleekEggplant else Color.White,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                            
                            Spacer(modifier = Modifier.height(6.dp))

                            if (chatList.isEmpty()) {
                                // Premium Glowing Listening Orb Placeholder
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // 1. Soft purple background blur glow
                                    Box(
                                        modifier = Modifier
                                            .size(240.dp)
                                            .background(
                                                Brush.radialGradient(
                                                    colors = listOf(SleekPrimary.copy(alpha = 0.25f), Color.Transparent)
                                                )
                                            )
                                    )

                                    // 2. Double border circular frame ring
                                    Box(
                                        modifier = Modifier
                                            .size(180.dp)
                                            .border(2.dp, SleekPrimary.copy(alpha = 0.3f), CircleShape)
                                            .padding(12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        // 3. Central Sleek Gradient Sphere
                                        Box(
                                            modifier = Modifier
                                                .size(140.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.linearGradient(
                                                        colors = listOf(SleekEggplant, SleekPrimary)
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            // Dynamic voice sound waves bars
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                val infiniteTransition = rememberInfiniteTransition(label = "voice_orb_vibrations")
                                                
                                                val pulse1 by infiniteTransition.animateFloat(
                                                    initialValue = 0.3f,
                                                    targetValue = 0.85f,
                                                    animationSpec = infiniteRepeatable(
                                                        animation = tween(650, easing = FastOutSlowInEasing),
                                                        repeatMode = RepeatMode.Reverse
                                                    ),
                                                    label = "p1"
                                                )
                                                val pulse2 by infiniteTransition.animateFloat(
                                                    initialValue = 0.9f,
                                                    targetValue = 0.40f,
                                                    animationSpec = infiniteRepeatable(
                                                        animation = tween(800, easing = LinearOutSlowInEasing),
                                                        repeatMode = RepeatMode.Reverse
                                                    ),
                                                    label = "p2"
                                                )
                                                val pulse3 by infiniteTransition.animateFloat(
                                                    initialValue = 0.5f,
                                                    targetValue = 1.0f,
                                                    animationSpec = infiniteRepeatable(
                                                        animation = tween(500, easing = FastOutSlowInEasing),
                                                        repeatMode = RepeatMode.Reverse
                                                    ),
                                                    label = "p3"
                                                )

                                                Box(modifier = Modifier.width(5.dp).height(24.dp * pulse1).clip(CircleShape).background(Color.White.copy(alpha = 0.5f)))
                                                Box(modifier = Modifier.width(5.dp).height(38.dp * pulse3).clip(CircleShape).background(Color.White))
                                                Box(modifier = Modifier.width(5.dp).height(28.dp * pulse2).clip(CircleShape).background(Color.White.copy(alpha = 0.7f)))
                                                Box(modifier = Modifier.width(5.dp).height(18.dp * pulse1).clip(CircleShape).background(Color.White.copy(alpha = 0.4f)))
                                            }
                                        }
                                    }

                                    // Listening background status phrase
                                    Text(
                                        text = "\"I'm monitoring your notifications and ready for orders...\"",
                                        fontSize = 13.sp,
                                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                        color = SleekOnBg.copy(alpha = 0.7f),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
                                    )
                                }
                            } else {
                                // Chat flow log views
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                items(chatList) { element ->
                                    val isUser = element.sender == "user"
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.85f)
                                                .background(
                                                    color = if (isUser) SleekEggplant else SleekCard,
                                                    shape = RoundedCornerShape(
                                                        topStart = 24.dp,
                                                        topEnd = 24.dp,
                                                        bottomStart = if (isUser) 24.dp else 4.dp,
                                                        bottomEnd = if (isUser) 4.dp else 24.dp
                                                    )
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isUser) SleekPrimary.copy(alpha = 0.5f) else SleekBorder,
                                                    shape = RoundedCornerShape(
                                                        topStart = 24.dp,
                                                        topEnd = 24.dp,
                                                        bottomStart = if (isUser) 24.dp else 4.dp,
                                                        bottomEnd = if (isUser) 4.dp else 24.dp
                                                    )
                                                )
                                                .padding(16.dp)
                                        ) {
                                            Column {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = if (isUser) "OPERATOR ORDER" else "SHARK RESPONSE",
                                                        fontSize = 10.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isUser) SleekPrimary else CyberGreen
                                                    )
                                                    Text(
                                                        text = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(element.timestamp)),
                                                        fontSize = 9.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = SleekDullText
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = element.message,
                                                    fontSize = 14.sp,
                                                    color = SleekOnBg,
                                                    lineHeight = 20.sp
                                                )
                                            }
                                        }
                                    }
                                }
 
                                if (isLoading) {
                                    item {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Start
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .background(SleekCard, RoundedCornerShape(12.dp))
                                                    .border(1.dp, SleekBorder, RoundedCornerShape(12.dp))
                                                    .padding(12.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        color = SleekPrimary,
                                                        strokeWidth = 2.dp
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "Evaluating sandbox execution protocols...",
                                                        fontSize = 12.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = SleekPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
 
                            // Interactive Quick-Trigger System Command Tags
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                colors = CardDefaults.cardColors(containerColor = SleekCard),
                                border = BorderStroke(1.dp, SleekBorder),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "⚡ QUICK SANDBOX DIRECTIVES",
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = SleekPrimary,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val commands = listOf(
                                            "Vibrate Motor" to "vibrate",
                                            "Check Battery" to "battery",
                                            "Device System OS" to "sys info",
                                            "Open settings" to "settings"
                                        )
                                        commands.forEach { (label, commandString) ->
                                            Box(
                                                modifier = Modifier
                                                    .background(SleekBg, RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        inputText = commandString
                                                        viewModel.sendUserMessage(commandString)
                                                        inputText = ""
                                                    }
                                                    .border(1.dp, SleekBorder, RoundedCornerShape(12.dp))
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = label,
                                                    fontSize = 11.sp,
                                                    color = SleekPrimary,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }
 
                            // Command Core UI Controls (Mic + Submit)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                AnimatedVisibility(visible = isListeningVoice) {
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 8.dp),
                                        colors = CardDefaults.cardColors(containerColor = SleekEggplant),
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, SleekPrimary)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Notifications,
                                                contentDescription = "Active Listening",
                                                tint = SleekPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = voiceFeedbackText,
                                                fontSize = 13.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Text console command input capsule
                                    OutlinedTextField(
                                        value = inputText,
                                        onValueChange = { inputText = it },
                                        placeholder = { Text("Command Device AI core...", color = SleekDullText) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("console_command_input"),
                                        shape = RoundedCornerShape(28.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            unfocusedContainerColor = SleekCard,
                                            focusedContainerColor = SleekCard,
                                            focusedTextColor = SleekOnBg,
                                            unfocusedTextColor = SleekOnBg,
                                            unfocusedBorderColor = SleekBorder,
                                            focusedBorderColor = SleekPrimary
                                        ),
                                        keyboardOptions = KeyboardOptions(
                                            imeAction = ImeAction.Send
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onSend = {
                                                if (inputText.isNotEmpty()) {
                                                    viewModel.sendUserMessage(inputText)
                                                    inputText = ""
                                                    keyboardController?.hide()
                                                }
                                            }
                                        )
                                    )

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Voice input microphone trigger button
                                    IconButton(
                                        onClick = {
                                            if (isListeningVoice) {
                                                speechRecognizer?.stopListening()
                                                isListeningVoice = false
                                             } else {
                                                startVoiceRecognition()
                                             }
                                        },
                                        modifier = Modifier
                                            .size(52.dp)
                                            .background(
                                                if (isListeningVoice) CyberGreen else SleekPrimary,
                                                CircleShape
                                            )
                                            .testTag("voice_command_btn")
                                    ) {
                                        if (isListeningVoice) {
                                            Text("🟢", fontSize = 18.sp)
                                        } else {
                                            Text("🎙️", fontSize = 20.sp)
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Post command submit trigger button
                                    IconButton(
                                        onClick = {
                                            if (inputText.isNotEmpty()) {
                                                viewModel.sendUserMessage(inputText)
                                                inputText = ""
                                                keyboardController?.hide()
                                            }
                                        },
                                        enabled = inputText.isNotEmpty(),
                                        modifier = Modifier
                                            .size(52.dp)
                                            .background(
                                                if (inputText.isNotEmpty()) SleekPrimary else SleekCard,
                                                CircleShape
                                            )
                                             .testTag("submit_command_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Send,
                                            contentDescription = "Dispath User Request",
                                            tint = if (inputText.isNotEmpty()) SleekEggplant else SleekDullText
                                        )
                                    }
                                }

                                // Additional voice setting controls
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { viewModel.toggleTts() }
                                    ) {
                                        Text(
                                            text = if (ttsEnabled) "🔊" else "🔇",
                                            fontSize = 16.sp,
                                            modifier = Modifier.padding(end = 4.dp)
                                        )
                                        Text(
                                            text = "Voice Synthesis: ${if (ttsEnabled) "ENABLED" else "MUTED"}",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (ttsEnabled) SleekOnBg else SleekDullText
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { viewModel.toggleBackgroundListen() }
                                    ) {
                                        Text(
                                            text = if (bgListenActive) "👁️" else "⏸️",
                                            fontSize = 14.sp,
                                            modifier = Modifier.padding(end = 4.dp)
                                        )
                                        Text(
                                            text = "BG Guard: ${if (bgListenActive) "ACTIVE" else "PAUSE"}",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (bgListenActive) SleekOnBg else SleekDullText
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "LOGS" -> {
                        // Device Execution Logs Module (Room Database list view)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SECURE LOG CONTEXT (ROOM SQLITE)",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = SleekPrimary
                                )

                                Button(
                                    onClick = { viewModel.clearAllUserData() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4D4D)),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Delete, "Wipe Data Logs", modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Wipe Data Logs", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            if (actionList.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No operations executed in the current session.\nType / Speak queries in Core Console to run system actions.",
                                        fontSize = 12.sp,
                                        color = SleekDullText,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(actionList) { action ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = SleekCard),
                                            border = BorderStroke(1.dp, SleekBorder),
                                            shape = RoundedCornerShape(24.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "DIRECTIVE: ${action.command.uppercase()}",
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                        color = SleekPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Surface(
                                                        color = if (action.isFulfilled) Color(0xFF0F2D1C) else Color(0xFF2D1616),
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = if (action.isFulfilled) "PASS_SANDBOX" else "BLOCKED_GUARD",
                                                            fontSize = 8.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (action.isFulfilled) CyberGreen else Color(0xFFFF8A80),
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(8.dp))

                                                Text(
                                                    text = "MAPPED_ACTION: ${action.resolvedAction}",
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = SleekOnBg
                                                )

                                                Text(
                                                    text = "PARAMETERS: ${action.parametersString}",
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = SleekDullText
                                                )

                                                Spacer(modifier = Modifier.height(8.dp))

                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(SleekBg, RoundedCornerShape(12.dp))
                                                        .padding(10.dp)
                                                ) {
                                                    Text(
                                                        text = action.executionLog,
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = SleekOnBg
                                                    )
                                                }

                                                Spacer(modifier = Modifier.height(6.dp))

                                                Text(
                                                    text = "TIMESTAMP: " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(action.timestamp)),
                                                    fontSize = 8.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = SleekDullText,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    textAlign = TextAlign.End
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "SECURITY" -> {
                        // Sandbox Reality Guidance Panel
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = "DEVICE PRIVACY & SECURITY MANIFESTO",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = SleekPrimary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = SleekCard),
                                border = BorderStroke(1.dp, SleekBorder),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Why Sandboxing Exists",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = SleekOnBg
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "In modern smartphone operating systems (Android/iOS), applications operate inside a highly enforced security container called a 'Sandbox'. This means apps are strictly prevented from gaining administrative root control over device directories, formatting partitions, or operating arbitrary third-party apps without express, deliberate user confirmation and safe framework permissions.",
                                        fontSize = 13.sp,
                                        color = SleekDullText,
                                        lineHeight = 18.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = SleekCard),
                                border = BorderStroke(1.dp, SleekBorder),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Safe & Secure Device Interfacing",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = SleekOnBg
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "To let you request actions safely, our assistant translates your text input and voice instructions into clean 'Intents' that present safe options to you (like system settings or web lookups), keeping you fully in control of your device while enabling smooth automation without security breaches.",
                                        fontSize = 13.sp,
                                        color = SleekDullText,
                                        lineHeight = 18.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = "GRANULAR CORE PERMISSIONS",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = SleekPrimary
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            // Permissions lists loop
                            permissionStates.forEach { (permName, isGranted) ->
                                val desc = when (permName) {
                                    "Contacts" -> "Allows Shark AI to scan your local address book logs during custom credentials and contact lookup directives."
                                    "Location" -> "Required to retrieve device coordinate diagnostics and region-specific battery efficiency diagnostics."
                                    "Calendar" -> "Enables reading calendar records to summarize meeting details and timeline event lists."
                                    "Camera" -> "Required to launch hardware camera feeds and sweep visual sandbox scopes."
                                    "Microphone" -> "Enables background environment polling inside VoiceWakeWordService to listen for 'Hey Shark' wake-phrases."
                                    "Storage" -> "Allows backing up secure workspace console logs onto local device disk archives."
                                    else -> ""
                                }
                                val icon = when (permName) {
                                    "Contacts" -> Icons.Default.Person
                                    "Location" -> Icons.Default.Search
                                    "Calendar" -> Icons.Default.Build
                                    "Camera" -> Icons.Default.Favorite
                                    "Microphone" -> Icons.Default.Notifications
                                    "Storage" -> Icons.Default.Home
                                    else -> Icons.Default.Info
                                }

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    colors = CardDefaults.cardColors(containerColor = SleekCard),
                                    border = BorderStroke(1.dp, SleekBorder),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(icon, permName, tint = SleekPrimary, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = permName.uppercase() + " ACCESS",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = SleekOnBg
                                                )
                                            }

                                            Switch(
                                                checked = isGranted,
                                                onCheckedChange = { granted ->
                                                    viewModel.updatePermission(permName, granted)
                                                },
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = CyberGreen,
                                                    checkedTrackColor = CyberGreen.copy(alpha = 0.5f),
                                                    uncheckedThumbColor = SleekDullText,
                                                    uncheckedTrackColor = SleekBg
                                                )
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = desc,
                                            fontSize = 11.sp,
                                            color = SleekDullText,
                                            lineHeight = 15.sp
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = "MFA SECURITY SETTINGS",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = SleekPrimary
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = SleekCard),
                                border = BorderStroke(1.dp, SleekBorder),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Lock, "MFA Switch", tint = SleekPrimary, modifier = Modifier.size(20.dp))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = "MULTI-FACTOR SECURE AUTH",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = SleekOnBg
                                                )
                                                Text(
                                                    text = if (mfaEnabled) "2FA GATED ACTIVE" else "PASSWORD-ONLY ALLOWED",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (mfaEnabled) CyberGreen else SleekDullText
                                                )
                                            }
                                        }

                                        Switch(
                                            checked = mfaEnabled,
                                            onCheckedChange = { enabled ->
                                                viewModel.toggleMfa(enabled)
                                            },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = CyberGreen,
                                                checkedTrackColor = CyberGreen.copy(alpha = 0.5f),
                                                uncheckedThumbColor = SleekDullText,
                                                uncheckedTrackColor = SleekBg
                                            )
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Text(
                                        text = "When Multi-Factor Authentication is active, a secondary 6-digit confirmation token is required each time you sign into the secure console.",
                                        fontSize = 11.sp,
                                        color = SleekDullText,
                                        lineHeight = 15.sp
                                    )

                                    if (mfaEnabled) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Divider(color = SleekBorder)
                                        Spacer(modifier = Modifier.height(12.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = "ACTIVE SESSION TOKEN:",
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = SleekPrimary
                                                )
                                                Text(
                                                    text = if (activeMfaCode.isNotEmpty()) activeMfaCode else "[ROTATE REQUIRED]",
                                                    fontSize = 22.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }

                                            Button(
                                                onClick = { viewModel.generateNewMfaCode() },
                                                colors = ButtonDefaults.buttonColors(containerColor = SleekPrimary, contentColor = SleekEggplant),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Default.Refresh, "Rotate", modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Rotate Key", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Button(
                                onClick = {
                                    try {
                                        val intent = Intent(android.provider.Settings.ACTION_SETTINGS).apply {
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Settings unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SleekPrimary,
                                    contentColor = SleekEggplant
                                ),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Icon(Icons.Default.Settings, "Open settings page")
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Host Settings to Inspect Scopes", fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            }

                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                }
            }
            } // Close outer parent Column inside else block
        } // End of isAuthenticated else block
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginPortal(viewModel: AssistantViewModel) {
    val context = LocalContext.current
    val mfaEnabled by viewModel.mfaEnabled.collectAsStateWithLifecycle()
    val showMfaStep by viewModel.showMfaStep.collectAsStateWithLifecycle()
    val activeMfaCode by viewModel.activeMfaCode.collectAsStateWithLifecycle()
    val loginError by viewModel.loginError.collectAsStateWithLifecycle()

    var username by remember { mutableStateOf("operator") }
    var password by remember { mutableStateOf("") }
    var mfaInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var isScanningBio by remember { mutableStateOf(false) }
    var bioScanProgress by remember { mutableStateOf(0f) }

    // Multi-account and checkout states
    var currentAuthMode by remember { mutableStateOf("SOCIAL") } // SOCIAL, EMAIL_SIGNIN, EMAIL_SIGNUP, CHECKOUT, OPERATOR_BYPASS
    var customEmail by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    var customPass by remember { mutableStateOf("") }
    var selectedProvider by remember { mutableStateOf("Google") } // Google, Facebook, Email

    var showGpayBottomSheet by remember { mutableStateOf(false) }
    var gpayCardSelected by remember { mutableStateOf("Visa •••• 9012") }
    var gpayFingerprintScanning by remember { mutableStateOf(false) }
    var gpayScanProgress by remember { mutableStateOf(0f) }
    var paymentCompleted by remember { mutableStateOf(false) }

    // Floating particles background system
    val particles = remember {
        List(25) {
            com.example.ui.LoginParticleItem(
                x = (100..1000).random().toFloat(),
                y = (150..1800).random().toFloat(),
                vx = (-2..2).random().toFloat() / 1.5f,
                vy = (-2..2).random().toFloat() / 1.5f,
                alpha = (15..75).random() / 100f,
                radius = (4..8).random().toFloat()
            )
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(32)
            particles.forEach { p ->
                p.x += p.vx
                p.y += p.vy
                if (p.x < 0 || p.x > 1100) p.vx *= -1
                if (p.y < 0 || p.y > 2100) p.vy *= -1
            }
        }
    }

    // Biometric scanner simulated animation progression for operator mode
    if (isScanningBio) {
        LaunchedEffect(Unit) {
            for (i in 1..20) {
                delay(80)
                bioScanProgress = i / 20f
            }
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(150)
                    }
                }
            } catch (e: Exception) {}

            viewModel.registerWithSocialOrEmail("operator@example.com", "Operator 01", "Console Bypass")
            viewModel.loginWithBiometric()
            isScanningBio = false
            bioScanProgress = 0f
            Toast.makeText(context, "Welcome Operator. Biometrics mapped.", Toast.LENGTH_SHORT).show()
        }
    }

    // GPay fingerprint scanning loop
    if (gpayFingerprintScanning) {
        LaunchedEffect(Unit) {
            for (i in 1..100) {
                delay(20)
                gpayScanProgress = i / 100f
            }
            // Trigger haptic & sound success checkout beep
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(200)
                    }
                }
            } catch (e: Exception) {}

            // Sound beep
            try {
                val toneGen = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 100)
                toneGen.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 200)
            } catch (e: Exception) {}

            paymentCompleted = true
            gpayFingerprintScanning = false
            delay(1500) // Show checkmark success anim
            showGpayBottomSheet = false
            viewModel.registerWithSocialOrEmail(
                email = if (selectedProvider == "Google") customEmail.ifEmpty { "youssef.ladjimi2009@gmail.com" }
                        else if (selectedProvider == "Facebook") customEmail.ifEmpty { "youssef.facebook@fb.com" }
                        else customEmail,
                name = if (selectedProvider == "Google") customName.ifEmpty { "Youssef Ladjimi" }
                       else if (selectedProvider == "Facebook") customName.ifEmpty { "Youssef Ladjimi" }
                       else customName,
                provider = selectedProvider
            )
            viewModel.activatePremiumStatus("GP-TXN-" + (100000000..999999999).random().toString())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SleekBg),
        contentAlignment = Alignment.Center
    ) {
        // Starry space background
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SleekPrimary.copy(alpha = 0.08f), Color.Transparent),
                    radius = size.width * 0.8f
                ),
                radius = size.width * 0.8f,
                center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
            )
            particles.forEach { p ->
                drawCircle(
                    color = SleekPrimary.copy(alpha = p.alpha),
                    radius = p.radius,
                    center = androidx.compose.ui.geometry.Offset(p.x, p.y)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Hologram Top Shield Logo
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(SleekPrimary.copy(alpha = 0.15f), Color.Transparent)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .border(
                            BorderStroke(
                                1.5.dp, 
                                Brush.sweepGradient(
                                    colors = listOf(SleekPrimary, CyberGreen, SleekPrimary)
                                )
                            ), 
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Console Shield Security",
                        tint = SleekPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "SHARK AI TELEMETRY",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = SleekOnBg,
                letterSpacing = 1.5.sp
            )

            Text(
                text = "APEX OCEANIC INTELLIGENCE HUB",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = SleekPrimary,
                letterSpacing = 1.2.sp
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Animated visibility of different card layouts
            AnimatedVisibility(
                visible = currentAuthMode == "SOCIAL",
                enter = fadeIn(animationSpec = tween(500)) + slideInVertically(initialOffsetY = { 100 }),
                exit = fadeOut(animationSpec = tween(300))
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SleekCard),
                    border = BorderStroke(1.dp, SleekBorder),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "ESTABLISH INTEGRITY VECTOR",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                            color = SleekOnBg,
                            modifier = Modifier.padding(bottom = 16.dp)
                        )

                        // Google Sign In button (custom styled Google brand with gorgeous ripple)
                        Button(
                            onClick = {
                                selectedProvider = "Google"
                                customEmail = "youssef.ladjimi2009@gmail.com"
                                customName = "Youssef Ladjimi"
                                currentAuthMode = "CHECKOUT"
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("google_login_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("G ", fontWeight = FontWeight.Black, color = Color(0xFF4285F4), fontSize = 20.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Continue with Google", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Facebook Sign In button
                        Button(
                            onClick = {
                                selectedProvider = "Facebook"
                                customEmail = "youssef.facebook@fb.com"
                                customName = "Youssef Ladjimi"
                                currentAuthMode = "CHECKOUT"
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("facebook_login_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1877F2), contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("f ", fontWeight = FontWeight.Black, color = Color.White, fontSize = 22.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Continue with Facebook", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Email Account Button
                        Button(
                            onClick = {
                                selectedProvider = "Email"
                                currentAuthMode = "EMAIL_SIGNUP"
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("email_auth_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = SleekBg, contentColor = SleekPrimary),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SleekBorder)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Email, "Email sign-in portal")
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Register with Email Workspace", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // Standard legacy bypass operator footer link
                        TextButton(
                            onClick = { currentAuthMode = "OPERATOR_BYPASS" }
                        ) {
                            Text("Standard Sandbox Operator Login", color = SleekDullText, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = currentAuthMode == "EMAIL_SIGNUP" || currentAuthMode == "EMAIL_SIGNIN",
                enter = fadeIn(animationSpec = tween(500)) + slideInVertically(initialOffsetY = { 100 }),
                exit = fadeOut(animationSpec = tween(300))
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SleekCard),
                    border = BorderStroke(1.dp, SleekBorder),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = if (currentAuthMode == "EMAIL_SIGNUP") "EMAIL CONSOLE ENROLL" else "EMAIL AUTH PORTAL",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = SleekPrimary
                            )
                            Text(
                                text = "BACK",
                                color = SleekDullText,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.clickable { currentAuthMode = "SOCIAL" }
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        if (currentAuthMode == "EMAIL_SIGNUP") {
                            OutlinedTextField(
                                value = customName,
                                onValueChange = { customName = it },
                                label = { Text("Display Name") },
                                modifier = Modifier.fillMaxWidth().testTag("custom_name_input"),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedContainerColor = SleekBg,
                                    focusedContainerColor = SleekBg,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    unfocusedBorderColor = SleekBorder,
                                    focusedBorderColor = SleekPrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        OutlinedTextField(
                            value = customEmail,
                            onValueChange = { customEmail = it },
                            label = { Text("Email Address") },
                            modifier = Modifier.fillMaxWidth().testTag("custom_email_input"),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = SleekBg,
                                focusedContainerColor = SleekBg,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                unfocusedBorderColor = SleekBorder,
                                focusedBorderColor = SleekPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = customPass,
                            onValueChange = { customPass = it },
                            label = { Text("Master Code Password") },
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth().testTag("custom_password_input"),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = SleekBg,
                                focusedContainerColor = SleekBg,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                unfocusedBorderColor = SleekBorder,
                                focusedBorderColor = SleekPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = {
                                if (customEmail.isNotEmpty() && customPass.isNotEmpty()) {
                                    if (currentAuthMode == "EMAIL_SIGNUP") {
                                        if (customName.isEmpty()) customName = "Elite Operator"
                                        currentAuthMode = "CHECKOUT"
                                    } else {
                                        customName = "Console Member"
                                        currentAuthMode = "CHECKOUT"
                                    }
                                } else {
                                    Toast.makeText(context, "Please fill in email and password fields.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SleekPrimary, contentColor = SleekEggplant),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = if (currentAuthMode == "EMAIL_SIGNUP") "Proceed to Secure Google Pay Setup" else "Verify Terminal Access",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        TextButton(
                            onClick = {
                                currentAuthMode = if (currentAuthMode == "EMAIL_SIGNUP") "EMAIL_SIGNIN" else "EMAIL_SIGNUP"
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = if (currentAuthMode == "EMAIL_SIGNUP") "Already enrolled? Sign in here" else "New supervisor? Allocate new slot",
                                color = SleekPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = currentAuthMode == "OPERATOR_BYPASS",
                enter = fadeIn(animationSpec = tween(500)) + slideInVertically(initialOffsetY = { 100 }),
                exit = fadeOut(animationSpec = tween(300))
            ) {
                // Legacy password card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SleekCard),
                    border = BorderStroke(1.dp, SleekBorder),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "OPERATOR LOGIN PASS",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = SleekPrimary
                            )
                            Text(
                                text = "BACK",
                                color = SleekDullText,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.clickable { currentAuthMode = "SOCIAL" }
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            modifier = Modifier.fillMaxWidth().testTag("username_input"),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = SleekBg,
                                focusedContainerColor = SleekBg,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                unfocusedBorderColor = SleekBorder,
                                focusedBorderColor = SleekPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            visualTransformation = if (passwordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            trailingIcon = {
                                val image = if (passwordVisible) Icons.Default.Close else Icons.Default.Edit
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(image, "Toggle Password")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("password_input"),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = SleekBg,
                                focusedContainerColor = SleekBg,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                unfocusedBorderColor = SleekBorder,
                                focusedBorderColor = SleekPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SleekBg, RoundedCornerShape(8.dp))
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "💡 Use sandbox defaults:\nUser: operator\nPass: sharkpassword",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = SleekDullText,
                                lineHeight = 14.sp
                            )
                        }

                        if (loginError.isNotEmpty()) {
                            Text(loginError, color = Color.Red, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(bottom = 8.dp))
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        if (showMfaStep) {
                            Text("🛡️ MFA STEP ACTIVE: Code generated in Chat Logs.", color = CyberGreen, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = mfaInput,
                                onValueChange = { mfaInput = it },
                                label = { Text("6-digit Code") },
                                modifier = Modifier.fillMaxWidth().testTag("mfa_input"),
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { viewModel.submitMfaCode(mfaInput) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Confirm Factor Token")
                            }
                        } else {
                            Button(
                                onClick = {
                                    viewModel.registerWithSocialOrEmail("operator@example.com", "Operator 01", "Developer System")
                                    viewModel.loginWithPassword(username, password)
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("login_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = SleekPrimary, contentColor = SleekEggplant),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Access Sandbox Terminal", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = currentAuthMode == "CHECKOUT",
                enter = fadeIn(animationSpec = tween(500)) + slideInVertically(initialOffsetY = { 100 }),
                exit = fadeOut(animationSpec = tween(300))
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SleekCard),
                    border = BorderStroke(1.dp, SleekPrimary),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "PREMIUM PROTECTION PROVISIONING",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyberGreen
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "To authorize your permanent supervisor slot, deploy device control pipelines, and link the Gemini security framework, clear the terminal service deposit.",
                            fontSize = 12.sp,
                            color = SleekOnBg,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // User preview ticket
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SleekBg, RoundedCornerShape(12.dp))
                                .border(1.dp, SleekBorder, RoundedCornerShape(12.dp))
                                .padding(16.dp)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(customName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(customEmail, color = SleekDullText, fontSize = 12.sp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .background(SleekPrimary.copy(alpha = 0.2f), CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(selectedProvider.uppercase(), color = SleekPrimary, fontWeight = FontWeight.Black, fontSize = 9.sp)
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                Divider(color = SleekBorder, thickness = 1.dp)
                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Terminal Allocation Fee", color = SleekDullText, fontSize = 12.sp)
                                    Text("$0.99", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Gemini Cryptographic Bandwidth", color = SleekDullText, fontSize = 12.sp)
                                    Text("FREE", color = CyberGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                Divider(color = SleekBorder, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Total Authorizing Net", color = SleekPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("$0.99", color = SleekPrimary, fontWeight = FontWeight.Black, fontSize = 14.sp)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // AUTHENTIC GOOGLE PAY PILL BUTTON
                        Button(
                            onClick = { showGpayBottomSheet = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .border(1.dp, Color.White, RoundedCornerShape(26.dp))
                                .testTag("gpay_checkout_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White),
                            shape = RoundedCornerShape(26.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Pay with ", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text("G", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF4285F4))
                                Text("o", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEA4335))
                                Text("o", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFBBC05))
                                Text("g", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4285F4))
                                Text("l", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF34A853))
                                Text("e ", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEA4335))
                                Text("Pay", fontSize = 17.sp, fontWeight = FontWeight.Medium)
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        TextButton(onClick = { currentAuthMode = "SOCIAL" }) {
                            Text("Change Authentication Vector", color = SleekDullText, fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Legitimate looking biometric speed calibration link (always available on bottom of entry hub for flair)
            if (currentAuthMode == "SOCIAL" || currentAuthMode == "OPERATOR_BYPASS") {
                if (isScanningBio) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = SleekEggplant),
                        border = BorderStroke(1.dp, SleekPrimary),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(
                                progress = bioScanProgress,
                                modifier = Modifier.size(60.dp),
                                color = SleekPrimary,
                                strokeWidth = 4.dp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "CALIBRATING TERMINAL BIOMETRICS: ${(bioScanProgress * 100).toInt()}%",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Keep contact with terminal touch scan area...",
                                fontSize = 11.sp,
                                color = SleekDullText
                            )
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isScanningBio = true },
                        colors = CardDefaults.cardColors(containerColor = SleekCard),
                        border = BorderStroke(1.dp, SleekBorder),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("🎙️", fontSize = 24.sp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "SECURE BIOMETRIC BYPASS",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SleekOnBg
                                )
                                Text(
                                    text = "Initiate simulated fingerprint / vocal signature entry",
                                    fontSize = 11.sp,
                                    color = SleekDullText
                                )
                            }
                        }
                    }
                }
            }
        }

        // GOOGLE PAY SLIDING SYSTEM BOTTOM SHEET (HIGH FIDELITY MOCK)
        if (showGpayBottomSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.75f))
                    .clickable { if (!gpayFingerprintScanning) showGpayBottomSheet = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = false) {}
                        .padding(top = 100.dp)
                        .testTag("gpay_sheet_card"),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    border = BorderStroke(1.dp, Color(0xFF333333))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Sliding dialog bar tag
                        Box(
                            modifier = Modifier
                                .size(40.dp, 4.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF555555))
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        // GPay sheet header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("G", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF4285F4))
                                Text("o", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEA4335))
                                Text("o", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFBBC05))
                                Text("g", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4285F4))
                                Text("l", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFF34A853))
                                Text("e ", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEA4335))
                                Text("Pay", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("🔒 Secure SSL", color = GrayText, fontSize = 11.sp)
                            }
                            Text(
                                text = "Cancel",
                                color = Color(0xFF8AB4F8),
                                fontSize = 14.sp,
                                modifier = Modifier.clickable { if (!gpayFingerprintScanning) showGpayBottomSheet = false }
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // Payment item summary
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Terminal Setup Deposit", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("Allocated to Shark AI Network", color = SleekDullText, fontSize = 12.sp)
                            }
                            Text("$0.99", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // Selected credit card visual slot
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF2D2D2D), RoundedCornerShape(12.dp))
                                .border(1.dp, Color(0xFF444444), RoundedCornerShape(12.dp))
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Mini Card Graphic
                                Box(
                                    modifier = Modifier
                                        .size(36.dp, 24.dp)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(Color(0xFF3F51B5), Color(0xFF2196F3))
                                            ),
                                            RoundedCornerShape(4.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("VISA", color = Color.White, fontWeight = FontWeight.Black, fontSize = 9.sp)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(gpayCardSelected, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("Tap change to select card", color = SleekDullText, fontSize = 11.sp)
                                }
                            }
                            
                            // Simple quick-swap card trigger
                            Text(
                                text = "Change",
                                color = Color(0xFF8AB4F8),
                                fontSize = 13.sp,
                                modifier = Modifier.clickable {
                                    gpayCardSelected = if (gpayCardSelected.contains("Visa")) "Mastercard •••• 4829" else "Visa •••• 9012"
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(30.dp))

                        if (paymentCompleted) {
                            // Confetti burst / Success Rotate Symbol
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .background(CyberGreen.copy(alpha = 0.2f), CircleShape)
                                        .border(2.dp, CyberGreen, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Success tick",
                                        tint = CyberGreen,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Text("GOOGLE PAY DEPOSIT COMPLETED", color = CyberGreen, fontWeight = FontWeight.Black, fontSize = 15.sp)
                                Text("Provisioning credentials now...", color = Color.White, fontSize = 12.sp)
                            }
                        } else {
                            // Hologram Fingerprint touch holding scanning zone
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .size(90.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (gpayFingerprintScanning) SleekPrimary.copy(alpha = 0.2f)
                                            else Color(0xFF333333)
                                        )
                                        .clickable {
                                            if (!gpayFingerprintScanning) {
                                                gpayFingerprintScanning = true
                                                gpayScanProgress = 0f
                                            }
                                        }
                                        .padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // Ring progress
                                    CircularProgressIndicator(
                                        progress = gpayScanProgress,
                                        color = if (gpayFingerprintScanning) CyberGreen else SleekPrimary,
                                        strokeWidth = 4.dp,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("☝️", fontSize = 28.sp)
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Text(
                                    text = if (gpayFingerprintScanning) "BIOMETRICS MATCHING: ${(gpayScanProgress * 100).toInt()}%" else "TOUCH SENSOR TO PAY WITH GPAY",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (gpayFingerprintScanning) CyberGreen else Color.White
                                )
                                Text(
                                    text = "Authenticating through secure Google Pay Gateway",
                                    fontSize = 11.sp,
                                    color = SleekDullText,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

class LoginParticleItem(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var alpha: Float,
    val radius: Float
)
