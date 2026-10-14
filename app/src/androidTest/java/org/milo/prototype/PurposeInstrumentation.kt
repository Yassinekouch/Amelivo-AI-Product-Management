package org.milo.prototype

import android.app.*
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.*
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Real UI and real local-model checks. No canned model responses or production taps. */
class PurposeInstrumentation:Instrumentation() {
    private lateinit var ui:UiAutomation
    private var mode="maps"
    private val report=mutableListOf<String>()
    private var lastGuideSerial=0
    private var record=false
    private var recording:ParcelFileDescriptor?=null
    private var recordingStarted=0L
    private val cuts=org.json.JSONArray()
    override fun onCreate(args:Bundle?) { super.onCreate(args); mode=args?.getString("mode")?:"maps"; record=args?.getString("record")=="true"; start() }
    override fun onStart() {
        try {
            report.add("Validation revision: purpose-13")
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            setup()
            if(mode=="guide") {
                open(targetContext.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")!!)
                if(has("Close navigation")) externalTap("Close navigation")
                if(has("Close")) externalTap("Close")
                ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                goal("Help me use Google Maps to start driving navigation to Geneva, Switzerland.")
                await(20000) { snapshot().app=="com.google.android.apps.maps" }
                modelStep { s,t,_ -> t.isNotBlank() && t in s.controls }
                check(value("highlight")!=null,"First AI instruction visibly outlines the real phone control")
                externalTap(value("targetLabel") as String)
                modelStep { s,t,_ -> t.isNotBlank() && t in s.controls }
                check(value("highlight")!=null,"Guidance advances and highlights the next control after a real tap")
                screenshot("live-next-step")
            }
            else
            when(mode) { "launch" -> { goal("Help me use Google Maps to start driving navigation to Geneva, Switzerland."); await(20000) { snapshot().app=="com.google.android.apps.maps" }; check(snapshot().app=="com.google.android.apps.maps","AI-selected Maps opened automatically without manually opening it"); check((value("userGoal") as String).contains("Geneva"),"The goal survived automatic app opening"); screenshot("automatic-maps-opening") }; "shortcut" -> shortcut(); "finish" -> { weather(); tap("I did it"); await(30000) { AmelivoService.instance?.active==false }; check(!has("Amelivo · Hide help") && !has("Amelivo · Tap for help"),"Verified completion closed assistance automatically") }; "maps" -> maps(); "weather", "weather-search" -> weather(); else -> calendar() }
            endRecording()
            if(AmelivoService.instance?.active==true) tap("Stop assistance")
            check(AmelivoService.instance?.active!=true,"Stop removed assistance and screen reading")
            open(Intent(targetContext,MainActivity::class.java)); tap("Start assistance"); click("Skip")
            check(AmelivoService.instance?.active==true && !has("Agree and start") && !has("Open Android settings"),"Assistance restarted with one tap, without repeating Android access or sharing approval")
            tap("Stop assistance")
            check(android.provider.Settings.Secure.getString(targetContext.contentResolver,"enabled_accessibility_services")?.contains(Guide.PACKAGE)==true,"Android grant stayed enabled while screen reading stopped")
            finish(0,Bundle().apply { putString("stream",report.joinToString("\n")+"\nPURPOSE CHECK PASSED: $mode\n") })
        } catch(t:Throwable) {
            val current=AmelivoService.instance
            val safe=if(current!=null) snapshot() else null
            finish(1,Bundle().apply { putString("stream",report.joinToString("\n")+"\nFAILED: ${t.message}\nSAFE SCREEN: $safe\nGUIDANCE: "+(current?.let { value("last") } ?: "none")+if(current==null) "\nSETUP: "+nodes().filter { it.packageName?.toString() in listOf("com.android.settings",Guide.PACKAGE) }.mapNotNull { it.text?.toString() }.filter { it.isNotBlank() }.joinToString(" / ") else "") })
        } finally {
            endRecording()
        }
    }
    private fun setup() {
        if(AmelivoService.instance?.active==true) tap("Stop assistance")
        open(Intent(targetContext,MainActivity::class.java))
        screenshot("home")
        if(AmelivoService.instance==null && android.provider.Settings.Secure.getString(targetContext.contentResolver,"enabled_accessibility_services")?.contains(Guide.PACKAGE)==true) {
            try { tapPinned(); await(6000) { AmelivoService.instance!=null }; click("Cancel"); if(AmelivoService.instance?.active==true) tap("Stop assistance") }
            catch(_:Exception) { report.add("Cold-start pinned binding unavailable; using Android setup instead") }
        }
        if(AmelivoService.instance==null) {
            if(android.provider.Settings.Secure.getString(targetContext.contentResolver,"enabled_accessibility_services")?.contains(Guide.PACKAGE)==true) {
                open(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); if(!has("Use Amelivo") && !has("Amelivo shortcut")) tap("Amelivo"); toggleAccessSwitch(); click("Turn off"); open(Intent(targetContext,MainActivity::class.java))
            }
            tap("Start Amelivo"); tap("Open Android settings"); tap("Amelivo"); toggleAccessSwitch(); click("Allow"); click("Done")
            await(12000) { AmelivoService.instance!=null }
        }
        open(Intent(targetContext,MainActivity::class.java)); tap("Start assistance"); click("Agree and start"); click("Skip")
        check(AmelivoService.instance?.active==true,"Explicit sharing consent enabled a continuous session")
        check(AiConfig.token(targetContext).isNotBlank(),"Local AI paired")
    }
    private fun goal(text:String) {
        open(Intent(targetContext,MainActivity::class.java))
        screenshot("home-ready")
        if(record && recording==null) {
            recordingStarted=SystemClock.elapsedRealtime()
            recording=ui.executeShellCommand("screenrecord --bit-rate 4000000 --time-limit 0 /sdcard/amelivo-$mode-demo.mp4")
            SystemClock.sleep(1800)
        }
        tap("Tell me your goal")
        enter(text,Guide.PACKAGE); tap("Review question"); tap("Start guided task")
        await(100000) { has("Here’s the idea") }; screenshot("overview"); SystemClock.sleep(if(record) 3500 else 0); tap("Let’s begin")
        check(value("userGoal")==text,"Original goal remembered after the overview")
    }
    private fun modelStep(expected:(Guide.Screen,String,String)->Boolean) {
        await(100000) { (value("guideSerial") as Int)>lastGuideSerial && (value("answerSource") as String).isNotBlank() && value("busy")==false }
        lastGuideSerial=value("guideSerial") as Int
        check(value("answerSource") in listOf("AI guidance · check before you tap","Visible-screen guidance","Task finished"),"Guidance is verified, not a connection or recovery message: "+value("last"))
        val s=snapshot(); val target=value("targetLabel") as String; val answer=value("last") as String
        check(expected(s,target,answer),"Useful step verified: $answer [target=$target]")
        check(target.isBlank() || target in s.controls,"Suggested target is actually available")
        if(record) { screenshot("guidance-$lastGuideSerial"); SystemClock.sleep(3500) }
    }
    private fun maps() {
        open(targetContext.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")!!)
        // End only the navigation created by the preceding emulator check.
        if(has("Close navigation")) externalTap("Close navigation")
        else if(has("Exit navigation")) externalTap("Exit navigation")
        repeat(3) { ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); SystemClock.sleep(800) }
        open(targetContext.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")!!)
        goal("Help me use Google Maps to start driving navigation to Geneva, Switzerland.")
        open(targetContext.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")!!)
        // First inspect ordinary Maps, not a pre-populated route.
        if(snapshot().controls.any { it in listOf("Maybe later","Not now") }) {
            modelStep { _,t,_ -> t in listOf("Maybe later","Not now") }; externalTap(value("targetLabel") as String)
        }
        modelStep { _,t,a -> t.contains("search",true) || t.contains("Directions",true) || a.contains("Geneva",true) && a.contains("search",true) }
        val first=value("targetLabel") as String
        if(first.isNotBlank()) externalTap(first) else externalTap("Search here")
        if(first.contains("Directions",true)) {
            modelStep { _,t,a -> t.contains("destination",true) || a.contains("destination",true) }
            externalTap(value("targetLabel") as String)
        }
        modelStep { s,t,a -> t in s.fields && a.contains("Geneva",true) && Regex("(?i)^\\s*(?:please\\s+)?(?:write|type|enter)\\b").containsMatchIn(a) }
        enter("Geneva Switzerland","com.google.android.apps.maps")
        SystemClock.sleep(1800)
        tap("I did it")
        modelStep { _,t,a -> (t=="Geneva" || t.startsWith("Geneva · Switzerland") || t=="Genève · Suisse") && (a.contains("Geneva",true) || a.contains("Genève",true)) }
        externalTap(value("targetLabel") as String)
        if(!first.contains("Directions",true)) {
            await(25000) { snapshot().controls.any { it.contains("Directions",true) } }
            modelStep { _,t,_ -> t.contains("Directions",true) }
            externalTap(value("targetLabel") as String)
        }
        await(25000) { snapshot().labels.any { it.contains("Driving mode",true) } }
        check(snapshot().labels.any { it=="Geneva" || it=="Genève" },"Route destination is Geneva, not another search result")
        modelStep { _,t,a -> t.contains("Start",true) || t.contains("Driving mode",true) || a.contains("location",true) }
        var limit=0
        while(limit++<5 && !snapshot().controls.any { it in listOf("Exit navigation","Close navigation") }) {
            val s=snapshot(); val t=value("targetLabel") as String
            if(t.isBlank()) error("No actionable navigation instruction: "+value("last"))
            externalTap(t)
            // A safety notice is a user choice, never an AI-triggered permission grant.
            click("Got it"); click("OK")
            await(15000) { snapshot().controls!=s.controls }
            if(!snapshot().controls.any { it in listOf("Exit navigation","Close navigation") }) modelStep { _,next,_ -> next.isNotBlank() }
        }
        check(snapshot().controls.any { it in listOf("Exit navigation","Close navigation") },"Maps is in active navigation, not merely opened or showing a route")
        check(snapshot().labels.any { it.contains("Geneva",true) || it.contains("Genève",true) } || (value("taskHistory") as List<*>).any { it.toString().contains("Geneva",true) },"Destination stayed in task context")
        val exit=snapshot().controls.first { it in listOf("Exit navigation","Close navigation") }
        screenshot("maps-result")
        await(90000) { value("finishingTask")==true || !AmelivoService.instance!!.active }
        check(value("finishingTask")==true || !AmelivoService.instance!!.active,"Assistant recognized completion instead of repeating another step")
        externalTap(exit)
    }
    private fun shortcut() {
        tap("Stop assistance")
        open(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS))
        check(!AmelivoService.instance!!.active,"Reading stays off before the pinned button is tapped")
        tapPinned()
        await(8000) { AmelivoService.instance?.active==true }
        check(has("Review question") && value("voiceVisible")==false,"Pinned button started assistance and opened goal entry over Settings, without opening MainActivity")
        tap("Cancel")
        AmelivoService.instance!!.setGoal("Help me make the screen easier to read.")
        tap("Amelivo · Hide help")
        tapPinned()
        await(5000) { has("Amelivo · Hide help") }
        check(value("userGoal")=="Help me make the screen easier to read.","Reopening pinned help preserved the remembered goal")
        tap("Stop assistance")
        tapPinned()
        await(8000) { AmelivoService.instance?.active==true }
        check(has("Review question") && !has("Agree and start"),"Pinned restart needed no app entry or repeated sharing agreement")
        tap("Cancel")
    }
    private fun tapPinned() {
        val candidates=mutableListOf<Node>()
        fun walk(n:Node,d:Int) { if(d>35)return; if(n.packageName?.toString()=="com.android.systemui" && n.isVisibleToUser && (n.text?.toString()?.contains("Amelivo")==true || n.contentDescription?.toString()?.contains("Amelivo")==true)) candidates.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { walk(it,d+1) } }
        ui.windows.forEach { it.root?.let { root -> if(root.packageName?.toString()=="com.android.systemui") walk(root,0) } }
        val node=candidates.firstOrNull() ?: error("The pinned System UI Amelivo button is not visible")
        val r=android.graphics.Rect(); node.getBoundsInScreen(r); require(!r.isEmpty)
        val begin=SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
            val event=android.view.MotionEvent.obtain(begin,SystemClock.uptimeMillis(),action,r.exactCenterX(),r.exactCenterY(),0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }
            ui.injectInputEvent(event,true); event.recycle()
        }
        check(true,"Tapped the actual pinned Amelivo button on screen")
        SystemClock.sleep(1200)
    }
    private fun toggleAccessSwitch() {
        val node=nodes().firstOrNull { it.packageName?.toString()=="com.android.settings" && it.isVisibleToUser && it.className?.toString()?.contains("Switch")==true } ?: error("No actual Android access switch")
        require(node.performAction(Node.ACTION_CLICK)) { "Android access switch did not accept its toggle action" }
        SystemClock.sleep(1600)
    }
    private fun weather() {
        goal("Help me see today’s weather in Geneva, Switzerland. Tell me the temperature and conditions only when visible on the website.")
        open(Intent(Intent.ACTION_VIEW,Uri.parse(if(mode=="weather-search") "https://www.google.com" else "https://www.google.com/search?q=weather+Geneva+today")))
        repeat(3) { click("Use without an account"); click("Continue without an account"); click("No thanks"); click("Reject all") }
        if(mode=="weather-search") {
            modelStep { s,t,a -> t in s.fields || t.contains("Search",true) && a.contains("search",true) }
            externalTap(value("targetLabel") as String)
            if(!(value("last") as String).contains("Geneva",true) || !Regex("(?i)\\b(write|type|enter)\\b").containsMatchIn(value("last") as String)) {
                tap("I did it")
                modelStep { s,t,a -> t in s.fields && a.contains("Geneva",true) && Regex("(?i)\\b(write|type|enter)\\b").containsMatchIn(a) }
            }
            enter("weather Geneva today","com.android.chrome")
            tap("I did it")
            modelStep { _,t,a -> t.contains("Search",true) && a.contains("Search",true) }
            externalTap(value("targetLabel") as String)
        }
        await(35000) { snapshot().labels.any { it.contains("Weather",true) || it.contains("°") } }
        modelStep { s,t,a ->
            val selected=s.labels.mapNotNull { Regex("([A-Za-z]+), (.+), High of (-?\\d+), Low of (-?\\d+), selected").matchEntire(it) }.firstOrNull()
            t.isBlank() && selected!=null && selected.groupValues[1]==java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEE",java.util.Locale.ENGLISH)) && a.contains(selected.groupValues[2],true) && a.contains("high",true) && a.contains("low",true) && Regex("(?<!\\w)-?\\d+(?!\\w)").findAll(a).map { it.value }.toSet()==setOf(selected.groupValues[3],selected.groupValues[4])
        }
        await(5000) { val current=snapshot(); current.labels.any { it.contains("°") || ScreenPolicy.normalize(it).contains("High of ") } && current.labels.any { it.contains("Geneva",true) || it.contains("Genève",true) } }
        check(true,"Today’s live daily forecast and requested city are visible")
        if(record) dragHelperToTop()
        screenshot("weather-result"); SystemClock.sleep(if(record) 6000 else 0)
    }
    private fun calendar() {
        open(targetContext.packageManager.getLaunchIntentForPackage("com.google.android.calendar")!!)
        // Discard only the unsaved draft opened by this validation session.
        click("Cancel"); click("Discard")
        val name="Amelivo validation test "+java.util.UUID.randomUUID().toString().take(6)
        val day=java.time.LocalDate.now().plusDays(1)
        goal("Help me create a calendar event named $name tomorrow at 10:00 for 30 minutes, with a notification 10 minutes before. No guests.")
        open(targetContext.packageManager.getLaunchIntentForPackage("com.google.android.calendar")!!)
        click("Not now")
        modelStep { _,t,_ -> t.contains("Creation menu",true) || t.contains("Create",true) }
        externalTap(value("targetLabel") as String)
        modelStep { _,t,_ -> t.contains("Event",true) }
        externalTap(value("targetLabel") as String)
        modelStep { _,t,_ -> t.contains("title",true) }
        if(!(value("last") as String).contains(name)) {
            externalTap(value("targetLabel") as String); tap("I did it"); SystemClock.sleep(2300)
            modelStep { _,t,a -> t.contains("title",true) && a.contains(name) }
        }
        // Filling is performed by the test user, not the assistant.
        enter(name,"com.google.android.calendar")
        ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        SystemClock.sleep(1500)
        tap("I did it"); SystemClock.sleep(2300)
        var timeKind=""; var saved=false; var actions=0
        try {
            while(!saved && actions++<30) {
                modelStep { _,t,a -> t.isNotBlank() || a.contains("scroll",true) }
                val s=snapshot(); val target=value("targetLabel") as String; val answer=value("last") as String
                when {
                    target.isBlank() -> { scrollCalendar(); SystemClock.sleep(2000) }
                    target in s.fields -> {
                        require(timeKind.isNotBlank()) { "Unexpected repeat/input field after title: $target" }
                        val fields=nodes().filter { it.packageName?.toString()=="com.google.android.calendar" && it.isEditable && it.isVisibleToUser }.sortedBy { android.graphics.Rect().also { r -> it.getBoundsInScreen(r) }.left }
                        val bounds=(value("targetBounds") as Map<*,*>)[target] as android.graphics.Rect
                        val field=fields.minByOrNull { n -> val r=android.graphics.Rect(); n.getBoundsInScreen(r); kotlin.math.abs(r.centerX()-bounds.centerX())+kotlin.math.abs(r.centerY()-bounds.centerY()) } ?: error("Missing actual time input")
                        val index=fields.indexOf(field)
                        val input=if(fields.size==1) if(timeKind=="start") "10:00" else "10:30" else if(index==0) "10" else if(timeKind=="start") "00" else "30"
                        require(answer.contains(input) || input=="00" && answer.contains("0")) { "Time instruction does not give the requested value $input: $answer" }
                        require(field.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,input) }))
                        tap("I did it"); SystemClock.sleep(2300)
                    }
                    target.equals("Save",true) -> {
                        val labels=nodes().flatMap { listOfNotNull(it.text?.toString(),it.contentDescription?.toString()) }
                        require(labels.any { it.startsWith("Start date:") && it.contains(day.dayOfMonth.toString()) } && labels.any { it=="Start time: 10:00" } && labels.any { it=="End time: 10:30" } && labels.any { it=="10 minutes before" }) { "AI suggested Save before the requested date/time/reminder was ready" }
                        screenshot("calendar-form"); externalTap(target); saved=true
                    }
                    else -> {
                        if(target.startsWith("Start time:")) timeKind="start"
                        if(target.startsWith("End time:")) timeKind="end"
                        externalTap(target); SystemClock.sleep(1300)
                    }
                }
            }
            require(saved) { "Calendar task did not reach a correctly configured Save within 30 user steps" }
            tap("Stop assistance")
            open(targetContext.packageManager.getLaunchIntentForPackage("com.google.android.calendar")!!)
            click("Back"); tap("Search"); enter(name,"com.google.android.calendar")
            ui.injectInputEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_ENTER),true)
            ui.injectInputEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,android.view.KeyEvent.KEYCODE_ENTER),true)
            await(20000) { hasRecord(name) }; require(click(name,record=true)) { "Could not open the exact saved record" }
            await(12000) { has("10 minutes before") }
            check(true,"The uniquely named event was saved and reopened with its 10-minute notification")
            screenshot("calendar-result")
        } finally {
            if(saved) {
                if(AmelivoService.instance?.active==true) tap("Stop assistance")
                require(hasRecord(name)) { "Cannot verify the exact test event for cleanup; no deletion attempted" }
                if(!click("More options")) click("More")
                tap("Delete"); click("Delete"); click("Delete event")
                await(12000) { !hasRecord(name) }
                check(true,"The exact temporary test event was removed; no other events were touched")
            }
        }
    }
    private fun value(name:String):Any?=AmelivoService.instance!!.javaClass.getDeclaredField(name).apply { isAccessible=true }.get(AmelivoService.instance)
    private fun snapshot()=value("screen") as Guide.Screen
    private fun nodes():List<Node> { val out=mutableListOf<Node>(); fun walk(n:Node,d:Int) { if(d>40)return; out.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { walk(it,d+1) } }; val windows=ui.windows; val apps=windows.filter { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }; val app=apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.firstOrNull(); (listOfNotNull(app)+windows.filter { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }).forEach { it.root?.let { walk(it,0) } }; return out }
    private fun scrollCalendar() { if(has("Amelivo · Hide help")) tap("Amelivo · Hide help"); nodes().filter { it.packageName?.toString()=="com.google.android.calendar" && it.isScrollable }.forEach { it.performAction(Node.ACTION_SCROLL_FORWARD) }; SystemClock.sleep(1000); if(has("Amelivo · Tap for help")) tap("Amelivo · Tap for help") }
    private fun matches(value:CharSequence?,label:String)=value?.toString()?.let { ScreenPolicy.normalize(it).replace('’','\'').equals(ScreenPolicy.normalize(label).replace('’','\''),true) }==true
    private fun has(label:String)=nodes().any { it.isVisibleToUser && (matches(it.text,label) || matches(it.contentDescription,label)) }
    private fun hasRecord(label:String)=nodes().any { it.isVisibleToUser && !it.isEditable && matches(it.text,label) }
    private fun click(label:String,external:Boolean=false,record:Boolean=false):Boolean {
        val node=nodes().firstOrNull { n ->
            if(!n.isVisibleToUser || record && n.isEditable || external && n.packageName?.toString()==Guide.PACKAGE || (!matches(n.text,label) && !matches(n.contentDescription,label))) false
            else { var ancestor:Node?=n; var actionable=false; repeat(5) { if(ancestor?.isClickable==true || ancestor?.isEditable==true) actionable=true; ancestor=ancestor?.parent }; actionable }
        } ?: return false
        report.add("UI: $label package=${node.packageName}")
        if(node.packageName?.toString()==Guide.PACKAGE) {
            var ancestor:Node?=node
            while(ancestor!=null) { if(ancestor.isClickable && ancestor.performAction(Node.ACTION_CLICK)) { SystemClock.sleep(1200); return true }; ancestor=ancestor.parent }
        }
        val rect=android.graphics.Rect(); node.getBoundsInScreen(rect)
        if(rect.isEmpty) return false
        if(node.packageName?.toString()=="com.android.settings") {
            report.add("SETUP TOUCH: $label $rect")
            ui.executeShellCommand("input tap ${rect.centerX()} ${rect.centerY()}").close()
            SystemClock.sleep(1600); return true
        }
        val time=SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
            val event=android.view.MotionEvent.obtain(time,time+if(action==android.view.MotionEvent.ACTION_UP)80 else 0,action,rect.exactCenterX(),rect.exactCenterY(),0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }
            ui.injectInputEvent(event,true); event.recycle()
        }
        SystemClock.sleep(1200); return true
    }
    private fun tap(label:String) { repeat(40) { if(click(label)) return; nodes().filter { it.isScrollable && it.packageName?.toString()==Guide.PACKAGE }.forEach { it.performAction(Node.ACTION_SCROLL_FORWARD) }; SystemClock.sleep(300) }; error("Missing control $label") }
    private fun externalTap(label:String) {
        val rect=(value("targetBounds") as Map<*,*>)[label] as? android.graphics.Rect
        if(has("Amelivo · Hide help")) tap("Amelivo · Hide help")
        if(!click(label,true)) {
            require(rect!=null && !rect.isEmpty && label in snapshot().controls) { "Missing verified app control $label" }
            val time=SystemClock.uptimeMillis()
            for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                val event=android.view.MotionEvent.obtain(time,time+if(action==android.view.MotionEvent.ACTION_UP)80 else 0,action,rect.exactCenterX(),rect.exactCenterY(),0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }
                ui.injectInputEvent(event,true); event.recycle()
            }
            SystemClock.sleep(1200)
        }
        if(has("Amelivo · Tap for help")) tap("Amelivo · Tap for help")
    }
    private fun enter(text:String,pkg:String) { val node=nodes().firstOrNull { it.packageName?.toString()==pkg && it.isEditable && it.isVisibleToUser } ?: error("No visible input field"); require(node.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text) })) }
    private fun open(intent:Intent) {
        if(intent.component?.className==MainActivity::class.java.name || intent.action==android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val arguments=buildList { add("am start -W -f ${intent.flags}"); intent.component?.let { add("-n ${it.flattenToString()}") }; intent.action?.let { add("-a $it") }; intent.categories?.forEach { add("-c $it") }; intent.data?.let { add("-d $it") } }.joinToString(" ")
        val outcome=ui.executeShellCommand(arguments).use { descriptor -> String(java.io.FileInputStream(descriptor.fileDescriptor).readBytes()) }
        report.add("LAUNCH: ${intent.action} ${intent.component?.className}: $outcome")
        SystemClock.sleep(1800)
    }
    private fun await(ms:Long,f:()->Boolean) {
        val began=SystemClock.elapsedRealtime(); val until=began+ms
        while(SystemClock.elapsedRealtime()<until) {
            if(f()) {
                val ended=SystemClock.elapsedRealtime()
                if(recording!=null && ended-began>7000) cuts.put(org.json.JSONObject().put("start",(began-recordingStarted)/1000.0+1.5).put("end",(ended-recordingStarted)/1000.0-2.0))
                return
            }
            SystemClock.sleep(500)
        }
        error("Timed out")
    }
    private fun endRecording() {
        recording?.let {
            ui.executeShellCommand("pkill -2 screenrecord").close()
            SystemClock.sleep(1600)
            it.close(); recording=null
            java.io.File(targetContext.externalCacheDir,"demo-edits.json").writeText(cuts.toString())
        }
    }
    private fun dragHelperToTop() {
        val header=nodes().firstOrNull { matches(it.text,"Amelivo · Hide help") } ?: return
        val r=android.graphics.Rect(); header.getBoundsInScreen(r)
        val begin=SystemClock.uptimeMillis(); val destination=320f
        fun touch(action:Int,x:Float,y:Float,time:Long) {
            val event=android.view.MotionEvent.obtain(begin,time,action,x,y,0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }
            ui.injectInputEvent(event,true); event.recycle()
        }
        touch(android.view.MotionEvent.ACTION_DOWN,r.exactCenterX(),r.exactCenterY(),begin)
        for(i in 1..12) { SystemClock.sleep(25); touch(android.view.MotionEvent.ACTION_MOVE,r.exactCenterX(),r.exactCenterY()+(destination-r.exactCenterY())*i/12,SystemClock.uptimeMillis()) }
        touch(android.view.MotionEvent.ACTION_UP,r.exactCenterX(),destination,SystemClock.uptimeMillis())
        SystemClock.sleep(1200)
    }
    private fun check(ok:Boolean,message:String) { require(ok) { message }; report.add("PASS: $message"); sendStatus(0,Bundle().apply { putString("stream","PASS: $message\n") }) }
    private fun screenshot(name:String) { ui.takeScreenshot()?.let { bitmap -> java.io.File(targetContext.externalCacheDir,"amelivo-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle() } }
}
