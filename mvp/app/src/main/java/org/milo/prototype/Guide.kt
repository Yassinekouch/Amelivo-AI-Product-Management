package org.milo.prototype

/** Visible-control guidance; unsupported screens never receive a guessed action. */
object Guide {
    const val PACKAGE="org.milo.prototype"
    const val TRAVEL_PACKAGE="org.amelivo.travel"
    const val PAUSED="This screen may contain private details, so I’ve paused reading. Enter passwords or card details directly in the app. Check the total and terms yourself before confirming."
    data class RowControl(val caption:String,val context:String)
    data class Screen(val key:String,val labels:Set<String>,val safe:Boolean,val app:String=PACKAGE,val controls:Set<String> = emptySet(),val fields:Set<String> = emptySet(),val confirmedFields:Set<String> = emptySet(),val canScrollForward:Boolean=false,val sliders:Set<String> = emptySet(),val sliderPositions:Map<String,Int> = emptyMap(),val sliderAxes:Map<String,String> = emptyMap(),val rowControls:Map<String,RowControl> = emptyMap(),val sliderDisplay:Map<String,String> = emptyMap(),
        val pageType:String="app",val heading:String="",val keyboard:Boolean=false,val dialogHint:Boolean=false,
        val locations:Map<String,String> = emptyMap(),val switches:Map<String,Boolean> = emptyMap()) {
        val isBookingDemo get()=app==TRAVEL_PACKAGE && key.startsWith("booking:")
    }
    fun sliderPositionLabel(name:String,position:Int) = "Slider position: $name ($position%)"
    fun bookingKey(labels:Set<String>):String?=labels.firstOrNull { it.matches(Regex("Daytrip journey • (train|flight) • [0-5]")) }?.let {
        val parts=it.split(" • "); "booking:"+parts[1]+":"+parts[2]
    }
    fun recognize(packageName:String?,labels:Set<String>,password:Boolean=false):Screen {
        if(password) return Screen("paused",emptySet(),false,packageName ?: PACKAGE)
        if(packageName==TRAVEL_PACKAGE) {
            val key=bookingKey(labels)
            return Screen(key ?: "unknown",labels,key!=null,TRAVEL_PACKAGE)
        }
        return Screen("unknown",emptySet(),false,packageName ?: PACKAGE)
    }
    fun target(s:Screen):String? {
        if(!s.isBookingDemo) return null
        val flight=s.key.contains(":flight:")
        return when(s.key.substringAfterLast(':')) {
            "0" -> if(flight) "Find flights" else "Find trains"
            "1" -> if(flight) "Choose this flight" else "Choose this train"
            "2" -> "Continue with Alex"
            "3" -> "Continue to payment"
            "4" -> if(flight) "Pay CHF 180.00" else "Pay CHF 29.00"
            else -> null
        }
    }
    fun next(s:Screen,alternate:Boolean=false):String {
        if(s.key=="permission") return "Want a hand here? Tap ‘Allow this app’ so I can see its words and buttons."
        if(s.key=="external") return "I’m here with you. Tell me what you would like to do, by speaking or typing."
        if(!s.safe) return if(s.key=="paused") PAUSED else "Open the app you’d like help with, then tap Amelivo. I’ll take a look with you."
        if(s.isBookingDemo) {
            val label=target(s) ?: return "Your booking flow is complete. This payment was simulated; no money was charged."
            if(label !in s.labels) return "Scroll a little to find ‘"+label+"’. Take your time."
            return when(s.key.substringAfterLast(':')) {
                "0" -> "Let’s look for your journey. Tap ‘"+label+"’."
                "1" -> "Check the time and price. If they suit you, tap ‘"+label+"’."
                "2" -> "We’ll use the saved traveller Alex Example. Tap ‘"+label+"’."
                "3" -> "Check your route, date and total. When you are ready, tap ‘"+label+"’."
                else -> "This payment is simulated, with no charge. Tap ‘"+label+"’ when you are ready."
            }
        }
        return "Tell me a little more about what you would like to do."
    }
    fun explain(s:Screen,label:String):String {
        if(!s.safe || label !in s.labels) return "I can’t see that button just yet. Let’s check the screen again."
        return if(label=="Go back") "This returns to the previous screen. You decide whether to go back." else next(s)
    }
    fun explainable(s:Screen)=s.controls.filter { it in s.labels }
}
