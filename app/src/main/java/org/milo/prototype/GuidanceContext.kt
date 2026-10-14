package org.milo.prototype

/** Harmless text updates must not cancel a pending action; real UI changes must. */
object GuidanceContext {
    fun sameActions(a:Guide.Screen,b:Guide.Screen):Boolean {
        fun state(s:Guide.Screen)=s.labels.filter { it.startsWith("Selected:") || it.startsWith("Focused field:") || it.startsWith("Filled field:") || it.startsWith("Confirmed field:") }.toSet()
        fun facts(s:Guide.Screen)=s.labels.filterNot { Regex("(?i)^(last )?updated(?: at)? \\d{1,2}:\\d{2}(?::\\d{2})?(?: [ap]m)?$").matches(it) }.toSet()
        return a.safe && b.safe && a.app==b.app && a.key==b.key && a.controls==b.controls && a.fields==b.fields && a.confirmedFields==b.confirmedFields && state(a)==state(b) && facts(a)==facts(b)
    }
}
