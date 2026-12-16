package org.milo.prototype
import org.junit.Assert.*
import org.junit.Test
class NormalGuideTest {
    @Test fun unsharedAppCannotProduceAnAction() { val s=Guide.Screen("permission",emptySet(),false,"com.android.settings"); assertNull(Guide.target(s)); assertTrue(Guide.next(s).contains("Sharing is off")) }
    @Test fun unknownScreenCannotInventAnAction() { val s=Guide.recognize(Guide.PACKAGE,setOf("Book a flight")); assertFalse(s.safe); assertNull(Guide.target(s)) }
    @Test fun privateFieldsInvalidateKnownJourney() { val s=Guide.recognize(Guide.TRAVEL_PACKAGE,setOf("Daytrip journey • train • 4"),true); assertFalse(s.safe); assertEquals(Guide.PAUSED,Guide.next(s)) }
    @Test fun visibleControlIsRequiredForStoredGuidance() { val s=Guide.recognize(Guide.TRAVEL_PACKAGE,setOf("Daytrip journey • flight • 1")); assertTrue(Guide.next(s).startsWith("Scroll")) }
}
