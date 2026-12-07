package io.github.valeriisynenko.claudestat.air

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeIdentity(val localSessionId: FakeLocalId)
class FakeLocalId(private val v: String) {
    override fun toString() = v
}
open class FakeBaseTab(val sessionId: String)
class FakeTab(sessionId: String, local: String) : FakeBaseTab(sessionId) {
    val localSessionIdentities = MutableStateFlow(FakeIdentity(FakeLocalId(local)))
}
class FakeEmptyTab
class FakeThrowingTab {
    val sessionId: String get() = error("boom")
    val localSessionIdentities: Any get() = error("boom")
}

class AirSessionResolverTest {
    private val none: (String) -> String? = { null }

    @Test fun knownSessionIdFieldWins() {
        val tab = FakeTab("sid-1", "local:a")
        assertEquals("sid-1", AirSessionResolver.resolve(tab, setOf("sid-1"), none))
    }

    @Test fun lookupSkippedWhenOwnIdKnown() {
        var calls = 0
        val tab = FakeTab("sid-1", "local:a")
        assertEquals("sid-1", AirSessionResolver.resolve(tab, setOf("sid-1"), { calls++; "other" }))
        assertEquals(0, calls)
    }

    @Test fun draftIdFallsBackToIdentitiesLookup() {
        val tab = FakeTab("draft", "local:a")
        val r = AirSessionResolver.resolve(tab, setOf("real"), { if (it == "local:a") "real" else null })
        assertEquals("real", r)
    }

    @Test fun candidateIdsOrder() {
        val tab = FakeTab("draft", "local:a")
        assertEquals(listOf("draft", "mapped"), AirSessionResolver.candidateIds(tab, { "mapped" }))
    }

    @Test fun noFieldsYieldsNull() {
        assertNull(AirSessionResolver.resolve(FakeEmptyTab(), setOf("x"), none))
        assertTrue(AirSessionResolver.candidateIds(FakeEmptyTab(), none).isEmpty())
    }

    @Test fun throwingGettersYieldNull() {
        assertNull(AirSessionResolver.resolve(FakeThrowingTab(), setOf("x"), none))
    }

    @Test fun nullAndUnknown() {
        assertNull(AirSessionResolver.resolve(null, setOf("x"), none))
        assertNull(AirSessionResolver.resolve(FakeTab("a", "local:a"), setOf("x"), none))
    }

    @Test fun isAirTabFalseForString() {
        assertFalse(AirSessionResolver.isAirTab("x"))
        assertFalse(AirSessionResolver.isAirTab(null))
    }

    @Test fun isAirTabClassNameMatches() {
        assertTrue(AirSessionResolver.isAirTabClassName(AIR_TAB_FILE_CLASS))
        assertFalse(AirSessionResolver.isAirTabClassName("java.lang.String"))
    }
}
