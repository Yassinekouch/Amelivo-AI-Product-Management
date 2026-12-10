package org.milo.prototype

import android.app.Instrumentation
import android.os.Bundle
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONArray
import org.json.JSONObject

/** Real Android runtime + production Python core, with only model responses replaced. */
class MobileAiInstrumentation:Instrumentation() {
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        try {
            if(!Python.isStarted()) Python.start(AndroidPlatform(targetContext))
            val bridge=Python.getInstance().getModule("mobile_bridge")
            fun call(data:JSONObject,transport:ModelFixture)=JSONObject(bridge.callAttr("handle","/agent",data.toString(),"openai","fixture-model","android-test",transport).toString())
            val contract=JSONObject("""{"goal":"Change the setting","goal_changed":false,"criteria":[{"id":"one","description":"The requested setting increases","comparison":"increase","control":"Control Z","value":""}]}""")
            fun step(done:Boolean)=JSONObject().put("answer",if(done) "The change is complete." else "Move ‘Control Z’ gently to the right.")
                .put("feedback","").put("target",if(done) "" else "Control Z").put("action",if(done) "explain" else "adjust")
                .put("status",if(done) "complete" else "working").put("progress","").put("evidence",JSONArray())
            fun review(done:Boolean)=JSONObject().put("verdict",if(done) "achieved" else "in_progress").put("step_valid",true).put("reason","")
                .put("checks",JSONArray().put(JSONObject().put("id","one").put("satisfied",done).put("evidence",if(done) JSONArray().put("Slider position: Control Z (60%)") else JSONArray())))
                .put("bindings",JSONArray()).put("completion_valid",done).put("completion_message",if(done) "Your setting is now higher." else "")
            fun screen(position:Int,session:String="")=JSONObject().put("provider","openai").put("package","org.example.anything")
                .put("labels",JSONArray().put("Control Z")).put("controls",JSONArray().put("Control Z"))
                .put("sliders",JSONArray().put("Control Z")).put("slider_positions",JSONObject().put("Control Z",position))
                .put("slider_axes",JSONObject().put("Control Z","horizontal")).put("session",session)
                .put("event",JSONObject().put("type",if(session.isEmpty()) "start" else "screen")
                    .put("on_current_screen",true).put("goal","Change the requested setting"))
            val first=call(screen(40),ModelFixture(listOf(contract,step(false),review(false))))
            require(first.getInt("status")==200 && first.getJSONObject("data").getString("tool")=="show_step") { "On-device guidance failed" }
            val session=first.getJSONObject("data").getString("session")
            val transport=ModelFixture(listOf(review(true)))
            val done=call(screen(60,session),transport)
            require(done.getJSONObject("data").getString("tool")=="finish") { "On-device completion failed" }
            require(transport.contexts.first().getJSONArray("initial_measurements").getJSONObject(0).getInt("value")==40)
            require(SharingUi.modelSections(transport.contexts.first()).any { it.title=="Remembered for this task" && it.lines.any { line -> "40%" in line } })
            val ended=call(JSONObject().put("provider","openai").put("session",session).put("event",JSONObject().put("type","end")),ModelFixture(emptyList()))
            require(ended.getJSONObject("data").getString("tool")=="none")
            val expired=call(screen(60,session),ModelFixture(emptyList()))
            require(expired.getInt("status")==410)
            val cancelled=DirectTransport("https://example.invalid/v1","fixture-not-a-real-key") { error("Cancelled request sent data") }
            cancelled.cancel()
            require(JSONObject(cancelled.post("{}","{}")).getInt("status")==499)
            startActivitySync(android.content.Intent(targetContext,MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
            startActivitySync(android.content.Intent(targetContext,AiSettingsActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            waitForIdleSync()
            val ui=getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            val labels=mutableListOf<String>()
            fun walk(node:android.view.accessibility.AccessibilityNodeInfo) {
                node.text?.let { labels.add(it.toString()) }
                for(i in 0 until node.childCount) node.getChild(i)?.let(::walk)
            }
            repeat(20) {
                if("Connect on this phone" !in labels) {
                    android.os.SystemClock.sleep(250); labels.clear(); ui.rootInActiveWindow?.let(::walk)
                }
            }
            ui.takeScreenshot()?.let { bitmap ->
                java.io.File(targetContext.externalCacheDir,"mobile-ai-settings.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
                bitmap.recycle()
            }
            require("Connect on this phone" in labels && labels.any { it.equals("API address",true) }) { "Connection form did not open" }
            finish(0,Bundle().apply { putString("stream","MOBILE AI CHECKS PASSED: embedded agent, state, completion, sharing receipt, end and cancellation. No gateway used.\n") })
        } catch(t:Throwable) { finish(1,Bundle().apply { putString("stream","FAILED: ${t.message}\n${t.stackTraceToString()}\n") }) }
    }
}

class ModelFixture(private val replies:List<JSONObject>) {
    private var index=0
    val contexts=mutableListOf<JSONObject>()
    fun post(body:String,context:String):String {
        require(JSONObject(body).getString("model")=="fixture-model")
        contexts.add(JSONObject(context))
        return JSONObject().put("status",200).put("data",JSONObject().put("choices",JSONArray().put(
            JSONObject().put("message",JSONObject().put("content",replies[index++].toString()))))).toString()
    }
}
