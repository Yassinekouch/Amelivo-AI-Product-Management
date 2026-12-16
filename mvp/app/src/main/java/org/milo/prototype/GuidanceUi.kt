package org.milo.prototype

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** Presentation of Figma's compact guidance controls; actions belong to the service. */
internal object GuidanceUi {
    fun headerAction(c:Context,label:String,description:String,stop:Boolean=false,action:()->Unit)=
        Ui.textButton(c,label,action).apply {
            contentDescription=description
            textSize=15f*Ui.scale(c)
            setTextColor(if(stop) Color.rgb(117,61,56) else Ui.green)
            minHeight=Ui.dp(c,48)
            setPadding(Ui.dp(c,4),Ui.dp(c,4),Ui.dp(c,4),Ui.dp(c,4))
            layoutParams=LinearLayout.LayoutParams(Ui.dp(c,78),-2)
        }

    fun stepAction(c:Context,label:String,action:()->Unit)=Ui.textButton(c,
        if(label=="I’ve done it") "✓ $label" else label,action).apply {
        contentDescription=label
        textSize=16f*Ui.scale(c)
        setTextColor(Color.rgb(46,79,102))
        minHeight=Ui.dp(c,48)
        setPadding(Ui.dp(c,4),Ui.dp(c,4),Ui.dp(c,4),Ui.dp(c,4))
    }

    fun sideNote(c:Context,message:String,open:()->Unit):View=LinearLayout(c).apply {
        gravity=Gravity.CENTER_VERTICAL
        minimumHeight=Ui.dp(c,64)
        background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.argb(25,40,85,140)),SpeechOutlineDrawable(c,R.drawable.figma_dec12_side,true),null)
        setPadding(Ui.dp(c,11),Ui.dp(c,8),Ui.dp(c,20),Ui.dp(c,8))
        addView(Ui.text(c,message,16f,true).apply {
            setPadding(0,0,0,0)
            setLineSpacing(0f,1f)
            maxLines=Int.MAX_VALUE; ellipsize=null
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(-1,-2))
        contentDescription="$message. Show full help."
        isClickable=true; isFocusable=true; setOnClickListener { open() }
    }
}
