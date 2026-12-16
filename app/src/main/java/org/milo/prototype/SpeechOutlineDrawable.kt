package org.milo.prototype

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable

/** Stretch only the flat parts of the original Figma outline, keeping corners and tails intact. */
internal class SpeechOutlineDrawable(c:Context,resource:Int,private val middleTail:Boolean=false):Drawable() {
    private val density=c.resources.displayMetrics.density
    private val image:Bitmap
    private val source:Rect
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        val art=c.getDrawable(resource)!!
        image=Bitmap.createBitmap(art.intrinsicWidth,art.intrinsicHeight,Bitmap.Config.ARGB_8888)
        art.setBounds(0,0,image.width,image.height); art.draw(Canvas(image))
        var left=image.width; var top=image.height; var right=0; var bottom=0
        for(y in 0 until image.height) for(x in 0 until image.width) if(Color.alpha(image.getPixel(x,y))>0) {
            left=minOf(left,x); top=minOf(top,y); right=maxOf(right,x+1); bottom=maxOf(bottom,y+1)
        }
        source=Rect(left,top,right,bottom)
    }
    override fun draw(canvas:Canvas) {
        val w=source.width().toFloat(); val h=source.height().toFloat()
        val left=minOf(72*density,w/3); val right=minOf(32*density,w/3)
        val sx=floatArrayOf(0f,left,w-right,w)
        val dx=floatArrayOf(bounds.left.toFloat(),bounds.left+minOf(left,bounds.width()/3f),bounds.right-minOf(right,bounds.width()/3f),bounds.right.toFloat())
        val cap=minOf(32*density,h/4,bounds.height()/4f)
        val tailHalf=minOf(14*density,h/4,bounds.height()/4f)
        val sy=if(middleTail) floatArrayOf(0f,cap,h/2-tailHalf,h/2+tailHalf,h-cap,h) else floatArrayOf(0f,cap,h-cap,h)
        val dy=if(middleTail) floatArrayOf(0f,cap,bounds.height()/2f-tailHalf,bounds.height()/2f+tailHalf,bounds.height()-cap,bounds.height().toFloat()) else floatArrayOf(0f,cap,bounds.height()-cap,bounds.height().toFloat())
        for(y in 0 until sy.lastIndex) for(x in 0..2) canvas.drawBitmap(image,
            Rect(source.left+sx[x].toInt(),source.top+sy[y].toInt(),source.left+sx[x+1].toInt(),source.top+sy[y+1].toInt()),
            Rect(dx[x].toInt(),bounds.top+dy[y].toInt(),dx[x+1].toInt(),bounds.top+dy[y+1].toInt()),paint)
    }
    override fun setAlpha(alpha:Int) { paint.alpha=alpha; invalidateSelf() }
    override fun setColorFilter(filter:ColorFilter?) { paint.colorFilter=filter; invalidateSelf() }
    @Deprecated("Deprecated in Android") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
