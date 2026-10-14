package org.milo.prototype

import android.content.Context
import java.util.UUID

/** Closed event vocabulary; no screen contents, free text, names, or device identifiers. */
object Metrics {
    val allowed = setOf("assistance_offered", "activated_independently", "activated_after_helper", "demo_activated", "screen_access_granted", "help_requested", "session_stopped", "declined", "no_decision", "helper_requested")
    fun prefs(c: Context) = c.getSharedPreferences("research", Context.MODE_PRIVATE)
    fun event(c: Context, event: String) {
        require(event in allowed)
        val p = prefs(c)
        if (!p.getBoolean("consent",false)) return
        val id = p.getString("trial",null) ?: UUID.randomUUID().toString().take(8).also { p.edit().putString("trial",it).apply() }
        val stage = p.getString("stage","demonstration") ?: "demonstration"
        val elapsed = (android.os.SystemClock.elapsedRealtime() / 1000).toString()
        val prior = p.getString("events","") ?: ""
        p.edit().putString("events",prior + "$id,$stage,$elapsed,$event\n").apply()
    }
    fun csv(c: Context) = "trial,stage,device_uptime_seconds,event\n" + prefs(c).getString("events","")
    fun activation(c: Context) = event(c,when(prefs(c).getString("stage","demonstration")) {
        "independent" -> "activated_independently"
        "helper" -> "activated_after_helper"
        else -> "demo_activated"
    })
}
