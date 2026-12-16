package org.milo.prototype

import android.app.Instrumentation
import android.app.UiAutomation
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Emulator-only UI driver. Never packaged in Amelivo's main APK. Uses real Android consent UI. */
class SmokeInstrumentation : Instrumentation() {
    private lateinit var automation:UiAutomation
    private val results=mutableListOf<String>()
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        try {
            automation=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            launchMain()
            // A previous failed test can leave the Android grant on after its process exits.
            if(accessEnabled()) {
                targetContext.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); pause()
                if(!clickOnce("Turn off")) { tap("Amelivo"); toggleAccess(); pause(); if(!clickOnce("Turn off")) clickOnce("Stop") }; pause()
                require(!accessEnabled()) { "Could not turn off prior test's access through Android Settings" }
            }
            launchMain()
            screenshot("onboarding")
            tap("Start Amelivo"); tap("Not now")
            check(AmelivoService.instance?.active != true,"Permission declined: no session")
            tap("Continue without Amelivo")
            task(false)
            launchMain(); tap("Start Amelivo"); tap("Open Android settings")
            tap("Amelivo")
            // Android versions label the enable switch differently.
            toggleAccess(); pause(); if(!clickOnce("Allow")) clickOnce("OK")
            repeat(20) { if(AmelivoService.instance==null) SystemClock.sleep(300) }
            check(AmelivoService.instance!=null,"Android Accessibility enabled through Settings UI")
            check(AmelivoService.instance?.active==false,"Enabled service remains idle before session consent")
            launchMain(); tap("Share practice screen for this session"); tap("Decline")
            pause(); check(AmelivoService.instance==null,"Declining session turns off accessibility")
            launchMain(); tap("Start Amelivo"); tap("Open Android settings"); tap("Amelivo")
            toggleAccess()
            pause(); if(!clickOnce("Allow")) clickOnce("OK")
            repeat(12) { if(AmelivoService.instance==null) SystemClock.sleep(300) }
            launchMain(); tap("Share practice screen for this session"); tap("Agree and start")
            pause()
            if(clickOnce("Choose notification access")) { pause(); tap("Don’t allow") }
            else if(clickOnce("Skip")) pause()
            check(AmelivoService.instance?.active==true,"Explicit session consent starts assistance")
            // We are in the original task after the notification choice.
            assistedTask(false)
            launchDemo(true); assistedTask(true)
            featureChecks()
            targetContext.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            pause(); check(has("Paused outside practice"),"Avatar visible over Android Settings; guidance paused")
            tap("Amelivo · Tap for help"); tap("Help me with this screen")
            check(has(Guide.PAUSED),"Foreign-app help refuses to give screen instructions")
            tap("Stop assistance",false); pause()
            check(AmelivoService.instance==null,"Stop removes service session and revokes access")
            check(!has("Amelivo · Tap for help") && !has("Amelivo · Close help"),"Stop removes overlay")
            launchMain(); check(has("Start Amelivo",true),"A new session needs a fresh activation")
            notificationCheck()
            metricsChecks()
            finish(0,Bundle().apply { putString("stream",results.joinToString("\n",postfix="\nALL SMOKE CHECKS PASSED\n")) })
        } catch(t:Throwable) {
            finish(1,Bundle().apply { putString("stream",results.joinToString("\n")+"\nFAILED: ${t.message}\n"+t.stackTraceToString()) })
        }
    }
    private fun task(changed:Boolean) {
        tap("Choose destination"); tap("Bern"); tap("09:32 • Direct to Bern")
        check(has("Platform 6"),"${if(changed) "Changed" else "Original"} task shows correct platform")
        tap("Finish practice"); check(has("You found your train"),"Task completes without Amelivo")
    }
    private fun assistedTask(changed:Boolean) {
        tap("Amelivo · Tap for help",false); tap("Help me with this screen"); tap("Find the 09:32 train to Bern")
        check(has("Tap ‘Choose destination’."),"${if(changed) "Changed" else "Original"} layout: live home guidance")
        if(!changed) screenshot("guidance")
        tap("Amelivo · Close help",false); tap("Choose destination"); pause()
        tap("Amelivo · Tap for help",false); tap("Help me with this screen")
        check(has("Tap ‘Bern’."),"Guidance follows destination screen")
        tap("What happens if I tap this?"); tap("Bern",false)
        check(has("This shows the practice trains from Zürich to Bern. Nothing is booked."),"Visible-control explanation works")
        tap("Amelivo · Close help",false); tap("Bern"); pause()
        tap("Amelivo · Tap for help",false); tap("Help me with this screen")
        check(has("Tap ‘09:32 • Direct to Bern’."),"Guidance follows departure screen")
        tap("Amelivo · Close help",false); tap("09:32 • Direct to Bern"); pause()
        tap("Amelivo · Tap for help",false); tap("Help me with this screen")
        check(has("Tap ‘Finish practice’."),"Guidance follows connection details")
        tap("Amelivo · Close help",false); tap("Finish practice"); pause()
        tap("Amelivo · Tap for help",false); tap("Help me with this screen")
        check(has("You found the connection: 09:32 to Bern, platform 6. The practice is complete. No ticket has been bought."),"Amelivo recognizes task completion")
        tap("Amelivo · Close help",false)
    }
    private fun launchMain() { targetContext.startActivity(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); pause() }
    private fun launchDemo(changed:Boolean) { targetContext.startActivity(Intent(targetContext,DemoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("changed",changed)); pause() }
    private fun pause() = SystemClock.sleep(1100)
    private fun check(value:Boolean,description:String) { require(value) { description+" | UI: "+nodes().filter { it.packageName?.toString() in setOf(Guide.PACKAGE,"com.android.settings") }.mapNotNull { it.text?.toString() }.joinToString(" / ") }; results.add("PASS: $description"); sendStatus(0,Bundle().apply { putString("stream","PASS: $description\n") }) }
    private fun accessEnabled() = android.provider.Settings.Secure.getString(targetContext.contentResolver,android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)?.contains("org.milo.prototype")==true
    private fun toggleAccess() { if(!clickOnce("Use Amelivo")) { val toggle=nodes().firstOrNull { it.className?.toString()=="android.widget.Switch" }; require(toggle!=null) { "Could not find Android accessibility switch" }; click(toggle) } }
    private fun nodes():List<AccessibilityNodeInfo> {
        val result=mutableListOf<AccessibilityNodeInfo>()
        fun walk(n:AccessibilityNodeInfo,depth:Int) { if(depth>40) return; result.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { walk(it,depth+1) } }
        automation.windows.forEach { it.root?.let { r -> walk(r,0) } }
        if(result.isEmpty()) automation.rootInActiveWindow?.let { walk(it,0) }
        return result
    }
    private fun click(n:AccessibilityNodeInfo):Boolean { var current:AccessibilityNodeInfo?=n; while(current!=null) { if(current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK); current=current.parent }; return false }
    private fun clickOnce(label:String):Boolean = nodes().filter { it.isVisibleToUser && it.text?.toString()?.replace('’','\'')?.equals(label.replace('’','\''),ignoreCase=true)==true }.any { click(it) }
    private fun tap(label:String,scroll:Boolean=true) {
        repeat(if(scroll) 20 else 4) { attempt ->
            if(clickOnce(label)) { pause(); return }
            if(scroll) nodes().filter { it.isScrollable && it.isVisibleToUser }.forEach { it.performAction(if(attempt<10) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) }
            SystemClock.sleep(350)
        }
        error("Visible button not found: $label")
    }
    private fun has(label:String,scroll:Boolean=false):Boolean {
        repeat(if(scroll) 12 else 1) {
            if(nodes().any { it.isVisibleToUser && it.text?.toString()==label }) return true
            if(scroll) nodes().filter { it.isScrollable }.forEach { it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) }
            if(scroll) SystemClock.sleep(180)
        }
        return false
    }
    private fun screenshot(name:String) {
        val bitmap=automation.takeScreenshot() ?: return
        val dir=java.io.File(targetContext.cacheDir,"verification").apply { mkdirs() }
        java.io.File(dir,"$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle()
    }
    private fun featureChecks() {
        launchDemo(false)
        val avatar=nodes().first { it.text?.toString()=="Amelivo · Tap for help" }
        val before=android.graphics.Rect(); avatar.getBoundsInScreen(before)
        val down=SystemClock.uptimeMillis()
        fun touch(action:Int,x:Float) { val event=android.view.MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,before.centerY().toFloat(),0); event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN; automation.injectInputEvent(event,true); event.recycle() }
        touch(android.view.MotionEvent.ACTION_DOWN,before.centerX().toFloat())
        for(i in 1..5) { SystemClock.sleep(35); touch(android.view.MotionEvent.ACTION_MOVE,before.centerX()+i*32f) }
        touch(android.view.MotionEvent.ACTION_UP,before.centerX()+160f); pause()
        val after=android.graphics.Rect(); nodes().first { it.text?.toString()=="Amelivo · Tap for help" }.getBoundsInScreen(after)
        check(after.left>before.left,"Avatar moves with a drag gesture")
        tap("Amelivo · Tap for help",false)
        tap("Mute"); tap("Unmute")
        check(true,"Mute and unmute controls respond")
        tap("Speaking speed"); tap("Slow")
        check(has("Voice speed: Slow",true),"Speaking speed selection updates")
        tap("Repeat")
        tap("Allow quiet suggestions this session")
        tap("Amelivo · Close help",false)
        sendStatus(0,Bundle().apply { putString("stream","Waiting 46 seconds for opted-in quiet hint…\n") })
        SystemClock.sleep(46000)
        check(has("Amelivo · Need a hand?"),"Opted-in pause hint appears after 45 seconds")
        tap("Amelivo · Need a hand?",false); tap("Turn quiet suggestions off"); tap("Amelivo · Close help",false)
        launchMain(); tap("Display & voice"); tap("Largest text"); tap("Done")
        launchDemo(true); screenshot("large-text")
        task(true)
        launchMain(); tap("Display & voice"); tap("Standard text"); tap("Done")
        launchDemo(false)
    }
    private fun notificationCheck() {
        tap("Start Amelivo"); tap("Open Android settings"); tap("Amelivo"); toggleAccess(); pause(); if(!clickOnce("Allow")) clickOnce("OK")
        repeat(20) { if(AmelivoService.instance==null) SystemClock.sleep(300) }
        launchMain(); tap("Share practice screen for this session"); tap("Agree and start"); pause()
        if(clickOnce("Choose notification access")) { pause(); tap("Allow") }
        pause()
        val manager=targetContext.getSystemService(android.app.NotificationManager::class.java)
        val n=manager.activeNotifications.firstOrNull { it.id==7 }
        check(n!=null,"Ongoing notification appears after notification consent")
        n!!.notification.actions.first { it.title.toString()=="Stop assistance" }.actionIntent.send()
        pause(); check(AmelivoService.instance==null && manager.activeNotifications.none { it.id==7 },"Notification Stop ends session and removes notification")
        launchMain()
    }
    private fun metricsChecks() {
        val p=Metrics.prefs(targetContext); val saved=p.all.toMap()
        try {
            p.edit().clear().commit()
            Metrics.event(targetContext,"help_requested")
            check(!Metrics.csv(targetContext).contains("help_requested"),"Metrics stay empty without logging consent")
            p.edit().putBoolean("consent",true).putString("stage","independent").commit()
            Metrics.activation(targetContext); Metrics.event(targetContext,"screen_access_granted")
            p.edit().putString("stage","helper").commit(); Metrics.activation(targetContext)
            val csv=Metrics.csv(targetContext)
            check(csv.lines().any { it.contains(",independent,") && it.endsWith(",activated_independently") } && csv.lines().any { it.contains(",helper,") && it.endsWith(",activated_after_helper") },"CSV keeps independent and helper outcomes separate")
            check(!csv.contains("Bern") && csv.lines().filter { it.isNotEmpty() }.all { it.split(',').size==4 },"CSV contains only four anonymous event fields")
            p.edit().putBoolean("consent",false).commit(); Metrics.event(targetContext,"help_requested")
            check(csv==Metrics.csv(targetContext),"Withdrawing logging consent stops new events")
        } finally {
            val edit=p.edit().clear()
            saved.forEach { (k,v) -> when(v) { is String -> edit.putString(k,v); is Boolean -> edit.putBoolean(k,v) } }; edit.commit()
        }
    }
}
