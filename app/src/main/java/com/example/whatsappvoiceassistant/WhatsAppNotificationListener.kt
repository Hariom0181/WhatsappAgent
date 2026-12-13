
package com.example.whatsappvoiceassistant

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.security.MessageDigest

class WhatsAppNotificationListener : NotificationListenerService() {

    private val preferences by lazy {
        getSharedPreferences("processed_messages", MODE_PRIVATE)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()

        Log.e(
            "WhatsAppListener",
            "NOTIFICATION LISTENER DISCONNECTED"
        )

        requestRebind(
            android.content.ComponentName(
                this,
                WhatsAppNotificationListener::class.java
            )
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()

        Log.d(
            "WhatsAppListener",
            "NOTIFICATION LISTENER CONNECTED"
        )
    }

    override fun onCreate() {
        super.onCreate()

        Log.d(
            "WhatsAppListener",
            "WhatsApp notification listener initialized"
        )
    }

    override fun onDestroy() {
        Log.e(
            "WhatsAppListener",
            "NOTIFICATION LISTENER DESTROYED"
        )

        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        super.onNotificationPosted(sbn)

        Log.d(
            "WhatsAppListener",
            "Notification received from: ${sbn.packageName}"
        )

        if (sbn.packageName != "com.whatsapp") {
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
        val conversation = rawConversation
            .replace(
                Regex(
                    """\s*\(\d+\s+messages?\)\s*$""",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .trim()

        Log.d(
            "WhatsAppListener",
            "Raw conversation: $rawConversation | Stable conversation: $conversation"
        )

        // Capture WhatsApp's direct reply action.
        val actions = notification.actions

        actions?.firstOrNull { action ->
            action.title?.toString()?.equals(
                "Reply",
                ignoreCase = true
            ) == true && !action.remoteInputs.isNullOrEmpty()
        }?.let { replyAction ->

            WhatsAppReplyActionStore.save(
                notificationKey = sbn.key,
                conversation = conversation,
                action = replyAction
            )

            Log.d(
                "WhatsAppReply",
                "Reply action stored successfully."
            )
        }

        val messages = extras.getParcelableArray("android.messages")

        if (messages.isNullOrEmpty()) {
            Log.d(
                "WhatsAppListener",
                "No individual message records found."
            )
            return
        }

        Log.d(
            "WhatsAppListener",
            "Conversation: $conversation | Messages in notification: ${messages.size}"
        )

        // Load previously processed message fingerprints.
        val processed = preferences
            .getStringSet("message_ids", emptySet())
            ?.toMutableSet()
            ?: mutableSetOf()

        var newMessageCount = 0

        messages.forEach { parcelable ->

            val messageBundle = parcelable as? Bundle
                ?: return@forEach

            // Extract message information.
            val sender = messageBundle.get("sender")?.toString()

            val messageText =
                messageBundle.getCharSequence("text")?.toString()

            val timestamp =
                messageBundle.get("time")?.toString()

            if (
                sender == null ||
                messageText == null ||
                timestamp == null
            ) {
                return@forEach
            }

            val timestampLong = timestamp.toLongOrNull()

            if (timestampLong == null) {
                Log.w(
                    "WhatsAppListener",
                    "Invalid message timestamp: $timestamp"
                )
                return@forEach
            }

            // Read sender Person metadata on Android 9 and above.
            val senderPerson: Person? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    messageBundle.getParcelable("sender_person")
                } else {
                    null
                }

            Log.d(
                "WhatsAppDirection",
                "Sender: $sender | Person: ${senderPerson?.name}"
            )

            // Skip outgoing messages.
            if (
                sender.equals("You", ignoreCase = true) ||
                senderPerson?.name?.toString()?.equals(
                    "You",
                    ignoreCase = true
                ) == true
            ) {
                Log.d(
                    "WhatsAppListener",
                    "Outgoing message skipped."
                )
                return@forEach
            }

            // Fingerprint uses stable conversation identity.
            // It does not include WhatsApp's changing unread count.
            val originalKey =
                "$conversation|$timestampLong|$sender|$messageText"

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

                    Log.d(
                        "WhatsAppListener",
                        "Message added to sender batch: $conversation"
                    )
                }

                Log.d(
                    "WhatsAppListener",
                    "NEW MESSAGE/EVENT | Conversation: $conversation | " +
                            "Sender: $sender | Text: $messageText | " +
                            "Type: $messageType | Time: $timestampLong"
                )

            } else {

                Log.d(
                    "WhatsAppListener",
                    "Duplicate skipped | Conversation: $conversation | " +
                            "Sender: $sender | Time: $timestampLong"
                )
            }
        }

        // Keep only the latest 500 fingerprints.
        while (processed.size > 500) {
            processed.remove(processed.first())
        }

        // Save processed fingerprints.
        preferences.edit()
            .putStringSet("message_ids", processed)
            .apply()

        Log.d(
            "WhatsAppListener",
            "New messages/events found: $newMessageCount"
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        super.onNotificationRemoved(sbn)
    }
}
