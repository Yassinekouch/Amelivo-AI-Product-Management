package org.milo.prototype
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
/** Research build only. DUMP is a signature permission available to adb shell, not ordinary apps. */
class SetupReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val endpoint=intent.getStringExtra("endpoint") ?: return
        val token=intent.getStringExtra("token") ?: return
        val provider=intent.getStringExtra("provider") ?: "ollama"
        if(!AiConfig.validEndpoint(endpoint) || token.length<24 || provider !in listOf("ollama","openai")) return
        AiConfig.save(context,endpoint,token,provider)
    }
}
