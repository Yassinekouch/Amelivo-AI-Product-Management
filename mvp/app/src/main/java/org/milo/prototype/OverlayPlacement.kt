package org.milo.prototype

import android.graphics.Point
import android.graphics.Rect
import kotlin.math.abs

internal object OverlayPlacement {
    fun find(area:Rect,width:Int,height:Int,x:Int,y:Int,target:Rect?):Point? {
        val maxX=(area.right-width).coerceAtLeast(area.left)
        val maxY=(area.bottom-height).coerceAtLeast(area.top)
        val left=x.coerceIn(area.left,maxX)
        val top=y.coerceIn(area.top,maxY)
        val card=Rect(left,top,left+width,top+height)
        if(target==null || !Rect.intersects(card,target)) return Point(left,top)
        return listOf(
            Point(left,target.top-height), Point(left,target.bottom),
            Point(target.left-width,top), Point(target.right,top)
        ).filter { it.x in area.left..maxX && it.y in area.top..maxY }
            .minByOrNull { abs(it.x-left)+abs(it.y-top) }
    }
}
