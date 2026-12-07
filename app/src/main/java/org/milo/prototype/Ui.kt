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
    val cream = Color.rgb(248, 244, 236)      // warm ivory page
    val surface = Color.WHITE
    val ink = Color.rgb(29, 39, 51)
    val muted = Color.rgb(90, 101, 115)
    val border = Color.rgb(233, 226, 213)
    val green = Color.rgb(34, 83, 163)        // brand blue (historic name)
    val primary get() = green
    val primaryPressed = Color.rgb(24, 64, 130)
    val pale = Color.rgb(231, 238, 249)       // soft blue
    val yellow = Color.rgb(255, 211, 110)     // companion sun
    val sunSoft = Color.rgb(255, 243, 214)
    val peach = Color.rgb(252, 233, 230)
    val stopInk = Color.rgb(179, 38, 30)
    val success = Color.rgb(46, 125, 79)
    val successSoft = Color.rgb(227, 243, 232)
    val amber = Color.rgb(227, 155, 23)

    enum class Style { PRIMARY, SECONDARY, DANGER, GHOST }

    fun dp(c: Context, n: Int) = (n * c.resources.displayMetrics.density).toInt()
    private fun dpf(c: Context, n: Float) = n * c.resources.displayMetrics.density
    fun scale(c: Context) = c.getSharedPreferences("preferences", 0).getFloat("font", 1f)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val heavy: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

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
        text = value; textSize = size * scale(c); setTextColor(ink)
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
        text = label; textSize = 19f * scale(c); typeface = medium; gravity = Gravity.CENTER
        isClickable = true; isFocusable = true; minHeight = dp(c, 60); includeFontPadding = false
        setPadding(dp(c,18), dp(c,14), dp(c,18), dp(c,14))
        val (fill, inkColor, ripple, stroke) = when (style) {
            Style.PRIMARY -> listOf(green, Color.WHITE, Color.argb(70, 255, 255, 255), null)
            Style.SECONDARY -> listOf(Color.WHITE, ink, Color.argb(36, 34, 83, 163), border)
            Style.DANGER -> listOf(peach, stopInk, Color.argb(44, 179, 38, 30), null)
            Style.GHOST -> listOf(Color.TRANSPARENT, if (label.startsWith("Stop")) stopInk else green, Color.argb(36, 34, 83, 163), null)
        }
        setTextColor(inkColor as Int)
        background = pressable(c, fill as Int, 20, ripple as Int, stroke as Int?)
        if (style == Style.PRIMARY) { elevation = dpf(c, 2f); outlineAmbientShadowColor = green; outlineSpotShadowColor = green }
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
    fun setEnabled(v: View, enabled: Boolean) { v.isEnabled = enabled; v.alpha = if (enabled) 1f else 0.4f }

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
        words.addView(TextView(c).apply { text = label; textSize = 19f * scale(c); typeface = medium; setTextColor(ink) })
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
        addView(TextView(c).apply { text = label; textSize = 19f * scale(c); typeface = medium; setTextColor(ink) }, LinearLayout.LayoutParams(0, -2, 1f))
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
            words.addView(TextView(c).apply { text = label; textSize = 19f * scale(c); typeface = medium; setTextColor(ink) })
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
            addState(intArrayOf(), bg(cream, dp(c,18).toFloat()).apply { setStroke(dp(c,1).coerceAtLeast(1), border) })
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
            val stop=button(a,"Stop assistance") { AmelivoService.instance?.stopSession(); a.recreate() }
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
    class Sheet(val context: Context, title: String?, message: String? = null, overlay: Boolean = false) {
        val dialog = Dialog(context, android.R.style.Theme_Material_Light_Dialog_NoActionBar)
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        private val actions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        private var cancelled: (() -> Unit)? = null
        private var handled = false
        init {
            val c = context
            val card = MaxLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply { setColor(Color.WHITE); val r = dpf(c, 30f); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
                setPadding(dp(c,22), dp(c,10), dp(c,22), dp(c,18)); elevation = dpf(c, 12f)
            }
            card.addView(View(c).apply { background = bg(border, dpf(c, 3f)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                LinearLayout.LayoutParams(dp(c,44), dp(c,5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(c,12) })
            if (title != null) body.addView(text(c, title, 25f, true).apply { setPadding(0, dp(c,4), 0, dp(c,4)) })
            if (message != null) body.addView(text(c, message, 18f).apply { setTextColor(Color.rgb(61, 72, 86)) })
            val scroll = ScrollView(c).apply { isVerticalScrollBarEnabled = false; addView(body) }
            card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            card.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c,6) })
            val root = FrameLayout(c).apply { addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)) }
            root.setOnApplyWindowInsetsListener { _, inset -> card.setPadding(dp(c,22), dp(c,10), dp(c,22), dp(c,18) + inset.systemWindowInsetBottom); inset }
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(true)
            dialog.setOnCancelListener { if (!handled) { handled = true; cancelled?.invoke() } }
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                decorView.setPadding(0, 0, 0, 0)
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
                setGravity(Gravity.BOTTOM)
                setDimAmount(0.42f)
                setWindowAnimations(android.R.style.Animation_InputMethod)
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                if (overlay) setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            }
        }
        fun content(v: View) = apply { body.addView(v) }
        var lastAction: TextView? = null; private set
        fun action(label: String, style: Style = Style.SECONDARY, keepOpen: Boolean = false, run: () -> Unit = {}) = apply {
            lastAction = styled(context, label, style) { if (!keepOpen) { handled = true; dialog.dismiss() }; run() }
            actions.addView(lastAction)
        }
        fun dismiss() { handled = true; dialog.dismiss() }
        /** Two quieter actions side by side, e.g. Cancel · Stop assistance. */
        fun footer(vararg items: Pair<String, () -> Unit>) = apply {
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEach { (label, run) ->
                line.addView(textButton(context, label) { handled = true; dialog.dismiss(); run() }.apply { if (label == "Cancel" || label == "Back" || label == "Not now") setTextColor(muted) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(context, 6) })
            }
            actions.addView(line)
        }
        fun onCancel(run: () -> Unit) = apply { cancelled = run }
        fun show(): Dialog { dialog.show(); return dialog }
    }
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
