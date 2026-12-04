package org.milo.prototype

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : Activity() {
    private var waiting=false
    private var pending:String?=null
    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); waiting=savedInstanceState?.getBoolean("waiting") ?: false; pending=savedInstanceState?.getString("pending"); render() }
    override fun onSaveInstanceState(outState:Bundle) { super.onSaveInstanceState(outState); outState.putBoolean("waiting",waiting); outState.putString("pending",pending) }
    override fun onResume() { super.onResume(); window.decorView.postDelayed({ if(!isFinishing) render() },400) }
    private fun render() {
        val running=AmelivoService.instance?.active==true
        val page=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.cream) }
        page.setOnApplyWindowInsetsListener { view,insets -> view.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom); insets }
        // Header: wordmark and a clearly labelled settings pill.
        val header=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL; setPadding(Ui.dp(context,22),Ui.dp(context,10),Ui.dp(context,16),Ui.dp(context,4)) }
        header.addView(Ui.badge(this,"☀️",Ui.sunSoft,40),LinearLayout.LayoutParams(Ui.dp(this,40),Ui.dp(this,40)).apply { marginEnd=Ui.dp(this@MainActivity,10) })
        header.addView(Ui.text(this,"Amelivo",22f,true).apply { setPadding(0,0,0,0) },LinearLayout.LayoutParams(0,-2,1f))
        header.addView(Ui.styled(this,"Settings",Ui.Style.SECONDARY) { preferences() }.apply {
            textSize=16f*Ui.scale(context); minHeight=Ui.dp(context,48); setPadding(Ui.dp(context,18),Ui.dp(context,8),Ui.dp(context,18),Ui.dp(context,8))
        },LinearLayout.LayoutParams(-2,-2))
        page.addView(header)
        val scroll=ScrollView(this).apply { isFillViewport=true; isVerticalScrollBarEnabled=false }
        val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(Ui.dp(context,22),Ui.dp(context,8),Ui.dp(context,22),Ui.dp(context,28)) }
        body.addView(Ui.eyebrow(this,greeting()).apply { setPadding(Ui.dp(context,4),Ui.dp(context,10),0,0) })
        // Hero card with the companion sitting in a warm sun.
        val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER_HORIZONTAL; background=Ui.surface(context); elevation=Ui.dp(context,2).toFloat(); setPadding(Ui.dp(context,22),Ui.dp(context,28),Ui.dp(context,22),Ui.dp(context,22)) }
        val sun=FrameLayout(this).apply { background=Ui.circle(Ui.sunSoft) }
        sun.addView(CompanionView(this),FrameLayout.LayoutParams(Ui.dp(this,104),Ui.dp(this,104),Gravity.CENTER))
        card.addView(sun,LinearLayout.LayoutParams(Ui.dp(this,140),Ui.dp(this,140)))
        card.addView(Ui.text(this,"A little help,\none step at a time.",30f,true).apply { gravity=Gravity.CENTER; setPadding(0,Ui.dp(context,18),0,Ui.dp(context,4)) })
        card.addView(Ui.mutedText(this,"What would you like to do?",19f).apply { gravity=Gravity.CENTER })
        val start=Ui.button(this,if(running) "Tell me your goal" else "Start help",true) {
            when {
                running -> { pending=null; AmelivoService.instance?.askTask() }
                AmelivoService.instance!=null -> if(getSharedPreferences("preferences",0).getBoolean("sharing_explained",false)) startAgreedSession() else sessionConsent()
                else -> explainPermission()
            }
        }.apply { minHeight=Ui.dp(context,68); textSize=21f*Ui.scale(context) }
        card.addView(start,LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(this@MainActivity,18) })
        card.addView(Ui.textButton(this,"Try an example") { examples() },LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(this@MainActivity,6) })
        body.addView(card,LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(this@MainActivity,10) })
        // Reassurance line, shown as a status chip.
        val status=if(running) Ui.chip(this,"Help is on · You can stop anytime",Ui.successSoft,Ui.success,Ui.success) else Ui.chip(this,"You make every tap.",Ui.pale,Ui.green)
        body.addView(status,LinearLayout.LayoutParams(-2,-2).apply { gravity=Gravity.CENTER_HORIZONTAL; topMargin=Ui.dp(this@MainActivity,18) })
        if(running) body.addView(Ui.button(this,"Stop assistance") { AmelivoService.instance?.stopSession(); render() },LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(this@MainActivity,18) })
        scroll.addView(body); page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(page)
    }
    private fun greeting()=when(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    private fun examples() {
        val sheet=Ui.sheet(this,"What would you like help with?","Pick one to try. Amelivo explains each screen while you tap.")
        listOf(Triple("Book a train ticket","SBB website","train"),Triple("Book a flight","SWISS website","flight"),Triple("Use my phone","Brightness and display","phone")).forEach { (label,sub,task) ->
            sheet.content(Ui.row(this,label,sub) { sheet.dialog.dismiss(); beginTask(task) })
        }
        sheet.footer("Back" to {}).show()
    }
    private fun explainPermission() {
        val sheet=Ui.sheet(this,"Turn on screen help","Android asks you to switch this on once.")
        listOf("Choose Amelivo.","Enable Use Amelivo or its shortcut.","Return here.").forEachIndexed { i,step -> sheet.content(stepLine(i+1,step)) }
        sheet.content(Ui.mutedText(this,"Android grants screen access. Amelivo reads only while help is on. You make every tap.",16f).apply { setPadding(0,Ui.dp(context,12),0,0) })
        sheet.action("Open Android settings",Ui.Style.PRIMARY) { waiting=true; startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
            .footer("Not now" to { pending=null }).onCancel { pending=null }.show()
    }
    private fun stepLine(n:Int,value:String)=LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL; setPadding(0,Ui.dp(context,6),0,Ui.dp(context,6))
        addView(Ui.badge(context,n.toString(),Ui.pale,36).apply { setTextColor(Ui.green); typeface=Ui.heavy; textSize=17f },LinearLayout.LayoutParams(Ui.dp(context,36),Ui.dp(context,36)).apply { marginEnd=Ui.dp(context,14) })
        addView(Ui.text(context,value,19f),LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun point(glyph:String,value:String)=LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL; setPadding(0,Ui.dp(context,6),0,Ui.dp(context,6))
        addView(Ui.badge(context,glyph,Ui.pale,40),LinearLayout.LayoutParams(Ui.dp(context,40),Ui.dp(context,40)).apply { marginEnd=Ui.dp(context,14) })
        addView(Ui.text(context,value,18f),LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun sessionConsent() {
        Ui.sheet(this,"Ready to start?")
            .content(point("👀","Amelivo reads visible words and buttons across apps while help is on."))
            .content(point("🔒","Reviewed questions and screen text go to "+AiConfig.destination(this)+". Password and input values are left out."))
            .content(point("✋","You can stop anytime."))
            .action("Agree and start",Ui.Style.PRIMARY) {
                getSharedPreferences("preferences",0).edit().putBoolean("sharing_explained",true).apply()
                startAgreedSession()
            }.footer("Not now" to { AmelivoService.instance?.stopSession(); render() }).show()
    }
    private fun startAgreedSession() {
                val service=AmelivoService.instance
                if(service==null || !service.startSession()) { Toast.makeText(this,"Screen sharing could not start. Please try again.",Toast.LENGTH_LONG).show(); render() }
                else if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
                    Ui.sheet(this,"Keep Stop within reach","Would you like a notification with a Stop assistance button? You can also stop beside Amelivo.")
                        .action("Allow notification",Ui.Style.PRIMARY) { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),4) }
                        .footer("Skip" to { afterStart() }).onCancel { afterStart() }.show()
                } else afterStart()
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==4) { AmelivoService.instance?.notification(); afterStart() }
    }
    private fun afterStart() {
        if(pending!=null) openTask(pending!!)
        else { render(); AmelivoService.instance?.askTask() }
    }
    private fun beginTask(task:String) {
        pending=task
        if(AmelivoService.instance?.active==true) openTask(task)
        else Ui.sheet(this,"Would you like a helping hand?","Amelivo can explain the screens while you use the app. You can also open it on your own.")
            .action("Help me",Ui.Style.PRIMARY) { if(AmelivoService.instance!=null) { if(getSharedPreferences("preferences",0).getBoolean("sharing_explained",false)) startAgreedSession() else sessionConsent() } else explainPermission() }
            .action("Open on my own") { openTask(task) }.onCancel { pending=null }.show()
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
        val prefs=getSharedPreferences("preferences",0)
        val sheet=Ui.sheet(this,"Make yourself comfortable","Make Amelivo comfortable for you.")
        val sizes=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        fun drawSizes() {
            sizes.removeAllViews()
            sizes.addView(Ui.eyebrow(this,"Text size").apply { setPadding(0,Ui.dp(context,10),0,0) })
            val current=prefs.getFloat("font",1f)
            listOf("Standard text" to 1f,"Larger text" to 1.2f,"Largest text" to 1.4f).forEach { (label,scale) ->
                val preview=TextView(this).apply { text="Aa"; textSize=16f*scale; typeface=Ui.heavy; setTextColor(Ui.green); gravity=Gravity.CENTER; importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO }
                sizes.addView(Ui.option(this,label,kotlin.math.abs(current-scale)<0.01f,preview) {
                    prefs.edit().putFloat("font",scale).apply(); render(); AmelivoService.instance?.refreshOverlay(); drawSizes()
                })
            }
        }
        drawSizes(); sheet.content(sizes)
        sheet.content(Ui.eyebrow(this,"Companion").apply { setPadding(0,Ui.dp(context,18),0,0) })
        sheet.content(Ui.toggle(this,"Gentle animation","Amelivo waves softly",prefs.getBoolean("animation",true)) { on ->
            prefs.edit().putBoolean("animation",on).apply(); render(); AmelivoService.instance?.refreshOverlay()
        })
        sheet.content(Ui.toggle(this,"Agent mode (beta)","Plans the task, remembers it and finds another way when stuck. You still make every tap.",prefs.getBoolean("agent_mode",true)) { on ->
            prefs.edit().putBoolean("agent_mode",on).apply()
        })
        sheet.content(Ui.eyebrow(this,"More").apply { setPadding(0,Ui.dp(context,18),0,0) })
        sheet.content(Ui.row(this,"Voice settings","Voice controls: More → Voice & display.") { try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch(_:Exception) { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) } })
        sheet.content(Ui.row(this,"AI connection",AiConfig.destination(this)) { startActivity(Intent(this,AiSettingsActivity::class.java)) })
        sheet.content(Ui.row(this,"Privacy & screen sharing","What Amelivo reads and sends") { privacy() })
        sheet.action("Done",Ui.Style.PRIMARY).show()
    }
    private fun privacy() {
        Ui.sheet(this,"You choose what to share")
            .content(point("🧭","When you agree to a session, Amelivo follows you across apps and websites until you stop."))
            .content(point("🔒","Password and editable values are left out. Banking, messaging and health apps stay private. More → Keep this app private excludes an app for the rest of the session."))
            .content(point("📤","Questions and visible labels go to "+AiConfig.destination(this)+" after review. No screenshots, questions or audio are saved."))
            .content(point("✋","AI can make mistakes. Check dates, prices and instructions yourself. Amelivo never presses buttons or makes a payment."))
            .action("Understood",Ui.Style.PRIMARY).show()
    }
}
