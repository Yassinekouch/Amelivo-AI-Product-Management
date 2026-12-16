package org.milo.prototype

/** Protect credential fields while leaving ordinary booking/navigation labels readable. */
object ScreenPolicy {
    const val SEARCH_QUERY_EDITOR = "Edit search query"

    fun isSearchQueryEditor(resourceId:String?):Boolean =
        resourceId == "com.google.android.googlequicksearchbox:id/googleapp_srp_search_box"

    private val forbiddenPackages=listOf("bank","wallet","finance","payment","password","authenticator","health","medical","whatsapp","telegram","messaging","messenger","gmail","outlook","threema","signal","facebook.orca","protonmail")
    private val sensitive=Regex("(?i)\\b(password|passcode|passkey|pin code|card number|security code|cvv|iban|banking|bank account|medical|patient|diagnosis|inbox|private message|mot de passe|passwort|numéro de carte|kartennummer)\\b")
    fun blockedPackage(pkg:String)=forbiddenPackages.any { pkg.lowercase().contains(it) } || pkg in setOf("com.google.android.gm","org.thoughtcrime.securesms","com.android.systemui","com.android.permissioncontroller","com.google.android.permissioncontroller")
    fun sensitive(labels:Iterable<String>)=labels.any { sensitive.containsMatchIn(it) }
    fun normalize(text:String):String = java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC)
        .replace(Regex("\\p{Cf}"),"").replace(Regex("\\s+")," ").trim()
    fun clean(text:String):String = normalize(text).take(160)
        .replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),"[private value]")
        .replace(Regex("\\b\\d[\\d ()+.-]{7,}\\d\\b"),"[private value]")
        .replace(Regex("https?://\\S+"),"[web address]")
    fun usableTarget(target:String,controls:Set<String>) = target in controls && !sensitive(listOf(target)) && "[private value]" !in target
}
