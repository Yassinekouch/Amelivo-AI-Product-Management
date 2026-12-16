package org.milo.prototype

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View

/** A quiet waiting cue; its fixed bounds never move the surrounding card. */
internal class WaitingDotsView(context:Context):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=android.graphics.Color.rgb(197,156,69) }
    private val density=resources.displayMetrics.density
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val moving=Ui.motionAllowed(context)
        val time=SystemClock.uptimeMillis()%1200L
        for(i in 0..2) {
            val phase=((time-i*160+1200)%1200)/1200.0
            val lift=if(moving) kotlin.math.max(0.0,kotlin.math.sin(phase*2*Math.PI)) else 0.0
            paint.alpha=if(moving) (95+160*lift).toInt() else 180
            canvas.drawCircle((8+i*12)*density,height/2f-(lift*3*density).toFloat(),3*density,paint)
        }
        if(moving && isShown) postInvalidateOnAnimation()
    }
}
