package org.milo.prototype

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.provider.Settings
import android.view.View

/** Gentle native animation, with Android's animation preference and a local quiet option. */
class CompanionView(context:Context,private val thinking:Boolean=false):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase=0f
    private var animator:ValueAnimator?=null
    init { contentDescription=if(thinking) "Amelivo is thinking" else "Amelivo smiles and gently waves" }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val enabled=context.getSharedPreferences("preferences",0).getBoolean("animation",true) && Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f
        if(enabled) animator=ValueAnimator.ofFloat(0f,1f).apply { duration=if(thinking) 2000 else 5200; repeatCount=ValueAnimator.INFINITE; addUpdateListener { phase=it.animatedValue as Float; invalidate() }; start() }
    }
    override fun onDetachedFromWindow() { animator?.cancel(); animator=null; super.onDetachedFromWindow() }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        canvas.save(); val unit=kotlin.math.min(width,height)/100f
        canvas.translate((width-100*unit)/2,(height-100*unit)/2); canvas.scale(unit,unit)
        val lift=if(animator!=null) (kotlin.math.sin(phase*2*Math.PI)*1.5).toFloat() else 0f
        canvas.translate(0f,lift)
        paint.color=Ui.pale; paint.style=Paint.Style.FILL; canvas.drawCircle(50f,50f,46f,paint)
        paint.color=Ui.green; canvas.drawRoundRect(26f,48f,74f,90f,20f,20f,paint)
        paint.style=Paint.Style.STROKE; paint.strokeWidth=9f; paint.strokeCap=Paint.Cap.ROUND
        val wave=if(animator!=null) (kotlin.math.sin(phase*4*Math.PI)*5).toFloat() else 0f
        canvas.drawLine(28f,66f,14f,57f,paint); canvas.drawLine(72f,66f,86f,47f+wave,paint)
        paint.style=Paint.Style.FILL; paint.color=Ui.yellow; canvas.drawRoundRect(23f,13f,77f,65f,22f,22f,paint)
        paint.color=Color.rgb(247,159,128); canvas.drawCircle(32f,47f,5f,paint); canvas.drawCircle(68f,47f,5f,paint)
        paint.color=Ui.ink; paint.style=Paint.Style.STROKE; paint.strokeWidth=3.6f
        val wink=animator!=null && phase>0.77f && phase<0.81f
        canvas.drawLine(39f,34f,39f,if(wink) 34f else 39f,paint); canvas.drawLine(61f,34f,61f,39f,paint)
        if(thinking) canvas.drawCircle(50f,51f,3f,paint) else canvas.drawArc(39f,39f,61f,57f,10f,160f,false,paint)
        if(thinking) { paint.style=Paint.Style.FILL; for(i in 0..2) { paint.alpha=if((phase*3).toInt()==i) 255 else 90; canvas.drawCircle(39f+i*11,6f,2.6f,paint) }; paint.alpha=255 }
        canvas.restore()
    }
}
