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
    fun endpoint(c:Context)=prefs(c).getString("endpoint","http://127.0.0.1:8765")!!
    fun provider(c:Context)=prefs(c).getString("provider","ollama")!!
    fun destination(c:Context)=when(val selected=provider(c)) {
        "ollama" -> "the local AI on your computer"
        else -> "${providers[selected]} through your connected server"
    }
    fun validEndpoint(raw:String):Boolean = try { val u=URI(raw); u.userInfo==null && u.query==null && u.fragment==null && (u.scheme=="https" && !u.host.isNullOrBlank() || u.scheme=="http" && u.host in listOf("127.0.0.1","localhost")) } catch(_:Exception) { false }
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
        prefs(c).edit().putString("endpoint",address).putString("provider",provider).putString("token",Base64.encodeToString(cipher.iv+encrypted,Base64.NO_WRAP)).apply()
    }
    fun token(c:Context):String = try {
        val bytes=Base64.decode(prefs(c).getString("token","")!!,Base64.NO_WRAP)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12))) }
        String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)))
    } catch(_:Exception) { "" }
}

class AiClient(private val context:Context) {
    data class LaunchPlan(val app:String="",val website:String="none",val result:String="",val clarification:String="")
    fun plan(goal:String,apps:Map<String,String>,dialogue:List<String>):LaunchPlan {
        val token=AiConfig.token(context)
        require(token.isNotEmpty() && AiConfig.validEndpoint(AiConfig.endpoint(context)))
        val payload=JSONObject().put("provider",AiConfig.provider(context)).put("goal",goal.take(500))
            .put("apps",JSONArray(apps.entries.take(60).map { JSONObject().put("package",it.key).put("name",it.value.take(80)) }))
            .put("conversation",JSONArray(dialogue.takeLast(12)))
        val conn=URL(AiConfig.endpoint(context)+"/plan").openConnection() as HttpURLConnection
        connection=conn
        try {
            conn.requestMethod="POST"; conn.connectTimeout=6000; conn.readTimeout=90000; conn.instanceFollowRedirects=false
            conn.setRequestProperty("Content-Type","application/json"); conn.setRequestProperty("Authorization","Bearer $token"); conn.doOutput=true
            conn.outputStream.use { it.write(payload.toString().toByteArray()) }
            require(conn.responseCode==200)
            val result=JSONObject(conn.inputStream.bufferedReader().use { it.readText().take(12000) })
            val app=result.optString("app_package")
            require(app.isEmpty() || app in apps)
            val website=result.optString("website","none")
            require(website in listOf("none","sbb","swiss","search"))
            return LaunchPlan(app,website,result.optString("desired_result").take(250),result.optString("clarification").take(250))
        } finally { conn.disconnect(); if(connection===conn) connection=null }
    }
    data class Reply(val text:String,val target:String="",val fromModel:Boolean=false,val status:String="working",val evidence:List<String> = emptyList(),val recovery:Boolean=false,val visibleGuidance:Boolean=false,val progress:String="",val retry:Boolean=false,val action:String="")
    @Volatile private var connection:HttpURLConnection?=null
    fun cancel() { connection?.disconnect(); connection=null }
    fun call(screen:Guide.Screen,question:String,history:List<String> = emptyList(),task:Boolean=false,verifyResult:Boolean=false,checkpoint:String="",dialogue:List<String> = emptyList(),requests:List<String> = emptyList(),goal:String=question):Reply {
        val token=AiConfig.token(context)
        if(token.isEmpty()) return Reply("AI is not connected yet. Run Start Amelivo on your computer, then connect your phone.")
        require(AiConfig.validEndpoint(AiConfig.endpoint(context)))
        val payload=JSONObject().put("provider",AiConfig.provider(context)).put("package",screen.app)
            .put("question",question.take(500)).put("labels",JSONArray(screen.labels.take(100).map { it.take(160) })).put("controls",JSONArray(screen.controls.take(80).map { it.take(160) })).put("demo",screen.isBookingDemo)
        payload.put("task",task).put("history",JSONArray(history.takeLast(6).map { it.take(200) })).put("desired_result",if(task) goal.take(500) else "")
        payload.put("conversation",JSONArray(dialogue.takeLast(12))).put("user_requests",JSONArray(requests.takeLast(12)))
        payload.put("verify_result",verifyResult)
        payload.put("checkpoint",checkpoint.take(300))
        payload.put("local_date",java.time.LocalDate.now().toString()).put("timezone",java.time.ZoneId.systemDefault().id)
        payload.put("fields",JSONArray(screen.fields.take(20)))
        payload.put("can_scroll_forward",screen.canScrollForward)
        payload.put("confirmed_fields",JSONArray(screen.confirmedFields.take(20)))
        val conn=URL(AiConfig.endpoint(context)+"/ask").openConnection() as HttpURLConnection
        connection=conn
        try {
            conn.requestMethod="POST"; conn.connectTimeout=6000; conn.readTimeout=90000; conn.instanceFollowRedirects=false
            conn.setRequestProperty("Content-Type","application/json"); conn.setRequestProperty("Authorization","Bearer $token"); conn.doOutput=true
            conn.outputStream.use { it.write(payload.toString().toByteArray()) }
            if(conn.responseCode==429) return Reply("I’m finishing the previous screen check. I’ll continue shortly.",retry=true)
            if(conn.responseCode != 200) return Reply(when(conn.responseCode) { 401 -> "Please reconnect using Start Amelivo on your computer."; 409 -> "The AI connection changed. Check AI connection in Settings & voice."; 422 -> Guide.PAUSED; 429 -> "I’m finishing another question. Please try again in a moment."; else -> "I can’t reach the AI right now. Check your computer connection, or ask someone you trust." })
            val raw=conn.inputStream.bufferedReader().use { it.readText().take(12000) }
            val result=JSONObject(raw)
            val target=result.optString("target","")
            if(target.isNotEmpty() && !(if(screen.isBookingDemo) target in screen.controls else ScreenPolicy.usableTarget(target,screen.controls))) return Reply("The AI mentioned a control I cannot verify on this screen. Please ask again or ask a person.")
            return Reply(result.getString("answer").take(650),target,result.has("model"),result.optString("status","working"),result.optJSONArray("evidence")?.let { a -> (0 until a.length()).map { a.getString(it) }.filter { it in screen.labels } } ?: emptyList(),result.optBoolean("recovery",false),result.optString("source")=="visible-controls",result.optString("progress","").take(300),action=result.optString("action"))
        } finally { conn.disconnect(); if(connection===conn) connection=null }
    }
}
