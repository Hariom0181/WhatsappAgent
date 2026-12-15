
package com.example.whatsappvoiceassistant

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

object WhatsAppReplySender {

    // Replies sent by the assistant. WhatsApp echoes them back in the
    // notification as the user's own message; we must not read them out.
    private const val SENT_TTL_MS = 10 * 60 * 1000L

    private data class SentReply(
        val conversation: String,
        val text: String,
        val time: Long
    )

    private val recentlySent = mutableListOf<SentReply>()

    @Synchronized
    private fun recordSent(conversation: String, text: String) {
        val now = System.currentTimeMillis()
        recentlySent.removeAll { now - it.time > SENT_TTL_MS }
        recentlySent.add(SentReply(conversation, text.trim(), now))
    }

    @Synchronized
    fun wasSentByAssistant(conversation: String, text: String): Boolean {
        val now = System.currentTimeMillis()
        recentlySent.removeAll { now - it.time > SENT_TTL_MS }
        return recentlySent.any {
            it.conversation == conversation && it.text == text.trim()
        }
    }

    fun sendReply(
        context: Context,
        replyAction: WhatsAppReplyActionStore.ReplyAction,
        replyText: String
    ): Boolean {

        if (replyText.isBlank()) {
            return false
        }

        val remoteInput = replyAction.action.remoteInputs
            ?.firstOrNull { it.allowFreeFormInput }
            ?: replyAction.action.remoteInputs?.firstOrNull()
            ?: return false

        val intent = Intent()

        val results = Bundle().apply {
            putCharSequence(
                remoteInput.resultKey,
                replyText
            )
        }

        RemoteInput.addResultsToIntent(
            arrayOf(remoteInput),
            intent,
            results
        )

        return try {

            replyAction.action.actionIntent.send(
                context,
                0,
                intent
            )

            recordSent(replyAction.conversation, replyText)

            Log.d(
                "WhatsAppReply",
                "Reply action invoked successfully."
            )

            true

        } catch (e: PendingIntent.CanceledException) {

            Log.e(
                "WhatsAppReply",
                "Reply action is no longer available.",
                e
            )

            false
        }
    }
}
