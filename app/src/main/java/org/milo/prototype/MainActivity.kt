package org.milo.prototype

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Toast
import org.milo.prototype.Ui.action
import org.milo.prototype.Ui.copy

class MainActivity : Activity() {
    private var waiting=false
    private var pending:String?=null
    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); waiting=savedInstanceState?.getBoolean("waiting") ?: false; pending=savedInstanceState?.getString("pending"); render() }
    override fun onSaveInstanceState(outState:Bundle) { super.onSaveInstanceState(outState); outState.putBoolean("waiting",waiting); outState.putString("pending",pending) }
    override fun onResume() { super.onResume(); window.decorView.postDelayed({ if(!isFinishing) render() },400) }
    private fun render() {
        val running=AmelivoService.instance?.active==true
        val body=Ui.page(this,"Hello, I’m Amelivo.","A FRIENDLY HAND, WHEN YOU NEED ONE")
        val hello=Ui.column(this).apply { background=Ui.bg(Ui.peach,Ui.dp(context,28).toFloat()); gravity=android.view.Gravity.CENTER_HORIZONTAL }
        hello.addView(CompanionView(this),LinearLayout.LayoutParams(Ui.dp(this,116),Ui.dp(this,116)))
        hello.addView(Ui.text(this,if(running) "I’m here with you." else "Let’s make things easier.",24f,true).apply { gravity=android.view.Gravity.CENTER })
        hello.addView(Ui.text(this,"One clear step at a time. You stay in control.",19f).apply { gravity=android.view.Gravity.CENTER })
        body.addView(hello)
        when {
            running -> body.copy("Ready when you are. Open an app or choose a task below.",18f)
            AmelivoService.instance!=null -> {
                body.copy("Android access is ready. Screen reading stays off until you start.",18f)
                body.action("Start assistance",true) { if(getSharedPreferences("preferences",0).getBoolean("sharing_explained",false)) startAgreedSession() else sessionConsent() }
                body.action("Not now") { AmelivoService.instance?.stopSession(); render() }
            }
            else -> {
                if(waiting) body.copy("Screen sharing is still off. You can start when you are ready.",18f)
                body.action("Start Amelivo",true) { pending=null; explainPermission() }
            }
        }
        body.copy("What would you like help with?",23f,true)
        if(running) body.action("Tell me your goal",true) { AmelivoService.instance?.askTask() }
        body.action("Book a train ticket") { beginTask("train") }
        body.action("Book a flight") { beginTask("flight") }
        body.action("Use my phone") { beginTask("phone") }
        body.action("Settings & voice") { preferences() }
        body.copy("Your choices. Your pace.",20f,true)
        body.copy("Amelivo explains; you make every tap. Screen sharing needs your permission, and you can stop at any time.",16f)
    }
    private fun explainPermission() {
        AlertDialog.Builder(this).setTitle("Let Amelivo help with your screen?")
            .setMessage("Android will open Accessibility settings. Choose Amelivo and turn on Amelivo shortcut. Choose the on-screen Accessibility button if Android asks. On some phones, also enable Use Amelivo. Android grants broad access. Amelivo reads only when you start help and never presses buttons for you.\n\nTap the pinned Amelivo button from any app to start or reopen help. You do not need to return here each time.")
            .setPositiveButton("Open Android settings") { _,_ -> waiting=true; startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
            .setNegativeButton("Not now",null).show()
    }
    private fun sessionConsent() {
        AlertDialog.Builder(this).setTitle("Share for this session?")
            .setMessage("Amelivo stays with you as you move between apps and websites during this session. It can read their visible words and buttons. Password and editable-field values are left out.\n\nFor AI help, review the question and shared labels before sending to "+AiConfig.destination(this)+". No screenshots or recordings are saved. Stop assistance ends sharing in every app.")
            .setPositiveButton("Agree and start") { _,_ ->
                getSharedPreferences("preferences",0).edit().putBoolean("sharing_explained",true).apply()
                startAgreedSession()
            }.setNegativeButton("Not now") { _,_ -> AmelivoService.instance?.stopSession(); render() }.show()
    }
    private fun startAgreedSession() {
                val service=AmelivoService.instance
                if(service==null || !service.startSession()) { Toast.makeText(this,"Screen sharing could not start. Please try again.",Toast.LENGTH_LONG).show(); render() }
                else if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
                    AlertDialog.Builder(this).setTitle("Keep Stop within reach")
                        .setMessage("Would you like a notification with a Stop assistance button? You can also stop beside Amelivo.")
                        .setPositiveButton("Allow notification") { _,_ -> requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),4) }
                        .setNegativeButton("Skip") { _,_ -> afterStart() }.show()
                } else afterStart()
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==4) { AmelivoService.instance?.notification(); afterStart() }
    }
    private fun afterStart() { if(pending!=null) openTask(pending!!) else render() }
    private fun beginTask(task:String) {
        pending=task
        if(AmelivoService.instance?.active==true) openTask(task)
        else AlertDialog.Builder(this).setTitle("Would you like a helping hand?")
            .setMessage("Amelivo can explain the screens while you use the app. You can also open it on your own.")
            .setPositiveButton("Help me") { _,_ -> if(AmelivoService.instance!=null) { if(getSharedPreferences("preferences",0).getBoolean("sharing_explained",false)) startAgreedSession() else sessionConsent() } else explainPermission() }
            .setNegativeButton("Open on my own") { _,_ -> openTask(task) }.show()
    }
    private fun openTask(task:String) {
        pending=null
        AmelivoService.instance?.setGoal(when(task) { "train" -> "Help me book a train ticket."; "flight" -> "Help me book a flight."; else -> "Help me use my phone." })
        try {
            if(task=="phone") startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            else startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(if(task=="train") "https://www.sbb.ch/en" else "https://www.swiss.com/ch/en/homepage")))
        } catch(_:Exception) { Toast.makeText(this,"Install a browser to open this service.",Toast.LENGTH_LONG).show() }
    }
    private fun preferences() {
        val body=Ui.column(this)
        body.copy("Make Amelivo comfortable for you.",22f,true)
        listOf("Standard text" to 1f,"Larger text" to 1.2f,"Largest text" to 1.4f).forEach { (label,scale) ->
            body.action(label) { getSharedPreferences("preferences",0).edit().putFloat("font",scale).apply(); render(); AmelivoService.instance?.refreshOverlay() }
        }
        val animated=getSharedPreferences("preferences",0).getBoolean("animation",true)
        body.action(if(animated) "Use a still companion" else "Use gentle animation") { getSharedPreferences("preferences",0).edit().putBoolean("animation",!animated).apply(); render(); AmelivoService.instance?.refreshOverlay() }
        body.copy("Repeat, mute and speaking speed are in Amelivo’s More menu.",17f)
        body.action("Voice settings") { try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch(_:Exception) { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) } }
        body.action("AI connection") { startActivity(Intent(this,AiSettingsActivity::class.java)) }
        body.action("Privacy & screen sharing") { privacy() }
        AlertDialog.Builder(this).setTitle("Make yourself comfortable").setView(android.widget.ScrollView(this).apply { addView(body) }).setPositiveButton("Done",null).show()
    }
    private fun privacy() {
        AlertDialog.Builder(this).setTitle("You choose what to share")
            .setMessage("When you agree to a session, Amelivo follows you across apps and websites until you stop. Password and editable values are left out. More → Keep this app private excludes an app for the rest of the session. Banking, messaging and health apps stay private.\n\nQuestions and visible labels go to "+AiConfig.destination(this)+" after review. No screenshots, questions or audio are saved. AI can make mistakes. Check dates, prices and instructions yourself. Amelivo never presses buttons or makes a payment.")
            .setPositiveButton("Understood",null).show()
    }
}
