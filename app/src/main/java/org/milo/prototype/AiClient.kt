package org.milo.prototype

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object AiConfig {
    val providers = mapOf("ollama" to "Local Ollama", "openai" to "OpenAI", "agnes" to "Agnes AI")
    private fun prefs(c:Context)=c.getSharedPreferences("ai_connection",0)
    fun direct(c:Context)=prefs(c).getString("mode",if(prefs(c).contains("endpoint")) "gateway" else "direct")=="direct"
    fun model(c:Context)=prefs(c).getString("model","")!!
    fun endpoint(c:Context)=prefs(c).getString("endpoint",if(direct(c)) "https://api.openai.com/v1" else "http://127.0.0.1:8765")!!
    fun provider(c:Context)=prefs(c).getString("provider",if(direct(c)) "openai" else "ollama")!!
    fun zeroRetention(c:Context)=BuildConfig.ZERO_RETENTION_ENDPOINT.isNotBlank() &&
        endpoint(c).trimEnd('/')==BuildConfig.ZERO_RETENTION_ENDPOINT.trimEnd('/')
    fun validEndpoint(raw:String):Boolean = try { val u=URI(raw); u.userInfo==null && u.query==null && u.fragment==null && (u.scheme=="https" && !u.host.isNullOrBlank() || u.scheme=="http" && u.host in listOf("127.0.0.1","localhost")) } catch(_:Exception) { false }
    fun validLaunchUrl(raw:String):Boolean = raw.isEmpty() || try {
        val address=URI(raw)
        raw.length<=2000 && raw.none { it.code<32 } && address.scheme=="https" &&
            address.host?.contains('.')==true && address.userInfo==null && address.port in listOf(-1,443)
    } catch(_:Exception) { false }
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey("milo-pairing",null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("milo-pairing",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(c:Context,endpoint:String,token:String,provider:String) {
        require(validEndpoint(endpoint) && token.length>=24 && provider in providers)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
        val encrypted=cipher.doFinal(token.toByteArray())
        val address=endpoint.trimEnd('/')
        if(provider!=this.provider(c) || address!=this.endpoint(c)) {
            AmelivoService.instance?.takeIf { it.active }?.stopSession()
            c.getSharedPreferences("preferences",0).edit().remove("sharing_explained").apply()
        }
        prefs(c).edit().putString("mode","gateway").putString("endpoint",address).putString("provider",provider).putString("token",Base64.encodeToString(cipher.iv+encrypted,Base64.NO_WRAP)).apply()
    }
    fun saveDirect(c:Context,endpoint:String,key:String,provider:String,model:String) {
        require(endpoint.startsWith("https://") && validEndpoint(endpoint) && provider in setOf("openai","agnes"))
        require(model.isNotBlank() && model.length<=150 && model.none { it.code<32 })
        AmelivoService.instance?.takeIf { it.active }?.stopSession()
        save(c,endpoint,key,provider)
        prefs(c).edit().putString("mode","direct").putString("model",model.trim()).apply()
        c.getSharedPreferences("preferences",0).edit().putBoolean("agent_mode",true).remove("sharing_explained").apply()
    }
    fun token(c:Context):String = try {
        val bytes=Base64.decode(prefs(c).getString("token","")!!,Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12))) }
        String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)))
    } catch(_:Exception) { "" }
}

class AiClient(private val context:Context) {
    @Volatile internal var lastShared:List<SharingUi.Section>?=null
        private set
    internal fun clearShared() { lastShared=null }

    private fun send(conn:HttpURLConnection,payload:JSONObject,record:Boolean=true):Int {
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val status=conn.responseCode
        if(record && status==200) {
            // A step may make more than one request (planning or session recovery).
            lastShared=(lastShared.orEmpty()+SharingUi.sections(payload)).groupBy { it.title }.values.map { group ->
                group.first().copy(lines=group.flatMap { it.lines }.distinct(),apps=group.flatMap { it.apps }.distinctBy { it.packageName })
            }
        }
        return status
    }

    data class LaunchPlan(val app:String="",val url:String="",val result:String="",val clarification:String="",val summary:String="")
    internal fun planPayload(goal:String,apps:Map<String,String>,dialogue:List<String>)=JSONObject()
        .put("provider",AiConfig.provider(context)).put("goal",goal.take(500))
        .put("apps",JSONArray(apps.entries.take(60).map { JSONObject().put("package",it.key).put("name",it.value.take(80)) }))
        .put("conversation",JSONArray(dialogue.takeLast(12)))

    fun plan(goal:String,apps:Map<String,String>,dialogue:List<String>):LaunchPlan {
        val token=AiConfig.token(context)
        require(token.isNotEmpty() && AiConfig.validEndpoint(AiConfig.endpoint(context)))
        val payload=planPayload(goal,apps,dialogue)
        if(AiConfig.direct(context)) {
            val (code,result)=directRequest("/plan",payload)
            require(code==200 && result!=null)
            val app=result.optString("app_package"); val url=result.optString("url")
            require((app.isEmpty() || app in apps) && AiConfig.validLaunchUrl(url) && (app.isEmpty() || url.isEmpty()))
            return LaunchPlan(app,url,result.optString("desired_result"),result.optString("clarification"),result.optString("summary"))
        }
        val conn=URL(AiConfig.endpoint(context)+"/plan").openConnection() as HttpURLConnection
        connection=conn
        try {
            conn.requestMethod="POST"; conn.connectTimeout=6000; conn.readTimeout=90000; conn.instanceFollowRedirects=false
            conn.setRequestProperty("Content-Type","application/json"); conn.setRequestProperty("Authorization","Bearer $token"); conn.doOutput=true
            require(send(conn,payload)==200)
            val result=JSONObject(conn.inputStream.bufferedReader().use { it.readText().take(12000) })
            val app=result.optString("app_package")
            require(app.isEmpty() || app in apps)
            val url=result.optString("url")
            require(AiConfig.validLaunchUrl(url) && (app.isEmpty() || url.isEmpty()))
            return LaunchPlan(app,url,result.optString("desired_result").take(250),result.optString("clarification").take(250),result.optString("summary").take(900))
        } finally { conn.disconnect(); if(connection===conn) connection=null }
    }
    data class Reply(val text:String,val target:String="",val fromModel:Boolean=false,val status:String="working",val evidence:List<String> = emptyList(),val recovery:Boolean=false,val visibleGuidance:Boolean=false,val progress:String="",val retry:Boolean=false,val action:String="")
    @Volatile private var connection:HttpURLConnection?=null
    @Volatile private var directTransport:DirectTransport?=null
    fun cancel() { connection?.disconnect(); connection=null; directTransport?.cancel() }
    private fun directRequest(route:String,payload:JSONObject):Pair<Int,JSONObject?> {
        val transport=DirectTransport(AiConfig.endpoint(context),AiConfig.token(context)) { actual ->
            val sections=SharingUi.modelSections(actual)
            lastShared=(lastShared.orEmpty()+sections).groupBy { it.title }.values.map { group ->
                group.first().copy(lines=group.flatMap { it.lines }.distinct(),apps=group.flatMap { it.apps }.distinctBy { it.packageName })
            }
        }
        directTransport=transport
        return try { DirectAi.request(context,route,payload,transport) }
        finally { if(directTransport===transport) directTransport=null }
    }
    internal fun screenPayload(screen:Guide.Screen,question:String,history:List<String>,task:Boolean,verifyResult:Boolean,checkpoint:String,dialogue:List<String>,requests:List<String>,goal:String,beforeAdjustment:Pair<String,Int>?=null):JSONObject {
        val payload=JSONObject().put("provider",AiConfig.provider(context)).put("package",screen.app)
            .put("question",question.take(500)).put("labels",JSONArray(screen.labels.take(100).map { it.take(160) })).put("controls",JSONArray(screen.controls.take(80).map { it.take(160) })).put("demo",screen.isBookingDemo)
        payload.put("task",task).put("history",JSONArray(history.takeLast(6).map { it.take(200) })).put("desired_result",if(task) goal.take(500) else "")
        payload.put("conversation",JSONArray(dialogue.takeLast(12))).put("user_requests",JSONArray(requests.takeLast(12)))
        payload.put("verify_result",verifyResult)
        payload.put("checkpoint",checkpoint.take(300))
        payload.put("local_date",java.time.LocalDate.now().toString()).put("timezone",java.time.ZoneId.systemDefault().id)
        payload.put("fields",JSONArray(screen.fields.take(20)))
        val sliders=screen.sliders.intersect(screen.controls.take(80).toSet()).take(20)
        payload.put("sliders",JSONArray(sliders))
        payload.put("slider_positions",JSONObject(screen.sliderPositions.filterKeys { it in sliders }))
        payload.put("slider_axes",JSONObject(screen.sliderAxes.filterKeys { it in sliders }))
        beforeAdjustment?.takeIf { it.first in sliders }?.let { (label,before) ->
            screen.sliderPositions[label]?.let { after ->
                payload.put("slider_check",JSONObject().put("target",label).put("before",before).put("after",after))
            }
        }
        payload.put("can_scroll_forward",screen.canScrollForward)
        payload.put("confirmed_fields",JSONArray(screen.confirmedFields.take(20)))
        return payload
    }
    private fun failure(code:Int,error:String="")=Reply(when(error) {
        "provider_auth" -> "Check your API key in AI connection, then try again."
        "cancelled" -> ""
        "model_timeout" -> "That took longer than expected. Tap ‘Try again’ to have another go."
        "provider_busy" -> "AI help is busy just now. Please try again in a moment."
        "provider_connection" -> "I couldn’t reach the AI help service. Please try again shortly."
        "connection_unavailable" -> "The connection dropped. Tap ‘Try again’ to reconnect."
        "model_response_invalid" -> "I couldn’t find a clear next step. Let’s try again."
        else -> when(code) {
        401,409 -> CONNECTION_HELP
        422 -> Guide.PAUSED
        429 -> "I’m finishing another question. Please try again in a moment."
        else -> "AI help is unavailable right now. Please try again."
        }
    })
    private fun errorBody(conn:HttpURLConnection):JSONObject? = runCatching {
        conn.errorStream?.bufferedReader()?.use { JSONObject(it.readText().take(2000)) }
    }.getOrNull()
    private fun parseReply(result:JSONObject,screen:Guide.Screen):Reply {
        val target=result.optString("target","")
        if(target.isNotEmpty() && !(if(screen.isBookingDemo) target in screen.controls else ScreenPolicy.usableTarget(target,screen.controls))) return Reply("The AI mentioned a control I cannot verify on this screen. Please ask again or ask a person.")
        val positionEvidence=screen.sliderPositions.map { (label,value) -> Guide.sliderPositionLabel(label,value) }
        return Reply(result.getString("answer").take(650),target,result.has("model"),result.optString("status","working"),result.optJSONArray("evidence")?.let { a -> (0 until a.length()).map { a.getString(it) }.filter { it in screen.labels || it in positionEvidence } } ?: emptyList(),result.optBoolean("recovery",false),result.optString("source")=="visible-controls",result.optString("progress","").take(300),action=result.optString("action"))
    }
    fun call(screen:Guide.Screen,question:String,history:List<String> = emptyList(),task:Boolean=false,verifyResult:Boolean=false,checkpoint:String="",dialogue:List<String> = emptyList(),requests:List<String> = emptyList(),goal:String=question,beforeAdjustment:Pair<String,Int>?=null):Reply {
        val token=AiConfig.token(context)
        if(token.isEmpty()) return Reply(CONNECTION_HELP)
        require(AiConfig.validEndpoint(AiConfig.endpoint(context)))
        val payload=screenPayload(screen,question,history,task,verifyResult,checkpoint,dialogue,requests,goal,beforeAdjustment)
        if(AiConfig.direct(context)) {
            val (code,result)=directRequest("/ask",payload)
            return if(code==200 && result!=null) parseReply(result,screen) else failure(code,result?.optString("error").orEmpty())
        }
        val conn=URL(AiConfig.endpoint(context)+"/ask").openConnection() as HttpURLConnection
        connection=conn
        try {
            conn.requestMethod="POST"; conn.connectTimeout=6000; conn.readTimeout=90000; conn.instanceFollowRedirects=false
            conn.setRequestProperty("Content-Type","application/json"); conn.setRequestProperty("Authorization","Bearer $token"); conn.doOutput=true
            val status=send(conn,payload)
            if(status==429) return Reply("I’m finishing the previous screen check. I’ll continue shortly.",retry=true)
            if(status!=200) return failure(status,errorBody(conn)?.optString("error").orEmpty())
            val raw=conn.inputStream.bufferedReader().use { it.readText().take(12000) }
            return parseReply(JSONObject(raw),screen)
        } finally { conn.disconnect(); if(connection===conn) connection=null }
    }

    // ---- Agent mode (/agent): the gateway keeps a short-lived task session with a plan,
    // notes and a failure count, and answers with ONE tool. Every tap stays with the person.
    data class AgentTurn(val session:String,val tool:String,val reply:Reply,val launch:LaunchPlan?=null,val summary:String="")
    private fun postAgent(payload:JSONObject):Pair<Int,JSONObject?> {
        val token=AiConfig.token(context)
        require(token.isNotEmpty() && AiConfig.validEndpoint(AiConfig.endpoint(context)))
        if(AiConfig.direct(context)) return directRequest("/agent",payload.put("provider",AiConfig.provider(context)))
        val conn=URL(AiConfig.endpoint(context)+"/agent").openConnection() as HttpURLConnection
        connection=conn
        try {
            conn.requestMethod="POST"; conn.connectTimeout=6000; conn.readTimeout=120000; conn.instanceFollowRedirects=false
            conn.setRequestProperty("Content-Type","application/json"); conn.setRequestProperty("Authorization","Bearer $token"); conn.doOutput=true
            val status=send(conn,payload.put("provider",AiConfig.provider(context)),payload.optJSONObject("event")?.optString("type")!="end")
            if(status!=200) return status to errorBody(conn)
            return 200 to JSONObject(conn.inputStream.bufferedReader().use { it.readText().take(16000) })
        } catch(_:java.net.SocketTimeoutException) {
            return 504 to JSONObject().put("error","model_timeout")
        } catch(_:java.io.IOException) {
            return 503 to JSONObject().put("error","connection_unavailable")
        } finally { conn.disconnect(); if(connection===conn) connection=null }
    }
    private fun turn(code:Int,result:JSONObject?,screen:Guide.Screen?,apps:Map<String,String>):AgentTurn {
        if(code==429) return AgentTurn("","busy",Reply("I’m finishing the previous screen check. I’ll continue shortly.",retry=true))
        if(code!=200 || result==null) return AgentTurn("","error",failure(code,result?.optString("error").orEmpty()))
        val session=result.optString("session").take(64)
        val tool=result.optString("tool")
        val args=result.optJSONObject("args") ?: JSONObject()
        return when(tool) {
            "open_app" -> {
                val app=args.optString("app_package")
                val url=args.optString("url")
                if((app.isNotEmpty() && app !in apps) || !AiConfig.validLaunchUrl(url) || app.isNotEmpty() && url.isNotEmpty())
                    return AgentTurn(session,"error",Reply("I couldn’t verify where to start. Please try again."))
                val summary=args.optString("summary").take(900)
                AgentTurn(session,tool,Reply(summary),LaunchPlan(app,url,args.optString("desired_result").take(250),summary=summary),summary)
            }
            "show_step","ask_user","finish" -> AgentTurn(session,tool,if(screen!=null) parseReply(args,screen) else Reply(args.optString("answer").take(650),status="needs_answer",action="clarify"))
            else -> AgentTurn(session,"none",Reply(""))
        }
    }
    /** Starts a task away from its app: the agent plans milestones and answers with open_app or ask_user. */
    fun agentStart(goal:String,apps:Map<String,String>,dialogue:List<String>):AgentTurn {
        if(AiConfig.token(context).isEmpty()) return unpairedAgent()
        val event=planPayload(goal,apps,dialogue).apply { remove("provider"); put("type","start") }
        val (code,result)=postAgent(JSONObject().put("event",event))
        return turn(code,result,null,apps)
    }
    /**
     * One agent turn on the current screen. [event] is "screen", "user_message" (with [message])
     * or "tool_result" (with [outcome]). Without a session, or when it expired, the task restarts
     * on this screen with the same goal.
     */
    fun agentStep(session:String,event:String,screen:Guide.Screen,goal:String,history:List<String>,checkpoint:String,dialogue:List<String>,requests:List<String>,apps:Map<String,String>,outcome:String="",message:String=""):AgentTurn {
        if(AiConfig.token(context).isEmpty()) return unpairedAgent()
        fun payload(e:JSONObject,id:String)=screenPayload(screen,goal,history,true,event=="tool_result",checkpoint,dialogue,requests,goal).put("session",id).put("event",e)
        val restart=planPayload(goal,apps,dialogue).apply { remove("provider"); put("type","start"); put("on_current_screen",true) }
        val first=if(session.isEmpty()) restart else JSONObject().put("type",event).apply {
            if(outcome.isNotEmpty()) put("outcome",outcome)
            if(message.isNotEmpty()) put("message",message.take(500))
        }
        var (code,result)=postAgent(payload(first,session))
        if(code==410) { val again=postAgent(payload(restart,"")); code=again.first; result=again.second }
        return turn(code,result,screen,apps)
    }
    private fun unpairedAgent()=AgentTurn("","error",Reply(CONNECTION_HELP))
    fun agentEnd(session:String) { if(session.isNotEmpty()) try { postAgent(JSONObject().put("session",session).put("event",JSONObject().put("type","end"))) } catch(_:Exception) {} }

    private companion object {
        const val CONNECTION_HELP="AI is not connected yet. Check AI connection in Settings."
    }
}
