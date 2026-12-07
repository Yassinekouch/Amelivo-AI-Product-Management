package org.milo.prototype

import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import org.json.JSONObject

internal object SharingUi {
    data class Section(val icon:String,val title:String,val lines:List<String>)

    private fun note(context:Context,icon:String,title:String,summary:String?=null) = LinearLayout(context).apply {
        orientation=LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        background=Ui.bg(Ui.pale,Ui.dp(context,18).toFloat())
        setPadding(Ui.dp(context,12),Ui.dp(context,10),Ui.dp(context,12),Ui.dp(context,10))
        addView(Ui.badge(context,icon,Ui.sunSoft,38),LinearLayout.LayoutParams(Ui.dp(context,38),Ui.dp(context,38)).apply {
            marginEnd=Ui.dp(context,10)
        })
        val words=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        words.addView(Ui.text(context,title,17f,true))
        if(summary!=null) words.addView(Ui.mutedText(context,summary,16f))
        addView(words,LinearLayout.LayoutParams(0,-2,1f))
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,8) }
    }

    private fun usesOnlineAi(context:Context)=AiConfig.provider(context)!="ollama"
    private fun showsZeroRetention(context:Context)=BuildConfig.DEBUG || AiConfig.zeroRetention(context)

    private fun recipient(context:Context)=if(showsZeroRetention(context))
        note(context,"☁️","AI help","Used to help you. Discarded after the reply.")
    else if(usesOnlineAi(context))
        note(context,"☁️","AI help","What you share may go to an online AI service.")
    else note(context,"✨","AI help","Your request is handled by your local AI service.")

    fun consent(context:Context,overlay:Boolean=false,title:String="Share for help?"):Ui.Sheet {
        val retention=if(showsZeroRetention(context)) "The AI service does not save your questions or answers."
            else if(usesOnlineAi(context)) "The AI service may keep what it receives."
            else "Amelivo clears your sharing history when you stop."
        return Ui.sheet(context,title,null,overlay)
            .content(recipient(context))
            .content(note(context,"👁","Reading starts when you agree","Amelivo can read words and buttons as you move between apps."))
            .content(note(context,"💬","What you may share","Your question, recent messages and what’s on screen."))
            .content(note(context,"🕒","What stays",retention))
            .content(note(context,"✋","Stop anytime","Passwords and text in typing fields are left out."))
    }

    fun review(context:Context,question:String,sections:List<Section>):Ui.Sheet =
        Ui.sheet(context,"Ready to send?",null,true)
            .content(note(context,"💬","Your question",question))
            .content(recipient(context))
            .content(note(context,"👁","New screens can be shared","Tap Stop to end sharing."))
            .content(details(context,"See what may be shared",sections))

    fun receipt(context:Context,sections:List<Section>?):Ui.Sheet {
        val sheet=Ui.sheet(context,"What was sent",null,true)
        if(sections==null) return sheet.content(note(context,"✉️","Nothing confirmed yet","Your last share will appear here."))
        sheet.content(note(context,"✉️","Last share received","Amelivo clears this list when you stop."))
        sheet.content(details(context,"See last share",sections))
        return sheet
    }

    private fun details(context:Context,label:String,sections:List<Section>):View = LinearLayout(context).apply {
        orientation=LinearLayout.VERTICAL
        val content=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            visibility=View.GONE
            var expanded:DetailSection?=null
            sections.forEach { section ->
                val values=Ui.text(context,section.lines.joinToString("\n"),17f).apply {
                    visibility=View.GONE
                    background=Ui.bg(Ui.pale,Ui.dp(context,16).toFloat())
                    setPadding(Ui.dp(context,14),Ui.dp(context,12),Ui.dp(context,14),Ui.dp(context,12))
                }
                val row=Ui.row(context,section.title,glyph=section.icon) {}
                val entry=DetailSection(row,values)
                entry.setExpanded(false)
                row.setOnClickListener {
                    val opening=expanded!==entry
                    expanded?.setExpanded(false)
                    expanded=entry.takeIf { opening }
                    entry.setExpanded(opening)
                }
                addView(row)
                addView(values)
            }
        }
        val toggle=Ui.textButton(context,label) {}.apply {
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
            setOnClickListener {
                val open=content.visibility!=View.VISIBLE
                content.visibility=if(open) View.VISIBLE else View.GONE
                text=if(open) "Hide details" else label
            }
        }
        addView(toggle)
        addView(content)
    }

    private class DetailSection(private val heading:View,private val values:View) {
        fun setExpanded(expanded:Boolean) {
            values.visibility=if(expanded) View.VISIBLE else View.GONE
            if(Build.VERSION.SDK_INT>=30) heading.stateDescription=if(expanded) "Expanded" else "Collapsed"
        }
    }

    fun preview(screen:Guide.Screen?,apps:Collection<String>?,conversation:List<String>):List<Section> = buildList {
        if(apps!=null) add(Section("📱","Apps that may help",apps.toList()))
        if(screen?.safe==true) {
            add(Section("👁","This screen",screen.labels.take(100).map { it.take(160) }))
            add(Section("🔘","Buttons and settings",screen.controls.take(80).map { it.take(160) }))
        }
        if(conversation.isNotEmpty()) add(Section("💬","Recent messages",conversation))
        add(Section("🧭","As you go",listOf("Amelivo may share which step you’re on, what changed and the date and time zone.")))
    }.filter { it.lines.isNotEmpty() }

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
        val adjustment=payload.optJSONObject("slider_check")?.let {
            listOf("${it.getString("target")}: ${it.getInt("before")}% → ${it.getInt("after")}%")
        }.orEmpty()
        return listOf(
            Section("💬","Your request",input.filter(String::isNotBlank).distinct()),
            Section("🗨","Recent messages",(payload.lines("conversation")+event.lines("conversation")+payload.lines("user_requests")).distinct()),
            Section("👁","Screen words",payload.lines("labels")),
            Section("🔘","Buttons and settings",(payload.lines("controls")+payload.lines("fields")+payload.lines("sliders")+settings).distinct()),
            Section("📱","Apps that may help",if(apps==null) emptyList() else (0 until apps.length()).mapNotNull { apps.optJSONObject(it)?.words("name") }.filter(String::isNotBlank)),
            Section("🧭","Progress",(payload.lines("history")+payload.lines("confirmed_fields")+payload.words("checkpoint")+adjustment).filter(String::isNotBlank)),
            Section("📅","Date and time zone",listOf(payload.words("local_date"),payload.words("timezone").replace('_',' ')).filter(String::isNotBlank))
        ).filter { it.lines.isNotEmpty() }
    }
}
