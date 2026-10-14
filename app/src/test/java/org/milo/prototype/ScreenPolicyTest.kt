package org.milo.prototype
import org.junit.Assert.*
import org.junit.Test
class ScreenPolicyTest {
    @Test fun hiddenFormattingDoesNotBreakVisibleLabels() { assertEquals("High of 19",ScreenPolicy.normalize("\u200eHigh\u00a0of\u202f19")); assertEquals("Driving mode:",ScreenPolicy.normalize("Driving mode: ")) }
    @Test fun privateAppsAreBlocked() { listOf("com.whatsapp","com.bank.mobile","com.google.android.gm.gmail","org.thoughtcrime.securesms.signal","com.google.android.gm","org.thoughtcrime.securesms").forEach { assertTrue(ScreenPolicy.blockedPackage(it)) } }
    @Test fun ordinaryAppsAreEligibleForConsent() { listOf("com.android.settings","com.google.android.calculator","ch.sbb.mobile.android.b2c").forEach { assertFalse(ScreenPolicy.blockedPackage(it)) } }
    @Test fun sensitiveFieldsAreFiltered() { listOf("Enter password","Card number","CVV","Patient diagnosis","Mot de passe").forEach { assertTrue(ScreenPolicy.sensitive(listOf(it))) } }
    @Test fun contactValuesAreRedacted() { assertEquals("[private value]",ScreenPolicy.clean("person@example.com")); assertTrue(ScreenPolicy.clean("+41 79 123 45 67").contains("[private value]")) }
    @Test fun stepsMustReferToVisibleControls() { assertTrue(ScreenPolicy.usableTarget("Display",setOf("Display"))); assertFalse(ScreenPolicy.usableTarget("Display",setOf("Sound"))); assertFalse(ScreenPolicy.usableTarget("Card number",setOf("Card number"))) }
    @Test fun ordinaryBookingLabelsDoNotPauseAssistance() { listOf("Sign in","Payment","Checkout","Continue to payment","Pay CHF 29.00","Confirm booking").forEach { assertFalse(ScreenPolicy.sensitive(listOf(it))); assertTrue(ScreenPolicy.usableTarget(it,setOf(it))) } }
}
