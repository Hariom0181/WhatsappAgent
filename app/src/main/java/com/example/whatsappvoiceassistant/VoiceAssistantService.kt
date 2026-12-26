
package com.example.whatsappvoiceassistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import java.util.Locale

class VoiceAssistantService : Service() {

    private enum class VoicePrompt {
        READ_MESSAGE,
        REPLY_MESSAGE,
        DICTATE_REPLY,
        CONFIRM_REPLY
    }

    private lateinit var speechManager: SpeechManager
    private lateinit var speechRecognitionManager: SpeechRecognitionManager
    private lateinit var callStateManager: CallStateManager

    private lateinit var whatsappForegroundDetector: WhatsAppForegroundDetector

    private var isWhatsAppCurrentlyForeground = false

    private var whatsappForegroundMonitorJob: Job? = null


    private var pendingVoiceMessage: WhatsAppMessage? = null

    private var currentPrompt = VoicePrompt.READ_MESSAGE

    private var pendingReply: String = ""

    private var wasListeningBeforeCall = false
    private var wasListeningBeforeWhatsApp = false

    private var isVoiceInteractionActive = false

    private var isPhoneCallActive = false

    private val serviceScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var queueObserverJob: Job? = null
    private var listenerWatchdogJob: Job? = null
    private var enabledObserverJob: Job? = null
    private var lastObservedMessageId: String? = null

    companion object {
        private const val CHANNEL_ID = "voice_assistant_channel"
        private const val NOTIFICATION_ID = 1001
    }

    override fun onCreate() {
        super.onCreate()

        speechManager = SpeechManager(this)

        whatsappForegroundDetector = WhatsAppForegroundDetector(this)


        callStateManager = CallStateManager(this) { isCallActive ->

            isPhoneCallActive = isCallActive

            if (isCallActive) {

                Log.d(
                    "VoiceAssistantService",
                    "Phone call detected. Pausing assistant."
                )

                speechManager.pause()

                if (wasListeningBeforeCall) {
                    speechRecognitionManager.cancelForCall()
                }

            } else {

                Log.d(
                    "VoiceAssistantService",
                    "Phone call ended. Resuming assistant."
                )

                speechRecognitionManager.resumeAfterCall()
                speechManager.resume()

                if (wasListeningBeforeCall && !isWhatsAppCurrentlyForeground) {
                    wasListeningBeforeCall = false

                    serviceScope.launch {
                        repeatCurrentPrompt()
                    }
                }
            }
        }


        speechRecognitionManager = SpeechRecognitionManager(
            context = this,
            onResult = { result ->
                wasListeningBeforeCall = false
                handleRecognizedSpeech(result)
            },
            onError = { error ->
                Log.e(
                    "VoiceAssistantService",
                    "Speech recognition error: $error"
                )
            }
        )
        callStateManager.startMonitoring()
        Log.d("VoiceAssistantService", "Service created")
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        createNotificationChannel()

        val notification = NotificationCompat.Builder(
            this,
            CHANNEL_ID
        )
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("WhatsApp Voice Assistant")
            .setContentText("Voice assistant is active")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()

        try {
            startForeground(
                NOTIFICATION_ID,
                notification
            )
        } catch (e: Exception) {
            // Android 12+/14+ can refuse a foreground-service start made
            // from the background (e.g. a sticky restart).
            Log.e("VoiceAssistantService", "startForeground refused", e)
            stopSelf()
            return START_NOT_STICKY
        }

        // Master switch is OFF: we had to call startForeground above, now quit.
        if (!AssistantSettings.isEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startEnabledObserver()
        startQueueObserver()
        startWhatsAppForegroundMonitor()
        startListenerWatchdog()

        Log.d("VoiceAssistantService", "Foreground service started")

        // Ask Android to restart this service if it gets killed.
        return START_STICKY
    }

    private fun startVoiceInteraction(message: WhatsAppMessage) {

        if (
            isVoiceInteractionActive ||
            isPhoneCallActive ||
            isWhatsAppCurrentlyForeground
        ) return

        isVoiceInteractionActive = true
        currentPrompt = VoicePrompt.READ_MESSAGE
        pendingVoiceMessage = message

        val count = message.messageCount

        val announcement = if (count == 1) {
            "Hey! You've received a WhatsApp message from ${message.sender}."
        } else {
            "Hey! You've received $count messages from ${message.sender}."
        }

        speechManager.speak(announcement) {

            serviceScope.launch {

                if (isPhoneCallActive) return@launch

                speechManager.speak(
                    "Would you like me to read them?"
                ) {

                    serviceScope.launch {

                        if (!isPhoneCallActive) {
                            startSpeechRecognition()
                        }
                    }
                }
            }
        }
    }

    private fun startSpeechRecognition() {

        if (isPhoneCallActive || isWhatsAppCurrentlyForeground) return

        val permissionGranted =
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

        if (!permissionGranted) {
            Log.e(
                "VoiceAssistantService",
                "Microphone permission is not granted."
            )
            return
        }

        wasListeningBeforeCall = true
        speechRecognitionManager.startListening()
    }


    private fun repeatCurrentPrompt() {

        if (isPhoneCallActive) return

        val prompt = when (currentPrompt) {

            VoicePrompt.READ_MESSAGE ->
                "Would you like me to read them?"

            VoicePrompt.REPLY_MESSAGE ->
                "Would you like to reply?"

            VoicePrompt.DICTATE_REPLY ->
                "What would you like to reply?"

            VoicePrompt.CONFIRM_REPLY ->
                "You said: $pendingReply. Is this correct?"
        }

        speechManager.speak(prompt) {

            serviceScope.launch {
                startSpeechRecognition()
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
        wasListeningBeforeCall = false
        isVoiceInteractionActive = false
    }

    private fun speakAndFinish(text: String) {

        speechManager.speak(text) {
            serviceScope.launch {
                finishVoiceInteraction()
            }
        }
    }

    private fun handleRecognizedSpeech(result: String) {

        val answer = result.trim().lowercase(Locale.ROOT)

        if (currentPrompt == VoicePrompt.READ_MESSAGE) {

            when {
                answer == "yes" || answer.startsWith("yes ") -> {

                    val message = pendingVoiceMessage

                    if (message != null) {

                        speechManager.speak(
                            "Okay, I will read your ${
                                if (message.messageCount == 1) "message" else "messages"
                            }."
                        ) {

                            serviceScope.launch {

                                speechManager.speak(message.text) {

                                    serviceScope.launch {

                                        currentPrompt = VoicePrompt.REPLY_MESSAGE

                                        speechManager.speak(
                                            "Would you like to reply?"
                                        ) {
                                            serviceScope.launch {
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
                        serviceScope.launch {
                            startSpeechRecognition()
                        }
                    }
                }
            }

            return
        }

        if (currentPrompt == VoicePrompt.REPLY_MESSAGE) {

            when {
                answer == "yes" || answer.startsWith("yes ") -> {

                    currentPrompt = VoicePrompt.DICTATE_REPLY

                    speechManager.speak(
                        "What would you like to reply?"
                    ) {
                        serviceScope.launch {
                            startSpeechRecognition()
                        }
                    }
                }

                answer == "no" || answer.startsWith("no ") -> {
                    speakAndFinish("No problem.")
                }

                else -> {
                    speechManager.speak(
                        "Sorry, I didn't understand. Please say yes or no."
                    ) {
                        serviceScope.launch {
                            startSpeechRecognition()
                        }
                    }
                }
            }

            return
        }

        if (currentPrompt == VoicePrompt.DICTATE_REPLY) {

            pendingReply = result.trim()

            if (pendingReply.isNotBlank()) {

                currentPrompt = VoicePrompt.CONFIRM_REPLY

                speechManager.speak(
                    "You said: $pendingReply. Is this correct?"
                ) {
                    serviceScope.launch {
                        startSpeechRecognition()
                    }
                }

            } else {

                speechManager.speak(
                    "I didn't catch that. Please say your reply again."
                ) {
                    serviceScope.launch {
                        startSpeechRecognition()
                    }
                }
            }

            return
        }

        if (currentPrompt == VoicePrompt.CONFIRM_REPLY) {

            when {
                answer == "yes" || answer.startsWith("yes ") -> {

                    val message = pendingVoiceMessage

                    if (message == null) {
                        speakAndFinish(
                            "Sorry, I cannot find the original message."
                        )
                        return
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
                            this@VoiceAssistantService,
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
                        serviceScope.launch {
                            startSpeechRecognition()
                        }
                    }
                }

                else -> {

                    speechManager.speak(
                        "Please say yes or no."
                    ) {
                        serviceScope.launch {
                            startSpeechRecognition()
                        }
                    }
                }
            }

            return
        }

        Log.d(
            "VoiceAssistantService",
            "Speech received for prompt: $currentPrompt"
        )

    }



    private fun startQueueObserver() {

        if (queueObserverJob?.isActive == true) return

        queueObserverJob = serviceScope.launch {

            WhatsAppMessageStore.incomingMessages.collect { queue ->

                val message = queue.firstOrNull()
                    ?: return@collect

                if (message.id != lastObservedMessageId) {

                    lastObservedMessageId = message.id

                    Log.d(
                        "VoiceAssistantService",
                        "Queued batch detected | " +
                                "Sender: ${message.sender} | " +
                                "Count: ${message.messageCount} | " +
                                "Conversation: ${message.conversation}"
                    )
                }

                if (!isPhoneCallActive && !isWhatsAppCurrentlyForeground) {
                    startVoiceInteraction(message)
                }
            }
        }

        Log.d(
            "VoiceAssistantService",
            "Message queue observer started"
        )
    }


    // Keeps the notification listener bound without the user having to
    // toggle the permission in Settings.
    // Stop the whole service as soon as the master switch is turned off.
    private fun startEnabledObserver() {
        if (enabledObserverJob?.isActive == true) return

        enabledObserverJob = serviceScope.launch {
            AssistantSettings.enabled.collect { isOn ->
                if (!isOn) {
                    WhatsAppMessageStore.clearPendingVoiceMessages()
                    stopSelf()
                }
            }
        }
    }

    private fun startListenerWatchdog() {
        if (listenerWatchdogJob?.isActive == true) return

        listenerWatchdogJob = serviceScope.launch {
            while (true) {
                WhatsAppNotificationListener.ensureConnected(
                    this@VoiceAssistantService
                )
                delay(30_000L)
            }
        }
    }

    private fun startWhatsAppForegroundMonitor() {
        if (whatsappForegroundMonitorJob?.isActive == true) return

        whatsappForegroundMonitorJob = serviceScope.launch {
            while (true) {
                val isForeground =
                    whatsappForegroundDetector.isWhatsAppForeground()

                if (isForeground != isWhatsAppCurrentlyForeground) {
                    isWhatsAppCurrentlyForeground = isForeground

                    if (isForeground) {
                        Log.d(
                            "VoiceAssistantService",
                            "WhatsApp opened. Discarding assistant interaction."
                        )

                        WhatsAppMessageStore.clearPendingVoiceMessages()

                        speechManager.stopAndClear()
                        speechRecognitionManager.cancelForCall()

                        pendingVoiceMessage = null
                        pendingReply = ""
                        currentPrompt = VoicePrompt.READ_MESSAGE
                        wasListeningBeforeCall = false
                        wasListeningBeforeWhatsApp = false
                        isVoiceInteractionActive = false

                        Log.d(
                            "VoiceAssistantService",
                            "Active interaction and pending announcements discarded."
                        )
                    } else {
                        Log.d(
                            "VoiceAssistantService",
                            "WhatsApp closed. Assistant is ready."
                        )

                        speechRecognitionManager.resumeAfterCall()
                    }
                }

                // Discard messages received while WhatsApp is already open.
                if (isForeground) {
                    WhatsAppMessageStore.clearPendingVoiceMessages()
                }

                kotlinx.coroutines.delay(1000L)
            }
        }
    }



    private fun createNotificationChannel() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel = NotificationChannel(
                CHANNEL_ID,
                "Voice Assistant",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {

        queueObserverJob?.cancel()
        listenerWatchdogJob?.cancel()
        enabledObserverJob?.cancel()
        serviceScope.cancel()
        if (::callStateManager.isInitialized) {
            callStateManager.stopMonitoring()
        }
        if (::speechRecognitionManager.isInitialized) {
            speechRecognitionManager.destroy()
        }

        if (::speechManager.isInitialized) {
            speechManager.shutdown()
        }

        Log.d("VoiceAssistantService", "Service destroyed")

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}
