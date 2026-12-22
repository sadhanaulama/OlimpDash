package com.dolphindash.game

import org.junit.Assert.*
import org.junit.Test

class EntryRouteTest {
    @Test fun missingResponseAllowsRetry() {
        for (value in listOf(null, "", " \n")) assertSame(EntryRoute.Offline, EntryRoute.parse(value))
    }

    @Test fun incompletePairOpensNative() {
        for (value in listOf("native", "#link", "key#", " #link", "key# ")) {
            assertSame(EntryRoute.Native, EntryRoute.parse(value))
        }
    }

    @Test fun preservesFragment() {
        val address = "https://example.org/page#section"
        assertEquals(EntryRoute.Portal("key", address), EntryRoute.parse("key#$address"))
    }

    @Test fun cacheRequiresOnlyAnAddress() {
        assertEquals(EntryRoute.Portal(null, "link"), EntryRoute.saved(null, "link"))
        assertNull(EntryRoute.saved("key", " "))
        assertEquals(EntryRoute.Portal("key", "link"), EntryRoute.saved("key", "link"))
    }
}
