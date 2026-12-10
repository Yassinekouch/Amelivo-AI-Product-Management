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
import android.view.View.MeasureSpec
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import android.graphics.Color
import java.util.Locale

class AmelivoService : AccessibilityService() {
    companion object {
        private var connection=java.lang.ref.WeakReference<AmelivoService>(null)
        var instance:AmelivoService?
            get()=connection.get()?.takeIf { it.serviceInfo!=null }
            private set(value) { connection=java.lang.ref.WeakReference(value) }
    }
    var active = false; private set
    private val handler=Handler(Looper.getMainLooper())
    private val pinnedButton=object:AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller:AccessibilityButtonController) { openPinnedHelp() }
        override fun onAvailabilityChanged(controller:AccessibilityButtonController,available:Boolean) {
            if(!active) showIdleEntry()
        }
    }
    private var overlay: View?=null
    private var idleEntry:View?=null
    private var hiddenReceipt:View?=null
    private lateinit var wm: WindowManager
    private fun connectOverlayWindow() {
        check(serviceInfo!=null) { "Screen help is not connected" }
        // AccessibilityService owns this manager and updates its overlay token on
        // every binding. Replacing it bypasses that lifecycle and can leave a null token.
        wm=super.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }
    private var panel=false
    private var helpHiddenByUser=false
    private var compact=false
    private var overlayPositioned=false
    private var more=false
    private var demoAi=false
    private var answerSource=""
    private var stepShared:List<SharingUi.Section>?=null
    private var nextAction=""
    private var targetLabel=""
    private var userGoal=""
    private var taskCheckpoint=""
    private val conversation=ConversationMemory()
    private var taskActive=false
    private var finishingTask=false
    private var overviewPending=false
    private var awaitingLaunch=false
    private var launchRecovery:String?=null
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
    fun setGoal(goal:String) { endAgent(); requestVersion++; ai?.cancel(); stepShared=null; lastActionTarget=""; lastActionApp=""; busy=false; answerSource=""; nextAction=""; targetLabel=""; userGoal=goal.take(300); taskCheckpoint=""; taskHistory.clear(); confirmedFieldKeys.clear(); lastWritingKey=null; sliderBaseline=null; taskActive=false; finishingTask=false; overviewPending=false; awaitingLaunch=false; launchRecovery=null; guidedScreen=null }
    fun askTask(initialGoal:String="") {
        if(initialGoal.isBlank()) compose(newTask=true)
        else review(initialGoal,newTask=true)
    }
    private fun startTask(goal:String) {
        setGoal(goal); helpHiddenByUser=false; taskActive=true; panel=true; more=false
        agentApps=launcherApps()
        conversation.user(userGoal)
        val current=readScreen()
        if(GuidanceContext.startOnCurrentScreen(current,packageName,userGoal)) {
            sendQuestion(current,userGoal)
            return
        }
        planTaskStart()
    }
    private fun planTaskStart() {
        val client=ai ?: return
        endAgent()
        launchRecovery=null
        stepShared=null; overviewPending=true; last="Let’s look at how to do this…"; refreshOverlay()
        val goal=userGoal; val version=++requestVersion
        val apps=launcherApps(); agentApps=apps
        val dialogue=conversation.dialogue()
        if(agentMode()) {
            executor.execute {
                client.clearShared()
                val turn=try { client.agentStart(goal,apps,dialogue) } catch(_:Exception) { null }
                val shared=client.lastShared
                handler.post { if(active && taskActive && version==requestVersion) {
                    stepShared=shared
                    if(turn==null || turn.tool !in listOf("open_app","ask_user")) {
                        recoverLaunch(turn?.reply?.text?.takeIf { it.isNotBlank() }
                            ?: "I couldn’t reach the AI to plan this task. Check the AI connection and try again.")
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
            client.clearShared()
            val plan=try { client.plan(goal,apps,dialogue) } catch(_:Exception) { null }
            val shared=client.lastShared
            handler.post { if(active && taskActive && version==requestVersion) {
                stepShared=shared
                if(plan==null) { recoverLaunch("I couldn’t check where to start. Please try again."); return@post }
                taskHistory.add("Plan: "+plan.summary.take(190))
                if(plan.clarification.isNotBlank()) { overviewPending=false; awaitingLaunch=true; conversation.assistant(plan.clarification); say(plan.clarification); return@post }
                showLaunchSheet(plan.summary,plan,apps,goal) { cancelTaskStart() }
            } }
        }
    }
    private fun recoverLaunch(message:String) {
        overviewPending=false
        changedAt=SystemClock.elapsedRealtime()
        launchRecovery=message
        say(message)
    }
    /** The plan sheet. Nothing opens until the person taps "Let’s begin". */
    private fun showLaunchSheet(summary:String,plan:AiClient.LaunchPlan?,apps:Map<String,String>,goal:String,cancel:()->Unit) {
                val destination=plan?.url?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it).host } ?: apps[plan?.app]
                say("Ready when you are.")
                val website=plan?.url?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it).host }
                val app=plan?.app?.takeIf { it in apps }?.let { SharingUi.App(it,apps[it].orEmpty()) }
                val sheet=SharingUi.launch(this,goal,app,website,summary,stepShared)
                    .action(when { destination==null -> "Let’s begin"; destination.length<=24 -> "Open $destination"; website!=null -> "Open website"; else -> "Open app" },Ui.Style.PRIMARY) {
                        overviewPending=false
                        val url=plan?.url?.takeIf { it.isNotBlank() && AiConfig.validLaunchUrl(it) }
                        val intent=if(url!=null) Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)) else plan?.app?.takeIf { it in apps }?.let { packageManager.getLaunchIntentForPackage(it) }
                        if(intent!=null) try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); say("I’ve opened ${destination ?: "your app"}. Let’s look at the next step.") } catch(_:Exception) { recoverLaunch("I couldn’t open ${destination ?: "the app"}. Open it yourself or try again.") }
                        else if(agentMode()) recoverLaunch("I couldn’t find an app to open. Open the app you want to use or try again.")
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
    private val targetProtectionBounds=mutableMapOf<String,Rect>()
    private var lastActionTarget=""
    private var lastActionApp=""
    private fun avoidanceBounds():Rect? {
        if(!screen.safe || more) return null
        val label=targetLabel.ifBlank {
            lastActionTarget.takeIf { taskActive && lastActionApp==screen.app && (busy || nextAction in setOf("clarify","retry")) }.orEmpty()
        }
        return (targetProtectionBounds[label] ?: targetBounds[label])?.let { Rect(it) }
    }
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
    private var overlayArea=Rect()
    private var placedTargetBounds:Rect?=null
    private val ticker=object:Runnable {
        override fun run() {
            if(!active) return
            if(finishingTask) return
            if(choiceDialog?.isShowing == true || voiceVisible) { handler.postDelayed(this,700); return }
            // Read the underlying application window, never Amelivo's overlay/dialog.
            val current=readScreen()
            if(current.key=="unknown" && current.labels.isEmpty()) {
                removeHighlight()
                placedTargetBounds=null
                handler.postDelayed(this,350); return
            }
            if(!sameContent(current,screen)) {
                val wasSafe=screen.safe
                val preserveAction=busy && GuidanceContext.sameActions(current,screen)
                screen=current; changedAt=SystemClock.elapsedRealtime(); offered=false; quietHint=false
                tts?.stop()
                if(!overviewPending && !preserveAction) { requestVersion++; ai?.cancel(); stepShared=null; busy=false }
                targetLabel=""; answerSource=""; nextAction=""
                if(current.safe && current.app!=packageName) launchRecovery=null
                if(awaitingLaunch || overviewPending) {
                    // Keep the question or confirmation visible until the person responds.
                } else if(launchRecovery!=null && current.key !in setOf("paused","permission")) {
                    last=launchRecovery.orEmpty()
                } else if(taskActive) {
                    last=if(current.safe) "Our goal: $userGoal. Let me check the next step…" else Guide.next(current)
                } else if(current.isBookingDemo) {
                    panel=!helpHiddenByUser; more=false; targetLabel=Guide.target(current).orEmpty(); last=Guide.next(current); answerSource="Screen guidance"
                    if(demoAi) handler.postDelayed({ if(active && demoAi && sameContent(readScreen(),current)) sendQuestion(current,demoQuestion(),true) },500)
                } else last=if(current.safe) "What would you like to do on this screen?" else Guide.next(current)
                if(panel || wasSafe != current.safe) refreshOverlay()
            }
            if(overlay!=null && (overlaySpace()!=overlayArea ||
                current.safe && !more && avoidanceBounds()!=placedTargetBounds)) refreshOverlay()
            val waitingForSlider = sliderBaseline?.let { it.app==screen.app && it.label !in screen.sliderPositions } == true
            if(taskActive && !overviewPending && !awaitingLaunch && launchRecovery==null && screen.safe && !busy && !waitingForSlider && SystemClock.elapsedRealtime()-changedAt>=1800 && guidedScreen?.let { sameContent(it,screen) } != true) {
                sendQuestion(screen,userGoal)
            }
            if(proactive && screen.safe && screen.key!="done" && !offered && SystemClock.elapsedRealtime()-changedAt >= 45000) {
                offered=true; quietHint=true; refreshOverlay()
            }
            handler.postDelayed(this,700)
        }
    }
    override fun onServiceConnected() {
        Ui.initialize(this)
        connectOverlayWindow()
        instance=this
        // Android may rebind the service. Binding never starts a session.
        active=false
        accessibilityButtonController.registerAccessibilityButtonCallback(pinnedButton,handler)
        showIdleEntry()
    }
    private fun removeIdleEntry() {
        hiddenReceipt?.let { try { wm.removeView(it) } catch(_:Exception) {} }; hiddenReceipt=null
        idleEntry?.let { try { wm.removeView(it) } catch(_:Exception) {} }
        idleEntry=null
    }
    /** A small edge button, shared by the idle and minimized states. */
    private fun showIdleEntry() {
        removeIdleEntry()
        if(active && panel || serviceInfo==null || !active && accessibilityButtonController.isAccessibilityButtonAvailable) return
        val area=overlaySpace()
        val size=Ui.dp(this,60).coerceAtMost(minOf(area.width(),area.height()))
        if(size<=0) return
        val prefs=getSharedPreferences("preferences",0)
        val maxY=(area.bottom-size).coerceAtLeast(area.top)
        val p=WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.TOP or Gravity.LEFT
            x=if(prefs.getBoolean("idle_left",false)) area.left else (area.right-size).coerceAtLeast(area.left)
            y=area.top+((maxY-area.top)*prefs.getFloat("idle_y",0.65f).coerceIn(0f,1f)).toInt()
        }
        val entry=object:FrameLayout(this) {
            override fun onInitializeAccessibilityNodeInfo(info:AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(info)
                info.className="android.widget.Button"
            }
        }.apply {
            background=Ui.outlined(context,Color.WHITE,30)
            elevation=Ui.dp(context,4).toFloat()
            setPadding(Ui.dp(context,5),Ui.dp(context,5),Ui.dp(context,5),Ui.dp(context,5))
            addView(CompanionView(context).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },FrameLayout.LayoutParams(-1,-1))
            contentDescription=if(active) "Show Amelivo help" else "Start Amelivo help. Sharing is off."
            isClickable=true; isFocusable=true
            setOnClickListener { openPinnedHelp() }
        }
        var downX=0f; var downY=0f; var startX=0; var startY=0; var dragged=false
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        entry.setOnTouchListener { view,event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX=event.rawX; downY=event.rawY; startX=p.x; startY=p.y; dragged=false; view.isPressed=true; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx=(event.rawX-downX).toInt(); val dy=(event.rawY-downY).toInt()
                    if(kotlin.math.abs(dx)+kotlin.math.abs(dy)>slop) { dragged=true; view.isPressed=false }
                    if(dragged) {
                        p.x=(startX+dx).coerceIn(area.left,(area.right-size).coerceAtLeast(area.left))
                        p.y=(startY+dy).coerceIn(area.top,maxY)
                        wm.updateViewLayout(entry,p)
                    }
                    true
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                    view.isPressed=false
                    if(dragged) {
                        val left=p.x+size/2<area.centerX()
                        p.x=if(left) area.left else (area.right-size).coerceAtLeast(area.left)
                        wm.updateViewLayout(entry,p)
                        prefs.edit().putBoolean("idle_left",left).putFloat("idle_y",if(maxY>area.top) (p.y-area.top).toFloat()/(maxY-area.top) else 0f).apply()
                        if(active && !panel) handler.post { if(active && !panel) showIdleEntry() }
                    } else if(event.actionMasked==MotionEvent.ACTION_UP) view.performClick()
                    true
                }
                else -> false
            }
        }
        try { wm.addView(entry,p); idleEntry=entry }
        catch(error:Exception) { android.util.Log.e("AmelivoStartup","Help shortcut could not open",error) }
        val shared=stepShared
        if(active && !panel && !voiceVisible && choiceDialog?.isShowing!=true && shared!=null) {
            val gap=Ui.dp(this,8)
            val barWidth=(area.width()-size-3*gap).coerceAtMost(Ui.dp(this,280))
            if(barWidth>=Ui.dp(this,160)) {
                val bar=SharingUi.minimized(this,shared,{ showSharedRequest() },{ stopWithFeedback() })
                bar.measure(MeasureSpec.makeMeasureSpec(barWidth,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(area.height(),MeasureSpec.AT_MOST))
                val preferredX=if(p.x+size/2<area.centerX()) p.x+size+gap else p.x-gap-barWidth
                val position=OverlayPlacement.find(area,barWidth,bar.measuredHeight,preferredX,p.y+Ui.dp(this,22),avoidanceBounds())
                if(position!=null) {
                    val params=WindowManager.LayoutParams(barWidth,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply {
                        gravity=Gravity.TOP or Gravity.LEFT; x=position.x; y=position.y
                    }
                    try { wm.addView(bar,params); hiddenReceipt=bar } catch(_:Exception) {}
                }
            }
        }
    }
    private fun openPinnedHelp() {
        if(active) {
            // Reopening help must not reset the goal, cancel its request, or stop sharing.
            panel=true; helpHiddenByUser=false; more=false; quietHint=false; refreshOverlay()
            return
        }
        if(!getSharedPreferences("preferences",0).getBoolean("sharing_explained",false)) {
            if(choiceDialog?.isShowing==true) return
            overlayDialog(SharingUi.consent(this,overlay=true)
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
        removeIdleEntry()
        helpHiddenByUser=false
        active=true; continuous=acrossApps; privateApps.clear(); panel=false; compact=false; overlayPositioned=false; more=false; demoAi=false; proactive=false; offered=false; quietHint=false; allowedApps.clear(); ai=AiClient(this)
        screen=Guide.Screen("unknown",emptySet(),false); changedAt=SystemClock.elapsedRealtime()
        tts=TextToSpeech(this) { status ->
            voiceReady=status==TextToSpeech.SUCCESS
            if(voiceReady) {
                // Use only a locally installed voice. No content sent to a network TTS voice.
                val local=tts?.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language==Locale.ENGLISH.language }
                if(local!=null) { tts?.voice=local; tts?.setSpeechRate(speed) } else voiceReady=false
            }
        }
        return try { connectOverlayWindow(); refreshOverlay(); notification(); handler.post(ticker); true }
        catch(error:Exception) {
            android.util.Log.e("AmelivoStartup","Assistance could not start",error)
            stopSession()
            false
        }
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
            val sliderAxes=mutableMapOf<String,String>()
            val confirmed=mutableSetOf<String>()
            val ambiguous=mutableSetOf<String>()
            targetBounds.clear(); targetProtectionBounds.clear(); fieldKeys.clear()
            fun control(value:String,rect:Rect) {
                if(rect.isEmpty || value in ambiguous) return
                val previous=targetBounds[value]
                if(previous!=null && previous!=rect) { ambiguous.add(value); controls.remove(value); fields.remove(value); targetBounds.remove(value); targetProtectionBounds.remove(value) }
                else { controls.add(value); targetBounds[value]=rect; targetProtectionBounds[value]=Rect(rect) }
            }
            fun visit(node:AccessibilityNodeInfo,depth:Int) {
                if(depth>30 || visited++>350) return
                if(node.isPassword) return
                if(node.isVisibleToUser) {
                    PublicControlState.choiceGroup(node)?.let { if(labels.size<100) labels.add(it) }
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
                        PublicControlState.labels(node,value).forEach { if(labels.size<100) labels.add(it) }
                        val slider=adjustable && raw==description.ifBlank { node.text?.toString().orEmpty() }
                        if((node.isClickable || node.isEditable || slider) && value==normalized && node.isEnabled) {
                            val r=Rect(); node.getBoundsInScreen(r); control(value,r)
                            if(slider && value in controls) {
                                sliders.add(value)
                                // Keep the control's nearby label and explanation visible as well.
                                // Bounds come from the accessibility hierarchy, not a task caption.
                                val protected=Rect(r)
                                node.labeledBy?.let { label ->
                                    try { val labelRect=Rect(); label.getBoundsInScreen(labelRect); if(!labelRect.isEmpty) protected.union(labelRect) }
                                    finally { label.recycle() }
                                }
                                var ancestor=node.parent
                                var level=0
                                while(ancestor!=null && level++<3) {
                                    val parent=ancestor
                                    val parentRect=Rect(); parent.getBoundsInScreen(parentRect)
                                    val nearby=parentRect.contains(r) && parentRect.height()<=Ui.dp(this@AmelivoService,144)
                                    if(nearby) protected.union(parentRect)
                                    ancestor=if(nearby) parent.parent else null
                                    parent.recycle()
                                }
                                ancestor?.recycle()
                                protected.intersect(overlaySpace())
                                targetProtectionBounds[value]=protected
                                sliderAxes[value]=when { r.width()>2*r.height() -> "horizontal"; r.height()>2*r.width() -> "vertical"; else -> "unknown" }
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
            val verifiedAxes=sliderAxes.filterKeys { it in controls }
            if(pkg==packageName || trustedDemo) return Guide.recognize(pkg,labels).copy(labels=labels,controls=controls,fields=fields,confirmedFields=confirmed.intersect(fields),canScrollForward=canScrollForward,sliders=sliders.intersect(controls),sliderPositions=verifiedPositions,sliderAxes=verifiedAxes)
            return Guide.Screen(if(labels.isEmpty()) "unknown" else "external",labels,labels.isNotEmpty(),pkg,controls,fields,confirmed.intersect(fields),canScrollForward,sliders.intersect(controls),verifiedPositions,verifiedAxes)
        } finally { root.recycle() }
    }
    fun notification() {
        if(!active) return
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("session","Amelivo assistance",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getBroadcast(this,0,Intent(this,StopReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(7,Notification.Builder(this,"session").setSmallIcon(R.drawable.ic_milo).setContentTitle("Amelivo assistance is on")
            .setContentText("Here to help • Tap Stop whenever you like")
            .setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE).addAction(Notification.Action.Builder(null,"Stop",stop).build()).build())
    }
    fun stopSession(keepEntry:Boolean=true) {
        endAgent()
        active=false; finishingTask=false; awaitingLaunch=false; overviewPending=false; launchRecovery=null; nextAction=""; taskCheckpoint=""; sliderBaseline=null; conversation.clear(); handler.removeCallbacksAndMessages(null)
        requestVersion++; ai?.cancel(); ai=null; stepShared=null; lastActionTarget=""; lastActionApp=""; busy=false; allowedApps.clear(); voiceScreen=null; voiceVisible=false
        demoAi=false; continuous=false; privateApps.clear(); userGoal=""; taskActive=false; taskHistory.clear(); confirmedFieldKeys.clear(); fieldKeys.clear(); lastWritingKey=null; guidedScreen=null; removeHighlight()
        VoiceActivity.current?.endSession()
        Ui.clearSessionControls(); Ui.closeFlows()
        choiceDialog?.dismiss(); choiceDialog=null
        tts?.stop(); tts?.shutdown(); tts=null; voiceReady=false
        removeGuideWindow()
        getSystemService(NotificationManager::class.java).cancel(7)
        screen=Guide.Screen("unknown",emptySet(),false); last=""; proactive=false; quietHint=false
        // The launch shortcut remains; it never reads a screen or starts sharing.
        if(keepEntry) showIdleEntry() else removeIdleEntry()
    }
    override fun onInterrupt() { tts?.stop() }
    override fun onUnbind(intent:Intent?):Boolean { if(active) stopSession(keepEntry=false); removeIdleEntry(); if(connection.get()===this) instance=null; return super.onUnbind(intent) }
    override fun onDestroy() { accessibilityButtonController.unregisterAccessibilityButtonCallback(pinnedButton); if(active) stopSession(keepEntry=false); removeIdleEntry(); executor.shutdownNow(); if(connection.get()===this) instance=null; super.onDestroy() }
    private fun say(message:String) {
        last=message
        if(!muted && voiceReady) { tts?.setSpeechRate(speed); tts?.speak(message,TextToSpeech.QUEUE_FLUSH,null,"guide") }
        refreshOverlay()
    }
    private fun startAnotherTask() {
        setGoal("")
        conversation.clear()
        tts?.stop()
        panel=false
        more=false
        last="What would you like to do?"
        refreshOverlay()
        askTask()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }
    private fun checkProgress() {
        var current=readScreen()
        if(launchRecovery!=null && current.key !in setOf("paused","permission")) {
            if(current.safe && current.app!=packageName) {
                launchRecovery=null
                sendQuestion(current,userGoal)
            } else planTaskStart()
            return
        }
        if(taskActive && !current.safe && current.app==packageName && current.key=="unknown" && agentMode()) {
            planTaskStart()
            return
        }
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
        removeIdleEntry()
        removeHighlight()
        if(voiceVisible) { removeGuideWindow(); return }
        if(!panel) {
            removeGuideWindow()
            placedTargetBounds=null
            showIdleEntry()
            return
        }
        val c=this
        val windowHost=(overlay as? GuideOverlayWindow) ?: GuideOverlayWindow(this,wm)
        val box=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(Ui.dp(c,12),Ui.dp(c,9),Ui.dp(c,12),Ui.dp(c,12))
        }
        val paper=Ui.note(this,box,tail=true)
        var windowContent:View=paper
        val area=overlaySpace()
        overlayArea=area
        val gap=Ui.dp(this,8)
        placedTargetBounds=avoidanceBounds()
        val target=placedTargetBounds?.let { Rect(it).apply { inset(-gap,-gap) } }
        val width=if(panel) (area.width()-2*gap).coerceIn(1,Ui.dp(this,if(compact) 310 else 376)) else -2
        val lp=WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
                gravity=Gravity.TOP or Gravity.LEFT
                if(Build.VERSION.SDK_INT>=28) layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        val togglePanel={
            if(!finishingTask) {
                panel=!panel
                helpHiddenByUser=!panel
                more=false
                quietHint=false
                refreshOverlay()
            }
        }
        val avatar=Ui.textButton(this,if(panel) "Amelivo" else if(quietHint) "Need help?" else "Show help",togglePanel)
        avatar.contentDescription=if(panel) "Amelivo help, drag to move" else "Show help"
        avatar.minHeight=Ui.dp(this,48); avatar.gravity=Gravity.CENTER_VERTICAL or Gravity.START
        avatar.textSize=(if(panel) 19f else 18f)*Ui.scale(this); avatar.typeface=Ui.medium
        avatar.setPadding(Ui.dp(this,8),0,Ui.dp(this,12),0); avatar.setTextColor(Ui.ink)
        var downX=0f; var downY=0f; var startX=0; var startY=0; var dragged=false
        val drag=android.view.View.OnTouchListener { view,event ->
            when(event.action) {
                MotionEvent.ACTION_DOWN -> { windowHost.finishTransition(); downX=event.rawX; downY=event.rawY; startX=lp.x; startY=lp.y; dragged=false; view.isPressed=true; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx=(event.rawX-downX).toInt()
                    val dy=(event.rawY-downY).toInt()
                    if(kotlin.math.abs(dx)+kotlin.math.abs(dy)>gap) { dragged=true; view.isPressed=false }
                    if(dragged) {
                        lp.x=(startX+dx).coerceIn(area.left,(area.right-windowHost.width).coerceAtLeast(area.left))
                        lp.y=(startY+dy).coerceIn(area.top,(area.bottom-windowHost.height).coerceAtLeast(area.top))
                        x=lp.x; y=lp.y
                        wm.updateViewLayout(windowHost,lp)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed=false
                    if(dragged && target!=null && Rect.intersects(Rect(x,y,x+windowHost.width,y+windowHost.height),target)) refreshOverlay()
                    else if(!dragged && event.action==MotionEvent.ACTION_UP) view.performClick()
                    true
                }
                else -> false
            }
        }
        avatar.setOnTouchListener(drag)
        val companion=CompanionView(this,busy).apply { setOnTouchListener(drag); setOnClickListener { togglePanel() } }
        val head=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        head.addView(companion,LinearLayout.LayoutParams(Ui.dp(this,41),Ui.dp(this,46)))
        var instruction:ScrollView?=null
        var messageBody:View?=null
        if(panel) {
            val names=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            names.addView(avatar,LinearLayout.LayoutParams(-2,Ui.dp(c,48)))
            head.addView(names,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=Ui.dp(c,6) })
            val headerAction=if(finishingTask) "Close" else "Hide"
            head.addView(Ui.styled(this,headerAction,Ui.Style.GHOST) {
                if(finishingTask) stopSession() else togglePanel()
            }.apply {
                contentDescription=if(finishingTask) "Close completed task" else "Hide help"
                textSize=19f*Ui.scale(context); minHeight=Ui.dp(context,48); setPadding(Ui.dp(context,16),Ui.dp(context,4),Ui.dp(context,16),Ui.dp(context,4))
                layoutParams=LinearLayout.LayoutParams(-2,-2)
            })
            box.addView(head)
            // The guidance itself, in a warm speech bubble.
            val bubble=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(Ui.dp(c,4),0,Ui.dp(c,4),0) }
            messageBody=bubble
            if(finishingTask) bubble.addView(LinearLayout(this).apply {
                gravity=Gravity.CENTER_VERTICAL
                addView(FrameLayout(c).apply {
                    background=Ui.circle(Ui.successSoft)
                    addView(Ui.artwork(c,R.drawable.figma_0a7d3,30),FrameLayout.LayoutParams(Ui.dp(c,30),Ui.dp(c,30),Gravity.CENTER))
                },LinearLayout.LayoutParams(Ui.dp(c,50),Ui.dp(c,50)).apply { marginEnd=Ui.dp(c,12) })
                addView(LinearLayout(c).apply {
                    orientation=LinearLayout.VERTICAL
                    addView(Ui.text(c,"Task complete",17f,true).apply { setTextColor(Ui.success); setPadding(0,0,0,Ui.dp(c,4)) })
                    addView(Ui.text(c,last,24f,true).apply { setPadding(0,0,0,0) })
                },LinearLayout.LayoutParams(0,-2,1f))
            })
            else if(!busy && !overviewPending && launchRecovery==null && nextAction!="retry") bubble.addView(Ui.mutedText(this,"Next step",16f).apply { typeface=Ui.heavy })
            val checking=busy || overviewPending
            if(checking) {
                bubble.addView(LinearLayout(this).apply {
                    gravity=Gravity.CENTER_VERTICAL
                    addView(Ui.text(c,if(overviewPending) "Getting ready…" else "Checking this step…",24f,true).apply {
                        setPadding(0,Ui.dp(c,6),0,Ui.dp(c,6))
                        accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
                    },LinearLayout.LayoutParams(0,-2,1f))
                })
                bubble.addView(Ui.mutedText(c,"One moment, please.",18f).apply { setPadding(0,0,0,0) })
            }
            val message=ScrollView(this).apply {
                isVerticalScrollBarEnabled=true
                isScrollbarFadingEnabled=false
                isVerticalFadingEdgeEnabled=true
                setFadingEdgeLength(Ui.dp(c,16))
                addView(Ui.text(this@AmelivoService,if(checking) "" else last,if(compact) 20f else if(finishingTask) 24f else 25f,true).apply {
                    setPadding(0,Ui.dp(context,4),0,Ui.dp(context,4))
                    accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
                })
                if(checking || finishingTask) visibility=View.GONE
            }
            instruction=message
            val messageWidth=(width-Ui.dp(c,10)-box.paddingLeft-box.paddingRight-bubble.paddingLeft-bubble.paddingRight).coerceAtLeast(1)
            message.getChildAt(0).measure(MeasureSpec.makeMeasureSpec(messageWidth,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED))
            val messageLimit=minOf(Ui.dp(this,if(compact) 180 else 240),(area.height()*0.36f).toInt()).coerceAtLeast(Ui.dp(this,44))
            bubble.addView(message,LinearLayout.LayoutParams(-1,message.getChildAt(0).measuredHeight.coerceIn(Ui.dp(this,44),messageLimit)))
            box.addView(bubble,LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(c,10) })
            if(taskActive || finishingTask || overviewPending || awaitingLaunch || stepShared!=null) {
                box.addView(SharingUi.step(this,stepShared,checking) { showSharedRequest() })
            }
            fun main(label:String,run:()->Unit) { box.addView(Ui.button(this,label,true,run).apply { minHeight=Ui.dp(context,if(compact) 54 else 60) }) }
            when {
                finishingTask -> main("Start another task") { startAnotherTask() }
                busy || overviewPending -> Unit
                screen.key=="permission" -> main("Allow this app") { consentApp() }
                screen.key=="paused" -> Unit
                launchRecovery!=null -> main("Try again") { checkProgress() }
                taskActive && !screen.safe && !awaitingLaunch -> main(if(screen.app==packageName && agentMode()) "Find an app" else "Check screen") { checkProgress() }
                awaitingLaunch || nextAction=="clarify" -> main("Reply") { compose() }
                taskActive -> main(when(nextAction) { "retry" -> "Try again"; "scroll", "gesture", "adjust_check" -> "Check screen"; else -> "I’ve done it" }) { checkProgress() }
                screen.isBookingDemo -> main(if(demoAi) "Next step" else "Guide me") {
                    screen=readScreen(); if(screen.isBookingDemo) { if(demoAi) sendQuestion(screen,demoQuestion(),true) else consentDemoAi() }
                }
                else -> main("Ask for help") { if(userGoal.isNotBlank()) review(userGoal) else compose() }
            }
            val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            fun quick(label:String,style:Ui.Style,run:()->Unit) {
                val button=Ui.styled(this,label,style,run).apply {
                    textSize=17f*Ui.scale(context); minHeight=Ui.dp(context,52)
                    setPadding(Ui.dp(context,6),Ui.dp(context,4),Ui.dp(context,6),Ui.dp(context,4))
                    if(label=="Stop") { contentDescription="Stop"; setTextColor(Ui.stopInk) }
                }
                actions.addView(button,LinearLayout.LayoutParams(0,-2,1f).apply { topMargin=Ui.dp(this@AmelivoService,8); if(actions.childCount>0) marginStart=Ui.dp(this@AmelivoService,8) })
            }
            if(!finishingTask) {
                if(!checking) quick("More help",Ui.Style.GHOST) { showMoreHelp() }
                if(checking) actions.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
                quick("Stop",Ui.Style.GHOST) { stopWithFeedback() }
                box.addView(actions)
            }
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
            if(busy) option("Cancel question") { requestVersion++; ai?.cancel(); busy=false; say("Okay, we’ll pause here.") }
            if(screen.app!=packageName && screen.app !in privateApps) option("Keep this app private") { privateApps.add(screen.app); allowedApps.remove(screen.app); requestVersion++; ai?.cancel(); screen=readScreen(); say("This app is private for the rest of this session.") }
            scroll.addView(body)
            box.addView(scroll,LinearLayout.LayoutParams(-1,(resources.displayMetrics.heightPixels*0.28).toInt()).apply { topMargin=Ui.dp(c,4) })
        }
        var constrainedHeight:Int?=null
        fun measureAndPlace():android.graphics.Point? {
            windowContent.measure(
                MeasureSpec.makeMeasureSpec(if(panel) width else area.width(),if(panel) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(constrainedHeight ?: area.height(),if(constrainedHeight!=null) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST)
            )
            val preferredX=if(overlayPositioned) x else if(panel && !compact) area.left+gap else area.right-windowContent.measuredWidth-gap
            val preferredY=if(overlayPositioned) y else area.bottom-windowContent.measuredHeight-gap
            return OverlayPlacement.find(area,windowContent.measuredWidth,windowContent.measuredHeight,preferredX,preferredY,target)
        }
        var position=measureAndPlace()
        if(position==null && target!=null && instruction!=null) {
            val upper=target.top-area.top
            val lower=area.bottom-target.bottom
            val available=maxOf(upper,lower)
            // Keep the measured instruction height; shrinking it to make room hid
            // the actual action halfway through a sentence. Scroll the card instead.
            if(position==null) {
                if(!compact) {
                    compact=true
                    refreshOverlay()
                    return
                }
                // Keep the instruction available when the target leaves little room.
                // Only an explicit Hide action should collapse the help panel.
                if(available>=Ui.dp(this,120)) {
                    constrainedHeight=available
                    windowContent=ScrollView(this).apply {
                        setBackgroundColor(Color.TRANSPARENT)
                        isVerticalScrollBarEnabled=true
                        addView(paper,android.widget.FrameLayout.LayoutParams(-1,-2))
                    }
                    position=measureAndPlace()
                }
            }
        }
        val resting=position ?: OverlayPlacement.find(area,windowContent.measuredWidth,windowContent.measuredHeight,x,y,null)!!
        x=resting.x; y=resting.y; overlayPositioned=true
        lp.x=x; lp.y=y
        overlay=windowHost
        windowHost.show(windowContent,lp,area,"$busy|$overviewPending|$finishingTask|$more|$compact|$last",messageBody)
        if(position!=null && target!=null && !busy && targetLabel.isNotBlank()) showHighlight()
    }
    private fun removeGuideWindow() {
        (overlay as? GuideOverlayWindow)?.cancelTransition()
        overlay?.let { try { wm.removeView(it) } catch(_:Exception) {} }
        overlay=null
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
                "Move help to the bottom" -> { overlayPositioned=false; more=false; refreshOverlay() }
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
    private fun overlaySpace():Rect {
        if(Build.VERSION.SDK_INT>=30) try {
            val metrics=wm.maximumWindowMetrics
            val bars=metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
            val keyboard=windows.firstOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { window -> Rect().also { window.getBoundsInScreen(it) } }
            val bounds=metrics.bounds
            val top=bounds.top+bars.top
            val bottom=bounds.bottom-bars.bottom
            return Rect(bounds.left+bars.left,top,bounds.right-bars.right,
                if(keyboard!=null && !keyboard.isEmpty && keyboard.top>top) minOf(bottom,keyboard.top) else bottom)
        } catch(_:Exception) {}
        return Rect(0,0,resources.displayMetrics.widthPixels,resources.displayMetrics.heightPixels)
    }
    private var pulse:android.animation.ObjectAnimator?=null
    private fun removeHighlight() { pulse?.cancel(); pulse=null; highlight?.let { try { wm.removeView(it) } catch(_:Exception) {} }; highlight=null }
    private fun showHighlight() {
        val rect=targetBounds[targetLabel] ?: return
        if(rect.isEmpty || rect.width()<8 || rect.height()<8) return
        val pad=Ui.dp(this,4)
        val outline=android.view.View(this).apply {
            importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background=android.graphics.drawable.GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius=Ui.dp(this@AmelivoService,12).toFloat(); setStroke(Ui.dp(this@AmelivoService,3),Ui.amber) }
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
        overlayDialog(Ui.sheet(this,"Would you like step-by-step help?","Daytrip’s visible journey details and buttons will be shared with the AI help service. You make every tap. You can stop anytime.",true)
            .action("Start AI guidance",Ui.Style.PRIMARY) { demoAi=true; handler.postDelayed({ if(active) { screen=readScreen(); if(screen.isBookingDemo) sendQuestion(screen,demoQuestion(),true) } },400) }
            .action("Use saved guidance") { say(Guide.next(screen)) }
            .footer("Stop" to { stopWithFeedback() }))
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
        sheet.footer("Cancel" to {},"Stop" to { stopWithFeedback() })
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
        overlayDialog(Ui.sheet(this,"Read this app for this session?","Amelivo can read words and buttons in $appName while help is on. You can review what you share with the AI help service.",true)
            .content(Ui.mutedText(this,"Keep private details to yourself. Passwords, card entry, banking, medical records and private messages are not read when detected.",16f).apply { setPadding(0,Ui.dp(context,8),0,0) })
            .action("Allow for this session",Ui.Style.PRIMARY) { allowedApps.add(pkg); handler.postDelayed({ if(active) { screen=readScreen(); say(Guide.next(screen)) } },400) }
            .footer("Not now" to {},"Stop" to { stopWithFeedback() }))
    }
    private fun compose(newTask:Boolean=false) {
        val replying=taskActive && !newTask
        val sheet=Ui.flow(this,if(replying) "Your message" else "What do you need?",if(replying) null else "Tell me in your own words.",true)
        val input=Ui.input(this,if(replying) "Type your message…" else "Or type your request…",2).apply {
            isSaveEnabled=false; importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            filters=arrayOf(android.text.InputFilter.LengthFilter(500))
            textSize=20f*Ui.scale(context); minimumHeight=Ui.dp(context,103)
            background=Ui.outlined(context,Ui.surface,18,Color.rgb(204,194,176))
        }
        sheet.content(Ui.voiceEntry(this) { sheet.dismiss(); beginVoice(newTask) })
        sheet.content(input)
        if(!replying) {
            sheet.content(Ui.mutedText(this,"Ideas",17f).apply { typeface=Ui.heavy; setPadding(0,Ui.dp(context,14),0,0) })
            val ideas=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            listOf("Make the text bigger","Send a photo to my family","Find a bus timetable").forEach { idea ->
                ideas.addView(Ui.idea(this,idea) { input.setText(idea); input.setSelection(idea.length) })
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
        sheet.footer("Cancel" to {},"Stop" to { stopWithFeedback() })
        overlayDialog(sheet)
    }
    fun stopWithFeedback() {
        stopSession()
        Ui.flow(this,null,overlay=true,paper=true)
            .content(CompanionView(this).apply { layoutParams=LinearLayout.LayoutParams(Ui.dp(context,96),Ui.dp(context,106)).apply { gravity=Gravity.CENTER_HORIZONTAL; topMargin=Ui.dp(context,24); bottomMargin=Ui.dp(context,24) } })
            .content(Ui.text(this,"Help stopped.",32f,true))
            .content(Ui.text(this,"Your phone changes are kept.",20f))
            .action("Start another task",Ui.Style.PRIMARY) { if(startSession()) askTask() }
            .footer("Close" to {}).show()
    }
    private fun showMoreHelp() {
        val sheet=Ui.flow(this,null,overlay=true,paper=true)
        sheet.content(CompanionView(this).apply { layoutParams=LinearLayout.LayoutParams(Ui.dp(context,82),Ui.dp(context,91)).apply { gravity=Gravity.CENTER_HORIZONTAL; topMargin=Ui.dp(context,8); bottomMargin=Ui.dp(context,24) } })
        sheet.content(Ui.text(this,"Let’s try another way.",28f,true))
        sheet.content(Ui.text(this,last,21f))
        sheet.content(SharingUi.step(this,stepShared,false) { showSharedRequest() })
        sheet.content(Ui.row(this,"Explain this step") { sheet.dismiss(); simplerExplanation() })
        sheet.content(Ui.row(this,"Try another way") {
            sheet.dismiss(); screen=readScreen()
            if(screen.safe) sendQuestion(screen,userGoal+" The last suggestion did not work. Suggest a different way.") else say(Guide.next(screen))
        })
        sheet.content(Ui.row(this,"Ask a question") { sheet.dismiss(); compose() })
        sheet.content(Ui.row(this,"Speak") { sheet.dismiss(); beginVoice() })
        sheet.content(Ui.row(this,"Voice & display") { sheet.dismiss(); voiceOptions() })
        sheet.action("Back to guide",Ui.Style.PRIMARY) { refreshOverlay() }
        sheet.footer("Stop" to { stopWithFeedback() })
        overlayDialog(sheet)
    }
    private fun simplerExplanation() {
        screen=readScreen()
        if(screen.safe) review("Please explain this guidance more simply, one step at a time: "+last.take(300)) else say(Guide.next(screen))
    }
    fun showSharedRequest() {
        overlayDialog(SharingUi.receipt(this,stepShared,busy || overviewPending && stepShared==null)
            .action("Done",Ui.Style.PRIMARY)
            .footer("Stop" to { stopWithFeedback() }))
    }
    private fun review(question:String,newTask:Boolean=false) {
        val snapshot=readScreen(); screen=snapshot
        if(!snapshot.isBookingDemo && ScreenPolicy.sensitive(listOf(question))) { say(Guide.PAUSED); return }
        val startsTask=newTask || !taskActive || awaitingLaunch
        val goal=if(awaitingLaunch && !newTask) (userGoal+" "+question).take(300) else question.take(300)
        val planning=startsTask && !GuidanceContext.startOnCurrentScreen(snapshot,packageName,goal)
        val client=ai ?: return
        val dialogue=(conversation.dialogue()+("You: "+if(startsTask) goal else question)).takeLast(12)
        val requests=(conversation.userRequests()+if(startsTask) goal else question).takeLast(12)
        val beforeAdjustment=sliderBaseline?.takeIf { it.app==snapshot.app }?.let { it.label to it.position }
        val payload=if(planning) client.planPayload(goal,launcherApps(),dialogue) else client.screenPayload(
            snapshot,if(startsTask) goal else if(agentMode()) userGoal else question,
            if(startsTask) emptyList() else taskHistory.toList(),startsTask || taskActive,false,
            if(startsTask) "" else taskCheckpoint,dialogue,requests,if(startsTask) goal else userGoal,
            beforeAdjustment.takeUnless { agentMode() || startsTask }
        )
        if(startsTask && !planning && agentMode()) payload.put("event",client.planPayload(goal,launcherApps(),dialogue).apply {
            remove("provider"); put("type","start"); put("on_current_screen",true)
        })
        val preview=SharingUi.sections(payload)
        val sheet=SharingUi.review(this,question,preview)
        sheet.action(if(taskActive && !newTask) "Send question" else "Start task",Ui.Style.PRIMARY) {
            handler.postDelayed({
                if(active) {
                    val current=readScreen()
                    val nowPlanning=startsTask && !GuidanceContext.startOnCurrentScreen(current,packageName,goal)
                    if(nowPlanning!=planning || !planning && !sameContent(current,snapshot)) {
                        review(question,newTask)
                        return@postDelayed
                    }
                    if(startsTask) {
                        if(awaitingLaunch && !newTask) conversation.user(question)
                        startTask(goal)
                    }
                    else if(current.safe) { conversation.user(question); sendQuestion(current,question) }
                    else say(Guide.next(current))
                }
            },400)
        }
        if(taskActive && !newTask) sheet.action("New task") { handler.postDelayed({ if(active) review(question,newTask=true) },400) }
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
        client.cancel(); val version=++requestVersion; stepShared=null; busy=true; nextAction=""; answerSource=""; last=if(demo) Guide.next(snapshot) else "Let me look at this screen with you…"; refreshOverlay()
        val history=taskHistory.toList(); val isTask=taskActive; val checkpoint=taskCheckpoint
        val dialogue=conversation.dialogue(); val requests=conversation.userRequests(); val goal=userGoal
        val beforeAdjustment=sliderBaseline?.takeIf { it.app==snapshot.app && it.label in snapshot.sliderPositions }?.let { it.label to it.position }
        val useAgent=isTask && !demo && agentMode(); val session=agentSession; val apps=agentApps
        val event=when { verifyResult && outcome.isNotEmpty() -> "tool_result"; question!=goal -> "user_message"; else -> "screen" }
        executor.execute {
            client.clearShared()
            val agentTurn=if(useAgent) try { client.agentStep(session,event,snapshot,goal,history,checkpoint,dialogue,requests,apps,outcome,if(event=="user_message") question else "") } catch(_:Exception) { null } else null
            val answer=if(useAgent) agentTurn?.reply ?: AiClient.Reply("AI help is unavailable right now. Please try again.")
                else try { client.call(snapshot,question,history,isTask,verifyResult,checkpoint,dialogue,requests,goal,beforeAdjustment) } catch(_:Exception) { AiClient.Reply("AI help is unavailable right now. Please try again.") }
            val shared=client.lastShared
            handler.post { if(active && version==requestVersion) { busy=false; stepShared=shared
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
                if(answer.target.isNotBlank() && answer.target in snapshot.controls) { lastActionTarget=answer.target; lastActionApp=snapshot.app }
                if(!useAgent && answer.action=="adjust" && (sliderBaseline?.app!=snapshot.app || sliderBaseline?.label!=answer.target)) {
                    sliderBaseline=snapshot.sliderPositions[answer.target]?.let { SliderBaseline(snapshot.app,answer.target,it) }
                } else if(answer.action in setOf("tap","write")) sliderBaseline=null
                nextAction=when {
                    answer.action.isNotBlank() -> answer.action
                    answer.recovery -> "clarify"
                    !answer.fromModel && !answer.visibleGuidance -> "retry"
                    else -> ""
                }
                // Keep new steps available without overriding an explicit Hide.
                if(isTask && (answer.fromModel || answer.visibleGuidance || answer.recovery)) { if(!helpHiddenByUser) panel=true; more=false; quietHint=false }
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
                    taskActive=false; finishingTask=true; panel=true; more=false; targetLabel=""; removeHighlight(); answerSource="Task finished"
                    say(answer.text)
                    return@post
                }
                if(demo && !answer.fromModel) { targetLabel=Guide.target(snapshot).orEmpty(); say(Guide.next(snapshot)) }
                else say(if(answer.retry) "The AI is still busy. Try again when you’re ready." else answer.text)
            } else say("The screen changed. Please ask again on the current screen.") } }
        }
    }
    private var voiceNewTask=false
    fun askTaskByVoice() { beginVoice(true) }
    fun voiceUseTyping() { val newTask=voiceNewTask; voiceScreen=null; voiceVisible=false; handler.postDelayed({ if(active) compose(newTask) },400) }
    private fun beginVoice(newTask:Boolean=false) {
        voiceNewTask=newTask
        voiceScreen=screen; voiceVisible=true; tts?.stop(); refreshOverlay()
        startActivity(Intent(this,VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
    }
    fun voiceReturned(question:String?) {
        val original=voiceScreen; voiceScreen=null; voiceVisible=false
        handler.postDelayed({ if(active) { screen=readScreen(); refreshOverlay(); if(question!=null && (voiceNewTask || original!=null && sameContent(original,screen))) review(question,newTask=voiceNewTask) else if(question!=null) say("The screen changed while you spoke. Please ask again on the screen you want help with.") } },500)
    }
    private fun sameContent(a:Guide.Screen,b:Guide.Screen)=a==b
}

class StopReceiver:BroadcastReceiver() { override fun onReceive(context:Context,intent:Intent) { AmelivoService.instance?.stopSession() } }
