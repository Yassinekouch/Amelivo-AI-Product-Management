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
import android.widget.Space
import android.widget.Toast

class MainActivity : Activity() {
    private var draft=""
    private var composing=false
    private var reviewing=false
    private var voiceStatus=""
    private lateinit var voice:VoiceInput
    private var voiceLabel:TextView?=null
    private var voiceHint:TextView?=null
    private var voiceStatusView:TextView?=null
    private var draftInput:android.widget.EditText?=null
    private fun updateVoiceUi() {
        window.decorView.findViewWithTag<TextView>("conversation-title")?.text=if(reviewing) "Did I get that right?" else if(voice.listening) "I’m listening…" else "I’m here for you."
        window.decorView.findViewWithTag<TextView>("conversation-subtitle")?.text=if(reviewing) "Check your words below." else if(voice.listening) "Take your time." else "What would you like to do?"
        voiceLabel?.text=if(voice.listening) "Finish speaking" else if(composing) "Tap to speak" else "Talk to me"
        voiceHint?.text=if(voice.listening) "Tap when you’re done" else if(composing) "Just tell me what you need." else "Tap to speak"
        voiceStatusView?.apply { text=voiceStatus; visibility=if(voiceStatus.isBlank()) android.view.View.GONE else android.view.View.VISIBLE }
    }
    private fun openInline( speak:Boolean ) {
        composing=true; reviewing=false
        render()
        draftInput?.let { input -> input.post { input.requestRectangleOnScreen(android.graphics.Rect(0,0,input.width,input.height),false) } }
        if(speak) voice.toggle() else { voice.cancel(); voiceStatus=""; updateVoiceUi(); draftInput?.requestFocus() }
    }
    private var waiting=false
    private var pendingVoice=false
    private var pending:String?=null
    private var pendingExampleGoal:String?=null
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        draft=savedInstanceState?.getString("draft").orEmpty()
        composing=savedInstanceState?.getBoolean("composing") ?: false
        reviewing=savedInstanceState?.getBoolean("reviewing") ?: false
        voice=VoiceInput(this,{ value -> voiceStatus=value; updateVoiceUi() },{ words ->
            draft=words; composing=true; reviewing=true; render()
        })
        waiting=savedInstanceState?.getBoolean("waiting") ?: false
        pendingVoice=savedInstanceState?.getBoolean("pendingVoice") ?: false
        pending=savedInstanceState?.getString("pending")
        pendingExampleGoal=savedInstanceState?.getString("pendingExampleGoal")
        render()
    }
    override fun onSaveInstanceState(outState:Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("draft",draft)
        outState.putBoolean("composing",composing)
        outState.putBoolean("reviewing",reviewing)
        outState.putBoolean("waiting",waiting)
        outState.putBoolean("pendingVoice",pendingVoice)
        outState.putString("pending",pending)
        outState.putString("pendingExampleGoal",pendingExampleGoal)
    }
    override fun onResume() {
        super.onResume()
        window.decorView.postDelayed({
            if(isFinishing) return@postDelayed
            if(!voice.listening && currentFocus !is android.widget.EditText) render()
            val goal=pendingExampleGoal
            if(waiting && AmelivoService.instance!=null) {
                waiting=false
                startHelp(goal,voice=pendingVoice)
            }
        },400)
    }
    private fun render() {
        voiceLabel=null; voiceHint=null; voiceStatusView=null; draftInput=null
        val page=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.cream) }
        page.setOnApplyWindowInsetsListener { view,insets -> view.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom); insets }
        Ui.initialize(this)
        val header=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL; setPadding(Ui.dp(context,24),Ui.dp(context,8),Ui.dp(context,24),0) }
        if(!composing) {
        header.addView(Ui.artwork(this,R.drawable.figma_98321,28),LinearLayout.LayoutParams(Ui.dp(this,28),Ui.dp(this,28)).apply { marginEnd=Ui.dp(this@MainActivity,8) })
        header.addView(Ui.text(this,"Amelivo",24f,true).apply { maxLines=1; ellipsize=android.text.TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f))
        header.addView(Ui.textButton(this,"Settings") { preferences() }.apply { textSize=19f*Ui.scale(context) },LinearLayout.LayoutParams(-2,-2))
        } else header.addView(Ui.textButton(this,"‹ Back") {
            voice.cancel(); composing=false; reviewing=false; voiceStatus=""; render()
        }.apply { gravity=Gravity.CENTER_VERTICAL or Gravity.START; textSize=19f*Ui.scale(context) },LinearLayout.LayoutParams(-1,Ui.dp(this,48)))
        page.addView(header)
        val scroll=ScrollView(this).apply { isFillViewport=true; isVerticalScrollBarEnabled=false }
        val body=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; clipToPadding=false; clipChildren=false
            setPadding(Ui.dp(context,24),Ui.dp(context,if(composing) 16 else 8),
                Ui.dp(context,24),Ui.dp(context,if(composing) 24 else 12))
        }
        // Use spare height for spacing, keeping text and touch targets at full size.
        fun homeGap() { body.addView(Space(this),LinearLayout.LayoutParams(-1,Ui.dp(this,6),1f)) }
        if(!composing) body.gravity=Gravity.TOP
        val next=if(composing) Ui.button(this,if(reviewing) "Yes, that’s right" else "Continue",true) {
            if(draft.isNotBlank()) {
                voice.cancel()
                if(reviewing) startHelp(draft.trim()) else showDraftReview()
            }
        }.apply { Ui.setEnabled(this,draft.isNotBlank()) } else null
        if(!composing) {
            val hero=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL; clipChildren=false }
            hero.addView(Ui.companionScene(this,R.drawable.figma_8f0b7,132,128,93,103,4f),LinearLayout.LayoutParams(Ui.dp(this,86),Ui.dp(this,147)))
            hero.addView(Ui.note(this,LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(Ui.dp(context,20),Ui.dp(context,10),Ui.dp(context,16),Ui.dp(context,12))
                addView(Ui.mutedText(context,greeting(),17f).apply { typeface=Ui.heavy; setPadding(0,0,0,Ui.dp(context,5)) })
                addView(Ui.text(context,"How can I\nhelp today?",29f,true).apply { setPadding(0,0,0,0); setLineSpacing(0f,1f) })
            },outline=R.drawable.figma_dec12_welcome).apply { minimumHeight=Ui.dp(context,137) },LinearLayout.LayoutParams(0,-2,1f))
            body.addView(hero)
            homeGap()
        } else {
            body.addView(Ui.conversationHero(this,if(reviewing) "Did I get that right?" else "I’m here for you.",if(reviewing) "Check your words below." else "What would you like to do?"))
        }
        if(!reviewing || !composing) {
            val talk=Ui.voiceEntry(this,if(voice.listening) "Finish speaking" else if(composing) "Tap to speak" else "Talk to me",
                if(voice.listening) "Tap when you’re done" else if(composing) "Just tell me what you need." else "Tap to speak",small=!composing) {
                if(voice.listening) voice.toggle() else openInline(true)
            }
            voiceLabel=((talk.getChildAt(1) as LinearLayout).getChildAt(0) as TextView)
            voiceHint=((talk.getChildAt(1) as LinearLayout).getChildAt(1) as TextView)
            // Voice entry keeps its natural height; section gaps share spare space.
            if(composing) body.addView(talk)
            else body.addView(talk,LinearLayout.LayoutParams(-1,-2))
        }
        if(!composing) {
            body.addView(LinearLayout(this).apply {
                gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,65)
                background=Ui.pressable(context,Ui.surface,18,stroke=android.graphics.Color.rgb(209,198,176))
                setPadding(Ui.dp(context,21),Ui.dp(context,12),Ui.dp(context,16),Ui.dp(context,12))
                addView(Ui.artwork(context,R.drawable.figma_2356d,32),LinearLayout.LayoutParams(Ui.dp(context,32),Ui.dp(context,32)).apply { marginEnd=Ui.dp(context,22) })
                addView(Ui.text(context,"Type instead",22f,true),LinearLayout.LayoutParams(0,-2,1f))
                addView(Ui.artwork(context,R.drawable.figma_28429,23))
                isClickable=true; isFocusable=true; setOnClickListener { openInline(false) }
                layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,9) }
            })
            homeGap()
            body.addView(Ui.mutedText(this,"A few things to try",20f).apply { typeface=Ui.heavy; setPadding(0,Ui.dp(context,8),0,Ui.dp(context,10)) })
            body.addView(LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                layoutParams=LinearLayout.LayoutParams(-1,-2)
                fun example(label:String,subtitle:String?,goal:String,icon:Int?=null,featured:Boolean=false):LinearLayout = LinearLayout(context).apply {
                    orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL
                    minimumHeight=Ui.dp(context,if(featured) 104 else 76)
                    background=Ui.pressable(context,if(featured) android.graphics.Color.rgb(246,235,210) else Ui.surface,18)
                    setPadding(Ui.dp(context,if(featured) 14 else 10),Ui.dp(context,12),Ui.dp(context,10),Ui.dp(context,12))
                    val size=if(featured) 64 else 38
                    addView(FrameLayout(context).apply {
                        background=Ui.bg(if(featured) Ui.surface else Ui.pale,Ui.dp(context,14).toFloat())
                        if(icon==null) addView(Ui.text(context,"Aa",32f,true).apply { gravity=Gravity.CENTER; setTextColor(Ui.primary); setPadding(0,0,0,0) },FrameLayout.LayoutParams(-1,-1))
                        else addView(android.widget.ImageView(context).apply { setImageResource(icon); imageTintList=android.content.res.ColorStateList.valueOf(Ui.primary); importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO },FrameLayout.LayoutParams(Ui.dp(context,24),Ui.dp(context,24),Gravity.CENTER))
                    },LinearLayout.LayoutParams(Ui.dp(context,size),Ui.dp(context,size)).apply { marginEnd=Ui.dp(context,if(featured) 14 else 8) })
                    addView(LinearLayout(context).apply {
                        orientation=LinearLayout.VERTICAL
                        addView(Ui.text(context,label,if(featured) 23f else 18f,true).apply { setPadding(0,0,0,0); setLineSpacing(0f,1f) })
                        if(subtitle!=null) addView(Ui.mutedText(context,subtitle,17f).apply { setPadding(0,Ui.dp(context,5),0,0) })
                    },LinearLayout.LayoutParams(0,-2,1f))
                    if(featured) addView(Ui.artwork(context,R.drawable.figma_28429,23))
                    isClickable=true; isFocusable=true; contentDescription=label.replace('\n',' ')
                    setOnClickListener { draft=goal; showDraftReview() }
                }
                addView(example("Make text bigger","Read more easily","Make the text bigger",featured=true),LinearLayout.LayoutParams(-1,-2))
                addView(LinearLayout(context).apply {
                    orientation=LinearLayout.HORIZONTAL; isBaselineAligned=false
                    addView(example("Louder\nringtone",null,"Make my incoming call ringtone louder",android.R.drawable.ic_lock_silent_mode_off),LinearLayout.LayoutParams(0,-1,1f))
                    addView(example("Screen on\nlonger",null,"Keep my screen on for two minutes before it turns off",android.R.drawable.ic_menu_recent_history),LinearLayout.LayoutParams(0,-1,1f).apply { marginStart=Ui.dp(context,10) })
                },LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,10) })
            })
            homeGap()
            body.addView(Ui.divider(this),LinearLayout.LayoutParams(-1,Ui.dp(this,1).coerceAtLeast(1)).apply {
                topMargin=Ui.dp(this@MainActivity,6)
                bottomMargin=Ui.dp(this@MainActivity,10)
            })
            body.addView(LinearLayout(this).apply {
                gravity=Gravity.CENTER_VERTICAL
                addView(Ui.artwork(context,R.drawable.figma_17eea,23),LinearLayout.LayoutParams(Ui.dp(context,23),Ui.dp(context,23)).apply { marginEnd=Ui.dp(context,10) })
                addView(Ui.mutedText(context,"You make every tap.",17f).apply { setPadding(0,0,0,0) })
            })
        } else if(reviewing) {
            body.addView(LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL; minimumHeight=Ui.dp(context,130)
                background=Ui.pressable(context,android.graphics.Color.rgb(241,246,247),18,stroke=android.graphics.Color.rgb(187,204,214))
                setPadding(Ui.dp(context,17),Ui.dp(context,14),Ui.dp(context,17),Ui.dp(context,14))
                addView(Ui.mutedText(context,"I heard you say",16f))
                addView(Ui.text(context,draft,23f),LinearLayout.LayoutParams(-1,-2))
                isClickable=true; isFocusable=true; setOnClickListener { openInline(false) }
                layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,20); bottomMargin=Ui.dp(context,17) }
            })
            body.addView(LinearLayout(this).apply {
                gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,69); background=Ui.pressable(context,android.graphics.Color.TRANSPARENT,18)
                setPadding(Ui.dp(context,12),Ui.dp(context,12),Ui.dp(context,12),Ui.dp(context,12))
                addView(FrameLayout(context).apply {
                    background=Ui.circle(android.graphics.Color.rgb(255,235,181))
                    addView(Ui.artwork(context,R.drawable.figma_dec12_mic,22),FrameLayout.LayoutParams(Ui.dp(context,22),Ui.dp(context,22),Gravity.CENTER))
                },LinearLayout.LayoutParams(Ui.dp(context,45),Ui.dp(context,45)).apply { marginEnd=Ui.dp(context,15) })
                addView(Ui.text(context,"Speak again",21f,true))
                isClickable=true; isFocusable=true; setOnClickListener { openInline(true) }
            })
            body.addView(LinearLayout(this).apply {
                gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,54)
                addView(Ui.artwork(context,R.drawable.figma_2b3c8,24),LinearLayout.LayoutParams(Ui.dp(context,24),Ui.dp(context,24)).apply { marginStart=Ui.dp(context,12); marginEnd=Ui.dp(context,15) })
                addView(Ui.text(context,"Edit by typing",19f,true).apply { setTextColor(Ui.green) })
                isClickable=true; isFocusable=true; setOnClickListener { openInline(false) }
            })
        } else {
            val input=Ui.input(this,"Type your request here…",2).apply {
                isSaveEnabled=false; importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                filters=arrayOf(android.text.InputFilter.LengthFilter(500))
                textSize=19f*Ui.scale(context); minimumHeight=Ui.dp(context,48); minLines=1; setPadding(0,Ui.dp(context,6),0,Ui.dp(context,8)); setText(draft)
                background=android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            }
            draftInput=input
            body.addView(LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL; background=Ui.outlined(context,android.graphics.Color.rgb(241,246,247),19,android.graphics.Color.rgb(187,204,214))
                setPadding(Ui.dp(context,16),Ui.dp(context,8),Ui.dp(context,12),Ui.dp(context,8))
                addView(LinearLayout(context).apply {
                    gravity=Gravity.CENTER_VERTICAL
                    addView(Ui.mutedText(context,"Prefer to type?",16f),LinearLayout.LayoutParams(0,-2,1f))
                    addView(Ui.artwork(context,R.drawable.figma_dec12_keyboard,24))
                })
                addView(input)
                layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,16); marginStart=Ui.dp(context,16) }
            })
            voiceStatusView=Ui.mutedText(this,voiceStatus,17f).apply { visibility=if(voiceStatus.isBlank()) android.view.View.GONE else android.view.View.VISIBLE; accessibilityLiveRegion=android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE }
            body.addView(voiceStatusView)
            input.addTextChangedListener(object:android.text.TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { draft=s?.toString().orEmpty(); Ui.setEnabled(next!!,draft.isNotBlank()) }
                override fun afterTextChanged(s:android.text.Editable?) {}
            })
            body.addView(Ui.mutedText(this,"Not sure what to say?",18f).apply { typeface=Ui.heavy; setPadding(0,Ui.dp(context,10),0,0) })
            listOf("Make the text bigger","Send a photo to my family","Find a bus timetable").forEachIndexed { index,idea ->
                body.addView(Ui.idea(this,idea) { draft=idea; showDraftReview() }.apply {
                    background=Ui.pressable(context,listOf(android.graphics.Color.rgb(246,230,188),android.graphics.Color.rgb(227,237,242),android.graphics.Color.rgb(242,235,217))[index],24)
                    (layoutParams as LinearLayout.LayoutParams).apply { marginStart=Ui.dp(context,if(index==1) 25 else 0); marginEnd=Ui.dp(context,if(index==2) 30 else 12) }
                })
            }
        }
        scroll.addView(body); page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        if(composing) {
            val inputActions=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(Ui.dp(context,24),0,Ui.dp(context,24),Ui.dp(context,10))
            addView(next)
            addView(LinearLayout(context).apply {
                addView(Ui.textButton(context,"Cancel") { voice.cancel(); composing=false; reviewing=false; voiceStatus=""; render() },LinearLayout.LayoutParams(0,-2,1f))
                addView(Ui.textButton(context,"Stop") { voice.cancel(); composing=false; reviewing=false; AmelivoService.instance?.stopWithFeedback(); render() }.apply { setTextColor(Ui.stopInk) },LinearLayout.LayoutParams(0,-2,1f))
            })
            }
            if(reviewing) {
                inputActions.setPadding(0,Ui.dp(this,24),0,Ui.dp(this,10))
                body.addView(inputActions)
            } else page.addView(inputActions)
        }
        setContentView(page)
    }
    private fun showDraftReview() {
        if(draft.isBlank()) return
        voice.cancel(); composing=true; reviewing=true
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(window.decorView.windowToken,0)
        render()
    }
    override fun onPause() {
        if(voice.listening) voiceStatus="Microphone off. Your words stay here."
        voice.cancel()
        super.onPause()
    }
    override fun onDestroy() { voice.cancel(); super.onDestroy() }
    private fun greeting()=when(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    private fun examples() {
        val sheet=Ui.sheet(this,"What would you like help with?","Pick one to try. Amelivo explains each screen while you tap.")
        sheet.content(Ui.row(this,"Make text bigger","Android font size") {
            sheet.dismiss()
            startHelp("Make the text bigger")
        })
        listOf(Triple("Book a train ticket","SBB website","train"),Triple("Book a flight","SWISS website","flight")).forEach { (label,sub,task) ->
            sheet.content(Ui.row(this,label,sub) { sheet.dialog.dismiss(); beginTask(task) })
        }
        sheet.footer("Back" to {}).show()
    }
    private fun startHelp(exampleGoal:String?=null,voice:Boolean=false) {
        if(AiConfig.token(this).isEmpty()) {
            Toast.makeText(this,"Connect your AI service once to begin.",Toast.LENGTH_LONG).show()
            startActivity(Intent(this,AiSettingsActivity::class.java)); return
        }
        pendingVoice=voice
        pending=null
        pendingExampleGoal=exampleGoal
        val service=AmelivoService.instance
        when {
            service?.active==true -> afterStart()
            service==null -> explainPermission()
            getSharedPreferences("preferences",0).getBoolean("sharing_explained",false) -> startAgreedSession()
            else -> sessionConsent()
        }
    }
    private fun explainPermission() {
        val sheet=Ui.sheet(this,"Turn on screen help","Android asks you to switch this on once.")
        listOf("Choose Amelivo.","Enable Use Amelivo.","Return here.").forEachIndexed { i,step -> sheet.content(stepLine(i+1,step)) }
        sheet.content(Ui.mutedText(this,"Android grants screen access. Amelivo reads only while help is on. You make every tap.",16f).apply { setPadding(0,Ui.dp(context,12),0,0) })
        sheet.action("Open Android settings",Ui.Style.PRIMARY) { waiting=true; startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
            .footer("Not now" to { pending=null; pendingExampleGoal=null })
            .onCancel { pending=null; pendingExampleGoal=null }.show()
    }
    private fun stepLine(n:Int,value:String)=LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL; setPadding(0,Ui.dp(context,6),0,Ui.dp(context,6))
        addView(Ui.badge(context,n.toString(),Ui.pale,36).apply { setTextColor(Ui.green); typeface=Ui.heavy; textSize=17f },LinearLayout.LayoutParams(Ui.dp(context,36),Ui.dp(context,36)).apply { marginEnd=Ui.dp(context,14) })
        addView(Ui.text(context,value,19f),LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun sessionConsent() {
        SharingUi.consent(this)
            .action("Agree and start",Ui.Style.PRIMARY) {
                getSharedPreferences("preferences",0).edit().putBoolean("sharing_explained",true).apply()
                startAgreedSession()
            }.footer("Not now" to { pendingExampleGoal=null; AmelivoService.instance?.stopSession(); render() })
            .onCancel { pendingExampleGoal=null }.show()
    }
    private fun startAgreedSession() {
                val service=AmelivoService.instance
                if(service==null || !service.startSession()) { Toast.makeText(this,"Help couldn’t open. Please try again.",Toast.LENGTH_LONG).show(); render() }
                else if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
                    Ui.sheet(this,"Keep Stop within reach","Add a Stop button to your notifications? It’s there whenever you need it.")
                        .action("Allow notification",Ui.Style.PRIMARY) { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),4) }
                        .footer("Skip" to { afterStart() }).onCancel { afterStart() }.show()
                } else afterStart()
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==20) { voice.permissionResult(grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED); return }
        if(requestCode==4) { AmelivoService.instance?.notification(); afterStart() }
    }
    private fun afterStart() {
        val exampleGoal=pendingExampleGoal.orEmpty()
        pendingExampleGoal=null
        if(pending!=null) openTask(pending!!)
        else { val voice=pendingVoice; pendingVoice=false; render(); if(voice) AmelivoService.instance?.askTaskByVoice() else AmelivoService.instance?.askTask(exampleGoal) }
    }
    private fun beginTask(task:String) {
        pendingExampleGoal=null
        pending=task
        if(AmelivoService.instance?.active==true) openTask(task)
        else Ui.sheet(this,"Would you like a helping hand?","Amelivo can explain the screens while you use the app. You can also open it on your own.")
            .action("Help me",Ui.Style.PRIMARY) { if(AmelivoService.instance!=null) { if(getSharedPreferences("preferences",0).getBoolean("sharing_explained",false)) startAgreedSession() else sessionConsent() } else explainPermission() }
            .action("Open on my own") { openTask(task) }.onCancel { pending=null }.show()
    }
    private fun openTask(task:String) {
        pending=null
        val (goal,url)=when(task) {
            "train" -> "Help me book a train ticket." to "https://www.sbb.ch/en"
            "flight" -> "Help me book a flight." to "https://www.swiss.com/ch/en/homepage"
            else -> return
        }
        AmelivoService.instance?.setGoal(goal)
        try {
            startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)))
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
        sheet.content(Ui.row(this,"AI connection") { startActivity(Intent(this,AiSettingsActivity::class.java)) })
        sheet.content(Ui.row(this,"Sharing approval","Choose when to ask before sending to AI") {
            SharingMode.choose(this,false) {}.show()
        })
        sheet.content(Ui.row(this,"Privacy & screen sharing","What Amelivo reads and sends") { privacy() })
        sheet.action("Done",Ui.Style.PRIMARY).show()
    }
    private fun privacy() {
        val sheet=SharingUi.consent(this,title="Your privacy")
        val service=AmelivoService.instance
        if(service?.active==true) sheet.content(Ui.row(this,"Shared for this step",glyph="✉") {
            sheet.dismiss()
            service.showSharedRequest()
        })
        sheet.action("Done",Ui.Style.PRIMARY).show()
    }
}
