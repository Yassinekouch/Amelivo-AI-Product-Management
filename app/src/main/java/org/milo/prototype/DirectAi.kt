package org.milo.prototype

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The agent runs in-process; only model requests leave the phone via HTTPS. */
internal object DirectAi {
    private val startup=Any()
    fun request(context:Context,route:String,payload:JSONObject,transport:DirectTransport):Pair<Int,JSONObject?> {
        synchronized(startup) {
            if(!Python.isStarted()) Python.start(AndroidPlatform(context.applicationContext))
        }
        val identity=listOf(AiConfig.endpoint(context),AiConfig.provider(context),AiConfig.model(context),AiConfig.token(context))
            .joinToString("\u0000").toByteArray().let { MessageDigest.getInstance("SHA-256").digest(it) }
            .joinToString("") { "%02x".format(it) }
        return try {
            val result=JSONObject(Python.getInstance().getModule("mobile_bridge").callAttr("handle",route,payload.toString(),
                AiConfig.provider(context),AiConfig.model(context),identity,transport).toString())
            result.getInt("status") to result.optJSONObject("data")
        } catch(e:Exception) {
            transport.trace("bridge_failure exception=${e.javaClass.simpleName}")
            503 to JSONObject().put("error","model_unavailable")
        }
    }
}

/** Public methods are called by Python. Never log request bodies or credentials. */
class DirectTransport internal constructor(
    private val endpoint:String, private val key:String, private val requestId:Int=0,
    private val approve:(JSONObject)->Boolean={ true },
    private val shared:(JSONObject)->Unit
) {
    fun trace(line:String) {
        if(BuildConfig.DEBUG) android.util.Log.d("AmelivoLoop","request=$requestId $line")
    }
    @Volatile private var cancelled=false
    @Volatile private var connection:HttpURLConnection?=null
    fun cancel() { cancelled=true; connection?.disconnect() }
    fun post(body:String,contextData:String):String {
        fun error(code:Int,kind:String)=JSONObject().put("status",code).put("error",kind).toString()
        if(cancelled) return error(499,"cancelled")
        val data=JSONObject(contextData)
        if(!approve(data) || cancelled) return error(499,"cancelled")
        val conn=URL(endpoint.trimEnd('/')+"/chat/completions").openConnection() as HttpURLConnection
        connection=conn
        return try {
            if(cancelled) return error(499,"cancelled")
            conn.requestMethod="POST"; conn.connectTimeout=10000; conn.readTimeout=80000
            conn.instanceFollowRedirects=false
            conn.setRequestProperty("Content-Type","application/json")
            conn.setRequestProperty("Authorization","Bearer $key"); conn.doOutput=true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            // Record the actual model context sent, including previous observations.
            shared(data)
            val code=conn.responseCode
            if(code!=200) return error(code,when(code) { 401,403 -> "provider_auth"; 429 -> "provider_busy"; else -> "provider_connection" })
            val raw=conn.inputStream.bufferedReader().use { it.readText().also { text -> require(text.length<=1_000_000) } }
            if(cancelled) error(499,"cancelled") else JSONObject().put("status",200).put("data",JSONObject(raw)).toString()
        } catch(_:java.net.SocketTimeoutException) { error(504,"model_timeout") }
        catch(e:Exception) {
            if(cancelled) return error(499,"cancelled")
            val reason=when(e) {
                is java.net.UnknownHostException -> "dns_failed"
                is javax.net.ssl.SSLException -> "tls_failed"
                is java.net.ConnectException -> "connect_failed"
                is org.json.JSONException, is IllegalArgumentException -> "response_invalid"
                else -> "transport_failed"
            }
            trace("transport=$reason exception=${e.javaClass.simpleName}")
            if(reason=="response_invalid") error(502,"model_response_invalid")
            else error(503,"connection_unavailable")
        }
        finally { conn.disconnect(); if(connection===conn) connection=null }
    }
}
