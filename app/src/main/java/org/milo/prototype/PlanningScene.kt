package org.milo.prototype

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.SystemClock
import android.view.View
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.min

/** Indeterminate route illustration. The moving highlight never implies an ETA. */
internal class PlanningScene(context:Context):View(context) {
    private val mascot=context.getDrawable(R.drawable.figma_d1e5f)?.apply { setBounds(84,8,216,153) }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val route=PathMeasure(Path().apply {
        moveTo(22f,108f)
        cubicTo(26f,66f,88f,72f,90f,116f)
        cubicTo(92f,174f,251f,183f,266f,79f)
    },false)
    private val point=FloatArray(2)
    private val pin=Path().apply {
        moveTo(266f,77f)
        cubicTo(260f,69f,249f,60f,249f,49f)
        cubicTo(249f,26f,283f,26f,283f,49f)
        cubicTo(283f,60f,272f,69f,266f,77f)
    }
    private val star=Path().apply {
        moveTo(0f,-1f)
        quadTo(0.15f,-0.15f,1f,0f)
        quadTo(0.15f,0.15f,0f,1f)
        quadTo(-0.15f,0.15f,-1f,0f)
        quadTo(-0.15f,-0.15f,0f,-1f)
    }
    private var animateRoute=false
    init {
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams=LinearLayout.LayoutParams(-1,Ui.dp(context,178))
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animateRoute=Ui.motionAllowed(context)
    }
    private fun sparkle(canvas:Canvas,x:Float,y:Float,r:Float) {
        canvas.save()
        canvas.translate(x,y)
        canvas.scale(r,r)
        canvas.drawPath(star,paint)
        canvas.restore()
    }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val scale=min(width/300f,height/178f)
        canvas.save()
        canvas.translate((width-300*scale)/2f,(height-178*scale)/2f)
        canvas.scale(scale,scale)
        val phase=(SystemClock.uptimeMillis()%3200L)/3200f
        paint.color=Ui.primary
        for(i in 0..32) {
            val fraction=i/32f
            route.getPosTan(route.length*fraction,point,null)
            val pulse=if(animateRoute) (1f-abs(fraction-phase)*8).coerceAtLeast(0f) else 0f
            paint.alpha=110+(145*pulse).toInt()
            canvas.drawCircle(point[0],point[1],2.2f+1.4f*pulse,paint)
        }
        paint.color=Ui.primary
        canvas.drawPath(pin,paint)
        canvas.drawCircle(22f,108f,9f,paint)
        paint.color=Ui.cream
        canvas.drawCircle(22f,108f,5f,paint)
        paint.color=Ui.yellow
        canvas.drawCircle(266f,49f,7f,paint)
        sparkle(canvas,42f,32f,8f)
        sparkle(canvas,222f,23f,7f)
        paint.color=Ui.amber
        sparkle(canvas,61f,49f,14f)
        sparkle(canvas,273f,126f,10f)
        mascot?.draw(canvas)
        canvas.restore()
        if(animateRoute && isShown) postInvalidateDelayed(50)
    }
}
