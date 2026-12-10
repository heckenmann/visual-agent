package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ProviderAdapter
import de.heckenmann.visualagent.protocol.ProviderConfiguration
import de.heckenmann.visualagent.protocol.ProviderProfile
import de.heckenmann.visualagent.protocol.SettingsPort
import de.heckenmann.visualagent.protocol.SettingsSection
import de.heckenmann.visualagent.protocol.SettingsSnapshot
import de.heckenmann.visualagent.server.GrpcDesktopSettingsService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.CallOptions
import io.grpc.Channel
import io.grpc.ClientCall
import io.grpc.MethodDescriptor
import io.grpc.StatusRuntimeException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Checks all settings calls through the live local transport, including coroutine cancellation. */
class GrpcDesktopSettingsClientTest {
    @Test
    fun `model selection is not given a transport timeout shorter than the provider timeout`() =
        runBlocking {
            val channel = mockk<Channel>()
            val call = mockk<ClientCall<Any, Any>>(relaxed = true)
            every { channel.newCall(any<MethodDescriptor<Any, Any>>(), any()) } answers {
                assertNull(secondArg<CallOptions>().deadline)
                call
            }
            every { call.start(any(), any()) } answers {
                firstArg<ClientCall.Listener<Any>>().onClose(io.grpc.Status.OK, io.grpc.Metadata())
            }
            GrpcDesktopSettingsClient(channel).selectConversationModel("provider", "slow")
        }

    @Test
    fun `settings preserve scoped writes and cancel a pending server selection`() =
        runBlocking {
            val state = SettingsSnapshot(providerId = "provider", modelId = "model", uiScalePercent = 115, favoriteModels = listOf("model"))
            val catalog =
                ProviderConfiguration(
                    listOf(ProviderProfile("provider", "Provider", ProviderAdapter.OLLAMA, "http://localhost", apiKey = "fixture-only")),
                    "provider",
                    "model",
                )
            val settings = mockk<SettingsPort>(relaxed = true)
            every { settings.snapshot() } returns state
            val publisher = CompletableFuture<(SettingsSnapshot) -> Unit>()
            val event = CompletableFuture<SettingsSnapshot>()
            val unsubscribed = CompletableFuture<Unit>()
            every { settings.addChangeListener(any()) } answers {
                publisher.complete(firstArg())
                AutoCloseable { unsubscribed.complete(Unit) }
            }
            val entered = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            coEvery { settings.selectConversationModel("provider", "slow") } coAnswers {
                entered.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                desktopServices =
                    listOf(
                        GrpcDesktopSettingsService(settings),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        val port = it.application.settings
                        assertEquals(state, port.snapshot())
                        port.save(state, catalog)
                        port.saveSection(SettingsSection.APPEARANCE, state)
                        port.setModelFavorite("model", true)
                        port.selectConversationModel("provider", "model")
                        port.addChangeListener { value -> event.complete(value) }.use {
                            publisher.get(3, TimeUnit.SECONDS)(state)
                            assertEquals(state, event.get(3, TimeUnit.SECONDS))
                        }
                        unsubscribed.get(3, TimeUnit.SECONDS)
                        val pending = launch { port.selectConversationModel("provider", "slow") }
                        withTimeout(3_000) { entered.await() }
                        pending.cancelAndJoin()
                        withTimeout(3_000) { cancelled.await() }
                        port
                    }
                assertFailsWith<StatusRuntimeException> { ui.snapshot() }
                verify(exactly = 1) { settings.save(state, catalog) }
                verify(exactly = 1) { settings.saveSection(SettingsSection.APPEARANCE, state) }
                verify(exactly = 1) { settings.setModelFavorite("model", true) }
                coVerify(exactly = 1) { settings.selectConversationModel("provider", "model") }
            }
        }
}
