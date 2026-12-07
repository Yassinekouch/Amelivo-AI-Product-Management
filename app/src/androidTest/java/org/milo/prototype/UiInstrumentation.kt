package org.milo.prototype

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Drives the real Android UI. Mode agent-font also uses the configured live model. */
class UiInstrumentation:Instrumentation() {
    private lateinit var ui:UiAutomation
    private val report=mutableListOf<String>()
    private var mode=""
    override fun onCreate(args:Bundle?) { super.onCreate(args); mode=args?.getString("mode").orEmpty(); start() }
    override fun onStart() {
        try {
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            optional("Allow")
            launch()
            repeat(20) { if(AmelivoService.instance==null) SystemClock.sleep(200) }
            repeat(3) { if(AmelivoService.instance==null) tapShortcut() }
            if(AmelivoService.instance==null) {
                tap("Start help"); tap("Open Android settings"); tap("Amelivo")
                if(has("Use Amelivo")) tap("Use Amelivo") else {
                    expect("Android shortcut settings loaded") { nodes().any { it.isVisibleToUser && it.className?.toString()?.contains("Switch")==true } }
                    val toggle=nodes().first { it.isVisibleToUser && it.className?.toString()?.contains("Switch")==true }
                    if(toggle.isChecked) { toggle.performAction(Node.ACTION_CLICK); SystemClock.sleep(700) }
                    nodes().first { it.isVisibleToUser && it.className?.toString()?.contains("Switch")==true }.performAction(Node.ACTION_CLICK)
                }
                SystemClock.sleep(1600)
                optional("Allow"); optional("Done"); tapShortcut()
                repeat(30) { if(AmelivoService.instance==null) { optional("Allow"); optional("Done"); SystemClock.sleep(200) } }
            }
            require(AmelivoService.instance!=null) { "Android accessibility did not connect" }
            runOnMainSync { if(AmelivoService.instance?.active==true) AmelivoService.instance?.stopSession() }
            launch()
            if(mode in setOf("font-example","agent-start-recovery")) {
                verifyFontExample(checkConnectionRecovery=mode=="agent-start-recovery")
                finish(0,Bundle().apply { putString("stream","CHECKS PASSED: $mode\n") })
                return
            }
            if(mode.startsWith("agent-")) {
                try {
                    when(mode) {
                        "agent-font" -> verifyAgentFont()
                        "agent-volume" -> verifyAgentVolume()
                        "agent-sbb", "agent-destination", "agent-calendar" -> verifyAgentBrowser()
                        else -> error("Unknown Agent test mode: $mode")
                    }
                } finally {
                    runOnMainSync { if(AmelivoService.instance?.active==true) AmelivoService.instance?.stopSession() }
                }
                finish(0,Bundle().apply { putString("stream",report.joinToString("\n",postfix="\nAGENT CHECK PASSED: $mode\n")) })
                return
            }
            check(has("Start help") && has("Try an example") && has("Settings"),"Home shows one task entry, examples and settings")
            screenshot("home")
            tap("Try an example")
            check(has("Make text bigger") && has("Book a train ticket") && has("Book a flight"),"Examples are available on demand")
            tap("Back")
            tap("Start help"); optional("Agree and start"); optional("Skip")
            check(AmelivoService.instance?.active==true && has("What would you like to do?"),"Start opens task entry directly")
            check(nodes().first { matches(it,"Continue") }.isEnabled==false,"Empty task keeps Continue disabled")
            screenshot("task-entry")
            val input=nodes().first { it.className?.toString()=="android.widget.EditText" && it.isVisibleToUser }
            require(input.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Help me use Maps") }))
            check(nodes().first { matches(it,"Continue") }.isEnabled,"Typing enables Continue")
            tap("Continue")
            expect("Task review shows the request before sending") { has("Ready to send?") && has("Help me use Maps") && has("Start guided task") }
            screenshot("review")
            tap("See what may be shared"); check(has("Hide details"),"Sharing details expand on request")
            tap("Hide details"); tap("Cancel")
            tap("Show help")
            check(has("Hide") && has("More") && has("Stop"),"Expanded help has clear hide, options and stop controls")
            val full=cardBounds()
            screenshot("help")
            tap("More"); tap("Voice & display"); tap("Smaller")
            val small=cardBounds()
            check(small.width()<full.width() && small.height()<full.height() && small.contains(bounds("Stop")),"Compact help is smaller and keeps Stop inside the card")
            tap("More"); tap("Voice & display"); tap("Bigger")
            tap("Hide"); check(has("Show help") && has("Stop assistance"),"Hidden help keeps an explicit way to reopen and stop")
            tap("Stop assistance")
            check(AmelivoService.instance?.active!=true && !has("Show help"),"Stop removes the assistant overlay")
            launch(); tap("Settings"); tap("Largest text"); tap("Done")
            check(bounds("Start help").width()>0 && bounds("Settings").width()>0,"Largest text keeps task entry and settings accessible")
            screenshot("large-text")
            tap("Start help"); optional("Skip")
            expect("Large-text task entry keeps its actions visible") { has("Continue") && has("Cancel") && has("Stop assistance") }
            screenshot("large-task-entry")
            tap("Cancel"); tap("Stop assistance")
            tap("Settings"); tap("Standard text"); tap("Done")
            finish(0,Bundle().apply { putString("stream",report.joinToString("\n",postfix="\nUI CHECKS PASSED\n")) })
        } catch(t:Throwable) {
            screenshot("failure")
            finish(1,Bundle().apply { putString("stream",report.joinToString("\n")+"\nFAILED: ${t.stackTraceToString()}\nVISIBLE: "+nodes().mapNotNull { it.text?.toString() }.distinct().joinToString(" / ")) })
        }
    }
    private fun startAssistance() {
        tap("Start help"); optional("Agree and start"); optional("Skip"); optional("Cancel")
        check(AmelivoService.instance?.active==true,"Amelivo assistance is active")
    }
    private fun beginGoal(goal:String) {
        await("Collapsed or expanded assistant") { has("Show help") || has("Ask for help") }
        if(!has("Ask for help")) tap("Show help")
        tap("Ask for help")
        enterMessage(goal)
        tap("Start guided task")
        await("Live Agent session", 60000) { (state("agentSession") as? String).orEmpty().isNotEmpty() }
    }
    private fun enterMessage(text:String) {
        val input=nodes().first { it.className?.toString()=="android.widget.EditText" && it.isVisibleToUser && it.packageName?.toString()==Guide.PACKAGE }
        require(input.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text) }))
        tap("Continue")
    }
    private fun moveSlider(slider:Node, destination:Float) {
        val bounds=Rect().also { slider.getBoundsInScreen(it) }
        val range=slider.rangeInfo ?: error("Slider has no accessible range")
        val fraction=(range.current-range.min)/(range.max-range.min)
        fun x(position:Float)=bounds.left+(0.05f+0.90f*position)*bounds.width()
        val start=SystemClock.uptimeMillis()
        for(i in 0..12) {
            val action=when(i) { 0 -> android.view.MotionEvent.ACTION_DOWN; 12 -> android.view.MotionEvent.ACTION_UP; else -> android.view.MotionEvent.ACTION_MOVE }
            val event=android.view.MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x(fraction+(destination-fraction)*i/12),bounds.exactCenterY(),0)
            event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { require(ui.injectInputEvent(event,true)) } finally { event.recycle() }
            SystemClock.sleep(25)
        }
    }
    private fun verifyAgentVolume() {
        val audio=targetContext.getSystemService(android.media.AudioManager::class.java)
        val stream=android.media.AudioManager.STREAM_MUSIC
        val original=audio.getStreamVolume(stream)
        val baseline=(audio.getStreamMaxVolume(stream)*2/3).coerceAtLeast(2)
        try {
            command("cmd media_session volume --stream 3 --set $baseline")
            startAssistance()
            targetContext.startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            await("Visible Media volume slider") { slider("Media volume")!=null }
            beginGoal("Lower the media volume")
            await("Guide targets Media volume", 60000) { state("targetLabel")=="Media volume" && state("nextAction")=="adjust" }
            if(has("Hide")) tap("Hide")
            val before=audio.getStreamVolume(stream)
            val popupSize=targetContext.resources.displayMetrics
            val x=popupSize.widthPixels/2
            val y=popupSize.heightPixels
            command("input swipe $x ${y*8/10} $x ${y*2/10} 400")
            await("The slider is temporarily outside the viewport") { slider("Media volume")==null }
            await("Agent waits for the hidden control", 30000) { state("nextAction")=="adjust_check" && state("finishingTask")==false }
            check(true,"The Agent preserved the volume step while the target was hidden")
            if(has("Hide")) tap("Hide")
            command("input swipe $x ${y*2/10} $x ${y*8/10} 400")
            await("Media volume visible again") { slider("Media volume")!=null }
            if(has("Hide")) tap("Hide")
            moveSlider(slider("Media volume") ?: error("Media volume hidden"),0.2f)
            await("Media volume independently measured below baseline") { audio.getStreamVolume(stream)<before }
            await("Agent finished after real volume decrease",60000) { state("finishingTask")==true }
            check(true,"The real volume decrease completed the retained task")
        } finally {
            command("cmd media_session volume --stream 3 --set $original")
        }
    }
    private fun verifyAgentBrowser() {
        startAssistance()
        val calendar=mode=="agent-calendar"
        val path=if(calendar) "calendar" else "train"
        val url=android.net.Uri.parse("http://127.0.0.1:8876/scenarios.html?$path")
        targetContext.startActivity(Intent(Intent.ACTION_VIEW,url).setPackage("com.android.chrome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val initial=if(calendar) "Event title" else "Train connections"
        await("Local browser fixture $path",25000) {
            if(has(initial)) true
            else {
                listOf("Use without an account","Continue without an account","No thanks").any { click(it) }
                false
            }
        }
        if(calendar) {
            beginGoal("Create an event called Team sync at 10:00 AM in this page")
            await("Agent selects the title field",60000) { state("targetLabel")=="Event title" }
            if(has("Hide")) tap("Hide")
            changeBrowserField("Event title","Team sync")
            await("Agent guides Save and leaves the draft open",60000) { state("targetLabel")=="Save" && state("finishingTask")==false }
            check(!has("Event saved: Team sync"),"A populated draft remains unfinished")
            if(has("Hide")) tap("Hide")
            tap("Save")
            await("Saved record and Agent completion",60000) { has("Event saved: Team sync") && state("finishingTask")==true }
        } else {
            beginGoal("Review the direct train details for Lausanne to Zurich on this SBB test page")
            await("Agent selects the available train",60000) { state("targetLabel")=="View direct train" }
            check(true,"The Agent used the existing route without requesting either station again")
            if(mode=="agent-destination") {
                if(has("Hide")) tap("More") else { tap("Show help"); tap("More") }
                tap("Ask a question")
                enterMessage("Change the destination to Bern instead")
                tap("Send question")
                await("Agent uses the correction",60000) {
                    state("targetLabel")=="To" && state("nextAction") in listOf("tap","write") &&
                        state("last").toString().contains("Bern")
                }
                if(state("nextAction")=="tap") {
                    if(has("Hide")) tap("Hide")
                    focusBrowserField("To")
                    await("Agent guides entry after focusing the destination",60000) {
                        state("targetLabel")=="To" && state("nextAction")=="write" && state("last").toString().contains("Bern")
                    }
                }
                if(has("Hide")) tap("Hide")
                changeBrowserField("To","Bern")
                await("Updated route and next train step",60000) { has("Lausanne to Bern") && state("targetLabel")=="View direct train" }
            }
            if(has("Hide")) tap("Hide")
            tap("View direct train")
            val route=if(mode=="agent-destination") "Direct train details: Lausanne to Bern" else "Direct train details: Lausanne to Zurich"
            await("Expected train details and Agent completion",60000) { has(route) && state("finishingTask")==true }
        }
        check(true,"Agent completed the real browser interaction on the controlled test page")
        screenshot("$mode-complete")
    }
    private fun browserField(label:String)=nodes().first {
        it.isVisibleToUser && it.isEditable && it.packageName?.toString()=="com.android.chrome" &&
            (it.contentDescription?.toString()==label || it.hintText?.toString()==label) }
    private fun focusBrowserField(label:String) {
        touch(Rect().also { browserField(label).getBoundsInScreen(it) })
    }
    private fun changeBrowserField(label:String,text:String) {
        focusBrowserField(label)
        require(browserField(label).performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text) }))
        if(ui.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
            command("input keyevent 4")
        }
    }
    private fun verifyFontExample(checkConnectionRecovery:Boolean) {
        val prefs=targetContext.getSharedPreferences("preferences",0)
        val originalConsent=prefs.takeIf { it.contains("sharing_explained") }?.getBoolean("sharing_explained",false)
        val originalMode=prefs.takeIf { it.contains("agent_mode") }?.getBoolean("agent_mode",true)
        val connection=targetContext.getSharedPreferences("ai_connection",0)
        val originalPairing=if(checkConnectionRecovery) connection.getString("token",null) else null
        try {
            if(checkConnectionRecovery) {
                prefs.edit().putBoolean("agent_mode",true).apply()
                connection.edit().remove("token").apply()
            }
            tap("Try an example")
            check(bounds("Make text bigger").top<bounds("Book a train ticket").top &&
                bounds("Book a train ticket").top<bounds("Book a flight").top && !has("Use my phone"),
                "The font example comes first and replaces Use my phone")
            tap("Make text bigger")
            optional("Agree and start")
            optional("Skip")
            await("Standard task review for the example") {
                has("Ready to send?") && has("Make the text bigger") && has("Start guided task")
            }
            check(!has("Font size") && state("agentSession")=="","The example opens the normal review before navigation or AI requests")
            if(!checkConnectionRecovery) {
                tap("Cancel")
                return
            }
            tap("Start guided task")
            await("Connection recovery from Home") { has("Try again") && !has("I did it") }
            check((state("last") as? String)?.startsWith("AI is not connected yet.")==true,
                "Unpaired Agent mode explains the missing connection")
            tap("Try again")
            await("Retry returns to connection recovery") { has("Try again") }
            check(state("userGoal")=="Make the text bigger" && !has("I did it"),
                "Retry preserves the goal and does not loop through the screen-check prompt")
            tap("Stop")
            check(AmelivoService.instance?.active!=true && state("launchRecovery")==null,
                "Stop clears the recovery and its retry action")
        } finally {
            runOnMainSync { AmelivoService.instance?.stopSession() }
            val edit=prefs.edit()
            if(originalConsent==null) edit.remove("sharing_explained") else edit.putBoolean("sharing_explained",originalConsent)
            if(checkConnectionRecovery) {
                if(originalMode==null) edit.remove("agent_mode") else edit.putBoolean("agent_mode",originalMode)
                connection.edit().putString("token",originalPairing).apply()
            }
            edit.apply()
        }
    }

    private fun verifyAgentFont() {
        val viewport=Rect(0,24,400,800)
        val wideTarget=Rect(0,380,400,450)
        val free=OverlayPlacement.find(viewport,370,310,8,440,wideTarget)
        check(free?.y==450,"A wide target is avoided by checking space below it")
        check(OverlayPlacement.find(viewport,370,370,8,440,wideTarget)==null,
            "An oversized card requests a smaller layout when neither side fits")
        val original=command("settings get system font_scale")
        require(original=="null" || original.toFloatOrNull()?.isFinite()==true)
        try {
            command("settings put system font_scale 1.0")
            tap("Start help"); optional("Agree and start"); optional("Skip"); optional("Cancel")
            check(AmelivoService.instance?.active==true,"Amelivo assistance is active")
            targetContext.startActivity(Intent("android.settings.TEXT_READING_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            await("Android Font size slider") { fontSlider()!=null }
            if(!has("Ask for help")) tap("Show help")
            tap("Ask for help")
            val input=nodes().first { it.className?.toString()=="android.widget.EditText" && it.isVisibleToUser }
            val goal="Make the text bigger"
            require(input.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,goal) }))
            tap("Continue")
            await("Sharing preview") { has("Ready to send?") && has("Your question") && has("See what may be shared") }
            screenshot("sharing-preview")
            tap("See what may be shared")
            await("Screen sharing preview") { has("This screen") }
            tap("Hide details")
            tap("Start guided task")
            await("Agent guidance for Font size", 60000) { state("nextAction")=="adjust" && state("targetLabel")=="Font size" && has("I did it") }
            check((state("agentSession") as? String).orEmpty().isNotEmpty(),"A live /agent session selected the actual Font size slider")
            val target=Rect().also { fontSlider()!!.getBoundsInScreen(it) }
            check(!Rect.intersects(cardBounds(),target),"The card leaves the actual highlighted slider uncovered")
            tap("More"); tap("What was sent")
            await("Sharing confirmation") { has("Last share received") && has("See last share") }
            tap("See last share")
            await("Sharing categories") { has("Your request") && has("Screen words") && has("Buttons and settings") }
            tap("Your request")
            check(nodes().any { matches(it,"Make the text bigger") && it.packageName?.toString()==Guide.PACKAGE },
                "The last share shows what was sent in plain language")
            screenshot("sharing-receipt")
            tap("Done"); optional("Less")
            val before=command("settings get system font_scale").toFloat()

            val turn=state("guideSerial")
            tap("I did it")
            await("Completed check with no slider change", 60000) { state("guideSerial")!=turn && state("busy")==false }
            check(state("finishingTask")==false && command("settings get system font_scale").toFloat()==before,
                  "I did it without changing the slider does not finish the task")

            if(has("Hide")) tap("Hide")
            val slider=fontSlider() ?: error("Font size slider disappeared")
            val bounds=Rect().also { slider.getBoundsInScreen(it) }
            val range=slider.rangeInfo ?: error("Font size has no accessible range")
            val fraction=(range.current-range.min)/(range.max-range.min)
            fun x(position:Float)=bounds.left+(0.05f+0.90f*position)*bounds.width()
            val start=SystemClock.uptimeMillis()
            for(i in 0..12) {
                val action=when(i) { 0 -> android.view.MotionEvent.ACTION_DOWN; 12 -> android.view.MotionEvent.ACTION_UP; else -> android.view.MotionEvent.ACTION_MOVE }
                val event=android.view.MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x(fraction+(0.75f-fraction)*i/12),bounds.exactCenterY(),0)
                event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                try { require(ui.injectInputEvent(event,true)) } finally { event.recycle() }
                SystemClock.sleep(25)
            }
            await("Increased Android font_scale") { command("settings get system font_scale").toFloat()>before }
            check(true,"A real touch drag increased Android's font scale")
            if(has("I did it")) tap("I did it")
            await("Verified task completion", 60000) { state("finishingTask")==true && state("answerSource")=="Task finished" }
            check(true,"The Agent showed completion after the real adjustment")
            await("Rendered completion status") { has("Task complete") && has("Start another task") && has("Close") }
            check(nodes().first { matches(it,"Task complete") }.isClickable==false && !has("More") && !has("Stop"),
                "Completion is a status message with Close and Start another task as the actions")
            screenshot("agent-font-complete")
            tap("Start another task")
            await("The normal new-task input") {
                has("Continue") && nodes().any { it.isVisibleToUser && it.className?.toString()=="android.widget.EditText" }
            }
            check(state("userGoal")=="" && state("agentSession")=="","Starting another task clears the completed Agent task")
        } finally {
            runOnMainSync { if(AmelivoService.instance?.active==true) AmelivoService.instance?.stopSession() }
            command(if(original=="null") "settings delete system font_scale" else "settings put system font_scale $original")
            launch()
        }
    }
    private fun command(value:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(value))
        .bufferedReader().use { it.readText().trim() }
    private fun state(name:String):Any? {
        var value:Any?=null
        runOnMainSync { value=AmelivoService.instance?.let { it.javaClass.getDeclaredField(name).apply { isAccessible=true }.get(it) } }
        return value
    }
    private fun slider(label:String)=nodes().firstOrNull { it.isVisibleToUser && it.className?.toString()=="android.widget.SeekBar" && it.contentDescription?.toString()==label }
    private fun fontSlider()=slider("Font size")
    private fun await(description:String,timeout:Long=12000,condition:()->Boolean) {
        val end=SystemClock.elapsedRealtime()+timeout
        while(SystemClock.elapsedRealtime()<end) {
            if(condition()) return
            SystemClock.sleep(200)
        }
        error("Timed out: $description. Guidance: ${state("last")}")
    }
    private fun launch() { targetContext.startActivity(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(1400) }
    private fun nodes():List<Node> {
        val result=mutableListOf<Node>()
        fun walk(n:Node,depth:Int) { if(depth>40)return; result.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { walk(it,depth+1) } }
        ui.windows.forEach { it.root?.let { root -> walk(root,0) } }; return result
    }
    private fun has(label:String)=nodes().any { matches(it,label) }
    private fun matches(node:Node,label:String)=node.isVisibleToUser && node.text?.toString()?.equals(label,true)==true
    private fun bounds(label:String)=Rect().also { rect -> nodes().first { matches(it,label) }.getBoundsInScreen(rect) }
    private fun cardBounds():Rect { var root=nodes().first { it.isVisibleToUser && it.text?.toString()=="Hide" }; while(root.parent!=null) root=root.parent; return Rect().also { root.getBoundsInScreen(it) } }
    private fun click(label:String):Boolean {
        val node=nodes().filter { matches(it,label) }.firstOrNull { candidate -> var parent:Node?=candidate; while(parent!=null && !parent.isClickable) parent=parent.parent; parent!=null } ?: return false
        val rect=Rect(); node.getBoundsInScreen(rect); if(rect.isEmpty)return false
        touch(rect); SystemClock.sleep(1200); return true
    }
    private fun optional(label:String) { click(label) }
    private fun tapShortcut() {
        val node=nodes().firstOrNull { it.isVisibleToUser && it.packageName?.toString()=="com.android.systemui" && it.contentDescription?.toString()?.contains("Amelivo",true)==true } ?: return
        val rect=Rect(); node.getBoundsInScreen(rect); if(rect.isEmpty)return
        touch(rect)
        SystemClock.sleep(2200)
        optional("Allow"); optional("Done")
        SystemClock.sleep(1000)
        optional("Agree and start"); optional("Cancel")
    }
    private fun touch(rect:Rect) {
        val start=SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
            val event=android.view.MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,rect.exactCenterX(),rect.exactCenterY(),0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }
            ui.injectInputEvent(event,true); event.recycle()
        }
    }
    private fun tap(label:String) {
        repeat(20) { attempt ->
            if(click(label)) return
            nodes().filter { it.isVisibleToUser && it.isScrollable && it.packageName?.toString()==Guide.PACKAGE }.forEach { it.performAction(if(attempt<10) Node.ACTION_SCROLL_FORWARD else Node.ACTION_SCROLL_BACKWARD) }
            SystemClock.sleep(250)
        }; error("Cannot find $label")
    }
    private fun check(ok:Boolean,message:String) { require(ok) { message }; report.add("PASS: $message"); sendStatus(0,Bundle().apply { putString("stream","PASS: $message\n") }) }
    private fun expect(message:String,condition:()->Boolean) { repeat(16) { if(condition()) { check(true,message); return }; SystemClock.sleep(250) }; check(false,message) }
    private fun screenshot(name:String) { ui.takeScreenshot()?.let { bitmap -> java.io.File(targetContext.externalCacheDir,"ui-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle() } }
}
