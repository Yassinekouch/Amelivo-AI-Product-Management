package org.milo.prototype
import org.junit.Assert.*
import org.junit.Test
class ConversationMemoryTest {
    @Test fun screenGuidanceDoesNotEraseUserPreferences() {
        val memory=ConversationMemory(); memory.user("From Lausanne, by car")
        repeat(20) { memory.assistant("Next screen $it") }
        assertEquals(listOf("From Lausanne, by car"),memory.userRequests())
        assertEquals(12,memory.dialogue().size)
    }
    @Test fun correctionsAndClearingAreExplicit() {
        val memory=ConversationMemory(); memory.user("By car"); memory.user("Actually by train")
        assertEquals("Actually by train",memory.userRequests().last())
        memory.clear(); assertTrue(memory.dialogue().isEmpty()); assertTrue(memory.userRequests().isEmpty())
    }
    @Test fun sensitiveConversationIsNotRetained() {
        val memory=ConversationMemory(); memory.user("My password is secret")
        assertTrue(memory.userRequests().isEmpty())
    }
}
