package org.milo.prototype

import android.content.Context
import android.os.Build
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Match by local fingerprints. Never replay an old sentence or a completion decision. */
internal class SuccessfulRoutes(context:Context) {
    private val prefs=context.getSharedPreferences("successful_routes_v1",Context.MODE_PRIVATE)
    private val salt=prefs.getString("salt",null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString("salt",it).apply()
    }
    private fun hash(value:String):String = Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest((salt+value).toByteArray()),Base64.NO_WRAP)
    private fun goalKey(goal:String)=hash("goal:"+Build.VERSION.SDK_INT+":"+goal.trim().lowercase()
        .trimEnd('.','?','!').replace(Regex("\\s+")," "))
    private fun appKey(pkg:String)=hash("app:"+pkg)
    private fun pageKey(s:Guide.Screen)=hash(JSONArray(listOf(s.app,s.heading,s.pageType,
        s.controls.sorted(),s.sliders.sorted(),s.fields.sorted(),s.dialogHint)).toString())
    private fun routes():List<JSONObject> {
        val saved=runCatching { JSONArray(prefs.getString("routes","[]")) }.getOrElse { JSONArray() }
        return (0 until saved.length()).mapNotNull { saved.optJSONObject(it) }
    }
    private fun find(goal:String):JSONObject? {
        val key=goalKey(goal)
        return routes().firstOrNull { it.optString("goal")==key }
    }
    fun preferredApp(goal:String,apps:Map<String,String>):String? {
        val app=find(goal)?.optString("app") ?: return null
        return apps.keys.take(60).firstOrNull { appKey(it)==app }
    }
    private fun hintFrom(steps:JSONArray,s:Guide.Screen,controls:List<String>,count:Int):JSONObject? {
        val page=pageKey(s)
        for(i in steps.length()-1 downTo 0) {
            val step=steps.optJSONObject(i) ?: continue
            if(step.optString("page")!=page || step.optBoolean("inferred") || step.optBoolean("detour")) continue
            val action=step.optString("action")
            if(action !in setOf("tap","scroll","adjust")) continue
            val target=if(action=="scroll" && s.canScrollForward && step.optString("direction","down")=="down") "" else
                controls.singleOrNull { hash("target:"+it)==step.optString("target") } ?: continue
            if((action=="adjust")!=(target in s.sliders) || target in s.fields) continue
            val hint=JSONObject().put("action",action).put("target",target).put("success_count",count)
            if(step.has("direction")) hint.put("direction",step.getString("direction"))
            if(action=="adjust") for(k in listOf("start_position","end_position","start_display","end_display")) {
                if(step.has(k)) hint.put("previous_"+k,step.get(k))
            }
            return hint
        }
        return null
    }
    fun hint(goal:String,s:Guide.Screen,controls:List<String>):JSONObject? {
        if(!s.safe || s.isBookingDemo) return null
        val saved=find(goal) ?: return null
        val count=saved.optInt("success_count",1)
        for(key in listOf("steps","earlier_steps")) {
            saved.optJSONArray(key)?.let { steps -> hintFrom(steps,s,controls,count)?.let { return it } }
        }
        return null
    }

    // The index holds fingerprints and bounded readings. Keep free-form descriptions
    // and review reasons inside a separate authenticated envelope on this phone.
    private val detailKey by lazy {
        val alias="amelivo-route-details"
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey) ?: KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun seal(key:String,details:JSONObject):String {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,detailKey)
        cipher.updateAAD(key.toByteArray())
        return Base64.encodeToString(cipher.iv+cipher.doFinal(details.toString().toByteArray()),Base64.NO_WRAP)
    }
    private fun readDetails(row:JSONObject):JSONObject? = runCatching {
        val bytes=Base64.decode(row.getString("details"),Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,detailKey,GCMParameterSpec(128,bytes,0,12))
        cipher.updateAAD(row.getString("goal").toByteArray())
        JSONObject(String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))
    }.getOrNull()
    private fun publicText(value:String):String {
        if(ScreenPolicy.sensitive(listOf(value))) return ""
        return ScreenPolicy.clean(value.take(150)) + if(value.length>150) ScreenPolicy.clean(value.drop(150).take(90)) else ""
    }
    private data class Pending(val page:String,val app:String,val action:String,val target:String,
        val position:Int?,val display:String?,val checked:Boolean?,val selected:Boolean,
        val direction:String?,val description:JSONObject)
    private var pending:Pending?=null
    private var launch:String?=null
    private val path=mutableListOf<JSONObject>()
    private val details=mutableListOf<JSONObject>()
    private var enabled=false
    private var scrollDirection:String?=null
    private var includesWriting=false
    fun reset(start:Boolean=false) {
        pending=null; launch=null; path.clear(); details.clear()
        enabled=start; scrollDirection=null; includesWriting=false
    }
    fun clear() { reset(); prefs.edit().remove("routes").apply() }
    fun hasRoutes()=prefs.contains("routes")
    fun launched(pkg:String?) {
        if(enabled) { launch=pkg ?: ""; pending=null }
    }
    fun scrolled(dx:Int,dy:Int) {
        if(pending?.action!="scroll" || (dx==0 && dy==0)) return
        scrollDirection=if(kotlin.math.abs(dx)>kotlin.math.abs(dy)) {
            if(dx>0) "right" else "left"
        } else if(dy>0) "down" else "up"
    }
    private fun append(step:JSONObject,detail:JSONObject) {
        path.add(step)
        details.add(detail)
    }
    fun presented(s:Guide.Screen,reply:AiClient.Reply) {
        pending=null
        scrollDirection=null
        if(!enabled || !s.safe || s.isBookingDemo) return
        val action=reply.action
        val target=reply.target
        if(action !in setOf("tap","adjust","scroll","gesture","write")) return
        if(action in setOf("tap","adjust","write") && target !in s.controls) return
        val writing=action=="write" || target in s.fields
        if(writing) includesWriting=true
        val direction=when(action) {
            "tap" -> if(target.equals("Navigate up",true) || target.equals("Back",true)) "back" else null
            "scroll","gesture","adjust" -> Regex("""(?i)\b(left|right|up|down|back)\b""")
                .findAll(reply.text.replace(target.ifEmpty { "\u0000" },"",true)).map { it.value.lowercase() }.distinct().singleOrNull()
            else -> null
        }
        val info=JSONObject().put("app",s.app).put("heading",publicText(s.heading))
            .put("target",if(writing) "Text field" else publicText(target))
            .put("reason",if(writing) "" else publicText(reply.approvalReason))
        pending=Pending(pageKey(s),appKey(s.app),action,hash("target:"+target),
            s.sliderPositions[target],s.sliderDisplay[target],s.switches[target],"Selected: $target" in s.labels,direction,info)
    }
    fun observed(s:Guide.Screen,signal:String) {
        if(!enabled || !s.safe || s.isBookingDemo) return
        val page=pageKey(s)
        val app=appKey(s.app)
        launch?.let { expected ->
            if(expected.isEmpty() || expected==s.app) {
                append(JSONObject().put("action","open_app").put("app",app).put("destination",page),
                    JSONObject().put("app",s.app).put("heading",publicText(s.heading)))
                launch=null
            }
        }
        val p=pending ?: return
        val same=p.app==app
        val target=if(same) s.controls.firstOrNull { hash("target:"+it)==p.target } else null
        val changed=page!=p.page
        val checked=target?.let { s.switches[it] }
        val selected=target?.let { "Selected: $it" in s.labels }
        val after=target?.let { s.sliderPositions[it] }
        val moved=p.position!=null && after!=null && p.position!=after
        val toggled=p.checked!=null && checked!=null && p.checked!=checked
        val choice=selected!=null && selected!=p.selected
        val filled=target!=null && ("Filled field: $target" in s.labels || target in s.confirmedFields)
        val verified=when(p.action) {
            "tap" -> toggled || choice || (signal=="tap" && changed)
            "scroll" -> signal=="scroll" && changed
            "adjust" -> moved
            "write" -> filled || (signal=="write" && changed)
            else -> false
        }
        if(!verified && !changed) return
        pending=null
        val step=JSONObject().put("page",p.page).put("app",p.app).put("action",p.action)
            .put("target",p.target).put("destination",page).put("destination_app",app)
            .put("inferred",!verified).put("suggested_direction",p.direction)
        if(moved) {
            step.put("start_position",p.position).put("end_position",after)
                .put("start_display",p.display).put("end_display",s.sliderDisplay[target])
                .put("direction",if(after!!>p.position!!) "increase" else "decrease")
        } else if(toggled) {
            step.put("start_checked",p.checked).put("end_checked",checked).put("direction",if(checked==true) "on" else "off")
        } else if(choice) {
            step.put("start_selected",p.selected).put("end_selected",selected)
        } else if(p.action=="scroll") step.put("direction",scrollDirection)
        else if(p.direction=="back") step.put("direction","back")
        // Preserve the actual sequence. Earlier attempts on a revisited page
        // are useful for diagnosis, but must not be proposed as shortcuts.
        val prior=path.indexOfLast { it.optString("page")==p.page }
        if(prior>=0) for(i in prior until path.size) path[i].put("detour",true)
        append(step,p.description.put("destination_heading",publicText(s.heading)))
    }
    data class Saved(val steps:Int,val successes:Int)
    fun finish(goal:String,screen:Guide.Screen,reason:String):Saved? {
        if(!enabled || goal.isBlank() || !screen.safe || screen.isBookingDemo) { reset(); return null }
        val key=goalKey(goal)
        val old=find(goal)
        val successes=(old?.optInt("success_count",1) ?: 0)+1
        val current=JSONArray(path)
        val earlier=listOfNotNull(old?.optJSONArray("steps"),old?.optJSONArray("earlier_steps")).maxByOrNull { it.length() }
        val app=path.firstOrNull()?.getString("app") ?: old?.optString("app") ?: appKey(screen.app)
        val result=JSONObject().put("goal",key).put("app",app).put("steps",current)
            .put("success_count",successes).put("saved_at",System.currentTimeMillis())
            .put("final_page",pageKey(screen)).put("schema",2)
        if(earlier!=null && earlier.length()>0) result.put("earlier_steps",earlier)
        val privateRecord=JSONObject().put("steps",JSONArray(details))
            .put("completion_reason",if(includesWriting) "" else publicText(reason))
            .put("final_app",screen.app)
        runCatching { seal(key,privateRecord) }
            .onSuccess { result.put("details",it) }
            .onFailure { android.util.Log.w("AmelivoLoop","event=route_details_unavailable") }
        val entries=listOf(result)+routes().filterNot { it.optString("goal")==key }.take(19)
        prefs.edit().putString("routes",JSONArray(entries).toString()).apply()
        reset()
        return Saved(current.length(),successes)
    }

    /** Local-only view. Reviewer text is never sent back as model input. */
    fun summaries():List<String> = routes().map { row ->
        val info=readDetails(row)
        val steps=row.optJSONArray("steps") ?: JSONArray()
        buildString {
            val count=row.optInt("success_count",1)
            appendLine(if(count==1) "Completed once" else "Completed $count times")
            if(row.has("saved_at")) appendLine(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.getLong("saved_at"))))
            if(!row.has("schema")) appendLine("Earlier record. Only action types are available here.")
            if(steps.length()==0) appendLine("No new actions recorded.")
            for(i in 0 until steps.length()) {
                val step=steps.getJSONObject(i)
                val detail=info?.optJSONArray("steps")?.optJSONObject(i)
                val label=detail?.optString("target").orEmpty().ifBlank { detail?.optString("app").orEmpty() }
                appendLine()
                appendLine("${i+1}. ${step.optString("action").replace('_',' ')} $label")
                if(step.optBoolean("inferred")) appendLine("Page changed. Action unconfirmed.")
                if(step.has("suggested_direction")) appendLine("Suggested: ${step.getString("suggested_direction")}")
                if(step.has("direction")) appendLine("Observed: ${step.getString("direction")}")
                if(step.has("start_position")) appendLine("Position: ${step.getInt("start_position")}% to ${step.getInt("end_position")}%")
                if(step.has("start_display") || step.has("end_display")) appendLine("Displayed: ${step.optString("start_display","?")} to ${step.optString("end_display","?")}")
                for(k in listOf("checked","selected")) if(step.has("start_"+k)) appendLine("$k: ${step.get("start_"+k)} to ${step.get("end_"+k)}")
                detail?.optString("reason")?.takeIf { it.isNotBlank() }?.let { appendLine("Review: $it") }
            }
            info?.optString("completion_reason")?.takeIf { it.isNotBlank() }?.let { appendLine("\nResult: $it") }
        }
    }
}
