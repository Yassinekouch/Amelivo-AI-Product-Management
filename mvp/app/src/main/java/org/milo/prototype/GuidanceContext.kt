package org.milo.prototype

/** Harmless text updates must not cancel a pending action; real UI changes must. */
object GuidanceContext {
    fun startOnCurrentScreen(screen:Guide.Screen, assistantPackage:String, goal:String):Boolean =
        screen.safe && screen.pageType!="home" && screen.app!=assistantPackage && screen.labels.isNotEmpty()

    // Ignore only refresh metadata. Standalone times may be alarm or travel results.
    private val updated=Regex("""(?i)^(last )?updated(?: at)? \d{1,2}:\d{2}(?::\d{2})?(?: [ap]m)?$""")
    private fun normalized(s:Guide.Screen)=s.copy(labels=s.labels.filterNot(updated::matches).toSet())
    fun sameActions(a:Guide.Screen,b:Guide.Screen):Boolean =
        a.safe && b.safe && (a==b || normalized(a)==normalized(b))
}
