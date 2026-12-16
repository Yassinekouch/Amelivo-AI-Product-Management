package org.milo.prototype

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/** Main-thread state for one displayed instruction. Events imply attempts only. */
internal class StepFeedback {
    enum class Phase { IDLE, PLANNING, OBSERVING, THINKING, WAITING, SETTLING,
        VERIFYING, CLARIFYING, RECOVERING, PAUSED, COMPLETED }
    private data class Step(val before:Guide.Screen, val action:String, val target:String,
                            val window:Int, val issued:Long)
    private var step:Step?=null
    private var lastEvent=0L
    var phase=Phase.IDLE
        private set
    var signal=""
        private set
    val pending get()=step!=null
    val watchingSlider get()=step?.action=="adjust" && phase in setOf(Phase.WAITING,Phase.SETTLING)
    private var measuredChange=false
    val quietMs get()=when {
        measuredChange -> 650L
        signal=="tap" || signal=="scroll" -> 950L
        pending -> 1600L
        else -> 1100L
    }
    val ready get()=phase==Phase.SETTLING && SystemClock.uptimeMillis()-lastEvent>=quietMs

    // Font scaling may recreate the window or move the slider before its event
    // is delivered. Compare only the named, unambiguous control in the same app.
    // This is a measured change, never proof of a gesture or task completion.
    fun measure(current:Guide.Screen) {
        val s=step ?: return
        if(s.action!="adjust") return
        val before=s.before.sliderPositions[s.target]
        val after=current.sliderPositions[s.target]
        measuredChange=current.safe && current.app==s.before.app && s.target in current.sliders &&
            before!=null && after!=null && before!=after &&
            current.sliderAxes[s.target]==s.before.sliderAxes[s.target]
        if(signal.isEmpty() && measuredChange) signal="slider_change"
        if(signal=="slider_change" && !measuredChange) signal=""
        if(measuredChange && phase==Phase.WAITING) phase=Phase.SETTLING
    }

    // Menus and voice input can refresh the service's screen between ticks.
    // Compare against the displayed step even if the cached screen is current.
    fun missedChange(current:Guide.Screen):Boolean {
        val s=step ?: return false
        return phase==Phase.WAITING && !GuidanceContext.sameActions(s.before,current)
    }

    fun reset(to:Phase=Phase.IDLE) {
        phase=to
        step=null
        signal=""
        measuredChange=false
        lastEvent=0
    }

    fun request(verify:Boolean) {
        phase=if(verify) Phase.VERIFYING else Phase.THINKING
    }

    fun presented(screen:Guide.Screen, action:String, target:String, window:Int) {
        if(action=="retry") { phase=Phase.RECOVERING; return }
        reset(if(action=="clarify") Phase.CLARIFYING else Phase.WAITING)
        if(action in setOf("tap","write","adjust","scroll","gesture"))
            step=Step(screen,action,target,window,SystemClock.uptimeMillis())
    }

    fun observe(current:Guide.Screen) {
        if(!current.safe) { reset(Phase.PAUSED); return }
        if(step==null) { reset(Phase.OBSERVING); return }
        measure(current)
        phase=Phase.SETTLING
    }

    // A non-empty field is not proof the person has finished typing.
    fun editing(current:Guide.Screen):Boolean {
        val s=step ?: return false
        return phase in setOf(Phase.WAITING,Phase.SETTLING) && s.action=="write" &&
            current.safe && current.app==s.before.app && s.target in current.fields &&
            "Focused field: ${s.target}" in current.labels
    }

    fun event(e:AccessibilityEvent, bounds:Map<String,Rect>) {
        val s=step ?: return
        if(phase!=Phase.WAITING && phase!=Phase.SETTLING) return
        if(e.eventTime<s.issued || e.windowId!=s.window || s.window<0 ||
            e.packageName?.toString()!=s.before.app || e.isPassword) return
        val kind=when(e.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> when(s.action) {
                "tap" -> "tap"
                "adjust" -> "adjust"
                else -> return
            }
            AccessibilityEvent.TYPE_VIEW_SELECTED -> when(s.action) {
                "adjust" -> "adjust"
                "tap" -> "tap"
                else -> return
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> if(s.action=="write") "write" else return
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> when(s.action) {
                "adjust" -> "adjust"
                "scroll","gesture" -> "scroll"
                else -> return
            }
            else -> return
        }
        // No event text, descriptions, IDs or coordinates leave the device.
        if(kind!="scroll") {
            val expected=bounds[s.target] ?: return
            val source=e.source ?: return
            try {
                if(source.isPassword || !source.isVisibleToUser) return
                val actual=Rect()
                source.getBoundsInScreen(actual)
                if(actual!=expected) {
                    if(kind!="adjust" || source.rangeInfo==null) return
                    val overlap=Rect(actual)
                    if(!overlap.intersect(expected)) return
                    val area=overlap.width().toLong()*overlap.height()
                    if(area*4 < 3*maxOf(actual.width().toLong()*actual.height(),
                            expected.width().toLong()*expected.height())) return
                }
            } finally { source.recycle() }
        }
        signal=kind
        lastEvent=SystemClock.uptimeMillis()
        phase=Phase.SETTLING
    }
}
