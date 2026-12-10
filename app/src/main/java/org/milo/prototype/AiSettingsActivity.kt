package org.milo.prototype
import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

class AiSettingsActivity:Activity() {
    private var test:DirectTransport?=null
    override fun onDestroy() { test?.cancel(); super.onDestroy() }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val body=Ui.page(this,"AI connection","Settings")
        body.addView(Ui.mutedText(this,"Connect once, then use Amelivo without a computer."))
        val direct=Ui.card(this)
        direct.addView(Ui.text(this,"Connect on this phone",23f,true))
        direct.addView(Ui.mutedText(this,"Use an API key from your AI service. Your key stays encrypted on this phone."))
        direct.addView(Ui.eyebrow(this,"API address"))
        val endpoint=Ui.input(this,"https://api.openai.com/v1",1).apply {
            setSingleLine(); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(if(AiConfig.direct(this@AiSettingsActivity)) AiConfig.endpoint(this@AiSettingsActivity) else "https://api.openai.com/v1")
        }
        direct.addView(endpoint)
        direct.addView(Ui.mutedText(this,"For a compatible service, use its HTTPS address ending in /v1."))
        direct.addView(Ui.eyebrow(this,"Model"))
        val model=Ui.input(this,"Model name from your AI service",1).apply { setSingleLine(); setText(AiConfig.model(this@AiSettingsActivity)) }
        direct.addView(model)
        direct.addView(Ui.eyebrow(this,"API key"))
        val token=Ui.input(this,if(AiConfig.direct(this) && AiConfig.token(this).isNotEmpty()) "Saved — leave blank to keep" else "Paste your API key",1).apply {
            setSingleLine(); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled=false; importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
        }
        direct.addView(token)
        val status=Ui.mutedText(this,if(AiConfig.direct(this) && AiConfig.token(this).isNotEmpty()) "Connection saved on this phone." else "Your screen is not shared during setup.")
        direct.addView(status)
        fun values():Triple<String,String,String> {
            val address=endpoint.text.toString().trim().trimEnd('/')
            val key=token.text.toString().trim().ifEmpty {
                if(AiConfig.direct(this) && address==AiConfig.endpoint(this).trimEnd('/')) AiConfig.token(this) else ""
            }
            val name=model.text.toString().trim()
            require(address.startsWith("https://") && AiConfig.validEndpoint(address) && name.isNotBlank() && key.length>=24)
            return Triple(address,key,name)
        }
        val check=Ui.button(this,"Check connection",false) {}
        check.setOnClickListener {
            try {
                val (address,key,name)=values()
                check.isEnabled=false; status.text="Connecting…"
                val transport=DirectTransport(address,key) {}; test=transport
                Thread {
                    val request=JSONObject().put("model",name).put("stream",false).put("max_tokens",24)
                        .put("messages",JSONArray().put(JSONObject().put("role","user").put("content","Reply with the word Ready.")))
                    val result=JSONObject(transport.post(request.toString(),"{}"))
                    runOnUiThread {
                        if(!isFinishing && !isDestroyed) {
                            check.isEnabled=true
                            status.text=when(result.optInt("status")) {
                                200 -> "Connected. You can save and begin."
                                401,403 -> "The key was not accepted. Check it and try again."
                                else -> "Couldn’t connect. Check the address, model and internet connection."
                            }
                        }
                    }
                }.start()
            } catch(_:Exception) { status.text="Add an HTTPS address, model name and API key first." }
        }
        direct.addView(check)
        direct.addView(Ui.button(this,"Save and finish",true) {
            try {
                val (address,key,name)=values()
                AiConfig.saveDirect(this,address,key,if(java.net.URI(address).host=="apihub.agnes-ai.com") "agnes" else "openai",name)
                Toast.makeText(this,"Connection saved",Toast.LENGTH_SHORT).show(); finish()
            } catch(_:Exception) { status.text="Check the address, model name and API key." }
        })
        body.addView(direct)
        val advanced=Ui.card(this).apply { visibility=View.GONE }
        body.addView(Ui.row(this,"Use a computer or server","Optional",glyph="⚙") { advanced.visibility=if(advanced.visibility==View.VISIBLE) View.GONE else View.VISIBLE })
        val server=Ui.input(this,"Server address",1).apply { setSingleLine(); setText(if(AiConfig.direct(this@AiSettingsActivity)) "http://127.0.0.1:8765" else AiConfig.endpoint(this@AiSettingsActivity)) }
        val code=Ui.input(this,"Connection code",1).apply { setSingleLine(); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; isSaveEnabled=false; importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO }
        advanced.addView(server); advanced.addView(code)
        var chosen=AiConfig.provider(this)
        val providers=Spinner(this).apply {
            adapter=ArrayAdapter(this@AiSettingsActivity,android.R.layout.simple_spinner_dropdown_item,AiConfig.providers.values.toList())
            setSelection(AiConfig.providers.keys.indexOf(chosen).coerceAtLeast(0))
            onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent:AdapterView<*>?) {}
                override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) { chosen=AiConfig.providers.keys.elementAt(position) }
            }
        }
        advanced.addView(providers)
        advanced.addView(Ui.button(this,"Save server connection",false) {
            try { AiConfig.save(this,server.text.toString(),code.text.toString(),chosen); finish() }
            catch(_:Exception) { Toast.makeText(this,"Check the server address and connection code.",Toast.LENGTH_LONG).show() }
        })
        body.addView(advanced)
        body.addView(Ui.button(this,"Back",false) { finish() })
    }
}
