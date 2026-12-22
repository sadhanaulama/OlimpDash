package com.dolphindash.game

import android.net.Uri
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class EntryFlowTest {
    @Test fun entryFormat() {
        val gateway = RemoteGateway(InstrumentationRegistry.getInstrumentation().targetContext)
        val address = Uri.parse(gateway.buildEntryAddress())
        val encoded = requireNotNull(address.getQueryParameter("token"))
        assertFalse(encoded.contains('\n'))
        val fields = Base64.decode(encoded, Base64.NO_WRAP).toString(Charsets.UTF_8)
        assertEquals(listOf("", "p", "os", "lng", "loc", "devicemodel", "bs", "bl", "nc", "sm", "dv"),
            fields.split('&').map { it.substringBefore('=') })
        assertEquals("p=GFhfdGdsGdGuhk", fields.split('&')[1])
        assertEquals(listOf(15L, 15L, 30L), gateway.attemptTimeouts)
    }

    @Test fun readsNestedAndConcatenatedResponses() {
        val address = "https://example.org/page#section"
        val payload = """{"status":"ok"}[{"child":{"rdstr":"invalid"}},{"child":{"rdstr":" $address "}}]"""
        assertEquals(EntryRoute.Portal(null, address), EntryRoute.parse(payload))
        assertSame(EntryRoute.Native, EntryRoute.parse("""[{"rdstr":true}]"""))
        assertSame(EntryRoute.Native, EntryRoute.parse("{"))
    }
}
