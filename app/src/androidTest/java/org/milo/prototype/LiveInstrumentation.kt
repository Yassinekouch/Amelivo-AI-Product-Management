package org.milo.prototype
import android.app.*
import android.content.Intent
import android.os.*
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Focused live-model smoke test; no scripted AI answers. */
class LiveInstrumentation:Instrumentation() {
    private lateinit var ui:UiAutomation
    private val report=mutableListOf<String>()
    override fun onCreate(args:Bundle?) { super.onCreate(args); start() }
    override fun onStart() {
        try {
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            if(android.provider.Settings.Secure.getString(targetContext.contentResolver,"enabled_accessibility_services")?.contains(Guide.PACKAGE)==true) {
                targetContext.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(700)
                if(!click("Turn off")) { tap("Amelivo"); tap("Use Amelivo"); tap("Turn off") }
            }
            open(MainActivity::class.java)
            check(AiConfig.token(targetContext).isNotEmpty(),"Encrypted connection pairing is available")
            tap("Start Amelivo"); tap("Open Android settings"); tap("Amelivo"); tap("Use Amelivo")
            repeat(20) { if(AmelivoService.instance==null) { click("Allow"); SystemClock.sleep(300) } }
            check(AmelivoService.instance!=null,"Android accessibility connected")
            open(MainActivity::class.java); tap("Share screen for this session"); tap("Agree and start"); click("Skip")
            check(AmelivoService.instance?.active==true,"Explicit consent started the session")
            targetContext.startActivity(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); SystemClock.sleep(1000)
            tap("Amelivo · Tap for help"); tap("Allow this app for this session"); tap("Allow for this session")
            tap("Ask a question")
            val field=nodes().first { it.className?.toString()=="android.widget.EditText" }
            field.performAction(Node.ACTION_SET_TEXT,Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"How do I change brightness?") })
            tap("Review question"); tap("Send question")
            val before=liveScreen()
            for(attempt in 0 until 90) {
                val texts=nodes().mapNotNull { it.text?.toString() }
                if(texts.any { t -> t.contains("brightness",true) && !t.contains("Asking") && itPackageText(t) }) break
                SystemClock.sleep(500)
            }
            val answer=nodes().filter { it.packageName?.toString()==Guide.PACKAGE && it.className?.toString()=="android.widget.TextView" }.mapNotNull { it.text?.toString() }.firstOrNull { it.contains("brightness",true) }
            check(answer!=null,"Live local LLM returned brightness guidance from Android Settings; changed labels: ${before.labels-liveScreen().labels} / ${liveScreen().labels-before.labels}")
            report.add("AI answer: $answer")
            tap("Stop assistance"); check(AmelivoService.instance==null,"Stop removed the cross-app session")
            targetContext.startActivity(Intent(targetContext,VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("test",true)); SystemClock.sleep(1500)
            tap("Hear a voice sample"); SystemClock.sleep(9000)
            check(nodes().any { it.text?.toString()?.startsWith("Voice sample finished")==true },"Android TTS completed the voice sample")
            tap("Start speaking"); click("Use Android voice input"); tap("Choose microphone access"); tap("Don’t allow")
            check(nodes().any { it.text?.toString()?.contains("not granted")==true },"Microphone denial keeps typing available")
            tap("Done")
            finish(0,Bundle().apply { putString("stream",report.joinToString("\n")+"\nLIVE CHECKS PASSED\n") })
        } catch(t:Throwable) { finish(1,Bundle().apply { putString("stream",report.joinToString("\n")+"\nFAILED: ${t.message}\nAmelivo UI: "+nodes().filter { it.packageName?.toString()==Guide.PACKAGE }.mapNotNull { it.text?.toString() }.joinToString(" / ")) }) }
    }
    private fun itPackageText(text:String)=nodes().any { it.packageName?.toString()==Guide.PACKAGE && it.text?.toString()==text }
    private fun liveScreen():Guide.Screen { val s=AmelivoService.instance!!; val field=s.javaClass.getDeclaredField("screen").apply { isAccessible=true }; return field.get(s) as Guide.Screen }
    private fun open(c:Class<out Activity>) { targetContext.startActivity(Intent(targetContext,c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(1000) }
    private fun check(ok:Boolean,message:String) { require(ok) { message }; report.add("PASS: $message"); sendStatus(0,Bundle().apply { putString("stream","PASS: $message\n") }) }
    private fun nodes():List<Node> {
        val out=mutableListOf<Node>(); fun walk(n:Node,d:Int) { if(d>35)return; out.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { walk(it,d+1) } }
        ui.windows.forEach { it.root?.let { r -> walk(r,0) } }; return out
    }
    private fun click(label:String):Boolean {
        for(n in nodes().filter { it.isVisibleToUser && it.text?.toString()?.replace('’','\'')?.equals(label.replace('’','\''),true)==true }) {
            var a:Node?=n; while(a!=null) { if(a.isClickable && a.performAction(Node.ACTION_CLICK)) { SystemClock.sleep(650); return true }; a=a.parent }
        }; return false
    }
    private fun tap(label:String) { repeat(16) { i -> if(click(label)) return; nodes().filter { it.isScrollable }.forEach { it.performAction(if(i<8) Node.ACTION_SCROLL_FORWARD else Node.ACTION_SCROLL_BACKWARD) }; SystemClock.sleep(200) }; error("Cannot find $label") }
}
