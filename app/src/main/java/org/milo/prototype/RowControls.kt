package org.milo.prototype

import android.graphics.Rect

/** Only disambiguate buttons with a unique public caption in their own row.
 * Never use editable values, ordinal guesses, or a nearby unrelated row. */
internal class RowControls {
    private val titles=mutableMapOf<Int,MutableSet<String>>()
    private val buttons=mutableMapOf<String,MutableMap<Rect,Int>>()
    fun caption(row:Int,text:String) { titles.getOrPut(row){mutableSetOf()}.add(text) }
    fun button(row:Int,text:String,rect:Rect) {
        if(!rect.isEmpty) buttons.getOrPut(text){mutableMapOf()}[rect]=row
    }
    fun resolve(ambiguous:Set<String>,labels:MutableSet<String>,add:(String,Rect)->Unit):Map<String,Guide.RowControl> {
        val result=mutableMapOf<String,Guide.RowControl>()
        for((caption,items) in buttons) {
            if(caption !in ambiguous || items.size<2) continue
            val contexts=items.mapValues { titles[it.value]?.singleOrNull() }
            for((rect,title) in contexts) {
                if(title==null || title==caption || contexts.values.count { it==title }!=1) continue
                val key="$caption · $title"
                if(key.length>160 || key in labels || labels.size>=100 ||
                    ScreenPolicy.sensitive(listOf(key)) || ScreenPolicy.clean(key)!=key) continue
                labels.add(key)
                result[key]=Guide.RowControl(caption,title)
                add(key,rect)
            }
        }
        return result
    }
}
