package org.milo.prototype

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityButtonController
import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.*
import android.speech.tts.TextToSpeech
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import org.milo.prototype.Ui.action
import org.milo.prototype.Ui.copy
import java.util.Locale

class AmelivoService : AccessibilityService() {
    companion object {
        private var connection=java.lang.ref.WeakReference<AmelivoService>(null)
        var instance:AmelivoService?
            get()=connection.get()
            private set(value) { connection=java.lang.ref.WeakReference(value) }
    }
    var active = false; private set
    private val handler=Handler(Looper.getMainLooper())
    private val pinnedButton=object:AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller:AccessibilityButtonController) { openPinnedHelp() }
    }
    private var overlay: LinearLayout?=null
    private lateinit var wm: WindowManager
    private var panel=false
    private var compact=false
    private var moved=false
    private var more=false
    private var demoAi=false
    private var answerSource=""
    private var nextAction=""
    private var targetLabel=""
    private var userGoal=""
    private var taskCheckpoint=""
    private val conversation=ConversationMemory()
    private var taskActive=false
    private var finishingTask=false
    private var overviewPending=false
    private var awaitingLaunch=false
    private val taskHistory=mutableListOf<String>()
    private var guidedScreen:Guide.Screen?=null
    private var guideSerial=0
    private val confirmedFieldKeys=mutableSetOf<String>()
    private val fieldKeys=mutableMapOf<String,String>()
    private var lastWritingKey:String?=null
    private var lastWritingLabel=""
    fun setGoal(goal:String) { requestVersion++; ai?.cancel(); busy=false; answerSource=""; nextAction=""; targetLabel=""; userGoal=goal.take(300); taskCheckpoint=""; taskHistory.clear(); confirmedFieldKeys.clear(); lastWritingKey=null; taskActive=false; finishingTask=false; overviewPending=false; awaitingLaunch=false; guidedScreen=null }
    fun askTask() { compose() }
    private fun startTask(goal:String) {
        setGoal(goal); taskActive=true; panel=true; more=false
        conversation.user(userGoal)
        val current=readScreen()
        if(GuidanceContext.startOnCurrentScreen(current,packageName,userGoal)) {
            sendQuestion(current,userGoal)
            return
        }
        overviewPending=true; last="Let’s look at how to do this…"; refreshOverlay()
        val client=ai ?: return
        val goal=userGoal; val version=++requestVersion
        val apps=packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
            .filter { it.activityInfo.packageName!=packageName && !ScreenPolicy.blockedPackage(it.activityInfo.packageName) && !ScreenPolicy.sensitive(listOf(it.loadLabel(packageManager).toString())) }
            .take(60).associate { it.activityInfo.packageName to it.loadLabel(packageManager).toString().take(80) }
        val dialogue=conversation.dialogue()
        executor.execute {
            val plan=try { client.plan(goal,apps,dialogue) } catch(_:Exception) { null }
            val reply=try { client.call(Guide.Screen("overview",emptySet(),true,packageName),"OVERVIEW: $goal") } catch(_:Exception) { AiClient.Reply("Open the app or website you want to use. We’ll work through it one step at a time.") }
            handler.post { if(active && taskActive && version==requestVersion) {
                taskHistory.add("Overview: "+reply.text.take(190))
                if(plan?.clarification?.isNotBlank()==true) { overviewPending=false; awaitingLaunch=true; conversation.assistant(plan.clarification); say(plan.clarification); return@post }
                val destination=when(plan?.website) { "sbb" -> "SBB website"; "swiss" -> "SWISS website"; "search" -> "Google Search: ${plan.result}"; else -> apps[plan?.app] }
                say(reply.text)
                overlayDialog(AlertDialog.Builder(this).setTitle("Here’s the idea").setMessage(reply.text+"\n\nI’ll remember: $goal. "+(if(destination!=null) "I’ll open $destination, then guide you on its screen." else "Open your app, and I’ll help with each screen."))
                    .setPositiveButton("Let’s begin") { _,_ ->
                        overviewPending=false
                        val url=when(plan?.website) { "sbb" -> "https://www.sbb.ch/en/"; "swiss" -> "https://www.swiss.com/ch/en/homepage"; "search" -> "https://www.google.com/search?q="+java.net.URLEncoder.encode(plan.result,"UTF-8"); else -> null }
                        val intent=if(url!=null) Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)) else plan?.app?.takeIf { it in apps }?.let { packageManager.getLaunchIntentForPackage(it) }
                        if(intent!=null) try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); say("I’ve opened ${destination ?: "your app"}. Let’s look at the next step.") } catch(_:Exception) { say("I couldn’t open it. Please open the app, and I’ll guide you there.") }
                        changedAt=SystemClock.elapsedRealtime(); guidedScreen=null
                    }
                    .setNegativeButton("Cancel") { _,_ -> cancelTaskStart() }
                    .setOnCancelListener { cancelTaskStart() })
            } }
        }
    }
    private fun cancelTaskStart() {
        setGoal("")
        say("Tell me what you’d like help with whenever you’re ready.")
    }
    private val targetBounds=mutableMapOf<String,Rect>()
    private var highlight:android.view.View?=null
    private var last="Tap ‘Help me with this screen’ when you want a step."
    private var screen=Guide.Screen("unknown",emptySet(),false)
    private var muted=false
    private var speed=0.85f
    private var tts:TextToSpeech?=null
    private var voiceReady=false
    private var proactive=false
    private var changedAt=0L
    private var offered=false
    private var quietHint=false
    private var choiceDialog:AlertDialog?=null
    private val allowedApps=mutableSetOf<String>()
    private val privateApps=mutableSetOf<String>()
    private var continuous=false
    private var ai:AiClient?=null
    private val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
    private var requestVersion=0
    private var busy=false
    private var voiceScreen:Guide.Screen?=null
    private var voiceVisible=false
    private var x=12
    private var y=100
    private var overlayHeight=0
    private val ticker=object:Runnable {
        override fun run() {
            if(!active) return
            if(finishingTask) { handler.postDelayed(this,700); return }
            if(choiceDialog?.isShowing == true || voiceVisible) { handler.postDelayed(this,700); return }
            // Read the underlying application window, never Amelivo's overlay/dialog.
            val current=readScreen()
            if(current.key=="unknown" && current.labels.isEmpty()) {
                removeHighlight()
                handler.postDelayed(this,350); return
            }
            if(!sameContent(current,screen)) {
                val wasSafe=screen.safe
                val preserveAction=busy && GuidanceContext.sameActions(current,screen)
                screen=current; changedAt=SystemClock.elapsedRealtime(); offered=false; quietHint=false
                tts?.stop()
                if(!overviewPending && !preserveAction) { requestVersion++; ai?.cancel(); busy=false }
                targetLabel=""; answerSource=""; nextAction=""
                if(awaitingLaunch || overviewPending) {
                    // Keep the question or confirmation visible until the person responds.
                } else if(taskActive) {
                    last=if(current.safe) "Our goal: $userGoal. Let me check the next step…" else Guide.next(current)
                } else if(current.isBookingDemo) {
                    panel=true; more=false; targetLabel=Guide.target(current).orEmpty(); last=Guide.next(current); answerSource="Screen guidance"
                    if(demoAi) handler.postDelayed({ if(active && demoAi && sameContent(readScreen(),current)) sendQuestion(current,demoQuestion(),true) },500)
                } else last=if(current.safe) "What would you like to do on this screen?" else Guide.next(current)
                if(panel || wasSafe != current.safe) refreshOverlay()
            }
            if(overlay!=null && overlaySpace().second!=overlayHeight) refreshOverlay()
            if(taskActive && !overviewPending && !awaitingLaunch && screen.safe && !busy && SystemClock.elapsedRealtime()-changedAt>=1800 && guidedScreen?.let { sameContent(it,screen) } != true) {
                sendQuestion(screen,userGoal)
            }
            if(proactive && screen.safe && screen.key!="done" && !offered && SystemClock.elapsedRealtime()-changedAt >= 45000) {
                offered=true; quietHint=true; refreshOverlay()
            }
            handler.postDelayed(this,700)
        }
    }
    override fun onServiceConnected() {
        instance=this; wm=getSystemService(WindowManager::class.java)
        // Android may rebind the service. Binding never starts a session.
        active=false
        accessibilityButtonController.registerAccessibilityButtonCallback(pinnedButton,handler)
    }
    private fun openPinnedHelp() {
        if(active) {
            // Reopening help must not reset the goal, cancel its request, or stop sharing.
            panel=true; more=false; quietHint=false; refreshOverlay()
            return
        }
        if(!getSharedPreferences("preferences",0).getBoolean("sharing_explained",false)) {
            if(choiceDialog?.isShowing==true) return
            overlayDialog(AlertDialog.Builder(this).setTitle("Let Amelivo help here?")
                .setMessage("Amelivo can read visible words and buttons while you use apps. Editable and password values are left out. AI help uses "+AiConfig.destination(this)+". You make every tap. Stop assistance ends reading; the pinned button stays ready.")
                .setPositiveButton("Agree and start") { _,_ -> getSharedPreferences("preferences",0).edit().putBoolean("sharing_explained",true).apply(); startPinnedSession() }
                .setNegativeButton("Not now",null))
        } else startPinnedSession()
    }
    private fun startPinnedSession() {
        if(!startSession()) { Toast.makeText(this,"Amelivo could not start. Please try again.",Toast.LENGTH_LONG).show(); return }
        panel=true; last="I’m here with you. What would you like help with?"; refreshOverlay()
        askTask()
    }
    fun startSession(acrossApps:Boolean=true):Boolean {
        if(active) return true
        active=true; continuous=acrossApps; privateApps.clear(); panel=false; compact=false; moved=false; more=false; demoAi=false; proactive=false; offered=false; quietHint=false; allowedApps.clear(); ai=AiClient(this)
        screen=Guide.Screen("unknown",emptySet(),false); changedAt=SystemClock.elapsedRealtime()
        tts=TextToSpeech(this) { status ->
            voiceReady=status==TextToSpeech.SUCCESS
            if(voiceReady) {
                // Use only a locally installed voice. No content sent to a network TTS voice.
                val local=tts?.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language==Locale.ENGLISH.language }
                if(local!=null) { tts?.voice=local; tts?.setSpeechRate(speed) } else voiceReady=false
            }
            tts?.setOnUtteranceProgressListener(object:android.speech.tts.UtteranceProgressListener() {
                override fun onStart(utteranceId:String?) {}
                override fun onDone(utteranceId:String?) { if(utteranceId=="finished") handler.postDelayed({ if(active && finishingTask) stopSession() },700) }
                override fun onError(utteranceId:String?) {}
            })
        }
        return try { refreshOverlay(); notification(); handler.post(ticker); true }
        catch(_:Exception) { stopSession(); false }
    }
    override fun onAccessibilityEvent(event:AccessibilityEvent?) {
        if(!active) return
        // Do not inspect event text/source; ticker validates the active package before traversal.
        // Overlay changes must not interrupt the spoken instruction. The ticker stops
        // speech when the underlying application's content actually changes.
    }
    private fun readScreen():Guide.Screen {
        if(!active) return Guide.Screen("unknown",emptySet(),false)
        val applications=windows.filter { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
        val root=(applications.firstOrNull { it.isFocused } ?: applications.firstOrNull { it.isActive } ?: applications.firstOrNull())?.root
            ?: rootInActiveWindow ?: return Guide.Screen("unknown",emptySet(),false)
        try {
            val pkg=root.packageName?.toString()
            if(pkg==null) return Guide.Screen("unknown",emptySet(),false)
            if(pkg != packageName && (ScreenPolicy.blockedPackage(pkg) || pkg in privateApps)) return Guide.Screen("paused",emptySet(),false,pkg)
            if(pkg != packageName && !continuous && pkg !in allowedApps) return Guide.Screen("permission",emptySet(),false,pkg)
            val labels=mutableSetOf<String>(); val controls=mutableSetOf<String>(); var visited=0
            var canScrollForward=false
            val fields=mutableSetOf<String>()
            val confirmed=mutableSetOf<String>()
            val ambiguous=mutableSetOf<String>()
            targetBounds.clear(); fieldKeys.clear()
            fun control(value:String,rect:Rect) {
                if(rect.isEmpty || value in ambiguous) return
                val previous=targetBounds[value]
                if(previous!=null && previous!=rect) { ambiguous.add(value); controls.remove(value); fields.remove(value); targetBounds.remove(value) }
                else { controls.add(value); targetBounds[value]=rect }
            }
            fun visit(node:AccessibilityNodeInfo,depth:Int) {
                if(depth>30 || visited++>350) return
                if(node.isPassword) return
                if(node.isVisibleToUser) {
                    if(!node.isEditable && ScreenPolicy.isSearchQueryEditor(node.viewIdResourceName)) {
                        if(node.isClickable && node.isEnabled && labels.size<100) {
                            val caption=ScreenPolicy.SEARCH_QUERY_EDITOR
                            val bounds=Rect(); node.getBoundsInScreen(bounds)
                            labels.add(caption); control(caption,bounds)
                        }
                        // The child text is the existing query, not another control.
                        return
                    }
                    if(node.isScrollable && node.actionList.any { it.id==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id }) canScrollForward=true
                    // An unlabeled clickable list row can have its public caption several
                    // levels below it. Keep the row's caption together, rather than pointing
                    // at an ambiguous city/address fragment from a different result.
                    if(pkg!=packageName && node.isClickable && node.isFocusable && !node.isEditable && node.text.isNullOrBlank() && node.contentDescription.isNullOrBlank()) {
                        val parts=mutableListOf<String>(); var inspected=0
                        fun caption(child:AccessibilityNodeInfo,d:Int) {
                            if(d>5 || inspected++>30 || child.isPassword || child.isEditable || child.isClickable) return
                            child.text?.toString()?.let { raw ->
                                val text=ScreenPolicy.clean(raw)
                                if(text.isNotBlank() && text.length<=80 && !ScreenPolicy.sensitive(listOf(raw)) && text==ScreenPolicy.normalize(raw) && text !in parts && parts.size<4) parts.add(text)
                            }
                            for(i in 0 until child.childCount) child.getChild(i)?.let { n -> try { caption(n,d+1) } finally { n.recycle() } }
                        }
                        for(i in 0 until node.childCount) node.getChild(i)?.let { n -> try { caption(n,0) } finally { n.recycle() } }
                        val title=parts.joinToString(" · ")
                        if(parts.size>=2 && title.length<=160 && labels.size<100 && node.isEnabled) { labels.add(title); val r=Rect(); node.getBoundsInScreen(r); control(title,r) }
                    }
                    val description=node.contentDescription?.toString().orEmpty()
                    val hints=listOf(node.hintText?.toString().orEmpty(),if(node.isShowingHintText) node.text?.toString().orEmpty() else "").filter { it.isNotBlank() }
                    val values=if(node.isEditable) hints.ifEmpty { listOf(if(node.isFocused) "Focused text field" else "Text field") }
                        else if(description.startsWith("Daytrip journey • ")) listOf(description) else listOf(node.text?.toString().orEmpty(),description)
                    for(raw in values.distinct()) if(!ScreenPolicy.sensitive(listOf(raw)) && raw.isNotBlank() && labels.size<100) {
                        val normalized=ScreenPolicy.normalize(raw)
                        val value=if(pkg==packageName) raw else ScreenPolicy.clean(raw)
                        labels.add(value)
                        if(node.isEditable && !node.isShowingHintText && !node.text.isNullOrBlank()) labels.add("Filled field: $value")
                        if(node.isEditable && node.isFocused) labels.add("Focused field: $value")
                        if(node.isSelected || node.isChecked) labels.add("Selected: $value")
                        if((node.isClickable || node.isEditable) && value==normalized && node.isEnabled) {
                            val r=Rect(); node.getBoundsInScreen(r); control(value,r)
                            if(node.isEditable && value in controls) {
                                fields.add(value)
                                val key="$pkg|${node.windowId}|${node.viewIdResourceName ?: r.toShortString()}"
                                fieldKeys[value]=key
                                if(key in confirmedFieldKeys && !node.isShowingHintText && !node.text.isNullOrBlank()) { confirmed.add(value); labels.add("Confirmed field: $value") }
                                else if(node.isShowingHintText || node.text.isNullOrBlank()) confirmedFieldKeys.remove(key)
                            }
                        }
                        else {
                            var parent=node.parent; var depthUp=0
                            while(parent!=null && depthUp++<6) {
                                val currentParent=parent
                                if(currentParent.isClickable && currentParent.isEnabled && value==normalized) { val r=Rect(); currentParent.getBoundsInScreen(r); control(value,r); currentParent.recycle(); parent=null }
                                else { parent=currentParent.parent; currentParent.recycle() }
                            }
                            parent?.recycle()
                        }
                    }
                }
                for(i in 0 until node.childCount) node.getChild(i)?.let { child -> try { visit(child,depth+1) } finally { child.recycle() } }
            }
            // Long result lists can exhaust the traversal limit before the
            // search header. Capture the real focused field first, still using
            // the same password/value filtering and verified bounds.
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused -> try { if(focused.isEditable) visit(focused,0) } finally { focused.recycle() } }
            visit(root,0)
            val trustedDemo=pkg==Guide.TRAVEL_PACKAGE && packageManager.checkSignatures(packageName,pkg)==android.content.pm.PackageManager.SIGNATURE_MATCH
            if(pkg==packageName || trustedDemo) return Guide.recognize(pkg,labels).copy(labels=labels,controls=controls,fields=fields,confirmedFields=confirmed.intersect(fields),canScrollForward=canScrollForward)
            return Guide.Screen(if(labels.isEmpty()) "unknown" else "external",labels,labels.isNotEmpty(),pkg,controls,fields,confirmed.intersect(fields),canScrollForward)
        } finally { root.recycle() }
    }
    fun notification() {
        if(!active) return
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("session","Amelivo assistance",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getBroadcast(this,0,Intent(this,StopReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(7,Notification.Builder(this,"session").setSmallIcon(R.drawable.ic_milo).setContentTitle("Amelivo assistance is on")
            .setContentText("Consented screen access • Tap Stop assistance to end")
            .setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE).addAction(Notification.Action.Builder(null,"Stop assistance",stop).build()).build())
    }
    fun stopSession() {
        active=false; finishingTask=false; awaitingLaunch=false; overviewPending=false; nextAction=""; taskCheckpoint=""; conversation.clear(); handler.removeCallbacksAndMessages(null)
        requestVersion++; ai?.cancel(); ai=null; busy=false; allowedApps.clear(); voiceScreen=null; voiceVisible=false
        demoAi=false; continuous=false; privateApps.clear(); userGoal=""; taskActive=false; taskHistory.clear(); confirmedFieldKeys.clear(); fieldKeys.clear(); lastWritingKey=null; guidedScreen=null; removeHighlight()
        VoiceActivity.current?.endSession()
        Ui.clearSessionControls()
        choiceDialog?.dismiss(); choiceDialog=null
        tts?.stop(); tts?.shutdown(); tts=null; voiceReady=false
        overlay?.let { try { wm.removeView(it) } catch(_:Exception) {} }; overlay=null
        getSystemService(NotificationManager::class.java).cancel(7)
        screen=Guide.Screen("unknown",emptySet(),false); last=""; proactive=false; quietHint=false
        // Keep the one-time Android grant. Stop still clears the task, removes all
        // UI/notification/audio, and prevents traversal until the user starts again.
    }
    override fun onInterrupt() { tts?.stop() }
    override fun onUnbind(intent:Intent?):Boolean { if(active) stopSession(); instance=null; return super.onUnbind(intent) }
    override fun onDestroy() { accessibilityButtonController.unregisterAccessibilityButtonCallback(pinnedButton); if(active) stopSession(); executor.shutdownNow(); instance=null; super.onDestroy() }
    private fun say(message:String) {
        last=message
        if(!muted && voiceReady) { tts?.setSpeechRate(speed); tts?.speak(message,TextToSpeech.QUEUE_FLUSH,null,if(finishingTask) "finished" else "guide") }
        refreshOverlay()
    }
    private fun checkProgress() {
        var current=readScreen()
        if(!current.safe) { say(Guide.next(current)); return }
        if(nextAction!="retry") {
            lastWritingKey?.let { confirmedFieldKeys.add(it) }
            when {
                lastWritingKey!=null -> taskHistory.add("You: I completed writing in $lastWritingLabel.")
                guidedScreen==current && targetLabel.isNotBlank() -> taskHistory.add("You: I tried the last instruction but the screen is unchanged. Check the result or guide another safe route.")
                targetLabel.isNotBlank() -> taskHistory.add("You: I completed the last instruction. Please give the next step.")
            }
            while(taskHistory.size>6) taskHistory.removeAt(0)
            current=readScreen()
        }
        if(current.safe) sendQuestion(current,userGoal,verifyResult=true) else say(Guide.next(current))
    }
    fun refreshOverlay() {
        if(!active) return
        overlay?.let { wm.removeView(it) }; overlay=null
        removeHighlight()
        if(voiceVisible) return
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; background=Ui.bg(Ui.cream,Ui.dp(context,24).toFloat()); elevation=Ui.dp(this@AmelivoService,8).toFloat(); setPadding(Ui.dp(context,8),Ui.dp(context,6),Ui.dp(context,8),Ui.dp(context,8)) }
        val dimensions=overlaySpace()
        overlayHeight=dimensions.second
        val lp=WindowManager.LayoutParams(if(panel) (dimensions.first-Ui.dp(this,16)).coerceAtMost(Ui.dp(this,if(compact) 280 else 370)) else Ui.dp(this,206), -2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.LEFT; x=this@AmelivoService.x; y=this@AmelivoService.y }
        val avatar=Ui.button(this,if(quietHint) "Amelivo · Need a hand?" else if(panel) "Amelivo · Hide help" else "Amelivo · Tap for help",true) { panel=!panel; more=false; quietHint=false; refreshOverlay() }
        avatar.minHeight=Ui.dp(this,44); avatar.textSize=16f*Ui.scale(this); avatar.setPadding(Ui.dp(this,8),0,Ui.dp(this,8),0)
        if(!panel) avatar.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_milo,0,0,0)
        var downX=0f; var downY=0f; var startX=0; var startY=0; var dragged=false
        val drag=android.view.View.OnTouchListener { view,event ->
            when(event.action) {
                MotionEvent.ACTION_DOWN -> { downX=event.rawX; downY=event.rawY; startX=lp.x; startY=lp.y; dragged=false; true }
                MotionEvent.ACTION_MOVE -> { val dx=(event.rawX-downX).toInt(); val dy=(event.rawY-downY).toInt(); if(kotlin.math.abs(dx)+kotlin.math.abs(dy)>Ui.dp(this,8)) dragged=true; if(dragged) { moved=true; lp.x=(startX+dx).coerceIn(0,(dimensions.first-box.width).coerceAtLeast(0)); lp.y=(startY+dy).coerceIn(0,(dimensions.second-box.height).coerceAtLeast(0)); x=lp.x; y=lp.y; wm.updateViewLayout(box,lp) }; true }
                MotionEvent.ACTION_UP -> { if(!dragged) view.performClick(); true }
                else -> false
            }
        }
        avatar.setOnTouchListener(drag)
        if(panel) {
            val greeting=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
            greeting.addView(CompanionView(this,busy).apply { setOnTouchListener(drag); setOnClickListener { panel=false; more=false; refreshOverlay() } },LinearLayout.LayoutParams(Ui.dp(this,if(compact) 44 else 52),Ui.dp(this,if(compact) 44 else 52)))
            greeting.addView(avatar,LinearLayout.LayoutParams(0,Ui.dp(this,44),1f)); box.addView(greeting)
        } else box.addView(avatar)
        if(panel) {
            val caption=when {
                finishingTask -> "Task complete"
                busy || overviewPending -> "Checking…"
                screen.key=="paused" -> "Screen is private"
                screen.key=="permission" -> "Permission needed"
                awaitingLaunch || nextAction=="clarify" -> "A question for you"
                nextAction=="retry" -> "Couldn’t check the screen"
                taskActive -> "Next step"
                else -> "How can I help?"
            }
            if(!compact) box.addView(Ui.text(this,caption,13f,true).apply { setPadding(Ui.dp(context,8),0,0,0) })
            val message=ScrollView(this).apply { addView(Ui.text(this@AmelivoService,last,if(compact) 17f else 19f,true).apply { setPadding(Ui.dp(context,8),0,Ui.dp(context,8),0) }) }
            box.addView(message,LinearLayout.LayoutParams(-1,Ui.dp(this,if(compact) 64 else if(more) 80 else 72)))
            val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            fun quick(label:String,primary:Boolean=false,run:()->Unit) { actions.addView(Ui.button(this,label,primary,run).apply { textSize=16f*Ui.scale(context); minHeight=Ui.dp(context,48); setPadding(4,4,4,4); if(label=="Stop") contentDescription="Stop assistance" },LinearLayout.LayoutParams(0,-2,if(primary) 2f else 1f).apply { marginEnd=Ui.dp(this@AmelivoService,4) }) }
            when {
                finishingTask || busy || overviewPending -> Unit
                screen.key=="permission" -> quick("Allow this app",true) { consentApp() }
                screen.key=="paused" -> Unit
                awaitingLaunch || nextAction=="clarify" -> quick("Reply",true) { compose() }
                taskActive -> quick(when(nextAction) { "retry" -> "Try again"; "scroll", "gesture" -> "Check screen"; else -> "I did it" },true) { checkProgress() }
                screen.isBookingDemo -> quick(if(demoAi) "Next step" else "Guide me",true) {
                    screen=readScreen(); if(screen.isBookingDemo) { if(demoAi) sendQuestion(screen,demoQuestion(),true) else consentDemoAi() }
                }
                else -> quick("Ask for help",true) { if(userGoal.isNotBlank()) review(userGoal) else compose() }
            }
            quick(if(more) "Less" else "More") { more=!more; refreshOverlay() }
            quick("Stop") { stopSession() }
            box.addView(actions)
        }
        val stop=Ui.button(this,"Stop assistance") { stopSession() }.apply { minHeight=Ui.dp(context,44); textSize=16f*Ui.scale(context); setPadding(4,2,4,2) }
        if(!panel && screen.key=="paused") box.addView(Ui.text(this,"Private screen protected",13f,true))
        if(!panel) box.addView(stop)
        if(panel && more) {
            // Put the stop control outside the scroll area so it is always available.
            val scroll=ScrollView(this)
            val body=Ui.column(this)
            body.action("Speak") { screen=readScreen(); if(screen.safe) beginVoice() else if(screen.key=="permission") consentApp() else say(Guide.next(screen)) }
            body.action(if(compact) "Bigger" else "Smaller") { compact=!compact; more=false; refreshOverlay() }
            body.copy("Drag the Amelivo header to move this card.",16f)
            if(taskActive) {
                body.copy("Our goal: $userGoal",16f)
                body.action("Finish this guidance") { requestVersion++; ai?.cancel(); busy=false; taskActive=false; overviewPending=false; say("I’m here if you need something else.") }
            }
            body.action("Start a new task") { compose() }
            body.action("That didn’t work · Try another way") {
                screen=readScreen()
                if(screen.safe) {
                    confirmedFieldKeys.clear()
                    taskHistory.add("You: The last suggestion did not work: "+last.take(120))
                    while(taskHistory.size>6) taskHistory.removeAt(0)
                    sendQuestion(screen,(if(userGoal.isBlank()) "Help with this screen." else userGoal)+" The last path failed. Try another way; do not repeat the last suggestion.")
                } else say(Guide.next(screen))
            }
            body.action("Move help to the bottom") { moved=false; more=false; refreshOverlay() }
            if(screen.key=="permission") body.action("Allow this app for this session",true) { consentApp() }
            if(screen.key=="external") body.copy("AI help • ${AiConfig.destination(this)}. AI can make mistakes.",14f)
            if(busy) body.action("Cancel question") { requestVersion++; ai?.cancel(); busy=false; say("Question cancelled.") }
            body.action("Ask a question") { screen=readScreen(); if(screen.safe) compose() else if(screen.key=="permission") consentApp() else say(Guide.next(screen)) }
            if(!voiceReady) body.copy("Voice unavailable. Guidance is shown here. Install an English offline voice in Android text-to-speech settings.",14f)
            body.action("Help me with this screen",true) {
                screen=readScreen()
                if(screen.isBookingDemo) consentDemoAi() else if(screen.key=="external") { if(userGoal.isNotBlank()) review(userGoal+" What is the next step on this screen?") else compose() } else if(screen.key=="permission") consentApp() else say(Guide.next(screen))
            }
            body.action("What happens if I tap this?") {
                screen=readScreen(); val choices=if(screen.key=="external") screen.controls.take(40) else Guide.explainable(screen)
                if(!screen.safe || choices.isEmpty()) say(Guide.next(screen))
                else showChoice("Which visible control?",choices) { label -> screen=readScreen(); if(screen.key=="external") review("What happens if I tap ‘$label’?") else say(Guide.explain(screen,label)) }
            }
            body.action("I don’t understand") { simplerExplanation() }
            body.action("Go back") { screen=readScreen(); say(if(!screen.safe) Guide.next(screen) else if("Go back" in screen.labels) "Hide my help card, then tap ‘Go back’ in the app." else "Hide my help card, then use Android’s Back button if you want to leave this screen.") }
            body.action("Ask a person") { say("You can ask someone you trust to sit with you. Amelivo will not contact anyone. Tap Stop assistance if you want to stop sharing.") }
            body.action(if(muted) "Unmute" else "Mute") { muted=!muted; if(muted) tts?.stop(); refreshOverlay() }
            body.action("Repeat") { screen=readScreen(); if(!screen.safe) say(Guide.next(screen)) else say(last) }
            body.action("Speaking speed") { showChoice("Speaking speed",listOf("Slow","Regular","Faster")) { choice -> speed=when(choice) { "Slow" -> 0.7f; "Regular" -> 0.85f; else -> 1.05f }; tts?.setSpeechRate(speed); refreshOverlay() } }
            body.copy("Voice speed: ${if(speed<0.8f) "Slow" else if(speed<1f) "Regular" else "Faster"}",15f)
            body.copy("If you like, I can offer a quiet nudge after a pause. Take all the time you need.",15f)
            body.action(if(proactive) "Turn quiet suggestions off" else "Allow quiet suggestions this session") { proactive=!proactive; changedAt=SystemClock.elapsedRealtime(); offered=false; quietHint=false; refreshOverlay() }
            if(screen.app!=packageName && screen.app !in privateApps) body.action("Keep this app private") { privateApps.add(screen.app); allowedApps.remove(screen.app); requestVersion++; ai?.cancel(); screen=readScreen(); say("This app is private for the rest of this session. I’ll stay with you in your other apps.") }
            scroll.addView(body)
            box.addView(scroll,LinearLayout.LayoutParams(-1,(resources.displayMetrics.heightPixels*0.24).toInt()))
        }
        // Keep an expanded panel, including its stop button, inside the display.
        overlay=box; wm.addView(box,lp)
        box.post {
            if(overlay===box && active) {
                val location=IntArray(2); box.getLocationOnScreen(location)
                val originalX=lp.x; val originalY=lp.y
                lp.x=(if(moved) x else if(panel && !compact) Ui.dp(this,8) else dimensions.first-box.width-Ui.dp(this,8)).coerceIn(0,(dimensions.first-box.width).coerceAtLeast(0))
                lp.y=(if(moved) y else dimensions.second-box.height-Ui.dp(this,8)).coerceIn(0,(dimensions.second-box.height).coerceAtLeast(0))
                // Do not cover the control we have just asked the person to use.
                // A collapsed helper can otherwise obscure an app's floating Create button.
                if(!moved) targetBounds[targetLabel]?.let { target ->
                    fun boundsAt(px:Int,py:Int)=Rect(location[0]+px-originalX,location[1]+py-originalY,location[0]+px-originalX+box.width,location[1]+py-originalY+box.height)
                    if(Rect.intersects(boundsAt(lp.x,lp.y),target)) {
                        val left=Ui.dp(this,8)
                        if(!Rect.intersects(boundsAt(left,lp.y),target)) lp.x=left
                        else lp.y=Ui.dp(this,8)
                    }
                }
                x=lp.x; y=lp.y; wm.updateViewLayout(box,lp)
            }
        }
        if(panel && !more && screen.safe && !busy) showHighlight()
    }
    private fun overlaySpace():Pair<Int,Int> {
        if(Build.VERSION.SDK_INT>=30) try {
            val metrics=wm.maximumWindowMetrics
            val bars=metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
            val keyboard=windows.firstOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { window -> Rect().also { window.getBoundsInScreen(it) } }
            val height=metrics.bounds.height()-bars.top-bars.bottom
            return (metrics.bounds.width()-bars.left-bars.right) to (if(keyboard!=null && !keyboard.isEmpty && keyboard.top>bars.top) minOf(height,keyboard.top-bars.top) else height)
        } catch(_:Exception) {}
        return resources.displayMetrics.widthPixels to resources.displayMetrics.heightPixels
    }
    private fun removeHighlight() { highlight?.let { try { wm.removeView(it) } catch(_:Exception) {} }; highlight=null }
    private fun showHighlight() {
        val rect=targetBounds[targetLabel] ?: return
        if(rect.isEmpty || rect.width()<8 || rect.height()<8) return
        val outline=android.view.View(this).apply {
            importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background=android.graphics.drawable.GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT); cornerRadius=Ui.dp(this@AmelivoService,18).toFloat(); setStroke(Ui.dp(this@AmelivoService,3),android.graphics.Color.rgb(193,139,38)) }
        }
        val p=WindowManager.LayoutParams(rect.width()+8,rect.height()+8,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.LEFT; x=rect.left-4; y=rect.top-4 }
        highlight=outline; wm.addView(outline,p)
    }
    private fun demoQuestion()="Help me finish this ${if(screen.key.contains(":flight:")) "flight" else "train"} booking. Give me one gentle next step for the current screen."
    private fun consentDemoAi() {
        if(!screen.isBookingDemo) return
        if(demoAi) { sendQuestion(screen,demoQuestion(),true); return }
        overlayDialog(AlertDialog.Builder(this).setTitle("Would you like step-by-step help?")
            .setMessage("Amelivo will send Daytrip’s visible journey details and button labels to ${AiConfig.destination(this)} after each step. I’ll give one short instruction while you make the taps.\n\nThis permission applies only to Daytrip, until you stop assistance. Other apps still ask before each question.")
            .setPositiveButton("Start AI guidance") { d,_ -> d.dismiss(); demoAi=true; handler.postDelayed({ if(active) { screen=readScreen(); if(screen.isBookingDemo) sendQuestion(screen,demoQuestion(),true) } },400) }
            .setNegativeButton("Use saved guidance") { _,_ -> say(Guide.next(screen)) }.setNeutralButton("Stop assistance") { _,_ -> stopSession() })
    }
    private fun showChoice(title:String, choices:List<String>, selected:(String)->Unit) {
        val dialog=AlertDialog.Builder(this).setTitle(title).setItems(choices.toTypedArray()) { dialogInterface,which ->
            dialogInterface.dismiss()
            // The dialog itself is no longer the active window before checking the task.
            handler.postDelayed({ if(active) selected(choices[which]) },350)
        }.setNegativeButton("Cancel",null).setNeutralButton("Stop assistance") { _,_ -> stopSession() }.create()
        choiceDialog?.dismiss(); choiceDialog=dialog
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        dialog.show()
    }
    private fun overlayDialog(builder:AlertDialog.Builder):AlertDialog {
        choiceDialog?.dismiss()
        return builder.create().also { choiceDialog=it; it.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY); it.show() }
    }
    private fun consentApp() {
        val pkg=readScreen().app
        if(pkg==packageName || ScreenPolicy.blockedPackage(pkg)) { say(Guide.PAUSED); return }
        val appName=try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg,0)).toString() } catch(_:Exception) { "the app on your screen" }
        overlayDialog(AlertDialog.Builder(this).setTitle("Read this app for this session?")
            .setMessage("Amelivo can read visible words and buttons in $appName until you stop sharing. Questions go to ${AiConfig.destination(this)} only after you review and send.\n\nKeep private details to yourself. Passwords, card entry, banking, medical records and private messages are not read when detected.")
            .setPositiveButton("Allow for this session") { d,_ -> d.dismiss(); allowedApps.add(pkg); handler.postDelayed({ if(active) { screen=readScreen(); say(Guide.next(screen)) } },400) }
            .setNegativeButton("Not now",null).setNeutralButton("Stop assistance") { _,_ -> stopSession() })
    }
    private fun compose() {
        val input=EditText(this).apply { hint="What would you like to do?"; textSize=21f; minLines=2; isSaveEnabled=false; filters=arrayOf(android.text.InputFilter.LengthFilter(500)) }
        overlayDialog(AlertDialog.Builder(this).setTitle("Ask Amelivo").setView(input)
            .setPositiveButton("Review question") { d,_ -> val q=input.text.toString().trim(); d.dismiss(); handler.postDelayed({ if(active && q.isNotBlank()) review(q) },400) }
            .setNegativeButton("Cancel",null).setNeutralButton("Stop assistance") { _,_ -> stopSession() })
    }
    private fun simplerExplanation() {
        screen=readScreen()
        if(screen.safe) review("Please explain this guidance more simply, one step at a time: "+last.take(300)) else say(Guide.next(screen))
    }
    private fun review(question:String) {
        val snapshot=readScreen(); screen=snapshot
        if(!snapshot.isBookingDemo && ScreenPolicy.sensitive(listOf(question))) { say(Guide.PAUSED); return }
        val contextQuestion=question
        val disclosure=(if(AiConfig.provider(this)=="ollama") "The AI runs on your computer. " else "The remote AI provider may retain requests under its data policy. ")+"Your recent conversation is included to remember what you mean. Amelivo keeps it only until assistance stops. Starting a guided task also sends supported installed app names so AI can suggest which to open. "
        overlayDialog(AlertDialog.Builder(this).setTitle("Send this question to AI?")
            .setMessage("To: ${AiConfig.destination(this)}\n\n$disclosure No screenshot or audio is sent by Amelivo.\n\nRequest: $contextQuestion\n\nScreen labels:\n${snapshot.labels.joinToString(" · ")}\n\nStart guided task shares visible labels and recent guidance automatically after screen changes, until you confirm completion or stop. Private values remain excluded. AI can make mistakes. You make every tap.")
            .setPositiveButton(if(taskActive) "Send question" else "Start guided task") { d,_ -> d.dismiss(); handler.postDelayed({ if(active) { conversation.user(question); val current=readScreen(); if(!taskActive) startTask(question) else if(awaitingLaunch) startTask((userGoal+" "+question).take(500)) else if(current.safe) sendQuestion(current,contextQuestion) else say(Guide.next(current)) } },400) }
            .apply { if(taskActive) setNeutralButton("New task") { d,_ -> d.dismiss(); handler.postDelayed({ if(active) startTask(question) },400) } }
            .setNegativeButton("Cancel",null))
    }
    private fun sendQuestion(snapshot:Guide.Screen,question:String,demo:Boolean=false,verifyResult:Boolean=false,retryAttempt:Int=0) {
        if(!sameContent(readScreen(),snapshot)) {
            busy=false
            if(taskActive) { guidedScreen=null; say("Checking the new screen…") }
            else say("The screen changed. Ask again to use the current screen.")
            return
        }
        screen=snapshot
        val client=ai ?: return
        if(taskActive) guidedScreen=snapshot
        client.cancel(); val version=++requestVersion; busy=true; nextAction=""; answerSource=""; last=if(demo) Guide.next(snapshot) else "Let me look at this screen with you…"; refreshOverlay()
        val history=taskHistory.toList(); val isTask=taskActive; val checkpoint=taskCheckpoint
        val dialogue=conversation.dialogue(); val requests=conversation.userRequests(); val goal=userGoal
        executor.execute {
            val answer=try { client.call(snapshot,question,history,isTask,verifyResult,checkpoint,dialogue,requests,goal) } catch(_:Exception) { AiClient.Reply("I couldn’t reach the AI. Check the connection on your computer, then try again.") }
            handler.post { if(active && version==requestVersion) { busy=false; val current=readScreen(); if(sameContent(current,snapshot) || answer.target.isNotBlank() && GuidanceContext.sameActions(current,snapshot) && answer.target in current.controls) {
                if(answer.retry && retryAttempt<3) {
                    busy=true
                    say(answer.text)
                    handler.postDelayed({ if(active && version==requestVersion) {
                        val latest=readScreen()
                        if(sameContent(latest,snapshot) || GuidanceContext.sameActions(latest,snapshot)) sendQuestion(latest,question,demo,verifyResult,retryAttempt+1)
                        else { busy=false; guidedScreen=null; refreshOverlay() }
                    } },6000L*(retryAttempt+1))
                    return@post
                }
                targetLabel=answer.target
                nextAction=when {
                    answer.action.isNotBlank() -> answer.action
                    answer.recovery -> "clarify"
                    !answer.fromModel && !answer.visibleGuidance -> "retry"
                    else -> ""
                }
                // During an explicitly started task, a newly verified step must
                // be visible even if the previous card was hidden to make a tap.
                if(isTask && (answer.fromModel || answer.visibleGuidance || answer.recovery)) { panel=true; more=false; quietHint=false }
                if(answer.fromModel && question!=goal) conversation.assistant(answer.text)
                lastWritingKey=if(answer.target in snapshot.fields && (answer.action=="write" || answer.action.isEmpty() && Regex("(?i)\\b(write|type|enter)\\b").containsMatchIn(answer.text))) fieldKeys[answer.target] else null
                lastWritingLabel=answer.target
                if(taskActive && answer.fromModel) {
                    if(answer.progress.isNotBlank() && answer.evidence.isNotEmpty()) taskCheckpoint=answer.progress
                    taskHistory.add("Amelivo: "+answer.text.take(190)); while(taskHistory.size>6) taskHistory.removeAt(0)
                }
                answerSource=if(answer.fromModel) "AI guidance · check before you tap" else if(answer.visibleGuidance) "Visible-screen guidance" else if(answer.recovery) "Let’s try another way" else if(demo) "Saved guidance · AI unavailable" else "Connection help"
                guideSerial++
                if((verifyResult || isTask) && answer.fromModel && answer.status=="complete" && answer.target.isBlank() && answer.evidence.isNotEmpty()) {
                    taskActive=false; finishingTask=true; targetLabel=""; removeHighlight(); answerSource="Task finished"
                    say("All done. "+answer.text)
                    handler.postDelayed({ if(active && finishingTask) stopSession() },if(voiceReady && !muted) 30000 else 10000)
                    return@post
                }
                if(demo && !answer.fromModel) { targetLabel=Guide.target(snapshot).orEmpty(); say(Guide.next(snapshot)) }
                else say(if(answer.retry) "The AI is still busy. Try again when you’re ready." else answer.text)
            } else say("The screen changed. Please ask again on the current screen.") } }
        }
    }
    private fun beginVoice() {
        voiceScreen=screen; voiceVisible=true; tts?.stop(); refreshOverlay()
        startActivity(Intent(this,VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
    }
    fun voiceReturned(question:String?) {
        val original=voiceScreen; voiceScreen=null; voiceVisible=false
        handler.postDelayed({ if(active) { screen=readScreen(); refreshOverlay(); if(question!=null && original!=null && sameContent(original,screen)) review(question) else if(question!=null) say("The screen changed while you spoke. Please ask again on the screen you want help with.") } },500)
    }
    private fun sameContent(a:Guide.Screen,b:Guide.Screen)=a==b
}

class StopReceiver:BroadcastReceiver() { override fun onReceive(context:Context,intent:Intent) { AmelivoService.instance?.stopSession() } }
