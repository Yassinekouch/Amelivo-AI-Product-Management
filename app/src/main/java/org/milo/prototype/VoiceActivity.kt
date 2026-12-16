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

class VoiceActivity:Activity() {
    companion object { var current:VoiceActivity?=null; private set }
    private lateinit var voice:VoiceInput
    private var returned=false
    private var test=false
    private lateinit var status:TextView
    private lateinit var transcript:EditText
    private lateinit var listenButton:TextView
    private lateinit var micBadge:android.view.View
    private lateinit var words:LinearLayout
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState); current=this; test=intent.getBooleanExtra("test",false)
        voice=VoiceInput(this,{ message ->
            window.decorView.findViewWithTag<TextView>("conversation-title")?.text=if(voice.listening) "I’m listening…" else "I’m here for you."
            window.decorView.findViewWithTag<TextView>("conversation-subtitle")?.text=if(voice.listening) "Take your time." else "What would you like to do?"
            status.text=message; status.visibility=android.view.View.VISIBLE
            listenButton.text=if(voice.listening) "Finish speaking" else "Tap to speak"
            micBadge.background=Ui.circle(if(voice.listening) Ui.peach else Ui.yellow)
        },{ text -> reviewWords(text) })
        renderListening()
    }
    private fun renderListening() {
        Ui.initialize(this)
        val page=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.cream) }
        page.setOnApplyWindowInsetsListener { view,insets -> view.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom); insets }
        val header=LinearLayout(this).apply { gravity=android.view.Gravity.CENTER_VERTICAL; setPadding(Ui.dp(context,24),Ui.dp(context,8),Ui.dp(context,24),Ui.dp(context,12)) }
        header.addView(Ui.textButton(this,"‹ Back") { returnQuestion(null) }.apply { gravity=android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START; textSize=19f*Ui.scale(context) },LinearLayout.LayoutParams(0,-2,1f))
        header.addView(CompanionView(this),LinearLayout.LayoutParams(Ui.dp(this,42),Ui.dp(this,47)))
        page.addView(header)
        val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=android.view.Gravity.CENTER_HORIZONTAL; setPadding(Ui.dp(context,24),Ui.dp(context,24),Ui.dp(context,24),Ui.dp(context,24)) }
        body.addView(Ui.conversationHero(this,"I’m here for you.","What would you like to do?"))
        val entry=Ui.voiceEntry(this,"Tap to speak","Just tell me what you need.") { voice.toggle() }
        micBadge=entry.getChildAt(0)
        listenButton=(entry.getChildAt(1) as LinearLayout).getChildAt(0) as TextView
        body.addView(entry)
        status=Ui.mutedText(this,"Microphone off",17f).apply { visibility=android.view.View.GONE; gravity=android.view.Gravity.CENTER; accessibilityLiveRegion=android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE }
        body.addView(status)
        words=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; visibility=android.view.View.GONE }
        transcript=Ui.input(this,"Your words appear here.").apply { textSize=21f*Ui.scale(context); isSaveEnabled=false; filters=arrayOf(android.text.InputFilter.LengthFilter(500)) }
        words.addView(transcript)
        if(!test) words.addView(Ui.button(this,"Continue",true) { val q=transcript.text.toString().trim(); if(q.isNotEmpty()) returnQuestion(q) })
        body.addView(words,LinearLayout.LayoutParams(-1,-2))
        val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false; addView(body) }
        page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        page.addView(Ui.styled(this,if(test) "Done" else "Type instead",Ui.Style.SECONDARY) {
            if(test) returnQuestion(null) else typeInstead()
        }.apply { background=Ui.pressable(context,Ui.surface,14); setTextColor(Ui.green); textSize=19f*Ui.scale(context); minHeight=Ui.dp(context,58) },LinearLayout.LayoutParams(-1,-2).apply { marginStart=Ui.dp(this@VoiceActivity,24); marginEnd=Ui.dp(this@VoiceActivity,24); bottomMargin=Ui.dp(this@VoiceActivity,20) })
        setContentView(page)
    }
    private fun reviewWords(text:String) {
        val page=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.cream) }
        page.setOnApplyWindowInsetsListener { v,i -> v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom); i }
        page.addView(LinearLayout(this).apply {
            gravity=android.view.Gravity.CENTER_VERTICAL; setPadding(Ui.dp(context,24),Ui.dp(context,8),Ui.dp(context,24),Ui.dp(context,14))
            addView(Ui.textButton(context,"‹ Back") { typeInstead() }.apply { gravity=android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START },LinearLayout.LayoutParams(0,-2,1f))
            addView(CompanionView(context),LinearLayout.LayoutParams(Ui.dp(context,42),Ui.dp(context,47)))
        })
        val body=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(Ui.dp(context,24),Ui.dp(context,10),Ui.dp(context,24),Ui.dp(context,20))
            addView(Ui.conversationHero(context,"Did I get that right?","Check your words below."))
        }
        transcript=Ui.input(this,"Your request",2).apply { setText(text); textSize=22f*Ui.scale(context); isSaveEnabled=false; background=Ui.outlined(context,android.graphics.Color.rgb(241,246,247),19,android.graphics.Color.rgb(187,204,214)); minimumHeight=Ui.dp(context,130); isFocusable=false }
        body.addView(Ui.mutedText(this,"I heard you say",16f))
        body.addView(transcript)
        body.addView(LinearLayout(this).apply {
            gravity=android.view.Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,69)
            background=Ui.pressable(context,android.graphics.Color.TRANSPARENT,18)
            setPadding(Ui.dp(context,12),Ui.dp(context,12),Ui.dp(context,12),Ui.dp(context,12))
            addView(FrameLayout(context).apply {
                background=Ui.circle(android.graphics.Color.rgb(255,235,181))
                addView(Ui.artwork(context,R.drawable.figma_dec12_mic,22),FrameLayout.LayoutParams(Ui.dp(context,22),Ui.dp(context,22),android.view.Gravity.CENTER))
            },LinearLayout.LayoutParams(Ui.dp(context,45),Ui.dp(context,45)).apply { marginEnd=Ui.dp(context,15) })
            addView(Ui.text(context,"Speak again",21f,true))
            isClickable=true; isFocusable=true; setOnClickListener { renderListening(); voice.toggle() }
            layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,17) }
        })
        body.addView(Ui.textButton(this,"Edit by typing") { transcript.isFocusableInTouchMode=true; transcript.isFocusable=true; transcript.requestFocus(); transcript.setSelection(transcript.length()) }.apply {
            val keyboard=getDrawable(R.drawable.figma_2b3c8)!!; keyboard.setBounds(0,0,Ui.dp(context,24),Ui.dp(context,24)); setCompoundDrawablesRelative(keyboard,null,null,null)
            compoundDrawablePadding=Ui.dp(context,15); gravity=android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
        })
        page.addView(ScrollView(this).apply { addView(body); isVerticalScrollBarEnabled=false },LinearLayout.LayoutParams(-1,0,1f))
        page.addView(LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(Ui.dp(context,24),0,Ui.dp(context,24),Ui.dp(context,18))
            addView(Ui.button(context,"Continue",true) { val q=transcript.text.toString().trim(); if(q.isNotEmpty()) returnQuestion(q) })
            addView(LinearLayout(context).apply {
                addView(Ui.textButton(context,"Cancel") { returnQuestion(null) },LinearLayout.LayoutParams(0,-2,1f))
                addView(Ui.textButton(context,"Stop") { AmelivoService.instance?.stopWithFeedback(); endSession() }.apply { setTextColor(Ui.stopInk) },LinearLayout.LayoutParams(0,-2,1f))
            })
        })
        setContentView(page)
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==20) voice.permissionResult(grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED)
    }
    private fun cancelListening() { if(::voice.isInitialized) voice.cancel() }
    private fun typeInstead() { if(returned) return; returned=true; cancelListening(); AmelivoService.instance?.voiceUseTyping(); finish() }
    private fun returnQuestion(question:String?) { if(returned) return; returned=true; cancelListening(); if(!test) AmelivoService.instance?.voiceReturned(question); finish() }
    fun endSession() { returned=true; cancelListening(); finish() }
    override fun onPause() { super.onPause(); cancelListening() }
    override fun onDestroy() { cancelListening(); if(!returned && !test) AmelivoService.instance?.voiceReturned(null); current=null; super.onDestroy() }
}
