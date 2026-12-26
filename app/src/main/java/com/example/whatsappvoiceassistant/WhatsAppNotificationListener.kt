package com.example.whatsappvoiceassistant

import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import java.security.MessageDigest

class WhatsAppNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "WhatsAppListener"

        // WhatsApp and WhatsApp Business.
        private val WHATSAPP_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b"
        )

        private const val MAX_FINGERPRINTS = 500

        // Names WhatsApp uses for the account owner.
        private val SELF_LABELS = setOf(
            "you", "you:", "tú", "tu", "você", "vous", "du", "ты",
            "आप", "तुम्ही", "आपण", "तुम", "أنت"
        )

        // Notification key -> last real (non-"You") conversation title.
        private val conversationByKey =
            java.util.concurrent.ConcurrentHashMap<String, String>()

        // "You: ..." (and common translations) at the start of the text.
        private val SELF_PREFIX = Regex(
            """^\s*(you|tú|você|vous|du|ты|आप|तुम्ही|आपण|तुम|أنت)\s*:\s*""",
            RegexOption.IGNORE_CASE
        )
        private const val PREF_ORDERED_IDS = "message_ids_ordered"

        /**
         * True only while Android has really bound this listener.
         * Having the permission enabled in Settings does NOT mean the
         * listener is bound (OEM battery managers can kill the process
         * without rebinding it), so we track the connection ourselves.
         */
        @Volatile
        var isConnected: Boolean = false
            private set

        private val mainHandler = Handler(Looper.getMainLooper())

        /** True if the user has granted Notification Access to this app. */
        fun isAccessGranted(context: Context): Boolean {
            return NotificationManagerCompat
                .getEnabledListenerPackages(context)
                .contains(context.packageName)
        }

        /**
         * Make sure the listener is bound. Safe to call often.
         * 1. Ask Android to rebind.
         * 2. If it is still not connected after a short wait, do the same
         *    thing as manually toggling the permission: disable and
         *    re-enable the listener component, then rebind again.
         */
        fun ensureConnected(context: Context) {
            val appContext = context.applicationContext

            if (!AssistantSettings.isEnabled(appContext)) return
            if (!isAccessGranted(appContext) || isConnected) return

            val component = ComponentName(
                appContext,
                WhatsAppNotificationListener::class.java
            )

            Log.w(TAG, "Access granted but listener not connected. Rebinding.")

            try {
                NotificationListenerService.requestRebind(component)
            } catch (e: Exception) {
                Log.e(TAG, "requestRebind failed", e)
            }

            mainHandler.postDelayed({
                if (!isConnected && isAccessGranted(appContext)) {
                    toggleComponent(appContext, component)
                }
            }, 2000L)
        }

        private fun toggleComponent(
            context: Context,
            component: ComponentName
        ) {
            Log.w(TAG, "Still not connected. Toggling listener component.")

            val pm = context.packageManager

            try {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                NotificationListenerService.requestRebind(component)
            } catch (e: Exception) {
                Log.e(TAG, "Component toggle failed", e)
            }
        }
    }

    private val preferences by lazy {
        getSharedPreferences("processed_messages", MODE_PRIVATE)
    }

    private val isDebuggable by lazy {
        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    // Message text must never reach release logs.
    private fun debug(message: String) {
        if (isDebuggable) Log.d(TAG, message)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        Log.d(TAG, "NOTIFICATION LISTENER CONNECTED")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        Log.e(TAG, "NOTIFICATION LISTENER DISCONNECTED")

        try {
            NotificationListenerService.requestRebind(
                ComponentName(this, WhatsAppNotificationListener::class.java)
            )
        } catch (e: Exception) {
            Log.e(TAG, "requestRebind failed", e)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "WhatsApp notification listener initialized")
    }

    override fun onDestroy() {
        isConnected = false
        Log.e(TAG, "NOTIFICATION LISTENER DESTROYED")
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        super.onNotificationPosted(sbn)

        if (sbn.packageName !in WHATSAPP_PACKAGES) {
            return
        }

        // Master switch is OFF: ignore everything.
        if (!AssistantSettings.isEnabled(this)) {
            return
        }

        val notification = sbn.notification
        val extras = notification.extras

        // Extract the original conversation title.
        val rawConversation =
            extras.getCharSequence("android.conversationTitle")?.toString()
                ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                ?: "Unknown conversation"

        // Remove WhatsApp's changing unread-message count.
        val cleanedTitle = rawConversation
            .replace(
                Regex(
                    """\s*\(\d+\s+messages?\)\s*$""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .trim()
        // The account owner as Android knows it (name is localized, e.g. "You").
        val selfUser: Person? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                extras.getParcelable("android.messagingUser")
            } else {
                null
            }

        // After you reply, WhatsApp changes the notification title from
        // "Dad" to "You". Keep the conversation name stable by remembering
        // the last real title for this notification.
        val titleIsSelf =
            cleanedTitle.trim().lowercase() in SELF_LABELS ||
                    selfUser?.name?.toString()
                        ?.equals(cleanedTitle, ignoreCase = true) == true

        val conversation: String =
            if (!titleIsSelf) {
                conversationByKey[sbn.key] = cleanedTitle
                cleanedTitle
            } else {
                conversationByKey[sbn.key] ?: cleanedTitle
            }

        debug("Raw conversation: $rawConversation | Stable: $conversation")

        // Capture WhatsApp's direct reply action. Detect it by its
        // RemoteInput (language independent), not by the "Reply" title.
        notification.actions
            ?.firstOrNull { action ->
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        action.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY) ||
                        !action.remoteInputs.isNullOrEmpty()
            }
            ?.let { replyAction ->
                WhatsAppReplyActionStore.save(
                    notificationKey = sbn.key,
                    conversation = conversation,
                    action = replyAction
                )
                Log.d("WhatsAppReply", "Reply action stored successfully.")
            }

        val messages = extras.getParcelableArray("android.messages")

        if (messages.isNullOrEmpty()) {
            debug("No individual message records found.")
            return
        }

        // Ordered list (oldest -> newest) so eviction removes the oldest.
        val processed = LinkedHashSet<String>(
            preferences
                .getString(PREF_ORDERED_IDS, "")
                .orEmpty()
                .split('\n')
                .filter { it.isNotEmpty() }
        )

        var newMessageCount = 0

        messages.forEach { parcelable ->

            val messageBundle = parcelable as? Bundle
                ?: return@forEach

            val sender = messageBundle.get("sender")?.toString()
            val messageText = messageBundle.getCharSequence("text")?.toString()
            val timestamp = messageBundle.get("time")?.toString()

            if (sender == null || messageText == null || timestamp == null) {
                return@forEach
            }

            val timestampLong = timestamp.toLongOrNull()

            if (timestampLong == null) {
                Log.w(TAG, "Invalid message timestamp: $timestamp")
                return@forEach
            }

            // Read sender Person metadata (minSdk is 26, so always available).
            val senderPerson: Person? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    messageBundle.getParcelable("sender_person")
                } else {
                    null
                }

            debug(
                "WhatsAppDirection | sender=$sender | person=${senderPerson?.name} | " +
                        "self=${selfUser?.name} | textStartsWith=${messageText.take(12)}"
            )

            // WhatsApp sometimes puts the label inside the text itself,
            // e.g. sender "Dad" with text "You: hello".
            val strippedText = SELF_PREFIX.replace(messageText, "")
            val hasSelfPrefix = strippedText.length != messageText.length

            // Skip outgoing messages (anything written by the user).
            if (
                hasSelfPrefix ||
                isOutgoing(sender, senderPerson, selfUser) ||
                WhatsAppReplySender.wasSentByAssistant(conversation, messageText) ||
                WhatsAppReplySender.wasSentByAssistant(conversation, strippedText)
            ) {
                debug("Outgoing message skipped.")
                return@forEach
            }

            // The conversation title can change (e.g. to "You" after a
            // reply), so it must not be part of the fingerprint.
            val originalKey =
                "$timestampLong|$sender|$messageText"

            val fingerprint = MessageDigest
                .getInstance("SHA-256")
                .digest(originalKey.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

            if (processed.add(fingerprint)) {

                newMessageCount++

                val messageType =
                    WhatsAppMessageClassifier.classify(messageText)

                val newMessage = WhatsAppMessage(
                    id = fingerprint,
                    conversation = conversation,
                    sender = sender,
                    text = messageText,
                    timestamp = timestampLong,
                    type = messageType
                )

                WhatsAppMessageStore.addMessage(newMessage)

                // Add every new normal message to the voice batch.
                if (messageType == MessageType.NORMAL_MESSAGE) {
                    WhatsAppMessageStore.addMessageToBatch(newMessage)
                }

                debug(
                    "NEW MESSAGE/EVENT | Conversation: $conversation | " +
                            "Sender: $sender | Type: $messageType | Time: $timestampLong"
                )

            } else {
                debug("Duplicate skipped | Conversation: $conversation | Time: $timestampLong")
            }
        }

        // Keep only the newest MAX_FINGERPRINTS (remove the oldest first).
        val iterator = processed.iterator()
        while (processed.size > MAX_FINGERPRINTS && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
        }

        preferences.edit()
            .putString(PREF_ORDERED_IDS, processed.joinToString("\n"))
            .apply()

        debug("New messages/events found: $newMessageCount")
    }

    private fun isOutgoing(
        sender: String,
        senderPerson: Person?,
        selfUser: Person?
    ): Boolean {
        if (sender.isBlank()) return true

        val names = listOfNotNull(
            sender,
            senderPerson?.name?.toString()
        )

        if (names.any { it.trim().lowercase() in SELF_LABELS }) return true

        if (selfUser != null) {
            val selfName = selfUser.name?.toString()
            if (!selfName.isNullOrBlank() && names.any { it.equals(selfName, true) }) {
                return true
            }
            val selfKey = selfUser.key
            if (selfKey != null && senderPerson?.key == selfKey) return true
        }

        return false
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        super.onNotificationRemoved(sbn)

        // The PendingIntent in a dismissed notification can no longer be
        // used to reply, so drop it.
        if (sbn.packageName in WHATSAPP_PACKAGES) {
            WhatsAppReplyActionStore.clear(sbn.key)
            conversationByKey.remove(sbn.key)
        }
    }
}
