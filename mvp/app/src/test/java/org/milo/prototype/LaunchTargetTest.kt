package org.milo.prototype

import org.junit.Assert.*
import org.junit.Test

class LaunchTargetTest {
    @Test fun arbitraryPublicHttpsPagesAreSupported() {
        assertTrue(AiConfig.validLaunchUrl(""))
        assertTrue(AiConfig.validLaunchUrl("https://example.org/help"))
        assertTrue(AiConfig.validLaunchUrl("https://unseen.example/search?q=public"))
    }
    @Test fun executableLocalCredentialAndUnexpectedPortUrlsAreRejected() {
        listOf("javascript:alert(1)","file:///sdcard/file","intent://example.org","http://example.org",
            "https://user:secret@example.org","https://example.org:8888","https://example.org/\nnext").forEach {
            assertFalse(it,AiConfig.validLaunchUrl(it))
        }
    }
}
