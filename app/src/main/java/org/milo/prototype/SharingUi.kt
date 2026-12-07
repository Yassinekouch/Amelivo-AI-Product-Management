package org.milo.prototype

import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import org.json.JSONObject

internal object SharingUi {
    data class App(val packageName:String,val name:String="")
    data class Section(val icon:String,val title:String,val lines:List<String>,val explanation:String="",val apps:List<App> = emptyList())

    private fun column(context:Context)=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
    private fun appName(context:Context,app:App)=app.name.ifBlank {
        runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(app.packageName,0)).toString() }.getOrDefault("App")
    }
    private fun appCard(context:Context,app:App):View = LinearLayout(context).apply {
        orientation=LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        setPadding(0,Ui.dp(context,6),0,Ui.dp(context,6))
        addView(ImageView(context).apply {
            setImageDrawable(runCatching { context.packageManager.getApplicationIcon(app.packageName) }.getOrDefault(context.packageManager.defaultActivityIcon))
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(Ui.dp(context,32),Ui.dp(context,32)).apply { marginEnd=Ui.dp(context,10) })
        addView(Ui.text(context,appName(context,app),18f),LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun heading(context:Context,label:String):View = LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL
        setPadding(0,Ui.dp(context,14),0,Ui.dp(context,6))
        val resource=when(label) { "Your request" -> R.drawable.ic_task; "From this screen" -> R.drawable.ic_screen; else -> null }
        if(resource!=null) addView(Ui.icon(context,resource,24),LinearLayout.LayoutParams(Ui.dp(context,24),Ui.dp(context,24)).apply { marginEnd=Ui.dp(context,6) })
        addView(Ui.mutedText(context,label,16f).apply { setPadding(0,0,0,0) })
    }
    private fun screenItem(context:Context,value:String):View = LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL
        setPadding(0,Ui.dp(context,6),0,Ui.dp(context,6))
        addView(View(context).apply { background=Ui.circle(Ui.green); importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            LinearLayout.LayoutParams(Ui.dp(context,5),Ui.dp(context,5)).apply { marginEnd=Ui.dp(context,10) })
        addView(Ui.text(context,value,18f).apply { setPadding(0,0,0,0) },LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun inset(context:Context)=column(context).apply {
        background=Ui.bg(Ui.cream,Ui.dp(context,16).toFloat())
        setPadding(Ui.dp(context,14),Ui.dp(context,4),Ui.dp(context,14),Ui.dp(context,12))
    }
    /** Small disclosure, with a stable label and an announced state. */
    private fun disclosure(context:Context,label:String,content:View,initiallyOpen:Boolean=false,resource:Int=R.drawable.ic_screen,soft:Boolean=false):View = column(context).apply {
        content.visibility=if(initiallyOpen) View.VISIBLE else View.GONE
        val row=Ui.actionCard(context,label,resource=resource,soft=soft) {}.apply {
            val arrow=getChildAt(childCount-1) as TextView
            arrow.text=if(initiallyOpen) "−" else "+"
            fun describe(open:Boolean) {
                contentDescription=label+if(open) ", hide details" else ", show details"
                if(Build.VERSION.SDK_INT>=30) stateDescription=if(open) "Expanded" else "Collapsed"
            }
            describe(initiallyOpen)
            setOnClickListener {
                val open=content.visibility!=View.VISIBLE
                content.visibility=if(open) View.VISIBLE else View.GONE
                arrow.text=if(open) "−" else "+"
                describe(open)
            }
        }
        addView(row)
        addView(content)
    }
    private fun retention(context:Context)=when {
        BuildConfig.DEBUG || AiConfig.zeroRetention(context) -> "AI help · Discarded after the reply"
        AiConfig.provider(context)=="ollama" -> "Handled by your local AI service"
        else -> "Sent to AI help · The service may keep it"
    }
    private fun privacyLine(context:Context):View = LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL
        setPadding(0,Ui.dp(context,10),0,Ui.dp(context,6))
        addView(Ui.icon(context,R.drawable.ic_privacy,24),LinearLayout.LayoutParams(Ui.dp(context,24),Ui.dp(context,24)).apply { marginEnd=Ui.dp(context,6) })
        addView(Ui.mutedText(context,retention(context),15f).apply { setPadding(0,0,0,0) },LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun key(value:String)=value.replace(Regex("^(You|Amelivo):\\s*"),"").trim().lowercase()

    /** A presentation-only summary. The underlying request and full receipt stay intact. */
    private fun information(context:Context,sections:List<Section>,includeRequest:Boolean):View = column(context).apply {
        val request=sections.firstOrNull { it.title=="Your request" }?.lines.orEmpty()
        val apps=sections.flatMap { it.apps }.distinctBy { it.packageName }
        val screen=listOf("Buttons and settings","Words on your screen").flatMap { title -> sections.filter { it.title==title }.flatMap { it.lines } }
        val positions=screen.filter { Regex(".+:\\s*\\d+%$").matches(it) }
        val namesWithPosition=positions.map { key(it.substringBeforeLast(':')) }.toSet()
        val values=(positions+screen).filter { it.isNotBlank() && key(it) !in namesWithPosition }.distinctBy(::key)
        if(includeRequest && request.isNotEmpty()) {
            addView(heading(context,"Your request"))
            addView(Ui.text(context,request.first(),19f))
        }
        if(apps.isNotEmpty()) {
            addView(heading(context,"App"))
            apps.take(3).forEach { addView(appCard(context,it)) }
            if(apps.size>3) {
                val remaining=column(context).apply { apps.drop(3).forEach { addView(appCard(context,it)) } }
                addView(disclosure(context,"See all ${apps.size} apps",remaining))
            }
        }
        if(values.isNotEmpty()) {
            addView(heading(context,"From this screen"))
            addView(inset(context).apply {
                values.take(4).forEach { value -> addView(screenItem(context,value)) }
                if(values.size>4) {
                    val remaining=column(context).apply {
                        values.drop(4).forEach { addView(screenItem(context,it)) }
                    }
                    addView(disclosure(context,"See ${values.size-4} more screen items",remaining))
                }
            })
        }
        val seen=(request+screen).map(::key).toMutableSet()
        val other=sections.filter { it.title !in setOf("Your request","App","Words on your screen","Buttons and settings") }.mapNotNull { section ->
            val unique=section.lines.filter { seen.add(key(it)) }
            section.copy(lines=unique).takeIf { unique.isNotEmpty() }
        }.toMutableList()
        if(request.size>1) other.add(0,Section("💬","Your messages",request.drop(1)))
        if(other.isNotEmpty()) {
            val contextDetails=column(context).apply {
                other.forEach { section ->
                    addView(heading(context,section.title))
                    addView(Ui.text(context,section.lines.joinToString("\n"),17f))
                }
            }
            addView(disclosure(context,"Other shared information",contextDetails))
        }
    }
    fun consent(context:Context,overlay:Boolean=false,title:String="Share for help?"):Ui.Sheet = Ui.sheet(context,title,null,overlay)
        .content(Ui.text(context,"📱  Your page   →   ☁️  AI help",20f,true))
        .content(Ui.text(context,"Your question, recent messages and the words and buttons on your screen.",18f).apply { setPadding(0,Ui.dp(context,12),0,Ui.dp(context,12)) })
        .content(Ui.mutedText(context,"Passwords and typed text stay out. Stop ends sharing.",17f))
        .content(privacyLine(context))

    fun review(context:Context,question:String,sections:List<Section>):Ui.Sheet = Ui.sheet(context,"Your task",null,true)
        .content(LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL
            background=Ui.bg(Ui.cream,Ui.dp(context,18).toFloat())
            setPadding(Ui.dp(context,14),Ui.dp(context,14),Ui.dp(context,14),Ui.dp(context,14))
            layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,10); bottomMargin=Ui.dp(context,6) }
            addView(Ui.icon(context,R.drawable.ic_task,40),LinearLayout.LayoutParams(Ui.dp(context,40),Ui.dp(context,40)).apply { marginEnd=Ui.dp(context,12) })
            addView(Ui.text(context,question,21f,true).apply { setPadding(0,0,0,0) },LinearLayout.LayoutParams(0,-2,1f))
        })
        .content(disclosure(context,"What you share",information(context,sections,includeRequest=false),resource=R.drawable.ic_share,soft=true))
        .content(privacyLine(context))

    fun launch(context:Context,goal:String,app:App?,website:String?,summary:String,sections:List<Section>?):Ui.Sheet {
        val task=LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL
            background=Ui.bg(Ui.cream,Ui.dp(context,18).toFloat())
            setPadding(Ui.dp(context,14),Ui.dp(context,14),Ui.dp(context,14),Ui.dp(context,14))
            addView(Ui.icon(context,R.drawable.ic_task,36),LinearLayout.LayoutParams(Ui.dp(context,36),Ui.dp(context,36)).apply { marginEnd=Ui.dp(context,12) })
            addView(column(context).apply {
                addView(Ui.mutedText(context,"Your goal",15f).apply { setPadding(0,0,0,Ui.dp(context,4)) })
                addView(Ui.text(context,goal,21f,true).apply { setPadding(0,0,0,0) })
            },LinearLayout.LayoutParams(0,-2,1f))
        }
        val destination=column(context).apply {
            addView(heading(context,if(app!=null || website!=null) "First, we’ll open" else "Next"))
            when {
                website!=null -> addView(LinearLayout(context).apply {
                    gravity=Gravity.CENTER_VERTICAL
                    addView(Ui.icon(context,R.drawable.ic_screen,32),LinearLayout.LayoutParams(Ui.dp(context,32),Ui.dp(context,32)).apply { marginEnd=Ui.dp(context,10) })
                    addView(Ui.text(context,website,19f,true),LinearLayout.LayoutParams(0,-2,1f))
                })
                app!=null -> addView(appCard(context,app))
                else -> addView(Ui.text(context,"Open the app you want help with.",18f))
            }
        }
        val details=column(context).apply {
            if(summary.isNotBlank()) {
                addView(heading(context,"The plan"))
                addView(Ui.text(context,summary,18f))
            }
            addView(heading(context,"Shared for this step"))
            if(sections!=null) addView(information(context,sections,includeRequest=false))
            else addView(Ui.mutedText(context,"Sharing has not been confirmed for this step.",16f))
        }
        return Ui.sheet(context,"Let’s get started",null,true)
            .content(task)
            .content(destination)
            .content(Ui.mutedText(context,"You tap. I guide you.",17f))
            .content(disclosure(context,"Plan & sharing",details,resource=R.drawable.ic_share))
    }

    fun receipt(context:Context,sections:List<Section>?,checking:Boolean=false):Ui.Sheet {
        val sheet=Ui.sheet(context,"Shared for this step",null,true)
        return if(sections==null) sheet.content(Ui.text(context,
            if(checking) "Sharing details will appear after this check." else "Sharing has not been confirmed for this step.",18f))
        else sheet.content(information(context,sections,includeRequest=true))
    }
    fun sharedDetails(context:Context,sections:List<Section>?):View =
        if(sections==null) Ui.mutedText(context,"Sharing not confirmed",16f)
        else disclosure(context,"Shared for this step",information(context,sections,includeRequest=true),resource=R.drawable.ic_share,soft=true)

    fun step(context:Context,sections:List<Section>?,checking:Boolean,open:()->Unit):View {
        val apps=sections.orEmpty().flatMap { it.apps }.distinctBy { it.packageName }
        val preview=sections.orEmpty().firstOrNull { it.title=="Buttons and settings" }?.lines?.firstOrNull { it.endsWith("%") }
        val summary=listOfNotNull(when { apps.size==1 -> appName(context,apps.first()); apps.size>1 -> "${apps.size} apps"; else -> null },preview?.take(48)).joinToString(" · ")
        // Sharing is a disclosure, not another progress indicator.
        val title=when { checking -> "What’s being shared"; sections!=null -> "Shared this step"; else -> "Sharing details" }
        return Ui.actionCard(context,title,summary.takeIf { !checking && it.isNotBlank() },resource=R.drawable.ic_share,soft=false,action=open).apply {
            minimumHeight=Ui.dp(context,48)
            setPadding(Ui.dp(context,10),Ui.dp(context,6),Ui.dp(context,10),Ui.dp(context,6))
            val icon=getChildAt(0)
            icon.layoutParams=(icon.layoutParams as LinearLayout.LayoutParams).apply { width=Ui.dp(context,28); height=Ui.dp(context,28) }
            val words=getChildAt(1) as LinearLayout
            (words.getChildAt(0) as TextView).apply {
                textSize=16f*Ui.scale(context); setTextColor(Ui.muted); typeface=Ui.medium
                maxLines=1; ellipsize=android.text.TextUtils.TruncateAt.END
            }
            (getChildAt(childCount-1) as TextView).setTextColor(Ui.muted)
            contentDescription=listOf(title,summary).filter(String::isNotBlank).joinToString(", ")+", show details"
        }
    }
    fun sections(payload:JSONObject):List<Section> {
        fun JSONObject.words(key:String)=optString(key,"").takeIf { it.isNotBlank() }.orEmpty()
        fun JSONObject.lines(key:String):List<String> {
            val rows=optJSONArray(key) ?: return emptyList()
            return (0 until rows.length()).mapNotNull { (rows.opt(it) as? String)?.takeIf(String::isNotBlank) }
        }
        val event=payload.optJSONObject("event") ?: JSONObject()
        val input=listOf(payload.words("question"),payload.words("goal"),payload.words("desired_result"),event.words("goal"),event.words("message"))
        val apps=event.optJSONArray("apps") ?: payload.optJSONArray("apps")
        val positions=payload.optJSONObject("slider_positions")
        val settings=positions?.keys()?.asSequence()?.map { "$it: ${positions.getInt(it)}%" }?.toList().orEmpty()
        val axes=payload.optJSONObject("slider_axes")
        val directions=axes?.keys()?.asSequence()?.map { "$it: ${axes.getString(it)} slider" }?.toList().orEmpty()
        val adjustment=payload.optJSONObject("slider_check")?.let {
            listOf("${it.getString("target")}: ${it.getInt("before")}% → ${it.getInt("after")}%")
        }.orEmpty()
        val appNames=if(apps==null) emptyList() else (0 until apps.length()).mapNotNull { index ->
            apps.optJSONObject(index)?.let { app -> App(app.words("package"),app.words("name")) }
        }
        val progress=payload.lines("history")+listOf(payload.words("checkpoint"))+adjustment+
            payload.lines("confirmed_fields").map { "Marked as done — $it" }
        val scroll=if(payload.has("can_scroll_forward")) listOf(
            if(payload.optBoolean("can_scroll_forward")) "More items are below this screen." else "No further downward scrolling was detected."
        ) else emptyList()
        return listOf(
            Section("💬","Your request",input.filter(String::isNotBlank).distinct()),
            Section("🗨","Our recent conversation",(payload.lines("conversation")+event.lines("conversation")+payload.lines("user_requests")).distinct(),
                "Recent messages that help remember your goal."),
            Section("👁","Words on your screen",payload.lines("labels")),
            Section("📱","App",emptyList(),if(appNames.isEmpty()) "The app this page belongs to." else "Apps included to help choose where to start.",
                (listOf(payload.words("package")).filter(String::isNotBlank).map { App(it) }+appNames).distinctBy { it.packageName }),
            Section("🔘","Buttons and settings",(payload.lines("controls")+payload.lines("fields")+payload.lines("sliders")+settings+directions).distinct(),
                "Percentages show a slider’s position."),
            Section("🧭","Your steps and changes",progress.filter(String::isNotBlank),
                "Earlier steps and observed changes included to check progress."),
            Section("↕️","Can the page scroll?",scroll,"This helps decide whether to look further down the page."),
            Section("📅","Date and time zone",listOf(payload.words("local_date"),payload.words("timezone").replace('_',' ')).filter(String::isNotBlank),
                "Included to understand dates and times.")
        ).filter { it.lines.isNotEmpty() || it.apps.isNotEmpty() }
    }
}
