package org.milo.prototype
import org.junit.Assert.*
import org.junit.Test
class GuidanceContextTest {
    private fun screen(labels:Set<String>,controls:Set<String> = setOf("Search"))=Guide.Screen("external",labels,true,"com.android.chrome",controls)
    @Test fun decorativeTextChangeDoesNotInvalidateAnAction() {
        assertTrue(GuidanceContext.sameActions(screen(setOf("Search","Updated 10:01")),screen(setOf("Search","Updated 10:02"))))
    }
    @Test fun changedControlsOrSelectionInvalidateIt() {
        assertFalse(GuidanceContext.sameActions(screen(setOf("Search")),screen(setOf("Start"),setOf("Start"))))
        assertFalse(GuidanceContext.sameActions(screen(setOf("Search","Selected: Car")),screen(setOf("Search","Selected: Train"))))
    }
    @Test fun privateOrDifferentAppCannotReuseGuidance() {
        val a=screen(setOf("Search"))
        assertFalse(GuidanceContext.sameActions(a,a.copy(safe=false)))
        assertFalse(GuidanceContext.sameActions(a,a.copy(app="com.android.settings")))
    }
    @Test fun changedPriceCannotReuseGuidance() {
        assertFalse(GuidanceContext.sameActions(screen(setOf("Search","CHF 20")),screen(setOf("Search","CHF 40"))))
    }
}
