
package com.example.whatsappvoiceassistant

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class MessageType {
    NORMAL_MESSAGE,
    GROUP_ACTIVITY,
    STICKER,
    MEDIA,
    OTHER
}

data class WhatsAppMessage(
    val id: String,
    val conversation: String,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val type: MessageType = MessageType.NORMAL_MESSAGE,
    val messageCount: Int = 1
)

object WhatsAppMessageStore {

    private val _messages =
        MutableStateFlow<List<WhatsAppMessage>>(emptyList())

    val messages: StateFlow<List<WhatsAppMessage>> =
        _messages.asStateFlow()

    // Queue of completed voice batches
    private val _incomingMessages =
        MutableStateFlow<List<WhatsAppMessage>>(emptyList())

    val incomingMessages: StateFlow<List<WhatsAppMessage>> =
        _incomingMessages.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())

    private const val BATCH_WINDOW_MS = 5000L

    private val batchLock = Any()

    // Collect messages from the same conversation.
    private val pendingBatches =
        mutableMapOf<String, MutableList<WhatsAppMessage>>()

    private val batchCallbacks =
        mutableMapOf<String, Runnable>()

    fun addMessageToBatch(message: WhatsAppMessage) {

        // One batch for the entire conversation, regardless of sender.
        val batchKey = message.conversation

        synchronized(batchLock) {

            val batch = pendingBatches.getOrPut(batchKey) {
                mutableListOf()
            }

            batch.add(message)

            // Restart the waiting period whenever a new message arrives.
            batchCallbacks[batchKey]?.let {
                handler.removeCallbacks(it)
            }

            val callback = Runnable {
                flushBatch(batchKey)
            }

            batchCallbacks[batchKey] = callback

            handler.postDelayed(callback, BATCH_WINDOW_MS)
        }
    }

    // Move a completed conversation batch into the voice queue.
    private fun flushBatch(batchKey: String) {

        val completedMessages = synchronized(batchLock) {

            batchCallbacks.remove(batchKey)

            pendingBatches.remove(batchKey)?.toList()

        } ?: return

        if (completedMessages.isEmpty()) return

        val firstMessage = completedMessages.first()
        val lastMessage = completedMessages.last()

        // Include sender names when messages come from different participants.
        val combinedText = completedMessages.joinToString("\n") { message ->

            if (message.sender.equals(
                    firstMessage.conversation,
                    ignoreCase = true
                )
            ) {
                message.text
            } else {
                "${message.sender}: ${message.text}"
            }
        }

        val combinedMessage = WhatsAppMessage(
            id = "batch_${firstMessage.id}_${lastMessage.id}",
            conversation = firstMessage.conversation,
            sender = firstMessage.conversation,
            text = combinedText,
            timestamp = firstMessage.timestamp,
            type = MessageType.NORMAL_MESSAGE,
            messageCount = completedMessages.size
        )

        enqueueIncomingMessage(combinedMessage)
    }

    // Add one completed batch to the voice queue.
    fun enqueueIncomingMessage(message: WhatsAppMessage) {

        _incomingMessages.update { currentQueue ->

            if (currentQueue.any { it.id == message.id }) {
                currentQueue
            } else {
                (currentQueue + message).sortedBy {
                    it.timestamp
                }
            }
        }
    }

    // Discard pending voice announcements when WhatsApp is opened.
    fun clearPendingVoiceMessages() {

        synchronized(batchLock) {
            batchCallbacks.values.forEach { callback ->
                handler.removeCallbacks(callback)
            }

            batchCallbacks.clear()
            pendingBatches.clear()
        }

        _incomingMessages.value = emptyList()
    }

    // Remove the batch after its voice interaction finishes.
    fun completeCurrentIncomingMessage(messageId: String) {

        _incomingMessages.update { currentQueue ->
            currentQueue.filterNot { it.id == messageId }
        }
    }

    // Keep individual messages in the message history.
    fun addMessage(message: WhatsAppMessage) {

        _messages.update { currentMessages ->

            if (currentMessages.any { it.id == message.id }) {
                currentMessages
            } else {
                (listOf(message) + currentMessages).take(100)
            }
        }
    }
}
