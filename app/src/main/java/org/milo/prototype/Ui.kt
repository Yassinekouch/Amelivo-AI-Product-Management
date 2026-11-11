package org.milo.prototype

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.*

object Ui {
    private val sessionControls=mutableListOf<java.lang.ref.WeakReference<View>>()
    fun clearSessionControls() { sessionControls.forEach { it.get()?.visibility=View.GONE }; sessionControls.clear() }
    val ink = Color.rgb(36, 53, 75)
    val green = Color.rgb(35, 91, 168)
    val cream = Color.rgb(255, 249, 243)
    val pale = Color.rgb(229, 239, 253)
    val peach = Color.rgb(255, 227, 210)
    val yellow = Color.rgb(255, 220, 133)
    fun dp(c: Context, n: Int) = (n * c.resources.displayMetrics.density).toInt()
    fun scale(c: Context) = c.getSharedPreferences("preferences", 0).getFloat("font", 1f)
    fun bg(color: Int, radius: Float = 20f) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(c,20),dp(c,12),dp(c,20),dp(c,20)) }
    fun text(c: Context, value: String, size: Float = 20f, bold: Boolean = false) = TextView(c).apply {
        text = value; textSize = size * scale(c); setTextColor(ink)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(c,8), 0, dp(c,10)); setLineSpacing(dp(c,3).toFloat(), 1f)
    }
    fun button(c: Context, label: String, primary: Boolean = false, action: () -> Unit) = Button(c).apply {
        text = label; isAllCaps = false; textSize = 19f * scale(c); minHeight = dp(c,58)
        setTextColor(if (primary) Color.WHITE else ink); background = bg(if(primary) green else if(label.startsWith("Stop")) peach else pale,dp(c,20).toFloat())
        setPadding(dp(c,12), dp(c,10), dp(c,12), dp(c,10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,9); bottomMargin = dp(c,3) }
        setOnClickListener { action() }
    }
    fun page(a: Activity, title: String, eyebrow: String = "AMELIVO  /  A LITTLE HELP, WHEN YOU CHOOSE", showSessionStop: Boolean = true): LinearLayout {
        val outer = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(cream) }
        outer.setOnApplyWindowInsetsListener { v, inset ->
            v.setPadding(inset.systemWindowInsetLeft,inset.systemWindowInsetTop,inset.systemWindowInsetRight,inset.systemWindowInsetBottom); inset
        }
        val scroll = ScrollView(a).apply { isFillViewport = true }
        val body = column(a)
        body.addView(text(a,eyebrow,13f,true)); body.addView(text(a,title,32f,true))
        scroll.addView(body); outer.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        if (showSessionStop && AmelivoService.instance?.active == true) {
            val stop=button(a,"Stop assistance") { AmelivoService.instance?.stopSession(); a.recreate() }
            sessionControls.removeAll { it.get()==null }; sessionControls.add(java.lang.ref.WeakReference(stop)); outer.addView(stop)
        }
        a.setContentView(outer)
        return body
    }
    fun LinearLayout.copy(value: String, size: Float = 20f, bold: Boolean = false) { addView(text(context,value,size,bold)) }
    fun LinearLayout.action(label: String, primary: Boolean = false, run: () -> Unit) { addView(button(context,label,primary,run)) }
}
