package org.milo.prototype

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Exercises the real entry, review and overlay controls without sending a model request. */
class UiInstrumentation:Instrumentation() {
    private lateinit var ui:UiAutomation
    private val report=mutableListOf<String>()
    override fun onCreate(args:Bundle?) { super.onCreate(args); start() }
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
            check(has("Start help") && has("Try an example") && has("Settings"),"Home shows one task entry, examples and settings")
            screenshot("home")
            tap("Try an example")
            check(has("Book a train ticket") && has("Book a flight") && has("Use my phone"),"Examples are available on demand")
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
            tap("View shared screen text"); check(has("Hide screen text"),"Shared screen detail expands on request")
            tap("Hide screen text"); tap("Cancel")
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
