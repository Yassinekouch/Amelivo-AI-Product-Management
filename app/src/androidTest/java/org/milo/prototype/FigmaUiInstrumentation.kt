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
    private lateinit var ui:UiAutomation
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); noteOnly=arguments?.getString("mode")=="note-layout"; planOnly=arguments?.getString("mode")=="plan-layout"; start() }
    override fun onStart() {
        try {
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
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
    private fun verifyPlanLayouts() {
        val opened=java.util.concurrent.atomic.AtomicInteger()
        val service=AmelivoService.instance!!
        val sections=listOf(SharingUi.Section("","Your request",listOf("Find an item")),SharingUi.Section("","App",emptyList(),apps=listOf(SharingUi.App("com.android.settings","Settings"),SharingUi.App("com.android.chrome","Chrome"))))
        runOnMainSync {
            SharingUi.launch(service,"Find an item",SharingUi.App("com.android.settings","Settings"),null,
                "We’ll start in your app and find the item together. You can take each step at your own pace, and check the words on the screen before making your choice. Your changes stay under your control, and you can stop whenever you want.",sections)
                .action("Open Settings",Ui.Style.PRIMARY) { opened.incrementAndGet() }.footer("Cancel" to {}).show()
        }
        await("Plan shows the actual destination and approval action") { has("Settings") && has("Plan & sharing") && has("Open Settings") }
        shot("plan-confirmation")
        tap("Plan & sharing")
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
        await("Active note has the step, receipt and actions") { has("Next step") && has("Shared this step") && has("I’ve done it") && has("More help") }
        shot("note-active")
        tap("Hide")
        await("Hidden help preserves sharing receipt and Stop") { has("Shared this step") && has("Stop") && nodes().any { it.contentDescription?.toString()=="Show Amelivo help" } }
        shot("note-hidden")
        val shortcut=nodes().first { it.contentDescription?.toString()=="Show Amelivo help" }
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
        await("Checking has one waiting message and no step action") { has("Checking this step…") && has("One moment, please.") && !has("I’ve done it") && !has("More help") }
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
        runOnMainSync { set("busy",false); set("finishingTask",true); set("taskActive",false); set("last","Your task is done."); service.refreshOverlay() }
        await("Completion offers another task without More help or Stop") {
            val completed=nodes().firstOrNull { it.isVisibleToUser && it.text?.toString()=="Task complete" }
            completed!=null && has("Start another task") && nodes().none {
                it.isVisibleToUser && it.windowId==completed.windowId && it.text?.toString() in setOf("More help","Stop")
            }
        }
        shot("note-complete")
        runOnMainSync {
            require(state("overlay")===stableWindow && detached==0) { "Completion detached the guide window" }
            service.stopSession()
            require(state("overlay")==null) { "Stop must remove the guide immediately" }
        }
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
