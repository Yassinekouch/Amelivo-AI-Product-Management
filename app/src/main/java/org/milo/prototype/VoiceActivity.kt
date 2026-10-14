package org.milo.prototype

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.*
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.*
import org.milo.prototype.Ui.action
import org.milo.prototype.Ui.copy
import java.util.Locale

class VoiceActivity:Activity(),RecognitionListener {
    companion object { var current:VoiceActivity?=null; private set }
    private val handler=Handler(Looper.getMainLooper())
    private var recognizer:SpeechRecognizer?=null
    private var speaker:TextToSpeech?=null
    private var ready=false
    private var listening=false
    private var localOnly=true
    private var returned=false
    private var test=false
    private lateinit var status:TextView
    private lateinit var transcript:EditText
    private lateinit var listenButton:Button
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState); current=this; test=intent.getBooleanExtra("test",false)
        val body=Ui.page(this,if(test) "Try speaking with Amelivo" else "Ask Amelivo by voice")
        body.copy("Tap to start. Speak one question. Amelivo stops listening after one turn. Review the words before sending.")
        status=Ui.text(this,"Microphone off",21f,true); body.addView(status)
        listenButton=Ui.button(this,"Start speaking",true) { if(listening) stopListening() else chooseMode() }; body.addView(listenButton)
        body.action("Cancel listening") { cancelListening(); status.text="Microphone off. You can type instead." }
        transcript=EditText(this).apply { hint="Your question will appear here. You can also type."; minLines=3; textSize=21f; isSaveEnabled=false; filters=arrayOf(android.text.InputFilter.LengthFilter(500)); inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        body.addView(transcript)
        if(!test) body.action("Review this question",true) { val q=transcript.text.toString().trim(); if(q.isNotEmpty()) returnQuestion(q) }
        body.action("Hear a voice sample") { if(ready) { status.text="Playing Amelivo’s voice…"; speaker?.speak("Hello. I’m Amelivo. Tell me what you would like to do. You are always in control.",TextToSpeech.QUEUE_FLUSH,null,"sample") } else status.text="No offline English voice is ready. Check Android text-to-speech settings and media volume." }
        body.copy("Amelivo saves no audio or transcript. On-device recognition stays on this phone. If you choose Android’s online speech service, that provider may process your audio. The AI receives only the reviewed text when you send it.",16f)
        body.action(if(test) "Done" else "Cancel question") { returnQuestion(null) }
        if(AmelivoService.instance?.active==true) body.action("Stop assistance") { AmelivoService.instance?.stopSession(); finish() }
        speaker=TextToSpeech(this) { code ->
            if(code==TextToSpeech.SUCCESS) {
                val voice=speaker?.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language=="en" }
                ready=voice!=null; if(voice!=null) { speaker?.voice=voice; speaker?.setSpeechRate(0.85f) }
            }
        }
        speaker?.setOnUtteranceProgressListener(object:UtteranceProgressListener() {
            override fun onStart(id:String?) {}
            override fun onDone(id:String?) { runOnUiThread { if(!isFinishing) status.text="Voice sample finished. If you heard nothing, check media volume." } }
            @Deprecated("TTS callback") override fun onError(id:String?) { runOnUiThread { status.text="Voice could not play. Text guidance remains available." } }
        })
    }
    private fun chooseMode() {
        if(Build.VERSION.SDK_INT>=31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) { localOnly=true; permission() }
        else AlertDialog.Builder(this).setTitle("Use Android voice input?")
            .setMessage("Offline speech recognition is not available on this phone. Its Android speech provider may send your audio online. Amelivo does not keep the audio. You can type instead.")
            .setPositiveButton("Use Android voice input") { _,_ -> localOnly=false; permission() }.setNegativeButton("Type instead",null).show()
    }
    private fun permission() {
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) startListening()
        else AlertDialog.Builder(this).setTitle("Allow the microphone for your question?")
            .setMessage("Amelivo listens only when you tap Start speaking. Cancel listening or leaving this screen turns the microphone off.")
            .setPositiveButton("Choose microphone access") { _,_ -> requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),20) }
            .setNegativeButton("Not now") { _,_ -> status.text="Microphone remains off. You can type your question." }.show()
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==20 && grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED) startListening()
        else status.text="Microphone access was not granted. You can type instead."
    }
    private fun startListening() {
        speaker?.stop(); cancelListening()
        try {
            if(!localOnly && !SpeechRecognizer.isRecognitionAvailable(this)) { status.text="No speech service is installed. You can type instead."; return }
            recognizer=if(localOnly && Build.VERSION.SDK_INT>=31) SpeechRecognizer.createOnDeviceSpeechRecognizer(this) else SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(this)
            listening=true; status.text="Listening… Speak your question."; listenButton.text="Finish speaking"
            recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault().toLanguageTag()).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false))
            handler.postDelayed({ if(listening) stopListening() },20000)
        } catch(_:Exception) { cancelListening(); status.text="Voice input could not start. You can type instead." }
    }
    private fun stopListening() { recognizer?.stopListening(); listening=false; listenButton.text="Start speaking"; status.text="Finishing your question…"; handler.postDelayed({ cancelListening(); if(status.text=="Finishing your question…") status.text="No words received. Try again or type." },8000) }
    private fun cancelListening() { handler.removeCallbacksAndMessages(null); recognizer?.cancel(); recognizer?.destroy(); recognizer=null; listening=false; if(::listenButton.isInitialized) listenButton.text="Start speaking" }
    override fun onReadyForSpeech(params:Bundle?) { status.text="Listening… Speak your question." }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB:Float) {}
    override fun onBufferReceived(buffer:ByteArray?) {}
    override fun onEndOfSpeech() { listening=false; listenButton.text="Start speaking"; status.text="Recognizing your question…" }
    override fun onError(error:Int) { cancelListening(); status.text=when(error) { SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is off. You can type instead."; SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn’t catch a question. Try again or type."; else -> "Voice input is unavailable right now. Try again or type." } }
    override fun onResults(results:Bundle?) { val text=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(); cancelListening(); if(text!=null) { transcript.setText(text.take(500)); status.text="Microphone off. Check these words before sending." } else status.text="No words received. You can type instead." }
    override fun onPartialResults(partialResults:Bundle?) {}
    override fun onEvent(eventType:Int,params:Bundle?) {}
    private fun returnQuestion(question:String?) { if(returned) return; returned=true; cancelListening(); if(!test) AmelivoService.instance?.voiceReturned(question); finish() }
    fun endSession() { returned=true; cancelListening(); finish() }
    override fun onPause() { super.onPause(); cancelListening() }
    override fun onDestroy() { cancelListening(); speaker?.stop(); speaker?.shutdown(); if(!returned && !test) AmelivoService.instance?.voiceReturned(null); current=null; super.onDestroy() }
}
