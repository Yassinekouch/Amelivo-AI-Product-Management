package org.milo.prototype

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Exercises the redesigned entry and sharing flows without sending a model request. */
class FigmaUiInstrumentation:Instrumentation() {
    private var noteOnly=false
    private var planOnly=false
    private var homeOnly=false
    private var inputOnly=false
    private var pageOnly=false
    private var launchOnly=false
    private var autoFind=false
    private lateinit var ui:UiAutomation
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); autoFind=arguments?.getString("mode")=="auto-find"; launchOnly=autoFind || arguments?.getString("mode")=="launch-flow"; pageOnly=arguments?.getString("mode")=="ordinary-pages"; noteOnly=arguments?.getString("mode")=="note-layout"; planOnly=arguments?.getString("mode")=="plan-layout"; homeOnly=arguments?.getString("mode")=="home-layout"; inputOnly=arguments?.getString("mode")=="input-layout"; start() }
    override fun onStart() {
        try {
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            if(inputOnly) {
                verifyInputLayouts()
                finish(0,Bundle().apply { putString("stream","INPUT LAYOUT CHECKS PASSED\n") })
                return
            }
            if(homeOnly) {
                verifyHomeLayouts()
                finish(0,Bundle().apply { putString("stream","HOME RESPONSIVE CHECKS PASSED\n") })
                return
            }
            launch()
            // Instrumentation restarts the app process; restore the already-enabled
            // service rather than driving Settings or granting new consent.
            val enabled=android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("settings get secure enabled_accessibility_services")).bufferedReader().use { it.readText() }
            require(enabled.contains("org.milo.prototype.AmelivoService")) { "Enable Amelivo accessibility before this UI check" }
            ui.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
            try {
                val services=enabled.trim()
                android.provider.Settings.Secure.putString(targetContext.contentResolver,"enabled_accessibility_services",services.split(':').filterNot { it.endsWith("org.milo.prototype.AmelivoService") }.joinToString(":"))
                SystemClock.sleep(2000)
                android.provider.Settings.Secure.putString(targetContext.contentResolver,"enabled_accessibility_services",services)
                android.provider.Settings.Secure.putInt(targetContext.contentResolver,"accessibility_enabled",1)
            } finally { ui.dropShellPermissionIdentity() }
            await("Android reconnects screen help") { AmelivoService.instance!=null }
            runOnMainSync { AmelivoService.instance?.stopSession(); Ui.closeFlows() }
            launch()
            if(launchOnly) {
                val service=AmelivoService.instance!!
                if(autoFind) {
                    verifyAutoFind(service)
                    finish(0,Bundle().apply { putString("stream","AUTO FIND PASSED\n") })
                    return
                }
                val pending=AmelivoService::class.java.getDeclaredField("overviewPending").apply { isAccessible=true }
                runOnMainSync {
                    require(service.startSession())
                    pending.setBoolean(service,true)
                    service.refreshOverlay()
                    AmelivoService::class.java.getDeclaredMethod("showLaunchSheet",String::class.java,AiClient.LaunchPlan::class.java,Map::class.java,String::class.java,kotlin.jvm.functions.Function0::class.java).apply { isAccessible=true }
                        .invoke(service,"Choose your app",AiClient.LaunchPlan(app="com.android.settings"),mapOf("com.android.settings" to "Settings"),"Find an item",{})
                    require(!pending.getBoolean(service)) { "Planning must finish before asking for approval" }
                }
                await("Approval page has no guidance overlay blocking it") {
                    has("Open Settings") && !ui.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && it.root?.packageName?.toString()==targetContext.packageName }
                }
                shot("launch-unblocked")
                val button=nodes().first { it.isVisibleToUser && it.text?.toString()=="Open Settings" }
                val rect=Rect(); button.getBoundsInScreen(rect)
                val time=SystemClock.uptimeMillis()
                for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                    val event=android.view.MotionEvent.obtain(time,SystemClock.uptimeMillis(),action,rect.exactCenterX(),rect.exactCenterY(),0)
                    event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try { require(ui.injectInputEvent(event,true)) } finally { event.recycle() }
                }
                await("A real touch opens the selected app") { ui.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString()=="com.android.settings" && it.isActive } }
                await("Approval page closes after opening the app") { !FlowActivity.hasOpenPages }
                runOnMainSync { service.stopSession() }
                finish(0,Bundle().apply { putString("stream","LAUNCH FLOW CHECKS PASSED\n") })
                return
            }
            if(pageOnly) {
                runOnMainSync {
                    require(AmelivoService.instance!!.startSession())
                    AmelivoService::class.java.getDeclaredMethod("compose",Boolean::class.javaPrimitiveType).apply { isAccessible=true }.invoke(AmelivoService.instance,true)
                }
                await("Input opens as an ordinary application page") {
                    ui.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.findAccessibilityNodeInfosByText("Prefer to type?")?.isNotEmpty()==true }
                }
                SystemClock.sleep(700)
                shot("ordinary-input")
                val bitmap=requireNotNull(ui.takeScreenshot())
                try {
                    val color=bitmap.getPixel(bitmap.width/2,bitmap.height/40)
                    require(kotlin.math.abs(android.graphics.Color.red(color)-android.graphics.Color.red(Ui.cream))<5 && kotlin.math.abs(android.graphics.Color.blue(color)-android.graphics.Color.blue(Ui.cream))<5) { "Status background does not match the page" }
                } finally { bitmap.recycle() }
                val input=nodes().first { it.isVisibleToUser && it.className?.toString()=="android.widget.EditText" }
                require(input.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Help me use Maps") }))
                tap("Continue")
                await("Continue preserves the same request review") { has("Ready when\nyou are.") && has("Help me use Maps") && has("Start task") }
                shot("ordinary-review")
                tap("Cancel")
                await("Cancel returns to the app") { has("Talk to me") && has("Type instead") }
                runOnMainSync {
                    AmelivoService::class.java.getDeclaredMethod("compose",Boolean::class.javaPrimitiveType).apply { isAccessible=true }.invoke(AmelivoService.instance,true)
                }
                await("Input can reopen") { has("Prefer to type?") }
                ui.executeShellCommand("input keyevent 4").close()
                await("System Back closes the page") { has("Talk to me") && has("Type instead") }
                runOnMainSync { AmelivoService.instance?.stopSession() }
                finish(0,Bundle().apply { putString("stream","ORDINARY PAGE CHECKS PASSED\n") })
                return
            }
            if(planOnly) {
                runOnMainSync { require(AmelivoService.instance!!.startSession()) }
                verifyPlanLayouts()
                runOnMainSync { AmelivoService.instance?.stopSession() }
                finish(0,Bundle().apply { putString("stream","PLAN LAYOUT CHECKS PASSED\n") })
                return
            }
            if(noteOnly) {
                runOnMainSync { require(AmelivoService.instance!!.startSession()) }
                verifyGuidanceLayouts()
                runOnMainSync { AmelivoService.instance?.stopSession() }
                finish(0,Bundle().apply { putString("stream","NOTE LAYOUT CHECKS PASSED\n") })
                return
            }
            await("Home has direct voice, typing and examples") { has("Talk to me") && has("Type instead") && has("Make text bigger") }
            shot("home")
            tap("Type instead")
            await("Typing starts with Continue disabled") { has("What do you need?") && nodes().any { it.text?.toString()=="Continue" && !it.isEnabled } }
            shot("input-empty")
            val edit=nodes().first { it.isVisibleToUser && it.className?.toString()=="android.widget.EditText" }
            require(edit.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Help me use Maps") }))
            require(AmelivoService.instance?.active==false) { "Writing on Home must not begin sharing" }
            tap("Continue")
            await("Request review offers speech and typing edits") { has("Is this what you need?") && has("Speak again") && has("Edit by typing") }
            shot("request-review")
            tap("Continue"); optional("Agree and start"); optional("Skip")
            await("Review preserves the person's actual request") { has("Your request") && has("Help me use Maps") && has("Start task") }
            require(state("stepShared")==null) { "Review must not send the task before Start task" }
            shot("review")
            tap("What you share")
            await("Sharing details display the actual request and App list") { has("App") && has("Help me use Maps") && has("Start task") }
            shot("sharing-details")
            val appsLink=nodes().first { it.isVisibleToUser && it.text?.toString()?.startsWith("See all ")==true }.text.toString()
            tap(appsLink)
            await("App list shows live names without design placeholders") { has("Done") && !has("Design placeholder") }
            shot("all-apps")
            tap("Done"); tap("Back"); tap("Cancel")
            tap("Speak again")
            await("Missing offline language offers an explicit online choice") { has("Use online voice") }
            shot("voice-language-recovery")
            tap("Type instead")
            await("Voice failure keeps the draft on Home") { has("What do you need?") && has("Help me use Maps") && has("Amelivo") }
            shot("inline-draft")
            tap("Stop")
            await("Stop ends sharing, explains the result and preserves the shortcut") {
                AmelivoService.instance?.active==false && has("Help stopped.") && has("Start another task") &&
                    nodes().any { it.contentDescription?.toString()=="Start Amelivo help. Sharing is off." }
            }
            shot("stopped")
            tap("Start another task")
            await("A new task starts empty") { has("What do you need?") && nodes().any { it.text?.toString()=="Continue" && !it.isEnabled } }
            shot("new-task")
            tap("Cancel")
            verifyGuidanceLayouts()
            runOnMainSync { AmelivoService.instance?.stopSession() }
            finish(0,Bundle().apply { putString("stream","FIGMA UI CHECKS PASSED\n") })
        } catch(t:Throwable) {
            shot("failure")
            finish(1,Bundle().apply { putString("stream","FAILED: ${t.message}\n${t.stackTraceToString()}\n") })
        }
    }
    private fun verifyAutoFind(service:AmelivoService) {
        val prefs=targetContext.getSharedPreferences("ai_connection",0)
        val saved=listOf("mode","endpoint","provider","token").associateWith { prefs.getString(it,null) }
        val options=targetContext.getSharedPreferences("preferences",0)
        val consent=options.all["sharing_explained"] as? Boolean
        val server=java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1")).apply { soTimeout=12000 }
        fun field(name:String)=service.javaClass.getDeclaredField(name).apply { isAccessible=true }
        try {
            runOnMainSync {
                AiConfig.save(targetContext,"http://127.0.0.1:${server.localPort}","test-only-automatic-lookup-token","ollama")
                require(service.startSession())
                service.setGoal("Find an item")
                field("taskActive").setBoolean(service,true)
                field("panel").setBoolean(service,true)
                field("agentSession").set(service,"existing-session")
                field("agentApps").set(service,mapOf("com.android.settings" to "Settings"))
            }
            server.accept().use { socket ->
                socket.soTimeout=5000
                val input=socket.getInputStream().bufferedReader()
                require(input.readLine().startsWith("POST /plan "))
                var length=0
                while(true) {
                    val header=input.readLine() ?: error("Missing headers")
                    if(header.isEmpty()) break
                    if(header.startsWith("Content-Length:",true)) length=header.substringAfter(':').trim().toInt()
                }
                val data=org.json.JSONObject(CharArray(length) { input.read().toChar() }.concatToString())
                require(data.getString("goal")=="Find an item" && data.getJSONArray("apps").length()==1)
                val reply="""{"app_package":"com.android.settings","summary":"Find an item"}""".toByteArray()
                socket.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${reply.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(reply); flush()
                }
            }
            await("Automatic lookup goes straight to approval") { has("Open Settings") && !has("Find an app") }
            require(field("agentSession").get(service)=="existing-session")
            runOnMainSync { field("agentSession").set(service,"") }
            tap("Cancel")
            await("Cancellation closes approval") { !FlowActivity.hasOpenPages }
        } finally {
            server.close()
            runOnMainSync {
                field("agentSession").set(service,"")
                service.stopSession()
                prefs.edit().apply { saved.forEach { (k,v)->putString(k,v) } }.commit()
                options.edit().apply { if(consent==null) remove("sharing_explained") else putBoolean("sharing_explained",consent) }.commit()
            }
        }
    }
    private fun verifyInputLayouts() {
        val activity=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        fun set(name:String,value:Any) { MainActivity::class.java.getDeclaredField(name).apply { isAccessible=true }.set(activity,value) }
        fun render() { MainActivity::class.java.getDeclaredMethod("render").apply { isAccessible=true }.invoke(activity) }
        runOnMainSync { set("composing",true); set("reviewing",false); set("draft",""); render() }
        await("Input keeps voice, typing and examples together") { has("I’m here for you.") && has("Prefer to type?") && has("Not sure what to say?") }
        require(nodes().any { it.text?.toString()=="Continue" && !it.isEnabled })
        shot("input-updated")
        val input=nodes().first { it.isVisibleToUser && it.className?.toString()=="android.widget.EditText" }
        require(input.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Make the text bigger") }))
        await("Typing still enables the same Continue action") { nodes().any { it.text?.toString()=="Continue" && it.isEnabled } }
        runOnMainSync { set("reviewing",true); render() }
        await("Review preserves the user's words and existing editing actions") { has("Did I get that right?") && has("Make the text bigger") && has("Speak again") && has("Edit by typing") }
        shot("review-updated")
        tap("Cancel")
        await("Cancel returns to Home") { has("Talk to me") && has("Type instead") }
    }
    private fun verifyPlanLayouts() {
        val opened=java.util.concurrent.atomic.AtomicInteger()
        val service=AmelivoService.instance!!
        val sections=listOf(SharingUi.Section("","Your request",listOf("Find an item")),SharingUi.Section("","App",emptyList(),apps=listOf(SharingUi.App("com.android.settings","Settings"),SharingUi.App("com.android.chrome","Chrome"))))
        runOnMainSync {
            SharingUi.launch(service,"Find an item",SharingUi.App("com.android.settings","Settings"),null,
                "We’ll start in your app and find the item together. You can take each step at your own pace, and check the words on the screen before making your choice. Your changes stay under your control, and you can stop whenever you want.",sections)
                .action("Open Settings",Ui.Style.PRIMARY) { opened.incrementAndGet() }.footer("Cancel" to {}).show()
        }
        await("Plan shows the actual destination and approval action") { has("Settings") && has("Your privacy") && has("Open Settings") }
        shot("plan-confirmation")
        tap("Your privacy")
        await("Plan details keep a single app-list link and expandable text") { has("The plan") && has("Read full plan") }
        shot("plan-details")
        tap("Read full plan")
        tap("Show less")
        tap("App list · 2 apps")
        await("Plan app list contains real names") { has("All 2 apps") && has("Settings") && has("Chrome") }
        tap("Done")
        tap("Open Settings")
        await("Detail approval invokes the original action exactly once") { opened.get()==1 }
    }
    private fun verifyHomeLayouts() {
        val activity=startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        val preferences=targetContext.getSharedPreferences("preferences",0)
        val original=preferences.getFloat("font",1f)
        fun render() { runOnMainSync { MainActivity::class.java.getDeclaredMethod("render").apply { isAccessible=true }.invoke(activity) }; SystemClock.sleep(800) }
        try {
            for((name,font) in listOf("normal" to original,"large" to 1.3f)) {
                preferences.edit().putFloat("font",font).commit(); render()
                var scroll:android.widget.ScrollView?=null
                var footer:android.widget.TextView?=null
                runOnMainSync {
                    fun visit(view:android.view.View) {
                        if(view is android.widget.ScrollView) scroll=view
                        if(view is android.widget.TextView && view.text.toString()=="You make every tap.") footer=view
                        if(view is android.view.ViewGroup) for(i in 0 until view.childCount) visit(view.getChildAt(i))
                    }
                    visit(activity.window.decorView)
                    require(scroll!=null && footer!=null)
                    if(scroll!!.canScrollVertically(1)) scroll!!.fullScroll(android.view.View.FOCUS_DOWN)
                }
                SystemClock.sleep(300)
                runOnMainSync {
                    val viewport=Rect(); val textBounds=Rect()
                    require(scroll!!.getGlobalVisibleRect(viewport) && footer!!.getGlobalVisibleRect(textBounds)) { "Home footer cannot be reached" }
                    val location=IntArray(2); footer!!.getLocationOnScreen(location)
                    require(location[1]>=viewport.top && location[1]+footer!!.height<=viewport.bottom) { "Home footer is clipped" }
                    require(viewport.bottom-textBounds.bottom<=Ui.dp(targetContext,32)) { "Home leaves excess unused space below its footer" }
                }
                shot("home-responsive-$name")
            }
        } finally { preferences.edit().putFloat("font",original).commit(); render() }
    }

    private fun verifyGuidanceLayouts() {
        val service=AmelivoService.instance!!
        fun set(name:String,value:Any?) { AmelivoService::class.java.getDeclaredField(name).apply { isAccessible=true }.set(service,value) }
        runOnMainSync {
            val handler=AmelivoService::class.java.getDeclaredField("handler").apply { isAccessible=true }.get(service) as android.os.Handler
            val ticker=AmelivoService::class.java.getDeclaredField("ticker").apply { isAccessible=true }.get(service) as Runnable
            handler.removeCallbacks(ticker)
            set("screen",Guide.Screen("public-fixture",setOf("Display","Sound"),true,"com.android.settings",setOf("Display","Sound")))
            set("taskActive",true); set("panel",true); set("last","Choose the item you want to change.")
            set("stepShared",SharingUi.sections(org.json.JSONObject().put("question","Find an item").put("package","com.android.settings").put("labels",org.json.JSONArray(listOf("Display","Sound")))))
            service.refreshOverlay()
        }
        await("Compact active note preserves the receipt, done, stop and hide actions") {
            !has("Next step") && has("Your privacy") && has("✓ I’ve done it") && has("■ Stop") && has("− Hide")
        }
        val receipt=nodes().first { it.isVisibleToUser && it.text?.toString()=="Your privacy" }
        val done=nodes().first { it.isVisibleToUser && it.text?.toString()=="✓ I’ve done it" }
        val receiptBounds=Rect().also { receipt.getBoundsInScreen(it) }
        val doneBounds=Rect().also { done.getBoundsInScreen(it) }
        require(Rect.intersects(Rect(receiptBounds.left,receiptBounds.top,doneBounds.right,receiptBounds.bottom),doneBounds)) { "Sharing and step action must share the footer row" }
        shot("note-active")
        tap("Your privacy")
        await("Compact sharing still opens the full receipt") { has("Shared for this step") && has("Find an item") && has("Done") }
        tap("Done")
        val helpEntry=nodes().first { it.isVisibleToUser && it.contentDescription?.toString()=="Amelivo, more help. Drag to move." }
        require(helpEntry.performAction(Node.ACTION_CLICK))
        await("Header keeps the original More help page available") { has("Let’s try another way.") && has("Explain this step") && has("Back to guide") }
        tap("Back to guide")
        val sideInstruction="Tap “Display · Dark theme, font size, brightness” to open the display settings."
        runOnMainSync { set("last",sideInstruction); service.refreshOverlay() }
        tap("− Hide")
        await("Hidden help shows the instruction beside its shortcut") {
            has(sideInstruction) && !has("Your privacy") &&
                nodes().any { it.contentDescription?.toString()=="Show Amelivo help" }
        }
        runOnMainSync {
            val card=state("hiddenReceipt") as android.view.ViewGroup
            val text=card.getChildAt(0) as android.widget.TextView
            require(text.layout.lineCount>2 && (0 until text.layout.lineCount).all { text.layout.getEllipsisCount(it)==0 }) { "Side instruction must wrap fully without ellipsis" }
            require(text.height>=text.layout.height) { "Side instruction is vertically clipped" }
        }
        shot("note-hidden")
        val hiddenVersion=state("requestVersion")
        runOnMainSync { set("busy",true); set("stepShared",null); service.refreshOverlay() }
        await("Hidden help still shows progress while a request is running") { has("One moment…") && state("panel")==false && state("taskActive")==true }
        runOnMainSync {
            require(state("requestVersion")==hiddenVersion) { "Hide must not cancel an active request" }
            set("busy",false); set("last","Choose the next item."); service.refreshOverlay()
        }
        await("New guidance updates the hidden note without needing to reopen it") { has("Choose the next item.") && state("panel")==false }
        runOnMainSync {
            set("stepShared",SharingUi.sections(org.json.JSONObject().put("question","Find an item").put("package","com.android.settings").put("labels",org.json.JSONArray(listOf("Display","Sound")))))
        }
        val shortcut=nodes().first { it.contentDescription?.toString()?.endsWith("Show full help.")==true }
        require(shortcut.performAction(Node.ACTION_CLICK))
        var stableWindow:android.view.View?=null
        var detached=0
        runOnMainSync {
            stableWindow=state("overlay") as android.view.View
            stableWindow!!.addOnAttachStateChangeListener(object:android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view:android.view.View) {}
                override fun onViewDetachedFromWindow(view:android.view.View) { detached++ }
            })
        }
        runOnMainSync { set("busy",true); service.refreshOverlay() }
        await("Checking has one waiting message and keeps its header actions") {
            has("One moment…") && has("I’m checking how it went.") && !has("✓ I’ve done it") && has("■ Stop") && has("− Hide")
        }
        shot("note-checking")
        runOnMainSync {
            require(state("overlay")===stableWindow && stableWindow!!.isAttachedToWindow) { "Checking must keep the guide window attached" }
            // New updates may arrive before a resize animation finishes.
            set("busy",false); set("last","Choose the next item."); service.refreshOverlay()
            set("busy",true); service.refreshOverlay()
            set("busy",false); set("last","Choose the item you want to change."); service.refreshOverlay()
            require(state("overlay")===stableWindow && detached==0) { "Rapid updates detached the guide" }
        }
        SystemClock.sleep(400)
        runOnMainSync {
            val host=stableWindow as GuideOverlayWindow
            require(!host.transitionRunning && host.alpha==1f && host.childCount==1) { "Only the latest complete guide should remain after a transition" }
        }
        val preferences=targetContext.getSharedPreferences("preferences",0)
        val originalMotion=preferences.getBoolean("animation",true)
        try {
            preferences.edit().putBoolean("animation",false).commit()
            runOnMainSync {
                set("busy",true); service.refreshOverlay()
                val host=state("overlay") as GuideOverlayWindow
                require(host===stableWindow && !host.transitionRunning && host.alpha==1f) { "Reduced motion must update immediately without detaching" }
            }
        } finally { preferences.edit().putBoolean("animation",originalMotion).commit() }
        val originalFont=preferences.getFloat("font",1f)
        try {
            preferences.edit().putFloat("font",1.3f).commit()
            runOnMainSync {
                set("busy",false); set("last","Choose the item you want to change, then look for the option that matches what you need. You can open the full sharing details at any time.")
                service.refreshOverlay()
            }
            await("Large text keeps every compact action available") { has("✓ I’ve done it") && has("− Hide") && has("■ Stop") && has("Your privacy") }
            shot("note-long-large")
        } finally { preferences.edit().putFloat("font",originalFont).commit() }
        runOnMainSync { set("busy",false); set("finishingTask",true); set("taskActive",false); set("last","Your task is done."); service.refreshOverlay() }
        await("Completion offers another task without More help or Stop") {
            val completed=nodes().firstOrNull { it.isVisibleToUser && it.text?.toString()=="You did it!" }
            completed!=null && has("Help with something else") && has("All done") && nodes().none {
                it.isVisibleToUser && it.windowId==completed.windowId && it.text?.toString() in setOf("More help","Stop")
            }
        }
        shot("note-complete")
        runOnMainSync {
            require(state("overlay")===stableWindow && detached==0) { "Completion detached the guide window" }
            service.stopSession()
            require(state("overlay")==null) { "Stop must remove the guide immediately" }
        }
        runOnMainSync { service.stopWithFeedback() }
        await("Stopped page preserves the result and offers the original restart action") { has("Help stopped.") && has("Help with something else") && has("Back to home") }
        shot("stopped-updated")
        tap("Back to home")

    }
    private fun state(name:String):Any? = AmelivoService::class.java.getDeclaredField(name).apply { isAccessible=true }.get(AmelivoService.instance)
    private fun launch() { targetContext.startActivity(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(1500) }
    private fun nodes():List<Node> {
        val result=mutableListOf<Node>()
        fun walk(n:Node,depth:Int) { if(depth>40)return; result.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { walk(it,depth+1) } }
        ui.windows.forEach { it.root?.let { root -> walk(root,0) } }
        return result
    }
    private fun has(label:String)=nodes().any { it.isVisibleToUser && it.text?.toString()==label }
    private fun click(label:String):Boolean {
        var n=nodes().firstOrNull { it.isVisibleToUser && it.text?.toString()==label } ?: run {
            nodes().filter { it.isScrollable && it.packageName?.toString()=="org.milo.prototype" }.forEach { it.performAction(if(label=="Talk to me") Node.ACTION_SCROLL_BACKWARD else Node.ACTION_SCROLL_FORWARD) }
            return false
        }
        while(!n.isClickable) n=n.parent ?: return false
        val bounds=Rect(); n.getBoundsInScreen(bounds)
        require(bounds.width()>0 && bounds.height()>0) { "$label has no visible tap area" }
        return n.performAction(Node.ACTION_CLICK)
    }
    private fun tap(label:String) { await("Can tap $label") { click(label) }; SystemClock.sleep(800) }
    private fun optional(label:String) { if(has(label)) { click(label); SystemClock.sleep(800) } }
    private fun await(label:String,condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+30000
        while(SystemClock.elapsedRealtime()<deadline) { if(condition()) { sendStatus(0,Bundle().apply { putString("stream","PASS: $label\n") }); return }; SystemClock.sleep(300) }
        error(label)
    }
    private fun shot(name:String) { if(!::ui.isInitialized)return; ui.takeScreenshot()?.let { b -> java.io.File(targetContext.externalCacheDir,"figma-$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; b.recycle() } }
}
