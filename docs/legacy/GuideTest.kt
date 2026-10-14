package org.milo.prototype

import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    private fun screen(vararg labels:String) = Guide.recognize(Guide.PACKAGE,labels.toSet())
    @Test fun completeTaskRequiresVisibleControls() {
        listOf(
            "Practice • plan a journey" to "Choose destination",
            "Practice • destination" to "Bern",
            "Practice • departures" to "09:32 • Direct to Bern",
            "Practice • connection details" to "Finish practice"
        ).forEach { (marker,button) ->
            assertTrue(Guide.next(screen(marker,button)).contains(button))
            assertTrue(Guide.next(screen(marker)).contains("cannot find"))
        }
        assertTrue(Guide.next(screen("Practice • journey found")).contains("complete"))
    }
    @Test fun foreignAppsAreRejectedEvenWithSpoofedPracticeText() {
        listOf("com.bank", "com.android.settings", "com.google.android.apps.messaging", null).forEach { pkg ->
            val s=Guide.recognize(pkg,setOf("Practice • plan a journey","Choose destination"))
            assertFalse(s.safe); assertEquals(emptySet<String>(),s.labels); assertEquals(Guide.PAUSED,Guide.next(s))
        }
    }
    @Test fun passwordScreenIsRejected() { assertFalse(Guide.recognize(Guide.PACKAGE,setOf("Practice • departures"),true).safe) }
    @Test fun unknownScreenIsNotGuessed() { assertFalse(screen("An unfamiliar app").safe); assertTrue(Guide.next(screen("An unfamiliar app")).contains("cannot read")) }
    @Test fun layoutOrderDoesNotAffectAdvice() {
        val a=screen("Practice • destination","Bern","Basel","Lucerne")
        val b=screen("Lucerne","Basel","Bern","Practice • destination")
        assertEquals(Guide.next(a),Guide.next(b))
    }
    @Test fun wrongTrainRecovers() { assertTrue(Guide.next(screen("Practice • connection details","Go back","10:02 → 10:58")).contains("Go back")) }
    @Test fun explanationsRequireCurrentVisibleLabel() {
        assertTrue(Guide.explain(screen("Practice • destination","Bern"),"Bern").contains("Nothing is booked"))
        assertTrue(Guide.explain(screen("Practice • destination"),"Bern").contains("cannot confirm"))
    }
    @Test fun alternateExplainsSameAction() { assertTrue(Guide.next(screen("Practice • destination","Bern"),true).contains("Bern")) }
    @Test fun unverifiedControlHasNoInventedExplanation() { assertTrue(Guide.explain(screen("Practice • destination","Pay"),"Pay").contains("do not have")) }
}
