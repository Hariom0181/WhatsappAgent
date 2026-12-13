
package com.example.whatsappvoiceassistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

class SpeechRecognitionManager(
    private val context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit
) {

    private var speechRecognizer: SpeechRecognizer? = null

    private var isPausedForCall = false

    fun startListening() {

        if (isPausedForCall) return

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition is not available on this device.")
            return
        }

        if (speechRecognizer == null) {
            speechRecognizer =
                SpeechRecognizer.createSpeechRecognizer(context)

            speechRecognizer?.setRecognitionListener(
                object : RecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {
                        Log.d("SpeechRecognition", "Ready for speech")
                    }

                    override fun onBeginningOfSpeech() {
                        Log.d("SpeechRecognition", "Speech detected")
                    }

                    override fun onRmsChanged(rmsdB: Float) {}

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        Log.d("SpeechRecognition", "Speech ended")
                    }

                    override fun onError(error: Int) {
                        if (isPausedForCall) {
                            Log.d(
                                "SpeechRecognition",
                                "Recognition error ignored during phone call."
                            )
                            return
                        }

                        val message = "Speech recognition error: $error"
                        Log.e("SpeechRecognition", message)
                        onError(message)
                    }

                    override fun onResults(results: Bundle?) {
                        if (isPausedForCall) return

                        val matches = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )

                        val recognizedText = matches?.firstOrNull()

                        if (!recognizedText.isNullOrBlank()) {
                            onResult(recognizedText)
                        } else {
                            onError("No speech was recognized.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                }
            )
        }

        val intent = Intent(
            RecognizerIntent.ACTION_RECOGNIZE_SPEECH
        ).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                java.util.Locale.getDefault().toLanguageTag()
            )
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        speechRecognizer?.startListening(intent)
    }

    fun cancelForCall() {
        isPausedForCall = true
        speechRecognizer?.cancel()

        Log.d(
            "SpeechRecognition",
            "Recognition cancelled for phone call."
        )
    }

    fun resumeAfterCall() {
        isPausedForCall = false

        Log.d(
            "SpeechRecognition",
            "Recognition ready after phone call."
        )
    }

    fun stopListening() {
        speechRecognizer?.stopListening()

        Log.d(
            "SpeechRecognition",
            "Recognition stopped."
        )
    }

    fun destroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
}
