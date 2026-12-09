package org.milo.prototype

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout

/** Native rendering of Figma's layered paper component; sizes follow its content. */
internal class NoteLayout(context:Context,content:View,tail:Boolean=false):FrameLayout(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val hasTail=tail
    private val tailView=if(tail) Ui.artwork(context,R.drawable.figma_375aa,29,12) else null
    init {
        setWillNotDraw(false)
        clipToPadding=false
        clipChildren=false
        setPadding(Ui.dp(context,8),Ui.dp(context,8),Ui.dp(context,2),Ui.dp(context,if(tail) 13 else 2))
        addView(content,LayoutParams(-1,-2))
        tailView?.let { addView(it,LayoutParams(Ui.dp(context,29),Ui.dp(context,12))) }
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        tailView?.measure(MeasureSpec.makeMeasureSpec(Ui.dp(context,29),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Ui.dp(context,12),MeasureSpec.EXACTLY))
    }
    override fun onLayout(changed:Boolean,left:Int,top:Int,right:Int,bottom:Int) {
        super.onLayout(changed,left,top,right,bottom)
        tailView?.let { val x=Ui.dp(context,38); val y=height-Ui.dp(context,13); it.layout(x,y,x+it.measuredWidth,y+it.measuredHeight) }
    }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val d=resources.displayMetrics.density
        val base=height-(if(hasTail) 12*d else 0f)
        val radius=23*d
        paint.style=Paint.Style.FILL; paint.color=Color.rgb(243,221,167)
        canvas.drawRoundRect(RectF(0f,0f,width-8*d,base-9*d),radius,radius,paint)
        val front=RectF(7*d,7*d,width-d,base-d)
        paint.color=Ui.surface; canvas.drawRoundRect(front,radius,radius,paint)
        paint.style=Paint.Style.STROKE; paint.strokeWidth=1.2f*d; paint.color=Color.rgb(201,182,142)
        canvas.drawRoundRect(front,radius,radius,paint)
    }
}
