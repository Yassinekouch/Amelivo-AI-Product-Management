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
        addView(Ui.text(context,appName(context,app),21f,true),LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun heading(context:Context,label:String):View=Ui.mutedText(context,label,17f).apply {
        typeface=Ui.heavy; setPadding(0,Ui.dp(context,18),0,Ui.dp(context,5))
    }
    private fun screenItem(context:Context,value:String):View=Ui.text(context,value,19f).apply { setPadding(0,Ui.dp(context,7),0,Ui.dp(context,7)) }
    private fun inset(context:Context)=column(context)
    /** Small disclosure, with a stable label and an announced state. */
    private fun disclosure(context:Context,label:String,content:View,initiallyOpen:Boolean=false,resource:Int?=null,soft:Boolean=false,onToggle:()->Unit={}):View = column(context).apply {
        content.visibility=if(initiallyOpen) View.VISIBLE else View.GONE
        val row=LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,56)
            background=if(resource!=null && !soft) Ui.pressable(context,android.graphics.Color.WHITE,14,stroke=Ui.border)
                else Ui.pressable(context,Ui.pale,16)
            setPadding(Ui.dp(context,14),Ui.dp(context,10),Ui.dp(context,14),Ui.dp(context,10))
            isClickable=true; isFocusable=true
            if(resource!=null) addView(Ui.artwork(context,resource,28),
                LinearLayout.LayoutParams(Ui.dp(context,28),Ui.dp(context,28)).apply { marginEnd=Ui.dp(context,10) })
            addView(Ui.text(context,label,18f,true).apply { setTextColor(Ui.green); setPadding(0,0,0,0) },LinearLayout.LayoutParams(0,-2,1f))
            val arrow=Ui.artwork(context,R.drawable.figma_7868f,21).apply { rotation=if(initiallyOpen) 90f else 0f }
            addView(arrow,LinearLayout.LayoutParams(Ui.dp(context,21),Ui.dp(context,21)).apply { marginStart=Ui.dp(context,10) })
            layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,12); bottomMargin=Ui.dp(context,8) }
            fun describe(open:Boolean) {
                contentDescription=label+if(open) ", hide details" else ", show details"
                if(Build.VERSION.SDK_INT>=30) stateDescription=if(open) "Expanded" else "Collapsed"
            }
            describe(initiallyOpen)
            setOnClickListener {
                onToggle()
                val open=content.visibility!=View.VISIBLE
                content.visibility=if(open) View.VISIBLE else View.GONE
                arrow.rotation=if(open) 90f else 0f
                describe(open)
            }
        }
        addView(row)
        addView(content)
    }
    private fun retention(context:Context)=when {
        AiConfig.direct(context) && !AiConfig.zeroRetention(context) -> "Sent to your chosen AI service"
        BuildConfig.DEBUG || AiConfig.zeroRetention(context) -> "Discarded after the reply"
        AiConfig.provider(context)=="ollama" -> "Handled by your local AI service"
        else -> "Sent to AI help · The service may keep it"
    }
    private fun privacyLine(context:Context):View=Ui.mutedText(context,retention(context),17f).apply {
        setPadding(0,Ui.dp(context,10),0,Ui.dp(context,6))
    }
    private fun allApps(context:Context,apps:List<App>) {
        Ui.flow(context,"All ${apps.size} apps","App list used to choose a start.",overlay=true,paper=true)
            .content(column(context).apply { apps.forEach { addView(appCard(context,it)) } })
            .action("Done",Ui.Style.PRIMARY).show()
    }
    private fun listLink(context:Context,label:String,action:()->Unit):View=LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,58)
        background=Ui.pressable(context,Ui.pale,12); setPadding(Ui.dp(context,15),Ui.dp(context,8),Ui.dp(context,15),Ui.dp(context,8))
        addView(Ui.text(context,label,19f,true).apply { setTextColor(Ui.green) },LinearLayout.LayoutParams(0,-2,1f))
        addView(Ui.artwork(context,R.drawable.figma_5f4b6,22))
        isClickable=true; isFocusable=true; setOnClickListener { action() }
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,14); bottomMargin=Ui.dp(context,12) }
    }
    private fun key(value:String)=value.replace(Regex("^(You|Amelivo):\\s*"),"").trim().lowercase()

    /** A presentation-only summary. The underlying request and full receipt stay intact. */
    private fun information(context:Context,sections:List<Section>,includeRequest:Boolean,compactApps:Boolean=false):View = column(context).apply {
        val request=sections.firstOrNull { it.title=="Your request" }?.lines.orEmpty()
        val apps=sections.flatMap { it.apps }.distinctBy { it.packageName }
        val screen=listOf("Buttons and settings","Words on your screen").flatMap { title -> sections.filter { it.title==title }.flatMap { it.lines } }
        val positions=screen.filter { Regex(".+:\\s*\\d+%$").matches(it) }
        val namesWithPosition=positions.map { key(it.substringBeforeLast(':')) }.toSet()
        val values=(positions+screen).filter { it.isNotBlank() && key(it) !in namesWithPosition }.distinctBy(::key)
        if(includeRequest && request.isNotEmpty()) {
            addView(Ui.note(context,column(context).apply {
                setPadding(Ui.dp(context,16),Ui.dp(context,10),Ui.dp(context,16),Ui.dp(context,16))
                addView(heading(context,"Your request"))
                addView(Ui.text(context,request.first(),24f,true))
            },outline=R.drawable.figma_dec12_receipt).apply {
                layoutParams=LinearLayout.LayoutParams(-1,-2).apply { marginStart=Ui.dp(context,12); marginEnd=Ui.dp(context,10); bottomMargin=Ui.dp(context,18) }
            })
        }
        addView(column(context).apply {
            background=Ui.bg(android.graphics.Color.rgb(242,246,247),Ui.dp(context,24).toFloat())
            setPadding(Ui.dp(context,12),Ui.dp(context,12),Ui.dp(context,12),Ui.dp(context,16))
        if(apps.isNotEmpty()) {
            if(compactApps) addView(listLink(context,"App list · ${apps.size} ${if(apps.size==1) "app" else "apps"}") { allApps(context,apps) })
            else {
                addView(heading(context,"App"))
                apps.take(3).forEach { addView(appCard(context,it)) }
                if(apps.size>3) addView(listLink(context,"See all ${apps.size} apps") { allApps(context,apps) })
                if(apps.size==1) addView(Ui.divider(context))
            }
        }
        if(values.isNotEmpty()) {
            addView(Ui.text(context,"From this screen",21f,true))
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
        })
    }
    fun consent(context:Context,overlay:Boolean=false,title:String="Share for help?"):Ui.Sheet = Ui.flow(context,title,null,overlay)
        .content(Ui.text(context,"📱  Your page   →   ☁️  AI help",20f,true))
        .content(Ui.text(context,"Your request, recent messages, phone model, Android version, system language, app details, screen text, button regions and setting changes. No screenshots. This phone remembers successful steps, setting changes, review reasons and completion counts. Only matching action hints, prior slider readings and counts are shared for guidance. Clear them in the guidance menu.",18f).apply { setPadding(0,Ui.dp(context,12),0,Ui.dp(context,12)) })
        .content(Ui.mutedText(context,"Passwords and typed text stay out. Stop ends sharing.",17f))
        .content(privacyLine(context))

    private fun summary(context:Context,heading:String,detail:String,open:()->Unit):View=LinearLayout(context).apply {
        orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL
        minimumHeight=Ui.dp(context,88)
        background=Ui.pressable(context,android.graphics.Color.rgb(250,246,235),15,stroke=android.graphics.Color.rgb(209,198,176))
        setPadding(Ui.dp(context,12),Ui.dp(context,14),Ui.dp(context,12),Ui.dp(context,14))
        addView(android.widget.FrameLayout(context).apply {
            addView(Ui.artwork(context,R.drawable.figma_ff166,42),android.widget.FrameLayout.LayoutParams(Ui.dp(context,42),Ui.dp(context,42),Gravity.CENTER))
            addView(Ui.artwork(context,R.drawable.figma_28544,22),android.widget.FrameLayout.LayoutParams(Ui.dp(context,22),Ui.dp(context,22),Gravity.CENTER))
        },LinearLayout.LayoutParams(Ui.dp(context,42),Ui.dp(context,42)).apply { marginEnd=Ui.dp(context,12) })
        addView(column(context).apply {
            addView(Ui.text(context,heading,18f,true).apply { setPadding(0,0,0,0) })
            if(detail.isNotBlank()) addView(Ui.text(context,detail,17f).apply { setTextColor(android.graphics.Color.rgb(64,79,89)); setPadding(0,Ui.dp(context,6),0,0); maxLines=2; ellipsize=android.text.TextUtils.TruncateAt.END })
        },LinearLayout.LayoutParams(0,-2,1f))
        addView(Ui.artwork(context,R.drawable.figma_28429,23),LinearLayout.LayoutParams(Ui.dp(context,23),Ui.dp(context,23)).apply { marginStart=Ui.dp(context,8) })
        isClickable=true; isFocusable=true; contentDescription="$heading, $detail, show details"
        setOnClickListener { open() }
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,18); bottomMargin=Ui.dp(context,8) }
    }
    private fun detailPage(context:Context,title:String,sections:List<Section>,plan:String="",parent:Ui.Sheet?=null) {
        val details=Ui.flow(context,title,overlay=true,paper=true)
        if(plan.isNotBlank()) {
            val planText=Ui.text(context,plan,23f,true).apply { maxLines=3; ellipsize=android.text.TextUtils.TruncateAt.END }
            val expand=Ui.textButton(context,"Read full plan") {}.apply { visibility=View.GONE }
            expand.setOnClickListener {
                val open=planText.maxLines==3
                planText.maxLines=if(open) Int.MAX_VALUE else 3
                expand.text=if(open) "Show less" else "Read full plan"
            }
            planText.post { val layout=planText.layout; expand.visibility=if(layout!=null && layout.lineCount>0 && layout.getEllipsisCount(layout.lineCount-1)>0) View.VISIBLE else View.GONE }
            details.content(heading(context,"The plan")).content(planText).content(expand).content(Ui.divider(context))
                .content(Ui.text(context,"Shared for this step",23f,true))
        }
        details.content(information(context,sections,true,compactApps=plan.isNotBlank()))
        if(title=="What you share") details.content(privacyLine(context))
        details.action(parent?.primaryLabel ?: "Done",Ui.Style.PRIMARY) { parent?.performPrimary() }
        if(parent!=null) details.footer("Back" to {},"Cancel" to { parent.cancel() })
        details.show()
    }
    fun review(context:Context,question:String,sections:List<Section>):Ui.Sheet {
        val apps=sections.flatMap { it.apps }.distinctBy { it.packageName }
        val detail=if(apps.size>1) "Your request · ${apps.size} apps" else "Your request · this screen"
        val sheet=Ui.flow(context,null,overlay=true,showMascot=false)
        sheet.content(LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(Ui.text(context,"Ready when\nyou are.",30f,true),LinearLayout.LayoutParams(0,-2,1f))
            addView(Ui.companionScene(context,R.drawable.figma_fbec1,120,113,89,98,5f),LinearLayout.LayoutParams(Ui.dp(context,120),Ui.dp(context,123)))
        })
        sheet.content(Ui.note(context,column(context).apply {
            setPadding(Ui.dp(context,18),Ui.dp(context,10),Ui.dp(context,18),Ui.dp(context,14))
            minimumHeight=Ui.dp(context,105)
            addView(Ui.mutedText(context,"Your request",18f).apply { setPadding(0,Ui.dp(context,16),0,0) })
            addView(Ui.text(context,question,24f,true))
        }).apply { layoutParams=LinearLayout.LayoutParams(-1,-2).apply { marginStart=Ui.dp(context,10); marginEnd=Ui.dp(context,4); topMargin=Ui.dp(context,4); bottomMargin=Ui.dp(context,12) } })
        sheet.content(column(context).apply {
            background=Ui.bg(android.graphics.Color.rgb(242,246,247),Ui.dp(context,24).toFloat())
            setPadding(Ui.dp(context,10),Ui.dp(context,12),Ui.dp(context,10),Ui.dp(context,10))
            addView(Ui.text(context,"I’ll share these details with AI to find where to begin.",19f).apply { setPadding(Ui.dp(context,6),0,Ui.dp(context,6),0) })
            addView(summary(context,"Your privacy",detail) { detailPage(context,"What you share",sections,parent=sheet) },
                LinearLayout.LayoutParams(-1,-2).apply { topMargin=Ui.dp(context,12) })
            addView(privacyLine(context).apply { setPadding(0,Ui.dp(context,10),0,0) })
        })
        return sheet
    }
    fun launch(context:Context,goal:String,app:App?,website:String?,summary:String,sections:List<Section>?):Ui.Sheet {
        val destination=LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,104)
            setPadding(Ui.dp(context,16),Ui.dp(context,14),Ui.dp(context,16),Ui.dp(context,10))
            if(app!=null && website==null) {
                addView(android.widget.FrameLayout(context).apply {
                    background=Ui.bg(android.graphics.Color.rgb(229,237,246),Ui.dp(context,24).toFloat())
                    addView(ImageView(context).apply {
                        setImageDrawable(runCatching { context.packageManager.getApplicationIcon(app.packageName) }.getOrDefault(context.packageManager.defaultActivityIcon))
                        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },android.widget.FrameLayout.LayoutParams(Ui.dp(context,48),Ui.dp(context,48),Gravity.CENTER))
                },LinearLayout.LayoutParams(Ui.dp(context,68),Ui.dp(context,68)).apply { marginEnd=Ui.dp(context,16) })
            } else addView(Ui.icon(context,R.drawable.ic_screen,48),LinearLayout.LayoutParams(Ui.dp(context,48),Ui.dp(context,48)).apply { marginEnd=Ui.dp(context,16) })
            addView(Ui.text(context,website ?: app?.let { appName(context,it) } ?: "Your app",30f,true),LinearLayout.LayoutParams(0,-2,1f))
        }
        val sheet=Ui.flow(context,null,overlay=true,showMascot=false)
        sheet.content(LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(Ui.text(context,"First, we’ll\nopen…",29f,true),LinearLayout.LayoutParams(0,-2,1f))
            addView(Ui.companionScene(context,R.drawable.figma_ef7e6,96,90,72,80,4f),LinearLayout.LayoutParams(Ui.dp(context,96),Ui.dp(context,96)))
        })
        sheet.content(Ui.note(context,destination,outline=R.drawable.figma_dec12_destination).apply { layoutParams=LinearLayout.LayoutParams(-1,-2).apply { marginStart=Ui.dp(context,6); marginEnd=Ui.dp(context,4); topMargin=Ui.dp(context,6); bottomMargin=Ui.dp(context,8) } })
            .content(heading(context,"Your goal"))
            .content(Ui.text(context,goal,23f,true))
            .content(Ui.text(context,"You tap. I guide you.",19f))
            .content(summary(context,"Your privacy","Request · app list") { detailPage(context,"Plan & sharing",sections.orEmpty(),summary,sheet) })
        return sheet
    }

    fun receipt(context:Context,sections:List<Section>?,checking:Boolean=false):Ui.Sheet {
        val sheet=Ui.flow(context,"Your privacy",null,true,paper=true).content(Ui.mutedText(context,"Shared for this step",18f).apply { typeface=Ui.heavy })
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
        val title="Your privacy"
        return summary(context,title,summary,open)
    }

    /** Figma's single-line disclosure. The same full receipt opens on tap. */
    fun compactStep(context:Context,sections:List<Section>?,checking:Boolean,open:()->Unit):View=LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,48)
        background=Ui.pressable(context,android.graphics.Color.TRANSPARENT,15)
        addView(android.widget.FrameLayout(context).apply {
            addView(Ui.artwork(context,R.drawable.figma_compact_seal,32),android.widget.FrameLayout.LayoutParams(Ui.dp(context,32),Ui.dp(context,32),Gravity.CENTER))
            addView(Ui.artwork(context,R.drawable.figma_28544,22),android.widget.FrameLayout.LayoutParams(Ui.dp(context,22),Ui.dp(context,22),Gravity.CENTER))
        },LinearLayout.LayoutParams(Ui.dp(context,32),Ui.dp(context,32)).apply { marginEnd=Ui.dp(context,5) })
        val title="Your privacy"
        addView(Ui.text(context,title,15f,true).apply { setPadding(0,Ui.dp(context,4),0,Ui.dp(context,4)); setLineSpacing(0f,1f) },LinearLayout.LayoutParams(0,-2,1f))
        addView(Ui.artwork(context,R.drawable.figma_28429,23),LinearLayout.LayoutParams(Ui.dp(context,23),Ui.dp(context,23)))
        contentDescription="$title. Show details."
        isClickable=true; isFocusable=true; setOnClickListener { open() }
    }

    fun minimized(context:Context,sections:List<Section>,open:()->Unit,stop:()->Unit):View=LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL; minimumHeight=Ui.dp(context,66)
        background=Ui.bg(Ui.surface,Ui.dp(context,14).toFloat())
        setPadding(Ui.dp(context,12),Ui.dp(context,8),Ui.dp(context,8),Ui.dp(context,8))
        val detail=sections.firstOrNull { it.title=="Buttons and settings" }?.lines?.firstOrNull { it.endsWith("%") }
            ?: sections.flatMap { it.apps }.firstOrNull()?.let { appName(context,it) }.orEmpty()
        addView(Ui.artwork(context,R.drawable.figma_e3d6c,18),LinearLayout.LayoutParams(Ui.dp(context,18),Ui.dp(context,18)).apply { marginEnd=Ui.dp(context,8) })
        addView(column(context).apply {
            addView(Ui.text(context,"Shared this step",16f,true).apply { setTextColor(Ui.green); setPadding(0,0,0,Ui.dp(context,4)); maxLines=1; ellipsize=android.text.TextUtils.TruncateAt.END })
            addView(Ui.text(context,detail,15f).apply { setPadding(0,0,0,0); maxLines=2; ellipsize=android.text.TextUtils.TruncateAt.END })
            isClickable=true; isFocusable=true; setOnClickListener { open() }
        },LinearLayout.LayoutParams(0,-2,1f))
        addView(Ui.textButton(context,"Stop",stop).apply { textSize=16f*Ui.scale(context); setTextColor(Ui.stopInk); setPadding(Ui.dp(context,8),0,Ui.dp(context,8),0) },LinearLayout.LayoutParams(-2,-2))
    }

    /** Receipt of the actual model context, including retained observations sent again. */
    fun preview(context:Context,sections:List<Section>,raw:String,onOpen:()->Unit):View {
        val details=column(context)
        val groups=sections.groupBy { section ->
            when(section.title.removePrefix("Earlier: ")) {
                "Your request","Our recent conversation","Suggested guidance" -> "Your messages" to R.drawable.figma_dec12_keyboard
                "App","App and screen details","Words on your screen","Buttons and settings",
                "Button locations","Switches and displayed values","Can the page scroll?" -> "Apps & screen" to R.drawable.ic_screen
                "Phone and Android","Date and time zone" -> "Your device" to R.drawable.ic_share
                else -> "Task history" to R.drawable.ic_task
            }
        }
        groups.forEach { (group,items) ->
            val body=column(context)
            items.groupBy { it.title }.forEach { (title,entries) ->
                body.addView(heading(context,title))
                val lines=entries.flatMap { it.lines+it.apps.map { app -> appName(context,app) } }.distinct()
                body.addView(Ui.text(context,lines.joinToString("\n"),17f))
            }
            details.addView(disclosure(context,group.first,body,resource=group.second))
        }
        details.addView(disclosure(context,"All details",Ui.text(context,raw,16f),resource=R.drawable.ic_privacy))
        return disclosure(context,"Your privacy",details,resource=R.drawable.ic_privacy,soft=true,onToggle=onOpen)
    }

    fun modelSections(data:JSONObject):List<Section> {
        val result=mutableListOf<Section>()
        fun collect(value:JSONObject,earlier:Boolean=false) {
            val normalized=JSONObject(value.toString())
            if(value.has("visible_labels")) normalized.put("labels",value.get("visible_labels"))
            if(value.has("original_goal")) normalized.put("goal",value.get("original_goal"))
            if(value.has("human_requests")) normalized.put("user_requests",value.get("human_requests"))
            result.addAll(sections(normalized).map { if(earlier) it.copy(title="Earlier: "+it.title) else it })
        }
        collect(data)
        data.optJSONObject("observation")?.let { collect(it) }
        data.optJSONObject("current_observation")?.let { collect(it) }
        data.optJSONObject("previous_observation")?.let { collect(it,true) }
        val remembered=mutableListOf<String>()
        data.optJSONObject("contract")?.let { contract ->
            remembered.add(contract.optString("goal"))
            contract.optJSONArray("criteria")?.let { rows -> for(i in 0 until rows.length()) remembered.add(rows.optJSONObject(i)?.optString("description").orEmpty()) }
        }
        data.optJSONArray("initial_measurements")?.let { rows -> for(i in 0 until rows.length()) rows.optJSONObject(i)?.let { remembered.add(it.optString("control")+": "+it.optInt("value")+"% (starting position)") } }
        data.optJSONArray("initial_selections")?.let { rows -> for(i in 0 until rows.length()) rows.optJSONObject(i)?.optJSONArray("evidence")?.let { choices ->
            for(j in 0 until choices.length()) remembered.add("Starting choice: "+choices.optString(j).removePrefix("Selected: "))
        } }
        data.optJSONObject("agent_memory")?.let { memory ->
            listOf("milestones","notes").forEach { key -> memory.optJSONArray(key)?.let { rows -> for(i in 0 until rows.length()) remembered.add(rows.optString(i)) } }
            remembered.add(memory.optString("verified_progress")); remembered.add(memory.optString("last_step_observation")); remembered.add(memory.optString("planner_hint"))
        }
        data.optJSONArray("recent_steps")?.let { rows -> for(i in 0 until rows.length()) remembered.add(rows.optString(i)) }
        val history=remembered.filter(String::isNotBlank).distinct()
        if(history.isNotEmpty()) result.add(Section("","Remembered for this task",history,"Your goal, earlier steps and starting settings sent to help check this step."))
        data.optJSONObject("proposal")?.optString("answer")?.takeIf(String::isNotBlank)?.let { result.add(Section("","Suggested guidance",listOf(it),"Sent again to check the suggestion.")) }
        return result
    }

    fun sections(payload:JSONObject):List<Section> {
        fun JSONObject.words(key:String)=optString(key,"").takeIf { it.isNotBlank() }.orEmpty()
        fun JSONObject.lines(key:String):List<String> {
            val rows=optJSONArray(key) ?: return emptyList()
            return (0 until rows.length()).mapNotNull { (rows.opt(it) as? String)?.takeIf(String::isNotBlank) }
        }
        val event=payload.optJSONObject("event") ?: JSONObject()
        fun details(obj:JSONObject?):List<String> = obj?.keys()?.asSequence()?.map { key ->
            key.replace('_',' ')+": "+obj.optString(key)
        }?.toList().orEmpty()
        val device=details(payload.optJSONObject("device") ?: event.optJSONObject("device"))
        val rememberedApp=payload.words("successful_app").ifBlank { event.words("successful_app") }
        val matched=details(payload.optJSONObject("successful_step"))+listOf(rememberedApp).filter(String::isNotBlank)
        val page=details(payload.optJSONObject("page"))
        val regions=details(payload.optJSONObject("locations"))
        val controls=details(payload.optJSONObject("switches"))+details(payload.optJSONObject("slider_display"))
        val operation=details(payload.optJSONObject("operation"))
        val input=listOf(payload.words("question"),payload.words("goal"),payload.words("desired_result"),event.words("goal"),event.words("message"))
        val apps=event.optJSONArray("apps") ?: payload.optJSONArray("apps") ?: payload.optJSONArray("available_apps")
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
            Section("","From a successful task",matched,"A previous route is only a suggestion for this screen."),
            Section("","Phone and Android",device),
            Section("","App and screen details",page),
            Section("","Button locations",regions,"Only approximate areas are shared."),
            Section("","Switches and displayed values",controls),
            Section("","Last action",operation),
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
