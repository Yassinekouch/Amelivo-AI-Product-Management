package org.milo.prototype
import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.widget.*
import org.milo.prototype.Ui.copy

class AiSettingsActivity:Activity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val body=Ui.page(this,"AI connection","Settings")
        body.copy("Amelivo connects to AI through your computer. Keep the computer awake and your phone connected by USB or emulator.",18f)
        val status=Ui.card(this)
        status.addView(Ui.eyebrow(this,"Current destination"))
        status.addView(Ui.text(this,AiConfig.destination(this),21f,true))
        val paired=AiConfig.token(this).isNotEmpty()
        status.addView(if(paired) Ui.chip(this,"Pairing saved securely on this device",Ui.successSoft,Ui.success,Ui.success) else Ui.chip(this,"Not paired yet",Ui.sunSoft,android.graphics.Color.rgb(138,90,0),Ui.amber),
            LinearLayout.LayoutParams(-2,-2).apply { topMargin=Ui.dp(this@AiSettingsActivity,4) })
        body.addView(status)
        val advanced=Ui.card(this).apply { visibility=android.view.View.GONE }
        body.addView(Ui.row(this,"Advanced connection","Server address, code and AI provider",glyph="\u2699\uFE0F") { advanced.visibility=if(advanced.visibility==android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin=Ui.dp(context,14) })
        advanced.addView(Ui.eyebrow(this,"Server address"))
        val endpoint=Ui.input(this,"Server address",1).apply { setSingleLine(); setText(AiConfig.endpoint(this@AiSettingsActivity)); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
        advanced.addView(endpoint)
        advanced.addView(Ui.eyebrow(this,"Connection code").apply { setPadding(0,Ui.dp(context,14),0,0) })
        val token=Ui.input(this,"Connection code — not an API key",1).apply { setSingleLine(); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; isSaveEnabled=false }
        advanced.addView(token)
        advanced.addView(Ui.eyebrow(this,"AI provider").apply { setPadding(0,Ui.dp(context,14),0,0) })
        val providerIds=AiConfig.providers.keys.toList()
        var chosen=AiConfig.provider(this).takeIf { it in providerIds } ?: providerIds.first()
        val choices=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        fun drawChoices() {
            choices.removeAllViews()
            providerIds.forEach { id -> choices.addView(Ui.option(this,AiConfig.providers.getValue(id),id==chosen) { chosen=id; drawChoices() }) }
        }
        drawChoices(); advanced.addView(choices)
        advanced.addView(Ui.button(this,"Save connection",true) {
            try { AiConfig.save(this,endpoint.text.toString(),token.text.toString(),chosen); Toast.makeText(this,"Connection saved",Toast.LENGTH_SHORT).show(); finish() }
            catch(_:Exception) { Toast.makeText(this,"Use HTTPS or the local USB address, and a pairing token of at least 24 characters.",Toast.LENGTH_LONG).show() }
        }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin=Ui.dp(context,18) })
        body.addView(advanced)
        body.copy("Your question and reviewed screen labels go to the selected destination. Remote providers may retain requests under their data policies. No provider API key belongs in this app.",15f)
        body.addView(Ui.button(this,"Done",true) { finish() })
    }
}
