package org.milo.prototype

/** Harmless text updates must not cancel a pending action; real UI changes must. */
object GuidanceContext {
    private val launchRequest=Regex("(?i)^\\s*(?:please\\s+)?(?:open\\b|launch\\b|打开|启动)")

    fun startOnCurrentScreen(screen:Guide.Screen, assistantPackage:String, goal:String):Boolean =
        screen.safe && screen.app!=assistantPackage && screen.labels.isNotEmpty() && !launchRequest.containsMatchIn(goal)

    fun sameActions(a:Guide.Screen,b:Guide.Screen):Boolean {
        fun state(s:Guide.Screen)=s.labels.filter { it.startsWith("Selected:") || it.startsWith("Focused field:") || it.startsWith("Filled field:") || it.startsWith("Confirmed field:") }.toSet()
        fun facts(s:Guide.Screen)=s.labels.filterNot { Regex("(?i)^(last )?updated(?: at)? \\d{1,2}:\\d{2}(?::\\d{2})?(?: [ap]m)?$").matches(it) }.toSet()
        return a.safe && b.safe && a.app==b.app && a.key==b.key && a.controls==b.controls && a.fields==b.fields && a.sliders==b.sliders && a.sliderPositions==b.sliderPositions && a.confirmedFields==b.confirmedFields && state(a)==state(b) && facts(a)==facts(b)
    }
}
