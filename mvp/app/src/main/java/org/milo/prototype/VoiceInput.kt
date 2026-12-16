package org.milo.prototype

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** One user-started recording. Results are drafts; this never sends a task to AI. */
internal class VoiceInput(private val activity:Activity,private val status:(String)->Unit,private val result:(String)->Unit):RecognitionListener {
    private val handler=Handler(Looper.getMainLooper())
    private var recognizer:SpeechRecognizer?=null
    private var local=true
    private var offlineUnavailable=false
    private var awaitingResult=false
    private var generation=0
    var listening=false; private set
    fun toggle() { if(listening) finish() else if(!awaitingResult) choose() }
    private fun choose() {
        if(Build.VERSION.SDK_INT>=31 && !offlineUnavailable && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)) {
            local=true; permission()
        } else offerOnline()
    }
    private fun offerOnline() {
        status("Offline voice isn’t ready. You can type below.")
        Ui.sheet(activity,"Use online voice input?","Android’s online speech service will receive your audio. You can check the words before sending your task.")
            .action("Use online voice",Ui.Style.PRIMARY) { local=false; permission() }
            .footer("Type instead" to { status("You can type your request below.") }).show()
    }
    private fun permission() {
        if(activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) start()
        else activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),20)
    }
    fun permissionResult(granted:Boolean) { if(granted) start() else status("Microphone access is off. You can type below.") }
    private fun intent()=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault().toLanguageTag())
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false)
    private fun start() {
        cancel()
        try {
            if(!local && !SpeechRecognizer.isRecognitionAvailable(activity)) { status("Voice input isn’t installed. You can type below."); return }
            recognizer=if(local && Build.VERSION.SDK_INT>=31) SpeechRecognizer.createOnDeviceSpeechRecognizer(activity) else SpeechRecognizer.createSpeechRecognizer(activity)
            val version=generation
            recognizer?.setRecognitionListener(object:RecognitionListener by this {
                override fun onReadyForSpeech(params:Bundle?) { if(version==generation) this@VoiceInput.onReadyForSpeech(params) }
                override fun onEndOfSpeech() { if(version==generation) this@VoiceInput.onEndOfSpeech() }
                override fun onError(error:Int) { if(version==generation) this@VoiceInput.onError(error) }
                override fun onResults(results:Bundle?) { if(version==generation) this@VoiceInput.onResults(results) }
            })
            listening=true; status("Listening… Tap again to finish.")
            recognizer?.startListening(intent())
            handler.postDelayed({ if(listening) finish() },20000)
        } catch(_:Exception) { cancel(); status("The microphone couldn’t start. You can type below.") }
    }
    private fun finish() {
        if(awaitingResult || recognizer==null) return
        listening=false; awaitingResult=true; status("Turning your voice into words…")
        recognizer?.stopListening()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ if(awaitingResult) { cancel(); status("No words came through. Try again or type below.") } },8000)
    }
    fun cancel() {
        generation++; listening=false; awaitingResult=false; handler.removeCallbacksAndMessages(null)
        val old=recognizer; recognizer=null
        old?.cancel(); old?.destroy()
    }
    override fun onError(error:Int) {
        if(recognizer==null) return
        if(BuildConfig.DEBUG) android.util.Log.d("AmelivoVoice","Recognition error=$error, onDevice=$local")
        val languageMissing=local && error in setOf(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED)
        cancel()
        if(languageMissing) { offlineUnavailable=true; offerOnline(); return }
        status(when(error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access is off. You can type below."
            SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn’t catch that. Try again or type below."
            SpeechRecognizer.ERROR_NETWORK,SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice couldn’t connect. Try again or type below."
            SpeechRecognizer.ERROR_AUDIO -> "The microphone couldn’t record. You can type below."
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "This voice language isn’t ready. You can type below."
            else -> "Voice isn’t ready right now. You can type below."
        })
    }
    override fun onReadyForSpeech(params:Bundle?) { if(listening && recognizer!=null) status("Listening… Tap again to finish.") }
    override fun onEndOfSpeech() { finish() }
    override fun onResults(results:Bundle?) {
        if(recognizer==null) return
        val text=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
        cancel()
        if(text.isNullOrBlank()) status("I didn’t catch that. Try again or type below.")
        else { result(text.take(500)); status("Check your words, then tap Continue.") }
    }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB:Float) {}
    override fun onBufferReceived(buffer:ByteArray?) {}
    override fun onPartialResults(partialResults:Bundle?) {}
    override fun onEvent(eventType:Int,params:Bundle?) {}
}
