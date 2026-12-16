package org.milo.prototype

import android.app.*
import android.content.Intent
import android.os.*
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Drives real website buttons and requires real model responses; no canned AI fixtures. */
class BookingInstrumentation:Instrumentation() {
    private lateinit var ui:UiAutomation
    private val report=mutableListOf<String>()
    private var settingsOnly=false
    private var browserOnly=false
    override fun onCreate(args:Bundle?) { super.onCreate(args); browserOnly=args?.getString("mode")=="browser"; settingsOnly=browserOnly || args?.getString("mode")=="settings"; start() }
    override fun onStart() {
        try {
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            val name=targetContext.applicationInfo.loadLabel(targetContext.packageManager).toString()
            if(AmelivoService.instance?.active==true) tap("Stop assistance")
            open(MainActivity::class.java)
            check(nodes().filter { it.packageName?.toString()==Guide.PACKAGE }.mapNotNull { it.text?.toString() }.none { it.contains(Regex("(?i)demo|prototype|researcher|practice|testing")) },"Normal home interface has no practice, research or testing commands")
            if(AmelivoService.instance==null) {
                if(android.provider.Settings.Secure.getString(targetContext.contentResolver,"enabled_accessibility_services")?.contains(Guide.PACKAGE)==true) {
                    targetContext.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); pause(); tap(name); tap("Use $name"); click("Turn off"); open(MainActivity::class.java)
                }
                tap("Start $name"); tap("Open Android settings"); tap(name); tap("Use $name"); click("Allow")
                repeat(30) { if(AmelivoService.instance==null) SystemClock.sleep(200) }
            }
            check(AmelivoService.instance!=null,"Android accessibility connected")
            open(MainActivity::class.java); tap("Start assistance"); click("Agree and start"); click("Skip")
            check(AmelivoService.instance?.active==true,"Session started with explicit consent")
            check(AiConfig.token(targetContext).isNotBlank(),"Local model pairing is present")
            if(!settingsOnly) {
            openTravel("train")
            tap("Amelivo · Tap for help"); if(click("Allow this app")) tap("Allow for this session"); tap("Guide me"); tap("Start AI guidance")
            for(kind in listOf("train","flight")) {
                if(kind=="flight") openTravel("flight")
                for(step in 0..5) {
                    await(120000) { snapshot().key=="booking:$kind:$step" && text("AI guidance · check before you tap") }
                    val s=snapshot()
                    check(s.isBookingDemo && s.safe,"$kind stage $step read from the live website with a model answer")
                    val target=Guide.target(s)
                    if(kind=="train" && step==3) ui.takeScreenshot()?.let { bitmap -> java.io.File(targetContext.externalCacheDir,"amelivo-guidance.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle() }
                    if(target!=null) { check(target in s.controls,"$target is a real visible website control"); val service=AmelivoService.instance!!; val suggested=service.javaClass.getDeclaredField("targetLabel").apply { isAccessible=true }.get(service) as String; check(suggested==target,"Model suggested the correct next control: $suggested"); tap(target) }
                    else check(text("Your journey is booked"),"$kind demo completed through simulated payment")
                }
            }
            }
            if(browserOnly) {
                AmelivoService.instance?.setGoal("Help me finish booking this train journey.")
                targetContext.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("http://127.0.0.1:8765/travel")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); pause()
                repeat(6) { click("Use without an account"); click("Continue without an account"); click("No thanks"); SystemClock.sleep(500) }
                await(20000) { snapshot().app.contains("chrome") && snapshot().safe && "Find trains" in snapshot().labels }
                check(AmelivoService.instance?.active==true && snapshot().key=="external","Opening Chrome kept the agreed session active without another app permission")
                for(target in listOf("Find trains","Choose this train","Continue with Alex","Continue to payment","Pay CHF 29.00")) {
                    click("Amelivo · Tap for help")
                    tap("Next step"); tap("Send question")
                    await(90000) { text("AI guidance · check before you tap") }
                    val s=AmelivoService.instance!!
                    val suggested=s.javaClass.getDeclaredField("targetLabel").apply { isAccessible=true }.get(s) as String
                    check(suggested==target && snapshot().safe && s.active,"Chrome AI guidance stayed active and identified $target")
                    if(target=="Continue to payment") ui.takeScreenshot()?.let { bitmap -> java.io.File(targetContext.externalCacheDir,"amelivo-browser.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle() }
                    tap("Amelivo · Hide help"); tap(target)
                }
                await(10000) { "Your journey is booked" in snapshot().labels }
                check(AmelivoService.instance?.active==true,"Browser payment simulation completed without pausing or stopping sharing")
            }
            runOnMainSync { AmelivoService.instance?.setGoal("") }
            targetContext.startActivity(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            pause()
            click("Amelivo · Tap for help")
            if(click("Allow this app")) tap("Allow for this session"); tap("More"); tap("Ask a question")
            val field=nodes().first { it.className?.toString()=="android.widget.EditText" }
            field.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"How can I change brightness?") })
            tap("Continue"); tap("Send question")
            await(120000) { text("AI guidance · check before you tap") && nodes().any { it.packageName?.toString()==Guide.PACKAGE && it.text?.toString()?.contains("brightness",true)==true } }
            check(true,"Real model guided the external Android Settings screen")
            val before=cardBounds()
            val handle=nodes().first { it.text?.toString()=="Amelivo · Hide help" }
            val rect=android.graphics.Rect(); handle.getBoundsInScreen(rect)
            val start=SystemClock.uptimeMillis()
            fun touch(action:Int,time:Long,yy:Float) { val event=android.view.MotionEvent.obtain(start,time,action,rect.exactCenterX(),yy,0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }; ui.injectInputEvent(event,true); event.recycle() }
            touch(android.view.MotionEvent.ACTION_DOWN,start,rect.exactCenterY())
            touch(android.view.MotionEvent.ACTION_MOVE,start+80,rect.exactCenterY()-180)
            touch(android.view.MotionEvent.ACTION_UP,start+140,rect.exactCenterY()-180); pause()
            val moved=cardBounds(); check(moved.top<before.top-100,"Dragging the guidance card moved it upward instead of snapping to the bottom")
            tap("More"); tap("Smaller"); val small=cardBounds()
            check(small.width()<moved.width() && small.height()<moved.height(),"Smaller reduced the card while keeping guidance visible")
            runOnMainSync { AmelivoService.instance?.refreshOverlay() }; pause()
            check(kotlin.math.abs(cardBounds().top-small.top)<15,"Moved card position survived a guidance refresh")
            ui.takeScreenshot()?.let { bitmap -> java.io.File(targetContext.externalCacheDir,"amelivo-movable.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle() }
            tap("More"); tap("Bigger")
            tap("Stop assistance"); check(AmelivoService.instance?.active!=true,"Stop ended screen reading and removed the overlays")
            targetContext.startActivity(Intent(targetContext,VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("test",true)); pause()
            SystemClock.sleep(2000); tap("Hear a voice sample")
            await(20000) { nodes().any { it.text?.toString()?.startsWith("Voice sample finished")==true } }
            check(true,"Android offline text-to-speech completed a voice sample")
            tap("Done"); open(MainActivity::class.java)
            finish(0,Bundle().apply { putString("stream",report.joinToString("\n")+if(settingsOnly) "\nNORMAL APP CHECKS PASSED\n" else "\nBOOKING AND CROSS-APP CHECKS PASSED\n") })
        } catch(t:Throwable) { finish(1,Bundle().apply { putString("stream",report.joinToString("\n")+"\nFAILED: ${t.message}\nVISIBLE: "+nodes().mapNotNull { it.text?.toString() }.distinct().joinToString(" / ")) }) }
    }
    private fun pause()=SystemClock.sleep(1200)
    private fun openTravel(kind:String) { targetContext.startActivity(Intent().setClassName(Guide.TRAVEL_PACKAGE,"org.amelivo.travel.TravelActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("kind",kind).putExtra("guidanceSpace",true)); pause() }
    private fun open(c:Class<out Activity>) { targetContext.startActivity(Intent(targetContext,c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); pause() }
    private fun snapshot():Guide.Screen { val s=AmelivoService.instance?:error("Session ended"); return s.javaClass.getDeclaredField("screen").apply { isAccessible=true }.get(s) as Guide.Screen }
    private fun check(ok:Boolean,message:String) { require(ok) { message }; report.add("PASS: $message"); sendStatus(0,Bundle().apply { putString("stream","PASS: $message\n") }) }
    private fun text(value:String)=nodes().any { it.isVisibleToUser && it.text?.toString()==value }
    private fun cardBounds():android.graphics.Rect {
        var node=nodes().first { it.text?.toString()=="Amelivo · Hide help" }
        while(node.parent!=null) node=node.parent
        return android.graphics.Rect().also { node.getBoundsInScreen(it) }
    }
    private fun nodes():List<Node> { val out=mutableListOf<Node>(); fun walk(n:Node,d:Int) { if(d>40)return; out.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { walk(it,d+1) } }; ui.windows.forEach { it.root?.let { walk(it,0) } }; return out }
    private fun click(label:String):Boolean {
        for(n in nodes().filter { it.isVisibleToUser && it.text?.toString()?.replace('’','\'')?.equals(label.replace('’','\''),true)==true }) {
            if(n.packageName?.toString()==Guide.TRAVEL_PACKAGE || n.packageName?.toString()?.contains("chrome")==true) {
                val rect=android.graphics.Rect(); n.getBoundsInScreen(rect)
                if(!rect.isEmpty) {
                    val time=SystemClock.uptimeMillis()
                    val down=android.view.MotionEvent.obtain(time,time,android.view.MotionEvent.ACTION_DOWN,rect.exactCenterX(),rect.exactCenterY(),0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }
                    val up=android.view.MotionEvent.obtain(time,time+80,android.view.MotionEvent.ACTION_UP,rect.exactCenterX(),rect.exactCenterY(),0).apply { source=android.view.InputDevice.SOURCE_TOUCHSCREEN }
                    ui.injectInputEvent(down,true); ui.injectInputEvent(up,true); down.recycle(); up.recycle(); pause(); return true
                }
            }
            var a:Node?=n; while(a!=null) { if(a.isClickable && a.performAction(Node.ACTION_CLICK)) { pause(); return true }; a=a.parent }
        }; return false
    }
    private fun tap(label:String) { repeat(24) { i -> if(click(label)) return; val scroll=nodes().filter { it.isVisibleToUser && it.isScrollable }; val own=scroll.filter { it.packageName?.toString()==Guide.PACKAGE }; (own.ifEmpty { scroll }).forEach { it.performAction(if(i<12) Node.ACTION_SCROLL_FORWARD else Node.ACTION_SCROLL_BACKWARD) }; SystemClock.sleep(250) }; error("Cannot find $label") }
    private fun await(ms:Long,condition:()->Boolean) { val end=SystemClock.elapsedRealtime()+ms; while(SystemClock.elapsedRealtime()<end) { if(condition()) return; SystemClock.sleep(500) }; error("Timed out waiting for live model guidance: ${snapshot()}") }
}
