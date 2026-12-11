package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ApplicationConnection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** Verifies ownership of the embedded runtime across retries and desktop exit. */
class DesktopRuntimeBootstrapTest {
    @Test
    fun `running attempt is reused and retry starts a fresh session`() {
        val firstConnection = mockk<ApplicationConnection>(relaxed = true)
        val secondConnection = mockk<ApplicationConnection>(relaxed = true)
        val closed = mutableListOf<Int>()
        val first = DesktopRuntimeSession(firstConnection, { error("not needed") }, { closed += 1 })
        val second = DesktopRuntimeSession(secondConnection, { error("not needed") }, { closed += 2 })
        val sessions = ArrayDeque(listOf(first, second))
        val runtime = DesktopRuntimeBootstrap { sessions.removeFirst() }

        assertSame(first, runtime.start())
        assertSame(first, runtime.start())
        runtime.stop()
        runtime.stop()
        assertEquals(listOf(1), closed)
        assertSame(second, runtime.start())

        runtime.close()
        runtime.close()
        assertEquals(listOf(1, 2), closed)
        verify(exactly = 1) { firstConnection.close() }
        verify(exactly = 1) { secondConnection.close() }
        assertFailsWith<IllegalStateException> { runtime.start() }
    }

    @Test
    fun `failed startup can be retried without publishing a session`() {
        val session = DesktopRuntimeSession(mockk(relaxed = true), { error("not needed") }, {})
        var attempts = 0
        val runtime =
            DesktopRuntimeBootstrap {
                check(++attempts > 1) { "startup failed" }
                session
            }

        assertFailsWith<IllegalStateException> { runtime.start() }
        runtime.stop()
        assertSame(session, runtime.start())
        runtime.close()
        assertEquals(2, attempts)
    }

    @Test
    fun `runtime still closes when the connection fails to close`() {
        val connection = mockk<ApplicationConnection>()
        every { connection.close() } throws IllegalStateException("connection failed")
        var runtimeCloses = 0
        val runtime =
            DesktopRuntimeBootstrap {
                DesktopRuntimeSession(connection, { error("not needed") }, { runtimeCloses++ })
            }

        runtime.start()
        assertFailsWith<IllegalStateException> { runtime.close() }
        runtime.close()
        verify(exactly = 1) { connection.close() }
        assertEquals(1, runtimeCloses)
        assertFailsWith<IllegalStateException> { runtime.start() }
    }
}
