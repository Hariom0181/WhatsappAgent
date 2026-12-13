
package com.example.whatsappvoiceassistant

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

object WhatsAppReplySender {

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
