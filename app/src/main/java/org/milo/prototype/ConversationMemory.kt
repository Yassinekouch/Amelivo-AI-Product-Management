package org.milo.prototype

/** Session-only human dialogue, independent of automatic screen observations. */
class ConversationMemory {
    private val turns=mutableListOf<String>()
    private val requests=mutableListOf<String>()
    fun user(text:String) {
        val value=text.trim().take(500)
        if(value.isEmpty() || ScreenPolicy.sensitive(listOf(value))) return
        requests.add(value); while(requests.size>12) requests.removeAt(0)
        add("You: $value")
    }
    fun assistant(text:String) { add("Amelivo: ${text.take(500)}") }
    private fun add(text:String) { turns.add(text); while(turns.size>12) turns.removeAt(0) }
    fun dialogue():List<String> = turns.toList()
    fun userRequests():List<String> = requests.toList()
    fun clear() { turns.clear(); requests.clear() }
}
