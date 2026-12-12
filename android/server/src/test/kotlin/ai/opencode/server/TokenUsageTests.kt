package ai.opencode.server

import ai.opencode.server.live.SessionPayload
import ai.opencode.server.model.OpenCodeTokenUsage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TokenUsageTests {
    @Test
    fun totalsIncludeReasoningAndCache() {
        val usage = OpenCodeTokenUsage(
            input = 100.0,
            output = 20.0,
            reasoning = 5.0,
            cache = OpenCodeTokenUsage.Cache(read = 300.0, write = 40.0),
        )
        assertEquals(465L, usage.total)
    }

    @Test
    fun sessionPayloadDecodesTokens() {
        val json = Json { ignoreUnknownKeys = true }
        val payload = json.decodeFromString(SessionPayload.serializer(), """
            {"id":"s1","projectID":"p1","time":{"updated":0},"location":{"directory":"/tmp"},
             "tokens":{"input":10,"output":2,"reasoning":1,"cache":{"read":100,"write":5}}}
        """.trimIndent())
        assertEquals(118L, payload.tokens?.total)
    }

    @Test
    fun sessionWithoutTokensDecodesAsNull() {
        val json = Json { ignoreUnknownKeys = true }
        val payload = json.decodeFromString(SessionPayload.serializer(), """
            {"id":"s1","projectID":"p1","time":{"updated":0},"location":{"directory":"/tmp"}}
        """.trimIndent())
        assertNull(payload.tokens)
    }
}
