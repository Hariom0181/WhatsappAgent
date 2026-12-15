
package com.example.whatsappvoiceassistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.whatsappvoiceassistant.ui.theme.WhatsAppVoiceAssistantTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.app.Person
import android.util.Log

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import kotlinx.coroutines.delay



class MainActivity : ComponentActivity() {

    private enum class VoicePrompt {
        READ_MESSAGE,
        REPLY_MESSAGE,
        DICTATE_REPLY,
        CONFIRM_REPLY
    }

    private lateinit var speechManager: SpeechManager
    private lateinit var speechRecognitionManager: SpeechRecognitionManager

    private val recognizedText = mutableStateOf("Nothing recognized yet.")
    private val recognitionError = mutableStateOf("")

    private var pendingVoiceMessage: WhatsAppMessage? = null

    private val isVoiceInteractionActive = mutableStateOf(false)

    private var currentPrompt = VoicePrompt.READ_MESSAGE
    private var pendingReply: String = ""
    private var wasListeningBeforeCall = false
    private var isPhoneCallActive = false

    private val requestAudioPermission =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->

            val message = if (isGranted) {
                "Microphone permission granted!"
            } else {
                "Microphone permission denied."
            }

            Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
            ).show()
        }

    private fun checkStartupPermissions() {
        val requiredPermissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requiredPermissions.add(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }

        val missingPermissions = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(
                this,
                it
            ) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestStartupPermissions.launch(
                missingPermissions.toTypedArray()
            )
        } else {
            callStateManager.startMonitoring()
            checkNotificationAccess()
            startVoiceAssistantService()
        }
    }

    private fun startVoiceAssistantService() {

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(
                "VoiceAssistantService",
                "Microphone permission not granted."
            )
            return
        }

        val serviceIntent = Intent(
            this,
            VoiceAssistantService::class.java
        )

        ContextCompat.startForegroundService(
            this,
            serviceIntent
        )

        Log.d(
            "VoiceAssistantService",
            "Service start requested."
        )
    }

    private fun hasNotificationAccess(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        ) ?: return false

        val component = ComponentName(
            this,
            WhatsAppNotificationListener::class.java
        )

        return enabledListeners.split(":").any {
            ComponentName.unflattenFromString(it) == component
        }
    }

    private fun checkNotificationAccess() {
        if (!hasNotificationAccess()) {
            notificationAccessSettings.launch(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            )
        }
    }

    private fun requestMicrophonePermission() {

        val permission = Manifest.permission.RECORD_AUDIO

        if (
            ContextCompat.checkSelfPermission(
                this,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(
                this,
                "Microphone permission already granted!",
                Toast.LENGTH_SHORT
            ).show()

        } else {
            requestAudioPermission.launch(permission)
        }
    }


    private lateinit var callStateManager: CallStateManager

    private val requestStartupPermissions =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) {
            if (
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.READ_PHONE_STATE
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                callStateManager.startMonitoring()
            }

            checkNotificationAccess()
            startVoiceAssistantService()
        }

    private val notificationAccessSettings =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            if (hasNotificationAccess()) {
                Toast.makeText(
                    this,
                    "WhatsApp Notification Access enabled!",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    this,
                    "Notification Access is still disabled.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }


    private fun startVoiceInteraction(message: WhatsAppMessage) {

        currentPrompt = VoicePrompt.READ_MESSAGE
        pendingVoiceMessage = message

        val count = message.messageCount

        val announcement = if (count == 1) {
            "Hey! You've received a WhatsApp message from ${message.sender}."
        } else {
            "Hey! You've received $count messages from ${message.sender}."
        }

        speechManager.speak(announcement) {
            runOnUiThread {

                speechManager.speak(
                    "Would you like me to read them?"
                ) {
                    runOnUiThread {
                        startSpeechRecognition()
                    }
                }
            }
        }
    }


    private fun finishVoiceInteraction() {

        val message = pendingVoiceMessage

        if (message != null) {
            WhatsAppMessageStore.completeCurrentIncomingMessage(
                message.id
            )
        }

        pendingVoiceMessage = null
        pendingReply = ""
        currentPrompt = VoicePrompt.READ_MESSAGE

        isVoiceInteractionActive.value = false
    }

    private fun speakAndFinish(text: String) {
        speechManager.speak(text) {
            runOnUiThread {
                finishVoiceInteraction()
            }
        }
    }

    private fun startSpeechRecognition() {

        if (isPhoneCallActive) return

        val permission = Manifest.permission.RECORD_AUDIO

        if (
            ContextCompat.checkSelfPermission(
                this,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            wasListeningBeforeCall = true
            speechRecognitionManager.startListening()
        } else {
            wasListeningBeforeCall = false
            requestMicrophonePermission()
        }
    }


        private fun repeatCurrentPrompt() {

            val promptText = when (currentPrompt) {

                VoicePrompt.READ_MESSAGE ->
                    "Would you like me to read your message?"

                VoicePrompt.REPLY_MESSAGE ->
                    "Would you like to reply?"

                VoicePrompt.DICTATE_REPLY ->
                    "What would you like to reply?"

                VoicePrompt.CONFIRM_REPLY ->
                    "You said: $pendingReply. Is this correct?"
            }

            speechManager.speak(promptText) {
                runOnUiThread {
                    startSpeechRecognition()
                }
            }
        }


        private fun askToReadMessage() {

            speechManager.speak(
                "Would you like me to read your message?"
            ) {
                runOnUiThread {
                    startSpeechRecognition()
                }
            }
        }


        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)

            callStateManager = CallStateManager(this) { isCallActive ->

                Log.d(
                    "CallState",
                    if (isCallActive) "Phone call detected"
                    else "Phone call ended"
                )

                runOnUiThread {
                    if (isCallActive) {

                        isPhoneCallActive = true

                        if (wasListeningBeforeCall) {
                            speechRecognitionManager.cancelForCall()
                        }

                        speechManager.pause()

                    } else {

                        isPhoneCallActive = false

                        speechRecognitionManager.resumeAfterCall()
                        speechManager.resume()

                        if (wasListeningBeforeCall) {
                            wasListeningBeforeCall = false
                            repeatCurrentPrompt()
                        }
                    }
                }
            }



            speechManager = SpeechManager(this)

            speechRecognitionManager = SpeechRecognitionManager(
                context = this,


                onResult = { result ->
                    wasListeningBeforeCall = false
                    recognizedText.value = result
                    recognitionError.value = ""

                    val answer = result.trim().lowercase(Locale.ROOT)

                    when (currentPrompt) {


                        VoicePrompt.READ_MESSAGE -> {

                            when {
                                answer == "yes" || answer.startsWith("yes ") -> {

                                    val message = pendingVoiceMessage

                                    if (message != null) {

                                        speechManager.speak(
                                            "Okay, I will read your ${if (message.messageCount == 1) "message" else "messages"}."
                                        ) {
                                            runOnUiThread {

                                                // Reads all messages in this person's batch.
                                                speechManager.speak(message.text) {

                                                    runOnUiThread {

                                                        currentPrompt = VoicePrompt.REPLY_MESSAGE

                                                        speechManager.speak(
                                                            "Would you like to reply?"
                                                        ) {
                                                            runOnUiThread {
                                                                startSpeechRecognition()
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                    } else {
                                        speakAndFinish(
                                            "Sorry, I don't have a message to read."
                                        )
                                    }
                                }

                                answer == "no" || answer.startsWith("no ") -> {
                                    speakAndFinish("No problem.")
                                }

                                else -> {
                                    speechManager.speak(
                                        "Sorry, I didn't understand. Please say yes or no."
                                    ) {
                                        runOnUiThread {
                                            startSpeechRecognition()
                                        }
                                    }
                                }
                            }
                        }


                        VoicePrompt.REPLY_MESSAGE -> {

                            when {
                                answer == "yes" || answer.startsWith("yes ") -> {

                                    currentPrompt = VoicePrompt.DICTATE_REPLY

                                    speechManager.speak(
                                        "What would you like to reply?"
                                    ) {
                                        runOnUiThread {
                                            startSpeechRecognition()
                                        }
                                    }
                                }

                                answer == "no" || answer.startsWith("no ") -> {
                                    speakAndFinish("No problem.")
                                }

                                else -> {
                                    speakAndFinish(
                                        "Sorry, I cannot find the original message."
                                    )
                                }
                            }
                        }

                        VoicePrompt.DICTATE_REPLY -> {
                            pendingReply = result.trim()

                            if (pendingReply.isNotBlank()) {
                                currentPrompt = VoicePrompt.CONFIRM_REPLY

                                speechManager.speak(
                                    "You said: $pendingReply. Is this correct?"
                                ) {
                                    runOnUiThread {
                                        startSpeechRecognition()
                                    }
                                }
                            } else {
                                speechManager.speak(
                                    "I didn't catch that. Please say your reply again."
                                ) {
                                    runOnUiThread {
                                        startSpeechRecognition()
                                    }
                                }
                            }
                        }

                        VoicePrompt.CONFIRM_REPLY -> {

                            when {
                                answer == "yes" || answer.startsWith("yes ") -> {

                                    val message = pendingVoiceMessage

                                    if (message == null) {
                                        speakAndFinish(
                                            "Sorry, I cannot find the original message."
                                        )
                                        return@SpeechRecognitionManager
                                    }

                                    val replyAction =
                                        WhatsAppReplyActionStore.getForConversation(
                                            message.conversation
                                        )

                                    if (replyAction == null) {

                                        speakAndFinish(
                                            "Sorry, the WhatsApp reply action is no longer available."
                                        )

                                    } else {

                                        val sent = WhatsAppReplySender.sendReply(
                                            this@MainActivity,
                                            replyAction,
                                            pendingReply
                                        )

                                        if (sent) {
                                            WhatsAppReplyActionStore.clear(
                                                replyAction.notificationKey
                                            )

                                            speakAndFinish(
                                                "Your reply has been submitted to WhatsApp."
                                            )
                                        } else {
                                            speakAndFinish(
                                                "Sorry, I could not submit your reply."
                                            )
                                        }
                                    }
                                }

                                answer == "no" || answer.startsWith("no ") -> {

                                    currentPrompt = VoicePrompt.DICTATE_REPLY

                                    speechManager.speak(
                                        "Okay. Please say your reply again."
                                    ) {
                                        runOnUiThread {
                                            startSpeechRecognition()
                                        }
                                    }
                                }

                                else -> {
                                    speechManager.speak(
                                        "Please say yes or no."
                                    ) {
                                        runOnUiThread {
                                            startSpeechRecognition()
                                        }
                                    }
                                }
                            }
                        }
                    }
                },


                onError = { error ->
                    recognitionError.value = error
                }
            )

            checkStartupPermissions()

            enableEdgeToEdge()

            setContent {
                WhatsAppVoiceAssistantTheme {

                    val messages by WhatsAppMessageStore.messages
                        .collectAsStateWithLifecycle()

                    var listenerConnected by remember { mutableStateOf(false) }
                    var accessGranted by remember { mutableStateOf(false) }
                    var batteryExempt by remember { mutableStateOf(true) }

                    // Refresh the health status every 2 seconds.
                    LaunchedEffect(Unit) {
                        while (true) {
                            accessGranted =
                                WhatsAppNotificationListener.isAccessGranted(this@MainActivity)
                            listenerConnected = WhatsAppNotificationListener.isConnected
                            batteryExempt = isIgnoringBatteryOptimizations()
                            delay(2000L)
                        }
                    }


                    Scaffold(
                        modifier = Modifier.fillMaxSize()
                    ) { innerPadding ->

                        WhatsAppScreen(
                            messages = messages,

                            accessGranted = accessGranted,
                            listenerConnected = listenerConnected,
                            batteryExempt = batteryExempt,
                            onFixListener = {
                                if (!hasNotificationAccess()) {
                                    checkNotificationAccess()
                                } else {
                                    WhatsAppNotificationListener.ensureConnected(this@MainActivity)
                                }
                            },
                            onDisableBatteryOptimization = {
                                requestIgnoreBatteryOptimizations()
                            },

                            onTestSpeech = {
                                speechManager.speak(
                                    "Hello boss! Your voice assistant is working."
                                )
                            },

                            onAskToReadMessage = {
                                askToReadMessage()
                            },

                            onRequestMicrophonePermission = {
                                requestMicrophonePermission()
                            },

                            onStartSpeechRecognition = {
                                startSpeechRecognition()
                            },

                            recognizedText = recognizedText.value,
                            recognitionError = recognitionError.value,

                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }

        override fun onResume() {
            super.onResume()

            // Self-heal: permission may be on while the listener is unbound.
            WhatsAppNotificationListener.ensureConnected(this)
        }

        private fun isIgnoringBatteryOptimizations(): Boolean {
            val pm = getSystemService(PowerManager::class.java)
            return pm.isIgnoringBatteryOptimizations(packageName)
        }

        private fun requestIgnoreBatteryOptimizations() {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
                startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                )
            }
        }

        override fun onDestroy() {
            speechRecognitionManager.destroy()
            speechManager.shutdown()
            if (::callStateManager.isInitialized) {
                callStateManager.stopMonitoring()
            }
            super.onDestroy()
        }
    }

    @Composable
    fun WhatsAppScreen(
        messages: List<WhatsAppMessage>,
        accessGranted: Boolean,
        listenerConnected: Boolean,
        batteryExempt: Boolean,
        onFixListener: () -> Unit,
        onDisableBatteryOptimization: () -> Unit,
        onTestSpeech: () -> Unit,
        onAskToReadMessage: () -> Unit,
        onRequestMicrophonePermission: () -> Unit,
        onStartSpeechRecognition: () -> Unit,
        recognizedText: String,
        recognitionError: String,
        modifier: Modifier = Modifier


    ) {

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {

            Text(
                text = "WhatsApp Voice Assistant",
                style = MaterialTheme.typography.headlineSmall
            )

            Spacer(modifier = Modifier.height(12.dp))

            val statusText = when {
                !accessGranted -> "Notification access: OFF - tap Fix"
                !listenerConnected -> "Notification listener: not connected - reconnecting..."
                else -> "Notification listener: connected"
            }

            Text(
                text = statusText,
                style = MaterialTheme.typography.titleSmall,
                color = if (accessGranted && listenerConnected)
                    MaterialTheme.colorScheme.primary
                else
                    MaterialTheme.colorScheme.error
            )

            if (!(accessGranted && listenerConnected)) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onFixListener,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Fix notification listener")
                }
            }

            if (!batteryExempt) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Battery optimization may stop the listener in the background.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Button(
                    onClick = onDisableBatteryOptimization,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Disable battery optimization")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onTestSpeech,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Test Speech")
            }

            Spacer(modifier = Modifier.height(8.dp))

// NEW TEST BUTTON
            Button(
                onClick = onAskToReadMessage,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Test Read Message Question")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = onRequestMicrophonePermission,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Enable Microphone")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = onStartSpeechRecognition,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Test Speech Recognition")
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Recognized Speech:",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = recognizedText,
                style = MaterialTheme.typography.bodyLarge
            )

            if (recognitionError.isNotEmpty()) {
                Text(
                    text = recognitionError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Detected messages and activities: ${messages.size}",
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (messages.isEmpty()) {

                Text(
                    text = "No WhatsApp messages detected yet.",
                    style = MaterialTheme.typography.bodyLarge
                )

            } else {

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                    items(
                        items = messages,
                        key = { it.id }
                    ) { message ->

                        MessageCard(message = message)
                    }
                }
            }
        }
    }

    @Composable
    fun MessageCard(message: WhatsAppMessage) {

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                modifier = Modifier.padding(16.dp)
            ) {

                Text(
                    text = message.conversation,
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Sender: ${message.sender}",
                    style = MaterialTheme.typography.bodyMedium
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Category: ${message.type.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = formatTimestamp(message.timestamp),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }

    fun formatTimestamp(timestamp: Long): String {

        val formatter = SimpleDateFormat(
            "dd MMM yyyy, hh:mm a",
            Locale.getDefault()
        )

        return formatter.format(Date(timestamp))
    }
