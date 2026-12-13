
package com.example.whatsappvoiceassistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class SpeechManager(context: Context) {

    private var isReady = false
    private var isShutdown = false
    private var isPaused = false

    private lateinit var textToSpeech: TextToSpeech

    private val mainHandler = Handler(Looper.getMainLooper())

    private data class PendingSpeech(
        val text: String,
        val onDone: (() -> Unit)?
    )

    private val pendingMessages = ArrayDeque<PendingSpeech>()

    private val completionCallbacks =
        ConcurrentHashMap<String, () -> Unit>()

    private var currentSpeech: PendingSpeech? = null
    private var currentUtteranceId: String? = null

    init {
        textToSpeech = TextToSpeech(
            context.applicationContext
        ) { status ->

            if (status == TextToSpeech.SUCCESS && !isShutdown) {

                val result = textToSpeech.setLanguage(
                    Locale.getDefault()
                )

                isReady =
                    result != TextToSpeech.LANG_MISSING_DATA &&
                            result != TextToSpeech.LANG_NOT_SUPPORTED &&
                            result >= TextToSpeech.LANG_AVAILABLE

                Log.d("SpeechManager", "TTS initialization: $isReady")

                textToSpeech.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {

                        override fun onStart(utteranceId: String?) {}

                        override fun onDone(utteranceId: String?) {
                            utteranceId?.let { id ->
                                mainHandler.post {
                                    if (
                                        !isShutdown &&
                                        !isPaused &&
                                        currentUtteranceId == id
                                    ) {
                                        val callback =
                                            completionCallbacks.remove(id)

                                        currentSpeech = null
                                        currentUtteranceId = null

                                        callback?.invoke()
                                        playNext()
                                    }
                                }
                            }
                        }

                        override fun onError(utteranceId: String?) {
                            utteranceId?.let { id ->
                                mainHandler.post {
                                    if (currentUtteranceId == id) {
                                        completionCallbacks.remove(id)
                                        currentSpeech = null
                                        currentUtteranceId = null
                                        playNext()
                                    }
                                }
                            }
                        }
                    }
                )

                if (isReady && !isPaused) {
                    playNext()
                } else if (!isReady) {
                    pendingMessages.clear()
                }

            } else {
                Log.e("SpeechManager", "TTS initialization failed")
                pendingMessages.clear()
            }
        }
    }

    fun speak(
        text: String,
        onDone: (() -> Unit)? = null
    ) {
        if (isShutdown || text.isBlank()) return

        mainHandler.post {
            if (isShutdown) return@post

            pendingMessages.addLast(
                PendingSpeech(text, onDone)
            )

            playNext()
        }
    }

    private fun playNext() {

        if (
            !isReady ||
            isShutdown ||
            isPaused ||
            currentSpeech != null ||
            pendingMessages.isEmpty()
        ) return

        val speech = pendingMessages.removeFirst()
        val utteranceId = "assistant_${System.nanoTime()}"

        currentSpeech = speech
        currentUtteranceId = utteranceId

        if (speech.onDone != null) {
            completionCallbacks[utteranceId] = speech.onDone
        }

        val result = textToSpeech.speak(
            speech.text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            utteranceId
        )

        if (result == TextToSpeech.ERROR) {
            completionCallbacks.remove(utteranceId)
            currentSpeech = null
            currentUtteranceId = null
            playNext()
        }
    }

    fun pause() {
        if (isShutdown || isPaused) return

        isPaused = true

        currentSpeech?.let { speech ->
            pendingMessages.addFirst(speech)
        }

        currentUtteranceId?.let { id ->
            completionCallbacks.remove(id)
        }

        currentSpeech = null
        currentUtteranceId = null

        if (::textToSpeech.isInitialized) {
            textToSpeech.stop()
        }

        Log.d("SpeechManager", "Speech paused")
    }

    fun resume() {
        if (isShutdown || !isPaused) return

        isPaused = false

        Log.d("SpeechManager", "Speech resumed")

        playNext()
    }

    fun stopAndClear() {
        mainHandler.post {
            if (isShutdown) return@post

            pendingMessages.clear()
            completionCallbacks.clear()

            currentSpeech = null
            currentUtteranceId = null
            isPaused = false

            if (::textToSpeech.isInitialized) {
                textToSpeech.stop()
            }

            Log.d("SpeechManager", "Speech stopped and queue cleared.")
        }
    }

    fun shutdown() {
        isShutdown = true
        pendingMessages.clear()
        completionCallbacks.clear()
        currentSpeech = null
        currentUtteranceId = null

        if (::textToSpeech.isInitialized) {
            textToSpeech.stop()
            textToSpeech.shutdown()
            isReady = false
        }
    }
}
