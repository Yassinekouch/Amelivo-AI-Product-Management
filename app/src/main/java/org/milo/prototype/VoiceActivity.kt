package org.milo.prototype

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.*
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.*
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
    private lateinit var listenButton:TextView
    private lateinit var micBadge:TextView
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState); current=this; test=intent.getBooleanExtra("test",false)
        val body=Ui.page(this,if(test) "Try speaking with Amelivo" else "Ask Amelivo by voice")
        body.copy("Tap to start. Speak one question. Amelivo stops listening after one turn. Review the words before sending.",18f)
        // Microphone card: a big round mic, the live status and the main action.
        val mic=Ui.card(this,22).apply { gravity=android.view.Gravity.CENTER_HORIZONTAL }
        micBadge=Ui.badge(this,"🎙️",Ui.pale,96)
        mic.addView(micBadge,LinearLayout.LayoutParams(Ui.dp(this,96),Ui.dp(this,96)).apply { topMargin=Ui.dp(this@VoiceActivity,8) })
        status=Ui.text(this,"Microphone off",21f,true).apply { gravity=android.view.Gravity.CENTER; setPadding(0,Ui.dp(context,12),0,Ui.dp(context,4)) }; mic.addView(status)
        listenButton=Ui.button(this,"Start speaking",true) { if(listening) stopListening() else chooseMode() }.apply { minHeight=Ui.dp(context,66) }; mic.addView(listenButton)
        mic.addView(Ui.textButton(this,"Cancel listening") { cancelListening(); status.text="Microphone off. You can type instead." })
        body.addView(mic)
        val words=Ui.card(this)
        words.addView(Ui.eyebrow(this,"Your question"))
        transcript=Ui.input(this,"Your question will appear here. You can also type.").apply { textSize=21f*Ui.scale(context); isSaveEnabled=false; filters=arrayOf(android.text.InputFilter.LengthFilter(500)) }
        words.addView(transcript)
        if(!test) words.addView(Ui.button(this,"Review this question",true) { val q=transcript.text.toString().trim(); if(q.isNotEmpty()) returnQuestion(q) })
        body.addView(words)
        body.addView(Ui.row(this,"Hear a voice sample","Check the volume and speed",glyph="🔊") { if(ready) { status.text="Playing Amelivo’s voice…"; speaker?.speak("Hello. I’m Amelivo. Tell me what you would like to do. You are always in control.",TextToSpeech.QUEUE_FLUSH,null,"sample") } else status.text="No offline English voice is ready. Check Android text-to-speech settings and media volume." }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin=Ui.dp(context,14) })
        body.copy("Amelivo saves no audio or transcript. On-device recognition stays on this phone. If you choose Android’s online speech service, that provider may process your audio. The AI receives only the reviewed text when you send it.",15f)
        body.addView(Ui.styled(this,if(test) "Done" else "Cancel question",Ui.Style.SECONDARY) { returnQuestion(null) })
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
        else Ui.sheet(this,"Use Android voice input?","Offline speech recognition is not available on this phone. Its Android speech provider may send your audio online. Amelivo does not keep the audio. You can type instead.")
            .action("Use Android voice input",Ui.Style.PRIMARY) { localOnly=false; permission() }.footer("Type instead" to {}).show()
    }
    private fun permission() {
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) startListening()
        else Ui.sheet(this,"Allow the microphone for your question?","Amelivo listens only when you tap Start speaking. Cancel listening or leaving this screen turns the microphone off.")
            .action("Choose microphone access",Ui.Style.PRIMARY) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),20) }
            .footer("Not now" to { status.text="Microphone remains off. You can type your question." }).show()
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
            listening=true; status.text="Listening… Speak your question."; listenButton.text="Finish speaking"; micBadge.background=Ui.circle(Ui.peach)
            recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault().toLanguageTag()).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false))
            handler.postDelayed({ if(listening) stopListening() },20000)
        } catch(_:Exception) { cancelListening(); status.text="Voice input could not start. You can type instead." }
    }
    private fun stopListening() { recognizer?.stopListening(); listening=false; listenButton.text="Start speaking"; status.text="Finishing your question…"; handler.postDelayed({ cancelListening(); if(status.text=="Finishing your question…") status.text="No words received. Try again or type." },8000) }
    private fun cancelListening() { handler.removeCallbacksAndMessages(null); recognizer?.cancel(); recognizer?.destroy(); recognizer=null; listening=false; if(::listenButton.isInitialized) { listenButton.text="Start speaking"; micBadge.background=Ui.circle(Ui.pale) } }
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
