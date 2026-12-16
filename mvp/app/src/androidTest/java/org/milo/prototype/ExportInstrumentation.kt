package org.milo.prototype

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Explicit document-picker smoke test. Exports the current anonymous log, empty by default. */
class ExportInstrumentation:Instrumentation() {
    private lateinit var automation:UiAutomation
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        try {
            automation=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            targetContext.startActivity(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            SystemClock.sleep(1200)
            tap("Researcher setup"); tap("Export anonymous CSV"); tap("Save")
            SystemClock.sleep(1500)
            finish(0,Bundle().apply { putString("stream","Document picker save completed. Verify Download/milo-events.csv using adb.\n") })
        } catch(t:Throwable) { finish(1,Bundle().apply { putString("stream","FAILED: ${t.message}\n") }) }
    }
    private fun nodes():List<AccessibilityNodeInfo> {
        val result=mutableListOf<AccessibilityNodeInfo>()
        fun visit(n:AccessibilityNodeInfo) { result.add(n); for(i in 0 until n.childCount) n.getChild(i)?.let { visit(it) } }
        automation.rootInActiveWindow?.let { visit(it) }; return result
    }
    private fun tap(label:String) {
        repeat(15) {
            val node=nodes().firstOrNull { it.isVisibleToUser && it.text?.toString()?.equals(label,true)==true }
            var target=node
            while(target!=null) {
                if(target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { SystemClock.sleep(1200); return }
                target=target.parent
            }
            nodes().filter { it.isScrollable }.forEach { it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) }; SystemClock.sleep(250)
        }
        error("Not found: $label")
    }
}
