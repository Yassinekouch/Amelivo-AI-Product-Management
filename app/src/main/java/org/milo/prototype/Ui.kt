package org.milo.prototype

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*

/**
 * Amelivo's own component kit. Calm, warm and large: every control is at least 56dp tall,
 * body text starts at 18sp and nothing relies on stock Android widgets for its look.
 */
object Ui {
    private val sessionControls=mutableListOf<java.lang.ref.WeakReference<View>>()
    fun clearSessionControls() { sessionControls.forEach { it.get()?.visibility=View.GONE }; sessionControls.clear() }

    // ── Palette ────────────────────────────────────────────────────────────
    val cream = Color.rgb(251, 246, 236)      // warm ivory page
    val surface = Color.rgb(255, 253, 249)
    val ink = Color.rgb(37, 55, 69)
    val muted = Color.rgb(86, 100, 106)
    val border = Color.rgb(221, 212, 197)
    val green = Color.rgb(40, 85, 140)        // brand blue (historic name)
    val primary get() = green
    val primaryPressed = Color.rgb(24, 64, 130)
    val pale = Color.rgb(234, 240, 245)       // soft blue
    val yellow = Color.rgb(249, 212, 119)     // companion sun
    val sunSoft = Color.rgb(255, 243, 214)
    val peach = Color.rgb(252, 233, 230)
    val stopInk = Color.rgb(157, 50, 45)
    val success = Color.rgb(57, 100, 71)
    val successSoft = Color.rgb(229, 237, 223)
    val amber = Color.rgb(227, 155, 23)

    enum class Style { PRIMARY, SECONDARY, DANGER, GHOST }

    fun dp(c: Context, n: Int) = (n * c.resources.displayMetrics.density).toInt()
    private fun dpf(c: Context, n: Float) = n * c.resources.displayMetrics.density
    fun scale(c: Context) = c.getSharedPreferences("preferences", 0).getFloat("font", 1f)
    private var fontReady=false
    var regular:Typeface=Typeface.DEFAULT; private set
    var heavy:Typeface=Typeface.DEFAULT_BOLD; private set
    val medium get()=heavy
    fun initialize(c:Context) {
        if(fontReady) return
        regular=Typeface.createFromAsset(c.assets,"fonts/AtkinsonHyperlegible-Regular.ttf")
        heavy=Typeface.createFromAsset(c.assets,"fonts/AtkinsonHyperlegible-Bold.ttf")
        fontReady=true
    }
    fun artwork(c:Context,resource:Int,width:Int,height:Int=width)=ImageView(c).apply {
        setImageResource(resource); scaleType=ImageView.ScaleType.FIT_CENTER
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams=LinearLayout.LayoutParams(dp(c,width),dp(c,height))
    }
    fun note(c:Context,content:View,tail:Boolean=false,outline:Int=R.drawable.figma_dec12_request):FrameLayout=NoteLayout(c,content,tail,outline)
    fun companionScene(c:Context,asset:Int,width:Int,height:Int,mascotWidth:Int,mascotHeight:Int,rotation:Float=0f)=FrameLayout(c).apply {
        clipChildren=false
        addView(artwork(c,asset,width,height).apply { this.rotation=rotation },FrameLayout.LayoutParams(dp(c,width),dp(c,height),Gravity.CENTER))
        addView(CompanionView(c),FrameLayout.LayoutParams(dp(c,mascotWidth),dp(c,mascotHeight),Gravity.CENTER))
    }
    fun voiceEntry(c:Context,label:String="Tap to speak",subtitle:String="Say what you need",small:Boolean=false,action:()->Unit)=LinearLayout(c).apply {
        gravity=Gravity.CENTER_VERTICAL; minimumHeight=dp(c,if(small) 109 else 124); background=pressable(c,if(small) yellow else Color.rgb(250,237,200),if(small) 24 else 62)
        setPadding(dp(c,if(small) 18 else 10),dp(c,12),dp(c,18),dp(c,12)); isClickable=true; isFocusable=true
        addView(FrameLayout(c).apply {
            background=if(small) circle(Color.rgb(255,235,181)) else c.getDrawable(R.drawable.figma_dec12_halo)
            if(!small) addView(View(c).apply { background=circle(yellow) },FrameLayout.LayoutParams(dp(c,82),dp(c,82),Gravity.CENTER))
            val size=if(small) 36 else 40
            addView(artwork(c,if(small) R.drawable.figma_59af8 else R.drawable.figma_dec12_mic,size),FrameLayout.LayoutParams(dp(c,size),dp(c,size),Gravity.CENTER))
        },LinearLayout.LayoutParams(dp(c,if(small) 68 else 102),dp(c,if(small) 68 else 102)).apply { marginEnd=dp(c,if(small) 16 else 15) })
        addView(LinearLayout(c).apply {
            orientation=LinearLayout.VERTICAL
            addView(text(c,label,if(small) 25f else 23f,true).apply { setPadding(0,0,0,0) })
            addView(text(c,subtitle,if(small) 18f else 16f).apply { setPadding(0,dp(c,6),0,0) })
        },LinearLayout.LayoutParams(0,-2,1f))
        if(small) addView(artwork(c,R.drawable.figma_2b2d9,24))
        setOnClickListener { action() }
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(c,18); bottomMargin=dp(c,4) }
    }
    fun idea(c:Context,label:String,action:()->Unit)=LinearLayout(c).apply {
        gravity=Gravity.CENTER_VERTICAL; minimumHeight=dp(c,48)
        background=pressable(c,Color.rgb(246,230,188),24); isClickable=true; isFocusable=true
        setPadding(dp(c,18),0,dp(c,14),0)
        addView(text(c,label,18f,true),LinearLayout.LayoutParams(0,-2,1f))
        addView(text(c,"›",23f,true).apply { setTextColor(green) })
        setOnClickListener { action() }
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(c,6) }
    }

    fun conversationHero(c:Context,title:String,subtitle:String)=LinearLayout(c).apply {
        gravity=Gravity.CENTER_VERTICAL; clipChildren=false; setPadding(0,dp(c,8),0,dp(c,8))
        addView(note(c,LinearLayout(c).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(c,14),dp(c,14),dp(c,18),dp(c,14))
            addView(text(c,title,24f,true).apply { tag="conversation-title"; setPadding(0,0,0,dp(c,6)); setLineSpacing(0f,1f) })
            addView(mutedText(c,subtitle,17f).apply { tag="conversation-subtitle"; setPadding(0,0,0,0); setLineSpacing(0f,1f) })
        },outline=R.drawable.figma_dec12_input),LinearLayout.LayoutParams(0,-2,2.25f))
        addView(companionScene(c,R.drawable.figma_8f0b7,112,112,80,88),LinearLayout.LayoutParams(0,dp(c,120),1f).apply { marginStart=-dp(c,7) })
    }
    fun divider(c:Context)=View(c).apply {
        setBackgroundColor(border)
        layoutParams=LinearLayout.LayoutParams(-1,dp(c,1)).apply { topMargin=dp(c,18); bottomMargin=dp(c,18) }
    }

    fun bg(color: Int, radius: Float = 20f) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
    fun outlined(c: Context, color: Int, radius: Int, stroke: Int = border) = bg(color, dp(c, radius).toFloat()).apply { setStroke(dp(c,1).coerceAtLeast(1), stroke) }
    fun surface(c:Context) = outlined(c, Color.WHITE, 26)
    fun circle(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    /** Rounded fill with an ink ripple so taps are clearly acknowledged. */
    fun pressable(c: Context, fill: Int, radius: Int, ripple: Int = Color.argb(40, 29, 39, 51), stroke: Int? = null): Drawable {
        val shape = bg(fill, dp(c, radius).toFloat()).apply { if (stroke != null) setStroke(dp(c,1).coerceAtLeast(1), stroke) }
        val mask = bg(Color.BLACK, dp(c, radius).toFloat())
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, mask)
    }

    /** A gentle 3% press-in. Uses state animators, so custom touch listeners still work. */
    fun pressMotion(v: View) {
        if (!motionAllowed(v.context)) return
        fun anim(to: Float) = AnimatorSet().apply { duration = 110; playTogether(ObjectAnimator.ofFloat(v, View.SCALE_X, to), ObjectAnimator.ofFloat(v, View.SCALE_Y, to)) }
        v.stateListAnimator = StateListAnimator().apply {
            addState(intArrayOf(android.R.attr.state_pressed), anim(0.97f))
            addState(intArrayOf(), anim(1f))
        }
    }
    fun motionAllowed(c: Context) = c.getSharedPreferences("preferences",0).getBoolean("animation",true) &&
        android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    // ── Text ───────────────────────────────────────────────────────────────
    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(c,22),dp(c,12),dp(c,22),dp(c,24)) }
    fun text(c: Context, value: String, size: Float = 19f, bold: Boolean = false) = TextView(c).apply {
        initialize(c); text = value; textSize = size * scale(c); setTextColor(ink)
        typeface = if (bold) (if (size >= 24f) heavy else medium) else regular
        setPadding(0, dp(c,6), 0, dp(c,8)); setLineSpacing(dp(c,4).toFloat(), 1f)
    }
    fun eyebrow(c: Context, value: String) = text(c, value.uppercase(), 13f, true).apply { letterSpacing = 0.08f; setTextColor(muted) }
    fun mutedText(c: Context, value: String, size: Float = 17f) = text(c, value, size).apply { setTextColor(muted) }

    // ── Buttons ────────────────────────────────────────────────────────────
    private fun styleFor(label: String, primary: Boolean) = when {
        primary -> Style.PRIMARY
        label.startsWith("Stop") -> Style.DANGER
        else -> Style.SECONDARY
    }
    fun button(c: Context, label: String, primary: Boolean = false, action: () -> Unit) = styled(c, label, styleFor(label, primary), action)
    fun styled(c: Context, label: String, style: Style, action: () -> Unit) = TextView(c).apply {
        initialize(c); text = label; textSize = 21f * scale(c); typeface = medium; gravity = Gravity.CENTER
        isClickable = true; isFocusable = true; minHeight = dp(c, 62); includeFontPadding = false
        setPadding(dp(c,18), dp(c,14), dp(c,18), dp(c,14))
        val (fill, inkColor, ripple, stroke) = when (style) {
            Style.PRIMARY -> listOf(yellow, ink, Color.argb(35, 37, 55, 69), null)
            Style.SECONDARY -> listOf(Color.WHITE, ink, Color.argb(36, 34, 83, 163), border)
            Style.DANGER -> listOf(peach, stopInk, Color.argb(44, 179, 38, 30), null)
            Style.GHOST -> listOf(Color.TRANSPARENT, if (label.startsWith("Stop")) stopInk else green, Color.argb(36, 34, 83, 163), null)
        }
        setTextColor(inkColor as Int)
        background = pressable(c, fill as Int, 18, ripple as Int, stroke as Int?)
        if (style == Style.PRIMARY) { elevation = 0f; tag="primary" }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,10) }
        pressMotion(this)
        setOnClickListener { action() }
    }
    fun textButton(c:Context,label:String,action:()->Unit) = styled(c,label,Style.GHOST,action).apply {
        textSize = 17f*scale(c); minHeight = dp(c,48); setPadding(dp(c,14),dp(c,6),dp(c,14),dp(c,6))
    }
    /** Consistent, labelled icon button for secondary navigation and disclosures. */
    fun icon(c:Context,resource:Int,size:Int=36)=ImageView(c).apply {
        setImageResource(resource)
        background=circle(Color.WHITE)
        val padding=dp(c,if(size<=24) 3 else 7)
        setPadding(padding,padding,padding,padding)
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams=LinearLayout.LayoutParams(dp(c,size),dp(c,size))
    }
    fun actionCard(c:Context,label:String,subtitle:String?=null,resource:Int=R.drawable.ic_share,soft:Boolean=true,action:()->Unit):LinearLayout =
        object:LinearLayout(c) {
            override fun onInitializeAccessibilityNodeInfo(info:android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(info)
                info.className="android.widget.Button"
            }
        }.apply {
            orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(c,60); isClickable=true; isFocusable=true
            background=pressable(c,if(soft) pale else Color.WHITE,16,stroke=if(soft) Color.rgb(207,220,242) else border)
            setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10))
            addView(icon(c,resource),LinearLayout.LayoutParams(dp(c,36),dp(c,36)).apply { marginEnd=dp(c,10) })
            val words=LinearLayout(c).apply { orientation=LinearLayout.VERTICAL }
            words.addView(text(c,label,18f,true).apply { setTextColor(green); setPadding(0,0,0,0) })
            if(subtitle!=null) words.addView(mutedText(c,subtitle,15f).apply {
                maxLines=1; ellipsize=android.text.TextUtils.TruncateAt.END; setPadding(0,dp(c,3),0,0)
            })
            addView(words,LinearLayout.LayoutParams(0,-2,1f))
            addView(text(c,"›",24f).apply { setTextColor(green); setPadding(dp(c,8),0,0,0); importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO })
            layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(c,8); bottomMargin=dp(c,4) }
            setOnClickListener { action() }
        }
    fun setEnabled(v: View, enabled: Boolean) {
        v.isEnabled=enabled; v.alpha=1f
        if(v is TextView && v.tag=="primary") {
            v.background=pressable(v.context,if(enabled) yellow else Color.rgb(223,226,226),18)
            v.setTextColor(if(enabled) ink else Color.rgb(102,112,120))
        }
    }

    /** Small rounded status label. */
    fun chip(c: Context, label: String, fill: Int = pale, inkColor: Int = green, dot: Int? = null) = TextView(c).apply {
        text = label; textSize = 14f * scale(c); typeface = medium; setTextColor(inkColor)
        background = bg(fill, dp(c, 100).toFloat()); includeFontPadding = false
        setPadding(dp(c, if (dot != null) 10 else 12), dp(c,7), dp(c,12), dp(c,7))
        if (dot != null) { setCompoundDrawablesRelativeWithIntrinsicBounds(circle(dot).apply { setSize(dp(c,9), dp(c,9)) }, null, null, null); compoundDrawablePadding = dp(c,8) }
    }

    /** A soft circle holding a friendly glyph. */
    fun badge(c: Context, glyph: String, fill: Int = pale, size: Int = 48) = TextView(c).apply {
        text = glyph; textSize = size * 0.42f; gravity = Gravity.CENTER; includeFontPadding = false
        background = circle(fill); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(c,size), dp(c,size))
    }
    private val glyphs = mapOf(
        "Make text bigger" to "📱", "Book a train ticket" to "🚆", "Book a flight" to "✈️",
        "Voice settings" to "🔊", "AI connection" to "🔗", "Privacy & screen sharing" to "🔒",
        "Ask a question" to "💬", "Speak" to "🎙️", "Try another way" to "🔄", "Voice & display" to "🔆",
        "More help" to "🧭", "Cancel question" to "✋", "Keep this app private" to "🔒",
        "Bigger" to "➕", "Smaller" to "➖", "Mute" to "🔇", "Unmute" to "🔊", "Repeat" to "🔁",
        "Speaking speed" to "🐢", "Move help to the bottom" to "⬇️", "Allow quiet suggestions" to "💡", "Turn suggestions off" to "💡",
        "Slow" to "🐢", "Regular" to "🚶", "Faster" to "🏃",
        "Explain this step" to "📖", "Start a new task" to "✨", "Explain a button" to "👆", "Go back" to "↩️",
        "Ask a person" to "🤝", "Finish this guidance" to "✅")
    fun glyphFor(label: String) = glyphs[label]

    /** Large list row: icon, title (exact label), optional subtitle and a chevron. */
    fun row(c: Context, label: String, subtitle: String? = null, glyph: String? = glyphFor(label), tint: Int = pale, action: () -> Unit) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        isClickable = true; isFocusable = true; minimumHeight = dp(c, 68)
        background = pressable(c, Color.WHITE, 20, Color.argb(30, 34, 83, 163), border)
        setPadding(dp(c,14), dp(c,10), dp(c,16), dp(c,10))
        if (glyph != null) addView(badge(c, glyph, tint, 46), LinearLayout.LayoutParams(dp(c,46), dp(c,46)).apply { marginEnd = dp(c,14) })
        val words = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        words.addView(TextView(c).apply { initialize(c); text = label; textSize = 21f * scale(c); typeface = medium; setTextColor(ink) })
        if (subtitle != null) words.addView(TextView(c).apply { text = subtitle; textSize = 15f * scale(c); setTextColor(muted); setPadding(0, dp(c,2), 0, 0) })
        addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        addView(TextView(c).apply { text = "›"; textSize = 28f; setTextColor(muted); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; setPadding(dp(c,8),0,0,dp(c,3)) })
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,10) }
        pressMotion(this)
        setOnClickListener { action() }
    }

    /** Selectable option with a round check indicator. */
    fun option(c: Context, label: String, selected: Boolean, preview: View? = null, action: () -> Unit) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        isClickable = true; isFocusable = true; minimumHeight = dp(c,64); isSelected = selected
        background = pressable(c, if (selected) pale else Color.WHITE, 20, Color.argb(30, 34, 83, 163), if (selected) green else border)
        setPadding(dp(c,16), dp(c,10), dp(c,16), dp(c,10))
        if (preview != null) addView(preview, LinearLayout.LayoutParams(dp(c,52), -2).apply { marginEnd = dp(c,10) })
        addView(TextView(c).apply { initialize(c); text = label; textSize = 21f * scale(c); typeface = medium; setTextColor(ink) }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(View(c).apply {
            background = if (selected) circle(green) else GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke(dp(c,2), border) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(c,24), dp(c,24)))
        if (selected) addView(TextView(c).apply { text = "✓"; setTextColor(Color.WHITE); textSize = 14f; typeface = heavy; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(c,24), dp(c,24)).apply { marginStart = -dp(c,24) })
        contentDescription = label + if (selected) ", selected" else ""
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,10) }
        pressMotion(this)
        setOnClickListener { action() }
    }

    /** Custom on/off switch row. */
    fun toggle(c: Context, label: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val knob = Toggle(c, checked)
        return LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            isClickable = true; isFocusable = true; minimumHeight = dp(c,68)
            background = pressable(c, Color.WHITE, 20, Color.argb(30, 34, 83, 163), border)
            setPadding(dp(c,16), dp(c,10), dp(c,16), dp(c,10))
            val words = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            words.addView(TextView(c).apply { initialize(c); text = label; textSize = 21f * scale(c); typeface = medium; setTextColor(ink) })
            if (subtitle != null) words.addView(TextView(c).apply { text = subtitle; textSize = 15f * scale(c); setTextColor(muted) })
            addView(words, LinearLayout.LayoutParams(0, -2, 1f))
            addView(knob, LinearLayout.LayoutParams(dp(c,56), dp(c,32)))
            contentDescription = "$label, ${if (checked) "on" else "off"}"
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,10) }
            setOnClickListener { knob.on = !knob.on; contentDescription = "$label, ${if (knob.on) "on" else "off"}"; onChange(knob.on) }
        }
    }
    class Toggle(c: Context, initial: Boolean) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var position = if (initial) 1f else 0f
        var on = initial
            set(value) { field = value; val anim = android.animation.ValueAnimator.ofFloat(position, if (value) 1f else 0f).apply { duration = if (Ui.motionAllowed(context)) 180 else 0; addUpdateListener { position = it.animatedValue as Float; invalidate() } }; anim.start() }
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat(); val w = width.toFloat()
            paint.color = blend(border, green, position)
            canvas.drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, paint)
            paint.color = Color.WHITE
            val r = h / 2 - h * 0.12f
            canvas.drawCircle(h / 2 + (w - h) * position, h / 2, r, paint)
        }
        private fun blend(a: Int, b: Int, t: Float) = Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    }

    /** Filled, underline-free text field with a clear focus ring. */
    fun input(c: Context, hintText: String, lines: Int = 3) = EditText(c).apply {
        hint = hintText; textSize = 19f * scale(c); minLines = lines; maxLines = lines + 3; gravity = Gravity.TOP or Gravity.START
        setTextColor(ink); setHintTextColor(muted); typeface = regular
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), bg(Color.WHITE, dp(c,18).toFloat()).apply { setStroke(dp(c,2), green) })
            addState(intArrayOf(), bg(surface, dp(c,20).toFloat()).apply { setStroke(dp(c,1).coerceAtLeast(1), border) })
        }
        setPadding(dp(c,18), dp(c,16), dp(c,18), dp(c,16))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,10) }
    }

    /** White rounded card for grouping content on a page. */
    fun card(c: Context, padding: Int = 20) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; background = surface(c); elevation = dpf(c, 1.5f)
        setPadding(dp(c,padding), dp(c,padding - 4), dp(c,padding), dp(c,padding))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,14) }
    }

    // ── Page scaffold ──────────────────────────────────────────────────────
    fun page(a: Activity, title: String, eyebrow: String = "Amelivo", showSessionStop: Boolean = true): LinearLayout {
        val outer = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(cream) }
        outer.setOnApplyWindowInsetsListener { v, inset ->
            v.setPadding(inset.systemWindowInsetLeft,inset.systemWindowInsetTop,inset.systemWindowInsetRight,inset.systemWindowInsetBottom); inset
        }
        val scroll = ScrollView(a).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        val body = column(a).apply { setPadding(dp(a,22), dp(a,20), dp(a,22), dp(a,28)) }
        body.addView(Ui.eyebrow(a, eyebrow.substringAfterLast("/").trim().ifEmpty { "Amelivo" }))
        body.addView(text(a,title,30f,true).apply { setPadding(0, dp(a,2), 0, dp(a,6)) })
        scroll.addView(body); outer.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        if (showSessionStop && AmelivoService.instance?.active == true) {
            val footer = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE); setPadding(dp(a,22), dp(a,6), dp(a,22), dp(a,14)) }
            val stop=button(a,"Stop") { AmelivoService.instance?.stopSession(); a.recreate() }
            footer.addView(stop)
            sessionControls.removeAll { it.get()==null }; sessionControls.add(java.lang.ref.WeakReference(footer))
            outer.addView(View(a).apply { setBackgroundColor(border) }, LinearLayout.LayoutParams(-1, dp(a,1).coerceAtLeast(1)))
            outer.addView(footer)
        }
        a.setContentView(outer)
        return body
    }
    fun LinearLayout.copy(value: String, size: Float = 19f, bold: Boolean = false) { addView(text(context,value,size,bold).apply { if (!bold && size < 18f) setTextColor(muted) }) }
    fun LinearLayout.action(label: String, primary: Boolean = false, run: () -> Unit) { addView(button(context,label,primary,run)) }

    // ── Bottom sheet (replaces AlertDialog everywhere) ─────────────────────
    class Sheet(val context:Context,title:String?,message:String?=null,overlay:Boolean=false,private val fullScreen:Boolean=false,paper:Boolean=false,showMascot:Boolean=true) {
        val dialog:Dialog=if(fullScreen) PageHandle(context) { cancelPage() } else Dialog(context,android.R.style.Theme_Material_Light_Dialog_NoActionBar)
        val body=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        private val actions=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        private var cancelled:(()->Unit)?=null
        private var handled=false
        private fun cancelPage() { if(!handled) { handled=true; cancelled?.invoke() } }
        /** Keep this form's actions directly after its content, in the same scroll area. */
        fun compactContent(expand:List<View> = emptyList()):Sheet {
            (body.parent as? ScrollView)?.isFillViewport=true
            val card=body.parent?.parent as? ViewGroup
            val outer=card?.parent as? ViewGroup
            if(fullScreen) (outer?.getChildAt(0)?.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin=0
            expand.forEach { view ->
                (view.layoutParams as? LinearLayout.LayoutParams)?.let { params -> params.weight=1f; view.layoutParams=params }
            }
            (actions.parent as? ViewGroup)?.removeView(actions)
            body.addView(actions)
            return this
        }
        init {
            val c=context
            val card=(if(fullScreen) LinearLayout(c) else MaxLayout(c)).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(c,if(paper) 12 else 24),dp(c,if(paper) 10 else 4),dp(c,if(paper) 12 else 24),dp(c,12))
            }
            if(title!=null) body.addView(text(c,title,if(fullScreen) 30f else 25f,true).apply { setPadding(0,dp(c,4),0,dp(c,4)) })
            if(message!=null) body.addView(mutedText(c,message,19f))
            card.addView(ScrollView(c).apply { isVerticalScrollBarEnabled=false; addView(body) },LinearLayout.LayoutParams(-1,0,1f))
            card.addView(actions,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(c,6) })
            val outer=LinearLayout(c).apply { orientation=LinearLayout.VERTICAL; if(fullScreen) setBackgroundColor(cream) }
            if(fullScreen) outer.addView(LinearLayout(c).apply {
                gravity=Gravity.CENTER_VERTICAL; setPadding(dp(c,24),0,dp(c,24),0)
                addView(textButton(c,"‹ Back") { dialog.cancel() }.apply { textSize=19f*scale(c); gravity=Gravity.CENTER_VERTICAL or Gravity.START },LinearLayout.LayoutParams(0,dp(c,56),1f))
                if(showMascot) addView(CompanionView(c),LinearLayout.LayoutParams(dp(c,42),dp(c,47)))
            },LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(c,if(paper) 4 else 16) })
            val panel=if(!fullScreen) note(c,card) else card
            // Fill note pages while keeping their action bar outside the scrolling text.
            // Full-page flows keep a clear page background; individual cards carry the paper motif.
            outer.addView(panel,LinearLayout.LayoutParams(-1,if(fullScreen) 0 else -2,if(fullScreen) 1f else 0f).apply {
                if(paper && !fullScreen) { marginStart=dp(c,4); marginEnd=dp(c,10) }
            })
            val root=FrameLayout(c).apply {
                if(fullScreen) setBackgroundColor(cream)
                addView(outer,FrameLayout.LayoutParams(-1,if(fullScreen) -1 else -2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            }
            root.setOnApplyWindowInsetsListener { _,inset ->
                outer.setPadding(inset.systemWindowInsetLeft,dp(c,10)+(if(fullScreen) inset.systemWindowInsetTop else 0),inset.systemWindowInsetRight,dp(c,18)+inset.systemWindowInsetBottom)
                inset
            }
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(!fullScreen)
            dialog.setOnCancelListener { cancelPage() }
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); decorView.setPadding(0,0,0,0)
                if(fullScreen) {
                    clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                    addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                    statusBarColor=cream
                    decorView.systemUiVisibility=decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    if(android.os.Build.VERSION.SDK_INT>=29) isStatusBarContrastEnforced=false
                }
                setLayout(-1,if(fullScreen) -1 else -2); setGravity(Gravity.BOTTOM)
                setDimAmount(if(fullScreen) 0f else 0.42f)
                setWindowAnimations(android.R.style.Animation_InputMethod)
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                if(overlay && !fullScreen) setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            }
        }
        fun content(v: View) = apply { body.addView(v) }
        var lastAction: TextView? = null; private set
        private var primaryAction:TextView?=null
        val primaryLabel get()=primaryAction?.text?.toString()
        fun performPrimary() { primaryAction?.performClick() }
        fun cancel() { dialog.cancel() }
        fun action(label: String, style: Style = Style.SECONDARY, keepOpen: Boolean = false, run: () -> Unit = {}) = apply {
            lastAction = styled(context, label, style) { if (!keepOpen) { handled = true; dialog.dismiss() }; run() }
            if(style==Style.PRIMARY) primaryAction=lastAction
            actions.addView(lastAction)
        }
        fun dismiss() { handled = true; dialog.dismiss() }
        internal fun afterClose(run:()->Unit) {
            handled=true
            if(dialog is PageHandle) dialog.afterClose(run) else { dialog.dismiss(); run() }
        }
        internal fun showPlanning(goal:String,cancel:()->Unit) {
            body.removeAllViews()
            actions.removeAllViews()
            primaryAction=null
            lastAction=null
            (body.parent as? ScrollView)?.apply {
                scrollTo(0,0)
                isFillViewport=true
            }
            body.gravity=Gravity.CENTER_VERTICAL
            content(PlanningScene(context))
            content(text(context,"Finding where\nto start…",30f,true).apply {
                gravity=Gravity.CENTER
                setPadding(0,dp(context,8),0,dp(context,6))
                setLineSpacing(0f,1f)
                accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
            })
            content(mutedText(context,"I’ll show you the first step soon.",18f).apply {
                gravity=Gravity.CENTER
                setPadding(0,0,0,dp(context,24))
            })
            content(column(context).apply {
                background=outlined(context,surface,22)
                setPadding(dp(context,18),dp(context,16),dp(context,18),dp(context,18))
                addView(LinearLayout(context).apply {
                    gravity=Gravity.CENTER_VERTICAL
                    addView(artwork(context,R.drawable.figma_98321,22))
                    addView(text(context,"Your request",17f,true).apply {
                        setTextColor(primary)
                        setPadding(dp(context,8),0,0,0)
                    })
                })
                addView(text(context,goal,22f,true).apply {
                    setPadding(0,dp(context,8),0,0)
                })
                layoutParams=LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(context,12) }
            })
            action("Cancel",Style.SECONDARY,run=cancel)
            onCancel(cancel)
        }
        /** Two quieter actions side by side, e.g. Cancel · Stop. */
        fun footer(vararg items: Pair<String, () -> Unit>) = apply {
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEach { (label, run) ->
                line.addView(textButton(context, label) { handled = true; dialog.dismiss(); run() }.apply { if (label == "Cancel" || label == "Back" || label == "Not now") setTextColor(muted) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(context, 6) })
            }
            actions.addView(line)
        }
        fun onCancel(run: () -> Unit) = apply { cancelled = run }
        fun show(): Dialog { dialog.show(); if(fullScreen) { flows.add(java.lang.ref.WeakReference(dialog)); dialog.window?.setLayout(-1,-1) }; return dialog }
    }
    private val flows=mutableListOf<java.lang.ref.WeakReference<Dialog>>()
    fun closeFlows() { val open=flows.toList(); flows.clear(); open.forEach { it.get()?.dismiss() } }
    fun flow(c:Context,title:String?,message:String?=null,overlay:Boolean=false,paper:Boolean=false,showMascot:Boolean=true)=Sheet(c,title,message,overlay,true,paper,showMascot)
    fun sheet(c: Context, title: String?, message: String? = null, overlay: Boolean = false) = Sheet(c, title, message, overlay)

    /** Caps a sheet at 90% of the screen height and 560dp wide on tablets. */
    class MaxLayout(c: Context) : LinearLayout(c) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val m = resources.displayMetrics
            val maxH = (m.heightPixels * 0.9f).toInt()
            val maxW = dp(context, 560)
            val w = MeasureSpec.getSize(widthMeasureSpec).coerceAtMost(maxW)
            val hSize = MeasureSpec.getSize(heightMeasureSpec).let { if (it == 0) maxH else it.coerceAtMost(maxH) }
            super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hSize, MeasureSpec.AT_MOST))
        }
    }
}
