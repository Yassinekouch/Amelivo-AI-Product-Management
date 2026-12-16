package org.milo.prototype

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONArray
import org.json.JSONObject

/** Actual Android controls → production accessibility reader → embedded Agent completion. */
class SelectionUiInstrumentation:Instrumentation() {
    private lateinit var ui:UiAutomation
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        try {
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            ui.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
            try {
                val services=android.provider.Settings.Secure.getString(targetContext.contentResolver,"enabled_accessibility_services").orEmpty()
                require(services.contains("org.milo.prototype.AmelivoService")) { "Enable Amelivo screen help before testing" }
                android.provider.Settings.Secure.putString(targetContext.contentResolver,"enabled_accessibility_services",services.split(':').filterNot { it.endsWith("org.milo.prototype.AmelivoService") }.joinToString(":"))
                SystemClock.sleep(2000)
                android.provider.Settings.Secure.putString(targetContext.contentResolver,"enabled_accessibility_services",services)
                android.provider.Settings.Secure.putInt(targetContext.contentResolver,"accessibility_enabled",1)
            } finally { ui.dropShellPermissionIdentity() }
            await { AmelivoService.instance!=null }
            val service=AmelivoService.instance!!
            runOnMainSync { require(service.startSession()) }
            context.startActivity(Intent().setComponent(ComponentName(context.packageName,SelectionFixtureActivity::class.java.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            await { read().app==context.packageName && "Selected: Comfortable" in read().labels }
            val before=read()
            require("Edit" !in before.controls)
            require(before.rowControls["Edit · Address"]==Guide.RowControl("Edit","Address"))
            require(before.rowControls["Edit · Name"]==Guide.RowControl("Edit","Name"))
            require("Selected: Option One" in before.labels && "Selected: Option Two" !in before.labels)
            require("Selected: Compact" !in before.labels && "Selected: Spacious" !in before.labels)
            require(before.labels.none { "private fixture" in it }) { "Editable values or state descriptions were shared" }
            require(before.labels.any { it.startsWith("State: Extra contrast") })
            if(!Python.isStarted()) Python.start(AndroidPlatform(targetContext))
            val bridge=Python.getInstance().getModule("mobile_bridge")
            val goal="Use a roomier layout"
            fun payload(screen:Guide.Screen)=AiClient(targetContext).screenPayload(screen,goal,emptyList(),true,false,"",emptyList(),listOf(goal),goal).put("provider","openai")
            fun turn(data:JSONObject,replies:List<JSONObject>)=JSONObject(bridge.callAttr("handle","/agent",data.toString(),"openai","fixture-model","native-selection-test",ModelFixture(replies)).toString())
            val contract=JSONObject("""{"goal":"Use a roomier layout","goal_changed":false,"criteria":[{"id":"one","description":"A roomier layout than the initial selection is now selected","comparison":"observed","control":"","value":"","evidence_kind":"selection_change"}]}""")
            val controls=payload(before).getJSONArray("controls")
            fun id(label:String)="c"+(0 until controls.length()).single { controls.getString(it)==label }
            require(payload(before).getJSONObject("control_rows").getJSONArray(id("Edit · Address")).getString(1)=="Address")
            fun proposal(done:Boolean)=JSONObject().put("answer",if(done) "Your roomier layout is selected." else "Tap Spacious.").put("feedback","")
                .put("target",if(done) "" else id("Spacious")).put("action",if(done) "explain" else "tap").put("status",if(done) "complete" else "working").put("evidence",JSONArray()).put("progress","")
            fun review(done:Boolean)=JSONObject().put("step_valid",true).put("verdict",if(done) "achieved" else "in_progress").put("reason","")
                .put("checks",JSONArray().put(JSONObject().put("id","one").put("satisfied",done).put("evidence",if(done) JSONArray().put("Selected: Spacious") else JSONArray())))
                .put("bindings",JSONArray()).put("completion_valid",done).put("completion_message",if(done) "Your roomier layout is selected." else "")
            val first=turn(payload(before).put("event",JSONObject().put("type","start").put("goal",goal).put("on_current_screen",true)),listOf(contract,proposal(false),review(false)))
            require(first.getJSONObject("data").getString("tool")=="show_step")
            tap("Spacious")
            await { "Selected: Spacious" in read().labels && "Selected: Comfortable" !in read().labels }
            val after=read()
            require(before.controls==after.controls && after.sliders.isEmpty())
            val done=turn(payload(after).put("session",first.getJSONObject("data").getString("session")).put("event",JSONObject().put("type","screen")),listOf(review(true)))
            require(done.getJSONObject("data").getString("tool")=="finish") { "Actual choice selection did not complete" }
            require("Selected: Spacious" in done.getJSONObject("data").getJSONObject("args").getJSONArray("evidence").toString())
            tap("Option Two")
            await { "Selected: Option Two" in read().labels && "Selected: Option One" !in read().labels }
            val fixture=JSONObject().put("before",payload(before)).put("after",payload(after))
            java.io.File(targetContext.externalCacheDir,"selection-observations.json").writeText(fixture.toString())
            runOnMainSync { service.stopSession() }
            finish(0,Bundle().apply { putString("stream","SELECTION UI CHECKS PASSED: native radio, separate caption/indicator row, unchanged controls, private-field exclusion and slider-free Agent finish. Model responses were fixtures.\n") })
        } catch(t:Throwable) {
            runOnMainSync { AmelivoService.instance?.stopSession() }
            finish(1,Bundle().apply { putString("stream","FAILED: ${t.message}\n${t.stackTraceToString()}\n") })
        }
    }
    private fun read():Guide.Screen {
        var result=Guide.Screen("unknown",emptySet(),false)
        runOnMainSync { result=AmelivoService::class.java.getDeclaredMethod("readScreen").apply { isAccessible=true }.invoke(AmelivoService.instance) as Guide.Screen }
        return result
    }
    private fun nodes():List<Node> {
        val result=mutableListOf<Node>()
        fun walk(node:Node) { result.add(node); for(i in 0 until node.childCount) node.getChild(i)?.let(::walk) }
        ui.windows.forEach { it.root?.let(::walk) }; return result
    }
    private fun tap(label:String) {
        val node=nodes().first { it.isVisibleToUser && it.text?.toString()==label }
        var current:Node?=node
        while(current!=null) { if(current.isClickable && current.performAction(Node.ACTION_CLICK)) return; current=current.parent }
        error("Cannot select $label")
    }
    private fun await(check:()->Boolean) { val end=SystemClock.uptimeMillis()+30000; while(SystemClock.uptimeMillis()<end) { if(check()) return; SystemClock.sleep(300) }; error("Timed out waiting for selection state") }
}
