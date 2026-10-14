package org.milo.prototype

import android.app.Activity
import android.os.Bundle
import org.milo.prototype.Ui.action
import org.milo.prototype.Ui.copy

class DemoActivity : Activity() {
    private var step = 0
    private var changed = false
    private var later = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        changed = savedInstanceState?.getBoolean("changed") ?: intent.getBooleanExtra("changed",false)
        step = savedInstanceState?.getInt("step") ?: 0
        later = savedInstanceState?.getBoolean("later") ?: false
        render()
    }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putInt("step",step); outState.putBoolean("changed",changed); outState.putBoolean("later",later) }
    private fun go(s: Int) { step = s; render() }
    private fun render() {
        val title = listOf("Where would you like to go?", "Choose your destination", "Your connections", "Your journey", "You found your train")[step]
        val body = Ui.page(this,title,"DAYTRIP  /  PRACTICE ONLY")
        body.copy(listOf("Practice • plan a journey","Practice • destination","Practice • departures","Practice • connection details","Practice • journey found")[step],16f)
        when(step) {
            0 -> {
                body.copy("Find the 09:32 direct train from Zürich to Bern, then find its platform.")
                if(changed) { body.copy("A new look for Daytrip",24f,true); body.copy("Your journey starts with a destination. The same choices are in a new order."); body.action("Choose destination",true) { go(1) }; body.copy("FROM\nZürich HB\nTODAY • SAMPLE TIMETABLE",20f,true) }
                else { body.copy("FROM\nZürich HB\nTODAY • SAMPLE TIMETABLE",20f,true); body.action("Choose destination",true) { go(1) } }
                body.copy("This is a fictional timetable. There are no tickets or payments.",16f)
            }
            1 -> {
                body.copy("Leaving from Zürich HB")
                val stations = if(changed) listOf("Lucerne", "Basel", "Bern") else listOf("Bern", "Basel", "Lucerne")
                stations.forEach { name -> body.action(name, name == "Bern") { if(name == "Bern") go(2) else { android.app.AlertDialog.Builder(this).setTitle("Practice route").setMessage("This practice uses Bern. Choose Bern to continue.").setPositiveButton("OK",null).show() } } }
            }
            2 -> {
                body.copy("Zürich HB → Bern",24f,true)
                if(changed) { body.copy("Departures • Today"); body.action("10:02 • Direct to Bern") { later=true; go(3) } }
                body.action("09:32 • Direct to Bern",true) { later=false; go(3) }
                if(!changed) body.action("10:02 • Direct to Bern") { later=true; go(3) }
                body.copy("Choose a connection to see its platform.")
            }
            3 -> {
                body.copy(if(later) "10:02 → 10:58" else "09:32 → 10:28",32f,true)
                body.copy("Zürich HB → Bern\nDirect • 56 minutes")
                body.copy(if(later) "Platform 8" else "Platform 6",30f,true)
                if(later) body.copy("For this practice, find the 09:32 connection. Use Go back.")
                else body.action("Finish practice",true) { go(4) }
            }
            4 -> { body.copy("09:32 to Bern\nPlatform 6",30f,true); body.copy("You completed the task yourself. No booking was made."); body.action("Return to Amelivo",true) { finish() } }
        }
        if(step in 1..3) body.action("Go back") { go(step-1) }
        if(step != 4) body.action("Leave practice") { finish() }
    }
    @Deprecated("Platform back compatibility")
    override fun onBackPressed() { if(step in 1..3) go(step-1) else super.onBackPressed() }
}
