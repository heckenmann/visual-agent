package de.heckenmann.visualagent.agent.ollama

import com.sun.net.httpserver.HttpServer
import de.heckenmann.visualagent.agent.TestProviderRuntimeConfig
import de.heckenmann.visualagent.agent.provider.ServerTrustManagerProvider
import io.netty.buffer.Unpooled
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.ai.ollama.api.OllamaApi
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.X509TrustManager
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import reactor.netty.http.server.HttpServer as ReactiveHttpServer

class OllamaApiConfigurationTest {
    private val appConfig = TestProviderRuntimeConfig()

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `cancelling an incomplete Ollama stream closes its HTTP connection`(withPartial: Boolean) {
        val received = CountDownLatch(1)
        val partial = CountDownLatch(1)
        val disconnected = CountDownLatch(1)
        val server =
            ReactiveHttpServer
                .create()
                .host("127.0.0.1")
                .port(0)
                .doOnConnection { connection -> connection.onDispose { disconnected.countDown() } }
                .handle { request, response ->
                    request.receive().then(
                        Mono.defer {
                            received.countDown()
                            if (withPartial) {
                                val chunk = """{"model":"test","message":{"role":"assistant","content":"partial"},"done":false}""" + "\n"
                                response
                                    .header("Content-Type", "application/x-ndjson")
                                    .sendGroups(Flux.just(Mono.just(Unpooled.copiedBuffer(chunk, Charsets.UTF_8))).concatWith(Flux.never()))
                                    .then()
                            } else {
                                Mono.never()
                            }
                        },
                    )
                }.bindNow()
        try {
            appConfig.ollamaLocalUrl = "http://127.0.0.1:${server.port()}"
            val request =
                OllamaApi.ChatRequest
                    .builder("test")
                    .stream(true)
                    .build()
            val subscription = createOllamaApi(appConfig).streamingChat(request).cancellableOllamaStream().subscribe { partial.countDown() }
            try {
                assertTrue(received.await(3, TimeUnit.SECONDS), "Ollama did not receive the request")
                if (withPartial) assertTrue(partial.await(3, TimeUnit.SECONDS), "The first chunk was not delivered")
                subscription.dispose()
                assertTrue(disconnected.await(3, TimeUnit.SECONDS), "The cancelled HTTP request stayed connected")
            } finally {
                subscription.dispose()
            }
        } finally {
            server.disposeNow()
        }
    }

    @Test
    fun `api sends current key as bearer token`() {
        val authorization = AtomicReference<String?>()
        val server = modelServer(authorization)
        val config = appConfig
        val originalUrl = config.ollamaLocalUrl
        val originalKey = config.ollamaApiKey

        try {
            config.ollamaLocalUrl = "http://localhost:${server.address.port}"
            config.ollamaApiKey = "first-key"
            val api = createOllamaApi(config)

            api.listModels()
            assertEquals("Bearer first-key", authorization.get())

            config.ollamaApiKey = "replacement-key"
            api.listModels()
            assertEquals("Bearer replacement-key", authorization.get())
        } finally {
            config.ollamaLocalUrl = originalUrl
            config.ollamaApiKey = originalKey
            server.stop(0)
        }
    }

    @Test
    fun `api omits authorization when key is blank`() {
        val authorization = AtomicReference<String?>()
        val server = modelServer(authorization)
        val config = appConfig
        val originalUrl = config.ollamaLocalUrl
        val originalKey = config.ollamaApiKey

        try {
            config.ollamaLocalUrl = "http://localhost:${server.address.port}"
            config.ollamaApiKey = "  "

            createOllamaApi(config).listModels()

            assertNull(authorization.get())
        } finally {
            config.ollamaLocalUrl = originalUrl
            config.ollamaApiKey = originalKey
            server.stop(0)
        }
    }

    @Test
    fun `api configures the supplied server trust manager for outbound TLS`() {
        var requested = false
        val provider =
            ServerTrustManagerProvider {
                requested = true
                testTrustManager()
            }

        createOllamaApi(appConfig, provider)

        assertEquals(true, requested)
    }

    private fun testTrustManager() =
        object : X509TrustManager {
            override fun checkClientTrusted(
                chain: Array<out X509Certificate>,
                authType: String,
            ) = Unit

            override fun checkServerTrusted(
                chain: Array<out X509Certificate>,
                authType: String,
            ) = Unit

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

    private fun modelServer(authorization: AtomicReference<String?>): HttpServer =
        HttpServer
            .create(InetSocketAddress("localhost", 0), 0)
            .apply {
                createContext("/api/tags") { exchange ->
                    authorization.set(exchange.requestHeaders.getFirst("Authorization"))
                    val body = """{"models":[]}""".toByteArray()
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
                start()
            }
}
