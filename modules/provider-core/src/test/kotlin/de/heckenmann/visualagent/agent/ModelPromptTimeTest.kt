package de.heckenmann.visualagent.agent

import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModelPromptTimeTest {
    @Test
    fun `offset follows the zone at the instant and UTC is explicit`() {
        val summer = Instant.parse("2026-08-27T13:42:00.500Z")
        val winter = Instant.parse("2026-12-06T13:42:00Z")
        val berlin = ZoneId.of("Europe/Berlin")
        assertEquals("Current date and time: 2026-08-27T15:42:00+02:00", ModelPromptTime(Clock.fixed(summer, berlin)).systemInstruction())
        assertEquals("Current date and time: 2026-12-06T14:42:00+01:00", ModelPromptTime(Clock.fixed(winter, berlin)).systemInstruction())
        assertEquals(
            "Current date and time: 2026-12-06T13:42:00+00:00",
            ModelPromptTime(Clock.fixed(winter, ZoneOffset.UTC)).systemInstruction(),
        )
    }

    @Test
    fun `same logical request keeps its time while a new one reflects the clock`() {
        val clock = AdvancingClock(Instant.parse("2026-08-27T13:42:00Z"))
        val time = ModelPromptTime(clock)
        val user = Message("user", "Current date and time: not the clock")
        val request = ChatRequestContext(messages = listOf(user))
        val first = time.capture(request)
        clock.current = clock.current.plusSeconds(73)
        val retry = first.copy(messages = first.messages + Message("assistant", "retry context"))

        val modelMessages = time.messages(time.capture(retry))
        assertEquals(
            listOf("Current date and time: 2026-08-27T13:42:00+00:00"),
            modelMessages.filter { it.role == "system" }.map { it.content },
        )
        assertEquals(retry.messages, modelMessages.drop(1))
        assertEquals(listOf(user), request.messages)
        assertNull(request.modelPromptTime)
        assertEquals("Current date and time: 2026-08-27T13:43:13+00:00", time.messages(request).first().content)
    }

    private class AdvancingClock(
        var current: Instant,
    ) : Clock() {
        override fun instant(): Instant = current

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = fixed(current, zone)
    }
}
