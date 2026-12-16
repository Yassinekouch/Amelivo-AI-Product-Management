package org.milo.prototype

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.roundToInt

/** Keep one accessibility window attached as guidance changes between steps. */
internal class GuideOverlayWindow(context:Context,private val manager:WindowManager):FrameLayout(context) {
    private var boundsAnimation:ValueAnimator?=null
    private var contentKey:String?=null
    private var message:View?=null
    private var added=false
    internal val transitionRunning get()=boundsAnimation?.isRunning==true

    fun cancelTransition() {
        boundsAnimation?.cancel(); boundsAnimation=null
        animate().cancel(); alpha=1f; translationY=0f
        message?.apply { animate().cancel(); alpha=1f }
    }

    fun finishTransition() { boundsAnimation?.end(); cancelTransition() }

    fun show(content:View,params:WindowManager.LayoutParams,area:Rect,key:String,newMessage:View?,animateTransition:Boolean=true) {
        val existing=added
        val previous=(layoutParams as? WindowManager.LayoutParams)
        val oldX=previous?.x ?: params.x; val oldY=previous?.y ?: params.y
        val oldWidth=width; val oldHeight=height
        val newWidth=content.measuredWidth; val newHeight=content.measuredHeight
        val changed=contentKey!=key
        cancelTransition()
        // This swap is atomic within the same UI frame. The window and its token
        // stay attached, with no frame exposing the app underneath in their place.
        removeAllViews()
        addView(content,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        contentKey=key; message=newMessage
        val motion=animateTransition && Ui.motionAllowed(context)
        params.width=newWidth; params.height=newHeight
        if(!existing) {
            manager.addView(this,params)
            added=true
            if(motion) {
                alpha=0f; translationY=Ui.dp(context,8).toFloat()
                animate().alpha(1f).translationY(0f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
            }
            return
        }
        val targetX=params.x; val targetY=params.y
        val geometryChanged=oldX!=targetX || oldY!=targetY || oldWidth!=newWidth || oldHeight!=newHeight
        // A keyboard/inset change may make the old bounds unsafe. Move inside the
        // available area immediately instead of animating through the keyboard.
        val canResize=motion && geometryChanged && oldWidth>0 && oldHeight>0 &&
            area.contains(Rect(oldX,oldY,oldX+oldWidth,oldY+oldHeight))
        if(canResize) {
            params.x=oldX; params.y=oldY; params.width=oldWidth; params.height=oldHeight
            manager.updateViewLayout(this,params)
            val animation=ValueAnimator.ofFloat(0f,1f).apply {
                duration=280; interpolator=DecelerateInterpolator()
                addUpdateListener { animator ->
                    if(!isAttachedToWindow) return@addUpdateListener
                    val fraction=animator.animatedValue as Float
                    params.x=(oldX+(targetX-oldX)*fraction).roundToInt()
                    params.y=(oldY+(targetY-oldY)*fraction).roundToInt()
                    params.width=(oldWidth+(newWidth-oldWidth)*fraction).roundToInt()
                    params.height=(oldHeight+(newHeight-oldHeight)*fraction).roundToInt()
                    manager.updateViewLayout(this@GuideOverlayWindow,params)
                }
                addListener(object:AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animator:Animator) { if(boundsAnimation===animator) boundsAnimation=null }
                })
            }
            boundsAnimation=animation; animation.start()
        } else manager.updateViewLayout(this,params)
        // Only the message softens in. The card, avatar and controls never fade out.
        if(motion && changed) newMessage?.apply {
            alpha=0.72f
            animate().alpha(1f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    override fun onDetachedFromWindow() { added=false; cancelTransition(); super.onDetachedFromWindow() }
}
