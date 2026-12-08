package io.github.valeriisynenko.claudestat.air

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class AirIdentitiesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun write(hash: String, content: String) {
        val d = tmp.root.toPath().resolve("air/session-identities/$hash")
        Files.createDirectories(d)
        Files.writeString(d.resolve("session-identities.json"), content)
    }

    private val json = """{"schemaVersion":1,"projectDirectory":"/x","registrations":[{"localSessionId":"local:d4e3bdf7-b594-466a-89ee-e8d1befcc0ef","currentAgentIdentity":{"namespaceId":"claude","sessionId":"516256cc-96b2-437c-ab89-b61e16dd1901"},"updatedAt":1,"launchedByAir":true}]}"""

    @Test fun mapsKnownLocalId() {
        write("h1", "not json")
        write("h2", json)
        assertEquals(
            "516256cc-96b2-437c-ab89-b61e16dd1901",
            AirIdentities.lookup("local:d4e3bdf7-b594-466a-89ee-e8d1befcc0ef", tmp.root.toPath()),
        )
    }

    @Test fun unknownIsNull() {
        write("h2", json)
        assertNull(AirIdentities.lookup("local:zzz", tmp.root.toPath()))
    }

    @Test fun brokenFileIsNull() {
        write("h1", "{broken")
        assertNull(AirIdentities.lookup("local:zzz", tmp.root.toPath()))
    }

    @Test fun missingDirIsNull() {
        assertNull(AirIdentities.lookup("local:zzz", tmp.root.toPath()))
    }

    @Test fun allSessionIdsCollectsEveryRegistration() {
        write("h1", "not json")
        write("h2", json)
        assertEquals(setOf("516256cc-96b2-437c-ab89-b61e16dd1901"), AirIdentities.allSessionIds(tmp.root.toPath()))
    }

    @Test fun allSessionIdsEmptyWithoutAir() = assertEquals(emptySet<String>(), AirIdentities.allSessionIds(tmp.root.toPath()))

    @Test fun allSessionIdsSkipsSessionsAirOnlyObserved() {
        write(
            "h3",
            """{"registrations":[
              {"localSessionId":"local:a","currentAgentIdentity":{"sessionId":"air-1"},"launchedByAir":true},
              {"localSessionId":"local:b","currentAgentIdentity":{"sessionId":"terminal-1"}},
              {"localSessionId":"local:c","currentAgentIdentity":{"sessionId":"terminal-2"},"launchedByAir":false}
            ]}""",
        )
        assertEquals(setOf("air-1"), AirIdentities.allSessionIds(tmp.root.toPath()))
    }
}
