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
import android.graphics.Color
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
    // Agent mode: the gateway keeps the plan, notes and failure count for this task.
    private var agentSession=""
    private var agentApps:Map<String,String> = emptyMap()
    private fun agentMode()=getSharedPreferences("preferences",0).getBoolean("agent_mode",true)
    private fun endAgent() {
        val old=agentSession; val client=ai; agentSession=""
        if(old.isNotEmpty() && client!=null) executor.execute { client.agentEnd(old) }
    }
    private fun launcherApps():Map<String,String> = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
        .filter { it.activityInfo.packageName!=packageName && !ScreenPolicy.blockedPackage(it.activityInfo.packageName) && !ScreenPolicy.sensitive(listOf(it.loadLabel(packageManager).toString())) }
        .take(60).associate { it.activityInfo.packageName to it.loadLabel(packageManager).toString().take(80) }
    private data class SliderBaseline(val app:String,val label:String,val position:Int)
    private var sliderBaseline:SliderBaseline?=null
    fun setGoal(goal:String) { endAgent(); requestVersion++; ai?.cancel(); busy=false; answerSource=""; nextAction=""; targetLabel=""; userGoal=goal.take(300); taskCheckpoint=""; taskHistory.clear(); confirmedFieldKeys.clear(); lastWritingKey=null; sliderBaseline=null; taskActive=false; finishingTask=false; overviewPending=false; awaitingLaunch=false; guidedScreen=null }
    fun askTask() { compose(newTask=true) }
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
        val apps=launcherApps(); agentApps=apps
        val dialogue=conversation.dialogue()
        if(agentMode()) {
            executor.execute {
                val turn=try { client.agentStart(goal,apps,dialogue) } catch(_:Exception) { null }
                handler.post { if(active && taskActive && version==requestVersion) {
                    if(turn==null || turn.tool !in listOf("open_app","ask_user")) {
                        // No plan: continue on whatever app the person opens.
                        overviewPending=false; changedAt=SystemClock.elapsedRealtime()
                        say(turn?.reply?.text?.takeIf { it.isNotBlank() } ?: "Open the app you want to use, and I’ll help with each screen.")
                        return@post
                    }
                    if(turn.session.isNotEmpty()) agentSession=turn.session
                    if(turn.tool=="ask_user") { overviewPending=false; awaitingLaunch=true; conversation.assistant(turn.reply.text); say(turn.reply.text); return@post }
                    taskHistory.add("Plan: "+turn.summary.replace('\n',' ').take(190))
                    showLaunchSheet(turn.summary,turn.launch,apps,goal) { cancelTaskStart() }
                } }
            }
            return
        }
        executor.execute {
            val plan=try { client.plan(goal,apps,dialogue) } catch(_:Exception) { null }
            val reply=try { client.call(Guide.Screen("overview",emptySet(),true,packageName),"OVERVIEW: $goal") } catch(_:Exception) { AiClient.Reply("Open the app or website you want to use. We’ll work through it one step at a time.") }
            handler.post { if(active && taskActive && version==requestVersion) {
                taskHistory.add("Overview: "+reply.text.take(190))
                if(plan?.clarification?.isNotBlank()==true) { overviewPending=false; awaitingLaunch=true; conversation.assistant(plan.clarification); say(plan.clarification); return@post }
                showLaunchSheet(reply.text,plan,apps,goal) { cancelTaskStart() }
            } }
        }
    }
    /** The plan sheet. Nothing opens until the person taps "Let’s begin". */
    private fun showLaunchSheet(summary:String,plan:AiClient.LaunchPlan?,apps:Map<String,String>,goal:String,cancel:()->Unit) {
                val destination=when(plan?.website) { "sbb" -> "SBB website"; "swiss" -> "SWISS website"; "search" -> "Google Search: ${plan.result}"; else -> apps[plan?.app] }
                say(summary)
                val sheet=Ui.sheet(this,"Here’s the idea",null,true)
                    .content(Ui.text(this,summary,19f))
                    .content(Ui.chip(this,"I’ll remember: $goal",Ui.sunSoft,Ui.ink).apply { layoutParams=LinearLayout.LayoutParams(-2,-2).apply { topMargin=Ui.dp(this@AmelivoService,8) } })
                    .content(Ui.mutedText(this,if(destination!=null) "I’ll open $destination, then guide you on its screen." else "Open your app, and I’ll help with each screen.").apply { setPadding(0,Ui.dp(context,12),0,0) })
                    .action("Let’s begin",Ui.Style.PRIMARY) {
                        overviewPending=false
                        val url=when(plan?.website) { "sbb" -> "https://www.sbb.ch/en/"; "swiss" -> "https://www.swiss.com/ch/en/homepage"; "search" -> "https://www.google.com/search?q="+java.net.URLEncoder.encode(plan.result,"UTF-8"); else -> null }
                        val intent=if(url!=null) Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)) else plan?.app?.takeIf { it in apps }?.let { packageManager.getLaunchIntentForPackage(it) }
                        if(intent!=null) try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); say("I’ve opened ${destination ?: "your app"}. Let’s look at the next step.") } catch(_:Exception) { say("I couldn’t open it. Please open the app, and I’ll guide you there.") }
                        changedAt=SystemClock.elapsedRealtime(); guidedScreen=null
                    }
                    .footer("Cancel" to cancel)
                    .onCancel(cancel)
                overlayDialog(sheet)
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
    private var choiceDialog:Dialog?=null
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
            val waitingForSlider = sliderBaseline?.let { it.app==screen.app && it.label !in screen.sliderPositions } == true
            if(taskActive && !overviewPending && !awaitingLaunch && screen.safe && !busy && !waitingForSlider && SystemClock.elapsedRealtime()-changedAt>=1800 && guidedScreen?.let { sameContent(it,screen) } != true) {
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
            overlayDialog(Ui.sheet(this,"Let Amelivo help here?","Amelivo can read visible words and buttons while you use apps. Editable and password values are left out. AI help uses "+AiConfig.destination(this)+". You make every tap. Stop assistance ends reading; the pinned button stays ready.",true)
                .action("Agree and start",Ui.Style.PRIMARY) { getSharedPreferences("preferences",0).edit().putBoolean("sharing_explained",true).apply(); startPinnedSession() }
                .footer("Not now" to {}))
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
            val sliders=mutableSetOf<String>()
            val sliderPositions=mutableMapOf<String,Int>()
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
                    val adjustable = node.className?.toString() == "android.widget.SeekBar" ||
                        (node.rangeInfo != null && node.actionList.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id })
                    if(!adjustable && node.isScrollable && node.actionList.any { it.id==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id }) canScrollForward=true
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
                        val slider=adjustable && raw==description.ifBlank { node.text?.toString().orEmpty() }
                        if((node.isClickable || node.isEditable || slider) && value==normalized && node.isEnabled) {
                            val r=Rect(); node.getBoundsInScreen(r); control(value,r)
                            if(slider && value in controls) {
                                sliders.add(value)
                                node.rangeInfo?.let { range ->
                                    val fraction=(range.current-range.min)/(range.max-range.min)
                                    if(range.max>range.min && fraction.isFinite() && fraction in 0f..1f) {
                                        sliderPositions[value]=Math.round(fraction*100)
                                    }
                                }
                            }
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
            val verifiedPositions=sliderPositions.filterKeys { it in controls }
            if(pkg==packageName || trustedDemo) return Guide.recognize(pkg,labels).copy(labels=labels,controls=controls,fields=fields,confirmedFields=confirmed.intersect(fields),canScrollForward=canScrollForward,sliders=sliders.intersect(controls),sliderPositions=verifiedPositions)
            return Guide.Screen(if(labels.isEmpty()) "unknown" else "external",labels,labels.isNotEmpty(),pkg,controls,fields,confirmed.intersect(fields),canScrollForward,sliders.intersect(controls),verifiedPositions)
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
        endAgent()
        active=false; finishingTask=false; awaitingLaunch=false; overviewPending=false; nextAction=""; taskCheckpoint=""; sliderBaseline=null; conversation.clear(); handler.removeCallbacksAndMessages(null)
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
        val baseline=sliderBaseline
        if(baseline!=null && baseline.app==current.app && baseline.label !in current.sliderPositions && nextAction in setOf("", "adjust", "adjust_check")) {
            nextAction="adjust_check"
            say("Keep the ‘${baseline.label}’ slider visible, then tap Check screen.")
            return
        }
        val verifyingWithAgent=taskActive && !current.isBookingDemo && agentMode()
        if(nextAction!="retry" && !verifyingWithAgent) {
            lastWritingKey?.let { confirmedFieldKeys.add(it) }
            when {
                lastWritingKey!=null -> taskHistory.add("You: I completed writing in $lastWritingLabel.")
                guidedScreen==current && targetLabel.isNotBlank() -> taskHistory.add("You: I tried the last instruction but the screen is unchanged. Check the result or guide another safe route.")
                targetLabel.isNotBlank() -> taskHistory.add("You: I completed the last instruction. Please give the next step.")
            }
            while(taskHistory.size>6) taskHistory.removeAt(0)
            current=readScreen()
        }
        val outcome=if(nextAction=="retry") "" else "check"
        if(current.safe) sendQuestion(current,userGoal,verifyResult=true,outcome=outcome) else say(Guide.next(current))
    }
    fun refreshOverlay() {
        if(!active) return
        overlay?.let { wm.removeView(it) }; overlay=null
        removeHighlight()
        if(voiceVisible) return
        val c=this
        val box=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; background=Ui.outlined(context,Color.WHITE,28); elevation=Ui.dp(c,10).toFloat()
            setPadding(Ui.dp(c,14),Ui.dp(c,12),Ui.dp(c,14),Ui.dp(c,14))
        }
        val dimensions=overlaySpace()
        overlayHeight=dimensions.second
        val lp=WindowManager.LayoutParams(if(panel) (dimensions.first-Ui.dp(this,16)).coerceAtMost(Ui.dp(this,if(compact) 300 else 380)) else -2, -2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.LEFT; x=this@AmelivoService.x; y=this@AmelivoService.y }
        val avatar=Ui.textButton(this,if(panel) "Amelivo" else if(quietHint) "Need help?" else "Show help") { panel=!panel; more=false; quietHint=false; refreshOverlay() }
        avatar.contentDescription=if(panel) "Amelivo help, drag to move" else "Show help"
        avatar.minHeight=Ui.dp(this,48); avatar.gravity=Gravity.CENTER_VERTICAL or Gravity.START
        avatar.textSize=(if(panel) 19f else 18f)*Ui.scale(this); avatar.typeface=Ui.medium
        avatar.setPadding(Ui.dp(this,8),0,Ui.dp(this,12),0); avatar.setTextColor(Ui.ink)
        var downX=0f; var downY=0f; var startX=0; var startY=0; var dragged=false
        val drag=android.view.View.OnTouchListener { view,event ->
            when(event.action) {
                MotionEvent.ACTION_DOWN -> { downX=event.rawX; downY=event.rawY; startX=lp.x; startY=lp.y; dragged=false; view.isPressed=true; true }
                MotionEvent.ACTION_MOVE -> { val dx=(event.rawX-downX).toInt(); val dy=(event.rawY-downY).toInt(); if(kotlin.math.abs(dx)+kotlin.math.abs(dy)>Ui.dp(this,8)) { dragged=true; view.isPressed=false }; if(dragged) { moved=true; lp.x=(startX+dx).coerceIn(0,(dimensions.first-box.width).coerceAtLeast(0)); lp.y=(startY+dy).coerceIn(0,(dimensions.second-box.height).coerceAtLeast(0)); x=lp.x; y=lp.y; wm.updateViewLayout(box,lp) }; true }
                MotionEvent.ACTION_UP -> { view.isPressed=false; if(!dragged) view.performClick(); true }
                MotionEvent.ACTION_CANCEL -> { view.isPressed=false; true }
                else -> false
            }
        }
        avatar.setOnTouchListener(drag)
        val companion=CompanionView(this,busy).apply { setOnTouchListener(drag); setOnClickListener { panel=!panel; more=false; quietHint=false; refreshOverlay() }; background=Ui.circle(Ui.sunSoft) }
        val head=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        head.addView(companion,LinearLayout.LayoutParams(Ui.dp(this,if(panel) 48 else 44),Ui.dp(this,if(panel) 48 else 44)))
        if(!panel) {
            head.addView(avatar,LinearLayout.LayoutParams(-2,Ui.dp(this,48)).apply { marginStart=Ui.dp(c,4) })
            box.addView(head)
            if(screen.key=="paused") box.addView(Ui.chip(this,"Private screen protected",Ui.peach,Ui.stopInk),LinearLayout.LayoutParams(-2,-2).apply { topMargin=Ui.dp(c,6) })
            box.addView(Ui.styled(this,"Stop assistance",Ui.Style.DANGER) { stopSession() }.apply { textSize=16f*Ui.scale(context); minHeight=Ui.dp(context,48); setPadding(Ui.dp(context,14),Ui.dp(context,6),Ui.dp(context,14),Ui.dp(context,6)) },
                LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(c,8) })
        } else {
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
            val (capFill,capInk)=when(caption) {
                "Task complete" -> Ui.successSoft to Ui.success
                "Checking…", "A question for you" -> Ui.sunSoft to Color.rgb(138,90,0)
                "Screen is private", "Couldn’t check the screen", "Permission needed" -> Ui.peach to Ui.stopInk
                else -> Ui.pale to Ui.green
            }
            val names=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            names.addView(avatar,LinearLayout.LayoutParams(-2,Ui.dp(c,if(compact) 48 else 34)))
            if(!compact) names.addView(Ui.chip(this,caption,capFill,capInk).apply { textSize=13f*Ui.scale(context) },LinearLayout.LayoutParams(-2,-2).apply { marginStart=Ui.dp(c,8); bottomMargin=Ui.dp(c,2) })
            head.addView(names,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=Ui.dp(c,6) })
            head.addView(Ui.styled(this,"Hide",Ui.Style.SECONDARY) { panel=false; more=false; refreshOverlay() }.apply {
                contentDescription="Hide help"; textSize=16f*Ui.scale(context); minHeight=Ui.dp(context,48); setPadding(Ui.dp(context,16),Ui.dp(context,4),Ui.dp(context,16),Ui.dp(context,4))
                layoutParams=LinearLayout.LayoutParams(-2,-2)
            })
            box.addView(head)
            // The guidance itself, in a warm speech bubble.
            val bubble=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; background=Ui.bg(Ui.cream,Ui.dp(c,20).toFloat()); setPadding(Ui.dp(c,14),Ui.dp(c,8),Ui.dp(c,14),Ui.dp(c,8)) }
            val message=ScrollView(this).apply { isVerticalScrollBarEnabled=true; addView(Ui.text(this@AmelivoService,last,if(compact) 18f else 20f).apply { setPadding(0,Ui.dp(context,2),0,Ui.dp(context,2)) }) }
            bubble.addView(message,LinearLayout.LayoutParams(-1,Ui.dp(this,((if(compact) 64 else 96)*Ui.scale(this)).toInt().coerceAtMost(160))))
            box.addView(bubble,LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(c,10) })
            if(answerSource.isNotBlank() && !compact) box.addView(Ui.chip(this,answerSource,Color.TRANSPARENT,Ui.muted,if(answerSource.startsWith("AI")) Ui.amber else Ui.green).apply { textSize=13f*Ui.scale(context); setPadding(Ui.dp(context,4),Ui.dp(context,6),0,0) })
            fun main(label:String,run:()->Unit) { box.addView(Ui.button(this,label,true,run).apply { minHeight=Ui.dp(context,if(compact) 54 else 60) }) }
            when {
                finishingTask || busy || overviewPending -> Unit
                screen.key=="permission" -> main("Allow this app") { consentApp() }
                screen.key=="paused" -> Unit
                awaitingLaunch || nextAction=="clarify" -> main("Reply") { compose() }
                taskActive -> main(when(nextAction) { "retry" -> "Try again"; "scroll", "gesture", "adjust_check" -> "Check screen"; else -> "I did it" }) { checkProgress() }
                screen.isBookingDemo -> main(if(demoAi) "Next step" else "Guide me") {
                    screen=readScreen(); if(screen.isBookingDemo) { if(demoAi) sendQuestion(screen,demoQuestion(),true) else consentDemoAi() }
                }
                else -> main("Ask for help") { if(userGoal.isNotBlank()) review(userGoal) else compose() }
            }
            val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            fun quick(label:String,style:Ui.Style,run:()->Unit) {
                val button=Ui.styled(this,label,style,run).apply { textSize=17f*Ui.scale(context); minHeight=Ui.dp(context,52); setPadding(Ui.dp(context,6),Ui.dp(context,4),Ui.dp(context,6),Ui.dp(context,4)); if(label=="Stop") contentDescription="Stop assistance" }
                actions.addView(button,LinearLayout.LayoutParams(0,-2,1f).apply { topMargin=Ui.dp(this@AmelivoService,8); if(actions.childCount>0) marginStart=Ui.dp(this@AmelivoService,8) })
            }
            quick(if(more) "Less" else "More",Ui.Style.SECONDARY) { more=!more; refreshOverlay() }
            quick("Stop",Ui.Style.DANGER) { stopSession() }
            box.addView(actions)
        }
        if(panel && more) {
            val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false }
            val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            fun option(label:String,action:()->Unit) { body.addView(Ui.row(this,label,null) { action() }.apply { minimumHeight=Ui.dp(context,60) }) }
            option("Ask a question") { screen=readScreen(); if(screen.safe) compose() else if(screen.key=="permission") consentApp() else say(Guide.next(screen)) }
            option("Speak") { screen=readScreen(); if(screen.safe) beginVoice() else if(screen.key=="permission") consentApp() else say(Guide.next(screen)) }
            option("Try another way") {
                screen=readScreen()
                if(screen.safe) {
                    confirmedFieldKeys.clear()
                    taskHistory.add("You: The last suggestion did not work: "+last.take(120))
                    while(taskHistory.size>6) taskHistory.removeAt(0)
                    sendQuestion(screen,(if(userGoal.isBlank()) "Help with this screen." else userGoal)+" The last path failed. Try another way; do not repeat the last suggestion.")
                } else say(Guide.next(screen))
            }
            option("Voice & display") { voiceOptions() }
            option("More help") { helpOptions() }
            if(busy) option("Cancel question") { requestVersion++; ai?.cancel(); busy=false; say("Question cancelled.") }
            if(screen.app!=packageName && screen.app !in privateApps) option("Keep this app private") { privateApps.add(screen.app); allowedApps.remove(screen.app); requestVersion++; ai?.cancel(); screen=readScreen(); say("This app is private for the rest of this session.") }
            scroll.addView(body)
            box.addView(scroll,LinearLayout.LayoutParams(-1,(resources.displayMetrics.heightPixels*0.28).toInt()).apply { topMargin=Ui.dp(c,4) })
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
    private fun voiceOptions() {
        val size=if(compact) "Bigger" else "Smaller"
        val sound=if(muted) "Unmute" else "Mute"
        val nudges=if(proactive) "Turn suggestions off" else "Allow quiet suggestions"
        showChoice("Voice & display",listOf(size,sound,"Repeat","Speaking speed","Move help to the bottom",nudges)) { choice ->
            when(choice) {
                size -> { compact=!compact; more=false; refreshOverlay() }
                sound -> { muted=!muted; if(muted) tts?.stop(); refreshOverlay() }
                "Repeat" -> { screen=readScreen(); say(if(screen.safe) last else Guide.next(screen)) }
                "Speaking speed" -> showChoice("Speaking speed",listOf("Slow","Regular","Faster")) { selected -> speed=when(selected) { "Slow" -> 0.7f; "Regular" -> 0.85f; else -> 1.05f }; tts?.setSpeechRate(speed) }
                "Move help to the bottom" -> { moved=false; more=false; refreshOverlay() }
                nudges -> { proactive=!proactive; changedAt=SystemClock.elapsedRealtime(); offered=false; quietHint=false; refreshOverlay() }
            }
        }
    }
    private fun helpOptions() {
        val choices=mutableListOf("Explain this step","Start a new task","Explain a button","Go back","Ask a person")
        if(taskActive) choices.add("Finish this guidance")
        showChoice("More help",choices) { choice ->
            when(choice) {
                "Explain this step" -> simplerExplanation()
                "Start a new task" -> compose(newTask=true)
                "Explain a button" -> {
                    screen=readScreen(); val controls=if(screen.key=="external") screen.controls.take(40) else Guide.explainable(screen)
                    if(!screen.safe || controls.isEmpty()) say(Guide.next(screen))
                    else showChoice("Which button?",controls) { label -> screen=readScreen(); if(screen.key=="external") review("What happens if I tap ‘$label’?") else say(Guide.explain(screen,label)) }
                }
                "Go back" -> { screen=readScreen(); say(if(screen.safe) "Hide this card, then use Android’s Back gesture." else Guide.next(screen)) }
                "Ask a person" -> say("Ask someone you trust to sit with you. You can stop sharing at any time.")
                "Finish this guidance" -> { requestVersion++; ai?.cancel(); busy=false; taskActive=false; overviewPending=false; awaitingLaunch=false; say("What else would you like help with?") }
            }
        }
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
    private var pulse:android.animation.ObjectAnimator?=null
    private fun removeHighlight() { pulse?.cancel(); pulse=null; highlight?.let { try { wm.removeView(it) } catch(_:Exception) {} }; highlight=null }
    private fun showHighlight() {
        val rect=targetBounds[targetLabel] ?: return
        if(rect.isEmpty || rect.width()<8 || rect.height()<8) return
        val pad=Ui.dp(this,6)
        val outline=android.view.View(this).apply {
            importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background=android.graphics.drawable.GradientDrawable().apply { setColor(Color.argb(46,227,155,23)); cornerRadius=Ui.dp(this@AmelivoService,18).toFloat(); setStroke(Ui.dp(this@AmelivoService,4),Ui.amber) }
        }
        val p=WindowManager.LayoutParams(rect.width()+pad*2,rect.height()+pad*2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.LEFT; x=rect.left-pad; y=rect.top-pad }
        highlight=outline; wm.addView(outline,p)
        // A slow breathing glow draws the eye without flashing.
        if(Ui.motionAllowed(this)) pulse=android.animation.ObjectAnimator.ofFloat(outline,android.view.View.ALPHA,1f,0.45f).apply { duration=1100; repeatMode=android.animation.ValueAnimator.REVERSE; repeatCount=android.animation.ValueAnimator.INFINITE; start() }
    }
    private fun demoQuestion()="Help me finish this ${if(screen.key.contains(":flight:")) "flight" else "train"} booking. Give me one gentle next step for the current screen."
    private fun consentDemoAi() {
        if(!screen.isBookingDemo) return
        if(demoAi) { sendQuestion(screen,demoQuestion(),true); return }
        overlayDialog(Ui.sheet(this,"Would you like step-by-step help?","Amelivo will send Daytrip’s visible journey details and button labels to ${AiConfig.destination(this)} after each step. I’ll give one short instruction while you make the taps.\n\nThis permission applies only to Daytrip, until you stop assistance. Other apps still ask before each question.",true)
            .action("Start AI guidance",Ui.Style.PRIMARY) { demoAi=true; handler.postDelayed({ if(active) { screen=readScreen(); if(screen.isBookingDemo) sendQuestion(screen,demoQuestion(),true) } },400) }
            .action("Use saved guidance") { say(Guide.next(screen)) }
            .footer("Stop assistance" to { stopSession() }))
    }
    private fun showChoice(title:String, choices:List<String>, selected:(String)->Unit) {
        val sheet=Ui.sheet(this,title,null,true)
        choices.forEach { choice ->
            sheet.content(Ui.row(this,choice,null) {
                sheet.dismiss()
                // The sheet itself is no longer the active window before checking the task.
                handler.postDelayed({ if(active) selected(choice) },350)
            })
        }
        sheet.footer("Cancel" to {},"Stop assistance" to { stopSession() })
        overlayDialog(sheet)
    }
    private fun overlayDialog(sheet:Ui.Sheet):Dialog {
        choiceDialog?.dismiss()
        return sheet.show().also { choiceDialog=it }
    }
    private fun consentApp() {
        val pkg=readScreen().app
        if(pkg==packageName || ScreenPolicy.blockedPackage(pkg)) { say(Guide.PAUSED); return }
        val appName=try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg,0)).toString() } catch(_:Exception) { "the app on your screen" }
        overlayDialog(Ui.sheet(this,"Read this app for this session?","Amelivo can read visible words and buttons in $appName until you stop sharing. Questions go to ${AiConfig.destination(this)} only after you review and send.",true)
            .content(Ui.mutedText(this,"Keep private details to yourself. Passwords, card entry, banking, medical records and private messages are not read when detected.",16f).apply { setPadding(0,Ui.dp(context,8),0,0) })
            .action("Allow for this session",Ui.Style.PRIMARY) { allowedApps.add(pkg); handler.postDelayed({ if(active) { screen=readScreen(); say(Guide.next(screen)) } },400) }
            .footer("Not now" to {},"Stop assistance" to { stopSession() }))
    }
    private fun compose(newTask:Boolean=false) {
        val replying=taskActive && !newTask
        val sheet=Ui.sheet(this,if(replying) "Your message" else "What would you like to do?",if(replying) null else "Tell me in your own words. I’ll guide you one step at a time.",true)
        val input=Ui.input(this,if(replying) "Type your message…" else "e.g. Help me use Maps").apply {
            isSaveEnabled=false; importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            filters=arrayOf(android.text.InputFilter.LengthFilter(500))
        }
        sheet.content(input)
        if(!replying) {
            sheet.content(Ui.eyebrow(this,"Ideas").apply { setPadding(0,Ui.dp(context,14),0,0) })
            val ideas=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            listOf("Make the text bigger","Send a photo to my family","Find a bus timetable").forEach { idea ->
                ideas.addView(Ui.chip(this,idea,Ui.pale,Ui.green).apply {
                    textSize=16f*Ui.scale(context); minHeight=Ui.dp(context,44); gravity=Gravity.CENTER_VERTICAL; isClickable=true; isFocusable=true
                    setPadding(Ui.dp(context,16),Ui.dp(context,8),Ui.dp(context,16),Ui.dp(context,8))
                    setOnClickListener { input.setText(idea); input.setSelection(idea.length) }
                },LinearLayout.LayoutParams(-2,-2).apply { topMargin=Ui.dp(this@AmelivoService,8) })
            }
            sheet.content(ideas)
        }
        sheet.action("Continue",Ui.Style.PRIMARY,keepOpen=true) {
            val q=input.text.toString().trim()
            if(q.isNotBlank()) { sheet.dismiss(); handler.postDelayed({ if(active) review(q,newTask) },400) }
        }
        val next=sheet.lastAction!!
        next.contentDescription="Continue to review"
        Ui.setEnabled(next,false)
        input.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { Ui.setEnabled(next,!s.isNullOrBlank()) }
            override fun afterTextChanged(s:android.text.Editable?) {}
        })
        sheet.footer("Cancel" to {},"Stop assistance" to { stopSession() })
        overlayDialog(sheet)
    }
    private fun simplerExplanation() {
        screen=readScreen()
        if(screen.safe) review("Please explain this guidance more simply, one step at a time: "+last.take(300)) else say(Guide.next(screen))
    }
    private fun review(question:String,newTask:Boolean=false) {
        val snapshot=readScreen(); screen=snapshot
        if(!snapshot.isBookingDemo && ScreenPolicy.sensitive(listOf(question))) { say(Guide.PAUSED); return }
        val contextQuestion=question
        val sheet=Ui.sheet(this,"Ready to send?",null,true)
        val quote=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; background=Ui.bg(Ui.pale,Ui.dp(context,20).toFloat()); setPadding(Ui.dp(context,18),Ui.dp(context,10),Ui.dp(context,18),Ui.dp(context,12)) }
        quote.addView(Ui.text(this,question,21f,true))
        sheet.content(quote.apply { layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(this@AmelivoService,6) } })
        sheet.content(Ui.chip(this,"To ${AiConfig.destination(this)}",Ui.sunSoft,Ui.ink).apply { layoutParams=LinearLayout.LayoutParams(-2,-2).apply { topMargin=Ui.dp(this@AmelivoService,12) } })
        sheet.content(Ui.mutedText(this,"Shares visible screen text while help is on. You can stop anytime.",16f).apply { setPadding(0,Ui.dp(context,10),0,0) })
        val policy=if(AiConfig.provider(this)=="ollama") "The AI runs on your computer." else "The remote AI provider may retain requests under its data policy."
        val shared=Ui.text(this,"$policy\n\nYour message and recent conversation are included. Conversation stays in Amelivo only until you stop. App names may help choose where to start. Password and input values are left out. No screenshot or audio is sent. AI can make mistakes.\n\nScreen text:\n"+snapshot.labels.joinToString("\n"),15f).apply {
            visibility=android.view.View.GONE; setTextColor(Ui.muted); background=Ui.bg(Ui.cream,Ui.dp(context,16).toFloat()); setPadding(Ui.dp(context,14),Ui.dp(context,10),Ui.dp(context,14),Ui.dp(context,10))
        }
        val details=Ui.textButton(this,"View shared screen text") {}.apply { gravity=Gravity.CENTER_VERTICAL or Gravity.START; setPadding(0,Ui.dp(context,6),Ui.dp(context,14),Ui.dp(context,6)) }
        details.setOnClickListener { val opening=shared.visibility!=android.view.View.VISIBLE; shared.visibility=if(opening) android.view.View.VISIBLE else android.view.View.GONE; details.text=if(opening) "Hide screen text" else "View shared screen text" }
        sheet.content(details); sheet.content(shared)
        sheet.action(if(taskActive && !newTask) "Send question" else "Start guided task",Ui.Style.PRIMARY) { handler.postDelayed({ if(active) { val current=readScreen(); if(newTask || !taskActive) startTask(question) else { conversation.user(question); if(awaitingLaunch) startTask((userGoal+" "+question).take(500)) else if(current.safe) sendQuestion(current,contextQuestion) else say(Guide.next(current)) } } },400) }
        if(taskActive && !newTask) sheet.action("New task") { handler.postDelayed({ if(active) startTask(question) },400) }
        sheet.footer("Cancel" to {})
        overlayDialog(sheet)
    }
    private fun sendQuestion(snapshot:Guide.Screen,question:String,demo:Boolean=false,verifyResult:Boolean=false,retryAttempt:Int=0,outcome:String="") {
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
        val beforeAdjustment=sliderBaseline?.takeIf { it.app==snapshot.app && it.label in snapshot.sliderPositions }?.let { it.label to it.position }
        val useAgent=isTask && !demo && agentMode(); val session=agentSession; val apps=agentApps
        val event=when { verifyResult && outcome.isNotEmpty() -> "tool_result"; question!=goal -> "user_message"; else -> "screen" }
        executor.execute {
            val agentTurn=if(useAgent) try { client.agentStep(session,event,snapshot,goal,history,checkpoint,dialogue,requests,apps,outcome,if(event=="user_message") question else "") } catch(_:Exception) { null } else null
            val answer=if(useAgent) agentTurn?.reply ?: AiClient.Reply("I couldn’t reach the AI. Check the connection on your computer, then try again.")
                else try { client.call(snapshot,question,history,isTask,verifyResult,checkpoint,dialogue,requests,goal,beforeAdjustment) } catch(_:Exception) { AiClient.Reply("I couldn’t reach the AI. Check the connection on your computer, then try again.") }
            handler.post { if(active && version==requestVersion) { busy=false
                if(agentTurn!=null && agentTurn.session.isNotEmpty()) agentSession=agentTurn.session
                if(agentTurn!=null && agentTurn.tool=="open_app" && taskActive) {
                    // The agent re-planned: offer another app or website. "Cancel" keeps guiding here.
                    overviewPending=true; targetLabel=""; removeHighlight()
                    taskHistory.add("Plan: "+agentTurn.summary.replace('\n',' ').take(190)); while(taskHistory.size>6) taskHistory.removeAt(0)
                    showLaunchSheet(agentTurn.summary,agentTurn.launch,apps,goal) { overviewPending=false; changedAt=SystemClock.elapsedRealtime(); guidedScreen=null; say("Okay. Let’s keep going on this screen.") }
                    return@post
                }
                val current=readScreen(); if(sameContent(current,snapshot) || answer.target.isNotBlank() && GuidanceContext.sameActions(current,snapshot) && answer.target in current.controls) {
                if(answer.retry && retryAttempt<3) {
                    busy=true
                    say(answer.text)
                    handler.postDelayed({ if(active && version==requestVersion) {
                        val latest=readScreen()
                        if(sameContent(latest,snapshot) || GuidanceContext.sameActions(latest,snapshot)) sendQuestion(latest,question,demo,verifyResult,retryAttempt+1,outcome)
                        else { busy=false; guidedScreen=null; refreshOverlay() }
                    } },6000L*(retryAttempt+1))
                    return@post
                }
                targetLabel=answer.target
                if(!useAgent && answer.action=="adjust" && (sliderBaseline?.app!=snapshot.app || sliderBaseline?.label!=answer.target)) {
                    sliderBaseline=snapshot.sliderPositions[answer.target]?.let { SliderBaseline(snapshot.app,answer.target,it) }
                } else if(answer.action in setOf("tap","write")) sliderBaseline=null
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
                if((verifyResult || isTask) && (answer.fromModel || answer.visibleGuidance) && answer.status=="complete" && answer.target.isBlank() && answer.evidence.isNotEmpty()) {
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
