package org.milo.prototype

import android.app.Instrumentation
import android.app.UiAutomation
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import org.json.JSONObject

/** Reads the actual foreground settings screen without replacing it with a fixture. */
class SliderUiInstrumentation:Instrumentation() {
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        var metadata=""
        try {
            val ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            ui.serviceInfo=ui.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            ui.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
            try {
                val services=android.provider.Settings.Secure.getString(targetContext.contentResolver,"enabled_accessibility_services").orEmpty()
                require(services.contains("org.milo.prototype.AmelivoService"))
                android.provider.Settings.Secure.putString(targetContext.contentResolver,"enabled_accessibility_services",services.split(':').filterNot { it.endsWith("org.milo.prototype.AmelivoService") }.joinToString(":"))
                SystemClock.sleep(2000)
                android.provider.Settings.Secure.putString(targetContext.contentResolver,"enabled_accessibility_services",services)
                android.provider.Settings.Secure.putInt(targetContext.contentResolver,"accessibility_enabled",1)
            } finally { ui.dropShellPermissionIdentity() }
            val end=SystemClock.uptimeMillis()+15000
            while(AmelivoService.instance==null && SystemClock.uptimeMillis()<end) SystemClock.sleep(200)
            val service=AmelivoService.instance ?: error("Service unavailable")
            runOnMainSync { require(service.startSession()) }
            fun read():Guide.Screen {
                var screen=Guide.Screen("unknown",emptySet(),false)
                runOnMainSync { screen=AmelivoService::class.java.getDeclaredMethod("readScreen").apply { isAccessible=true }.invoke(service) as Guide.Screen }
                return screen
            }
            var slider:Node?=null
            fun walk(n:Node) {
                if(n.isVisibleToUser && (n.rangeInfo!=null || n.actionList.any { it.id==Node.AccessibilityAction.ACTION_SET_PROGRESS.id })) slider=n
                for(i in 0 until n.childCount) n.getChild(i)?.let(::walk)
            }
            SystemClock.sleep(1500)
            ui.rootInActiveWindow?.let(::walk)
            ui.windows.forEach { it.root?.let(::walk) }
            val node=slider ?: error("No slider on foreground screen")
            val range=node.rangeInfo ?: error("Missing range")
            val original=range.current
            metadata="text=${node.text}, description=${node.contentDescription}, class=${node.className}, range=${range.min}..${range.max}, current=$original"
            fun set(value:Float) {
                node.refresh()
                val bounds=android.graphics.Rect().also { node.getBoundsInScreen(it) }
                val current=node.rangeInfo ?: error("Missing current range")
                val startFraction=(current.current-current.min)/(current.max-current.min)
                val destination=(value-current.min)/(current.max-current.min)
                val start=SystemClock.uptimeMillis()
                for(i in 0..12) {
                    val action=when(i) { 0 -> android.view.MotionEvent.ACTION_DOWN; 12 -> android.view.MotionEvent.ACTION_UP; else -> android.view.MotionEvent.ACTION_MOVE }
                    val event=android.view.MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,
                        bounds.left+(0.05f+0.90f*(startFraction+(destination-startFraction)*i/12))*bounds.width(),bounds.exactCenterY(),0)
                    event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try { require(ui.injectInputEvent(event,true)) } finally { event.recycle() }
                    SystemClock.sleep(25)
                }
                SystemClock.sleep(2000)
            }
            try {
                set(range.min)
                val before=read()
                set(range.max)
                val after=read()
                fun payload(s:Guide.Screen)=AiClient(targetContext).screenPayload(s,"Make the text bigger",emptyList(),true,false,"",emptyList(),listOf("Make the text bigger"),"Make the text bigger")
                java.io.File(targetContext.externalCacheDir,"actual-slider-observations.json").writeText(JSONObject().put("before",payload(before)).put("after",payload(after)).toString())
                val groups=before.labels.filter { it.startsWith("Choice options: ") }
                require(groups.isNotEmpty()) { "Actual option group omitted: ${before.controls}" }
                require(groups==after.labels.filter { it.startsWith("Choice options: ") }) { "Option group changed with its value" }
                require(before.labels.any { it.startsWith("Selected: ") } && after.labels.any { it.startsWith("Selected: ") })
                require(before.labels.filter { it.startsWith("Selected: ") }!=after.labels.filter { it.startsWith("Selected: ") })
                finish(0,Bundle().apply { putString("stream","ACTUAL CHOICE CHECK PASSED: $metadata; stable option group, initial and changed selections from production readScreen.\n") })
            } finally { set(original) }
        } catch(t:Throwable) { finish(1,Bundle().apply { putString("stream","FAILED: $metadata; ${t.message}\n${t.stackTraceToString()}\n") }) }
    }
}
