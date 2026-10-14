package org.milo.prototype
import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.widget.*
import org.milo.prototype.Ui.action
import org.milo.prototype.Ui.copy

class AiSettingsActivity:Activity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val body=Ui.page(this,"AI connection","AMELIVO  /  SETTINGS")
        body.copy("Amelivo uses the AI on your connected computer. Keep the computer awake and your phone connected by USB.")
        body.copy("Current destination: ${AiConfig.destination(this)}",20f,true)
        body.copy(if(AiConfig.token(this).isEmpty()) "Not paired yet" else "Pairing saved securely on this device")
        val advanced=Ui.column(this).apply { visibility=android.view.View.GONE }
        body.action("Advanced connection") { advanced.visibility=if(advanced.visibility==android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE }
        val endpoint=EditText(this).apply { hint="Server address"; setText(AiConfig.endpoint(this@AiSettingsActivity)); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        val token=EditText(this).apply { hint="Connection code — not an API key"; inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; isSaveEnabled=false }
        val provider=Spinner(this).apply { adapter=ArrayAdapter(this@AiSettingsActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Local Ollama","OpenAI")); setSelection(if(AiConfig.provider(this@AiSettingsActivity)=="openai") 1 else 0) }
        advanced.addView(endpoint); advanced.addView(token); advanced.addView(provider)
        advanced.action("Save connection",true) {
            try { AiConfig.save(this,endpoint.text.toString(),token.text.toString(),if(provider.selectedItemPosition==0) "ollama" else "openai"); Toast.makeText(this,"Connection saved",Toast.LENGTH_SHORT).show(); finish() }
            catch(_:Exception) { Toast.makeText(this,"Use HTTPS or the local USB address, and a pairing token of at least 24 characters.",Toast.LENGTH_LONG).show() }
        }
        body.addView(advanced)
        body.copy("Your question and reviewed screen labels go to the selected destination. OpenAI requests may be retained by the provider under its data policy. No provider API key belongs in this app.",17f)
        body.action("Done") { finish() }
    }
}
