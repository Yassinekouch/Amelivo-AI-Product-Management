package org.milo.prototype
import android.content.Context
import android.widget.ImageView
/** Original Figma artwork, with its native proportions preserved. */
class CompanionView(context:Context,thinking:Boolean=false):ImageView(context) {
    init {
        setImageResource(R.drawable.figma_d1e5f)
        scaleType=ScaleType.FIT_CENTER
        contentDescription=if(thinking) "Amelivo is thinking" else "Amelivo"
    }
}
