
package com.example.whatsappvoiceassistant

object WhatsAppMessageClassifier {

    fun classify(messageText: String): MessageType {

        val text = messageText.trim()
        val normalizedText = text.lowercase()

        if (text.isEmpty()) {
            return MessageType.OTHER
        }

        // Sticker notifications
        if (
            normalizedText.contains("sent a sticker") ||
            normalizedText.contains("sticker")
        ) {
            return MessageType.STICKER
        }

        // Media notifications
        if (
            normalizedText.contains("sent a photo") ||
            normalizedText.contains("sent an image") ||
            normalizedText.contains("sent a video") ||
            normalizedText.contains("sent a pdf") ||
            normalizedText.contains("sent a document") ||
            normalizedText.contains("sent an audio") ||
            normalizedText == "photo" ||
            normalizedText == "video" ||
            normalizedText == "image" ||
            normalizedText == "document" ||
            normalizedText == "audio" ||
            normalizedText == "gif"
        ) {
            return MessageType.MEDIA
        }

        // Common group activity notifications
        if (
            normalizedText.contains("added you") ||
            normalizedText.contains("removed you") ||
            normalizedText.contains("added ") ||
            normalizedText.contains("removed ") ||
            normalizedText.contains("left") ||
            normalizedText.contains("changed the group") ||
            normalizedText.contains("changed this group's") ||
            normalizedText.contains("created group")
        ) {
            return MessageType.GROUP_ACTIVITY
        }

        return MessageType.NORMAL_MESSAGE
    }
}
