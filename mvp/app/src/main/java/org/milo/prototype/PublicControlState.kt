package org.milo.prototype

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Public selection state, including rows whose radio indicator is a sibling. */
internal object PublicControlState {
    /** Public options belong to their group, not to changing page navigation buttons. */
    fun choiceGroup(node:Node):String? {
        if(node.isPassword || node.isEditable || node.className?.toString()!="android.widget.RadioGroup") return null
        val options=linkedSetOf<String>(); var visited=0
        fun visit(n:Node,depth:Int) {
            if(depth>5 || visited++>=80 || n.isPassword || n.isEditable || !n.isVisibleToUser) return
            if(n.isCheckable) {
                val raw=n.text?.toString()?.takeIf { it.isNotBlank() } ?: n.contentDescription?.toString().orEmpty()
                if(raw.isNotBlank() && raw.length<=150 && !ScreenPolicy.sensitive(listOf(raw)) && ScreenPolicy.clean(raw)==ScreenPolicy.normalize(raw)) options.add(ScreenPolicy.normalize(raw))
            }
            for(i in 0 until n.childCount) n.getChild(i)?.let { child -> try { visit(child,depth+1) } finally { child.recycle() } }
        }
        visit(node,0)
        return if(options.size in 2..20) "Choice options: "+org.json.JSONArray(options.toList()).toString() else null
    }
    fun labels(node:Node,caption:String):List<String> {
        if(node.isPassword || node.isEditable) return emptyList()
        fun marked(n:Node)=n.isSelected || n.isCheckable && n.isChecked || n.collectionItemInfo?.isSelected==true
        var selected=marked(node)
        if(!selected) {
            var parent=node.parent
            var levels=0
            while(parent!=null && levels++<3) {
                val row=parent
                var indicators=0; var checked=false; var visited=0
                fun inspect(n:Node,depth:Int) {
                    if(depth>3 || visited++>=20 || n.isPassword || n.isEditable || !n.isVisibleToUser) return
                    if(n.isCheckable) { indicators++; checked=checked || n.isChecked }
                    for(i in 0 until n.childCount) n.getChild(i)?.let { child -> try { inspect(child,depth+1) } finally { child.recycle() } }
                }
                val isRow=row.isClickable || row.isCheckable || row.collectionItemInfo!=null
                if(isRow) inspect(row,0)
                val rowSelected=isRow && (marked(row) || indicators==1 && checked)
                val next=if(isRow && (indicators>0 || rowSelected)) null else row.parent
                row.recycle(); parent=next
                if(rowSelected) { selected=true; break }
            }
            parent?.recycle()
        }
        val result=mutableListOf<String>()
        if(selected && caption.length<=150) result.add("Selected: $caption")
        if(Build.VERSION.SDK_INT>=30) node.stateDescription?.toString()?.takeIf {
            it.isNotBlank() && !ScreenPolicy.sensitive(listOf(it)) && ScreenPolicy.clean(it)==ScreenPolicy.normalize(it)
        }?.let { state ->
            val token="State: $caption — ${ScreenPolicy.normalize(state)}"
            if(token.length<=160) result.add(token)
        }
        return result
    }
}
