
package com.example.whatsappvoiceassistant

import android.app.Notification

object WhatsAppReplyActionStore {

    data class ReplyAction(
        val notificationKey: String,
        val conversation: String,
        val action: Notification.Action
    )

    // Store one reply action for each conversation.
    private val replyActions =
        mutableMapOf<String, ReplyAction>()

    @Synchronized
    fun save(
        notificationKey: String,
        conversation: String,
        action: Notification.Action
    ) {
        replyActions[conversation] = ReplyAction(
            notificationKey = notificationKey,
            conversation = conversation,
            action = action
        )
    }

    @Synchronized
    fun getForConversation(
        conversation: String
    ): ReplyAction? {
        return replyActions[conversation]
    }

    @Synchronized
    fun clear(notificationKey: String) {
        val conversationsToRemove = replyActions
            .filterValues {
                it.notificationKey == notificationKey
            }
            .keys
            .toList()

        conversationsToRemove.forEach { conversation ->
            replyActions.remove(conversation)
        }
    }
}
