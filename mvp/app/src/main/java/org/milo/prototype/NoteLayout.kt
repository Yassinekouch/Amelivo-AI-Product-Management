package org.milo.prototype

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout

/** Content-sized paper using the original seamless Figma outline. */
internal class NoteLayout(context:Context,content:View,tail:Boolean=false,outline:Int=R.drawable.figma_dec12_request):FrameLayout(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val hasTail=tail
    private val welcome=outline==R.drawable.figma_dec12_welcome
    private val topTail=!tail && outline in setOf(R.drawable.figma_dec12_request,R.drawable.figma_dec12_destination,R.drawable.figma_dec12_receipt)
    private val front=SpeechOutlineDrawable(context,if(tail) R.drawable.figma_dec12_guide else outline,
        outline==R.drawable.figma_dec12_welcome || outline==R.drawable.figma_dec12_input)
    init {
        setWillNotDraw(false); clipToPadding=false; clipChildren=false
        setPadding(Ui.dp(context,8),Ui.dp(context,8),Ui.dp(context,2),Ui.dp(context,if(tail) 13 else 2))
        addView(content,LayoutParams(-1,-2))
    }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val d=resources.displayMetrics.density
        val base=height-(if(hasTail) 12*d else 0f)
        paint.style=Paint.Style.FILL; paint.color=Color.rgb(243,221,167)
        // The top-pointing tail is outside the paper body. Align the backing
        // with the body's top edge, rather than the tip of that tail.
        canvas.drawRoundRect(RectF(0f,if(topTail) 16*d else 0f,width-8*d,base-9*d),23*d,23*d,paint)
        front.setBounds(Ui.dp(context,if(welcome) -5 else 7),Ui.dp(context,7),width-Ui.dp(context,1),height-Ui.dp(context,1))
        front.draw(canvas)
    }
}
