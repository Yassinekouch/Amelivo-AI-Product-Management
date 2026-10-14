package org.milo.prototype
import org.junit.Assert.*
import org.junit.Test
class BookingGuideTest {
    @Test fun bothBookingsGuideEveryStageAndFinish() {
        for(kind in listOf("train","flight")) for(step in 0..5) {
            val base=Guide.recognize(Guide.TRAVEL_PACKAGE,setOf("Daytrip journey • $kind • $step"))
            assertTrue(base.safe); assertTrue(base.isBookingDemo)
            val target=Guide.target(base)
            val screen=base.copy(labels=base.labels+listOfNotNull(target))
            if(step<5) assertTrue(Guide.next(screen).contains(target!!)) else assertTrue(Guide.next(screen).contains("no money"))
        }
    }
    @Test fun foreignAppsCannotClaimDemoException() {
        assertFalse(Guide.recognize("com.android.chrome",setOf("Daytrip journey • train • 4")).isBookingDemo)
        assertFalse(Guide.recognize(Guide.TRAVEL_PACKAGE,setOf("Daytrip journey • train • 4"),true).safe)
    }
}
