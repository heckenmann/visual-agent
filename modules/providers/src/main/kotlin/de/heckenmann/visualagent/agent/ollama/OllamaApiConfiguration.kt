package de.heckenmann.visualagent.agent.ollama

import de.heckenmann.visualagent.agent.provider.ProviderProfile
import de.heckenmann.visualagent.agent.provider.ProviderRuntimeConfig
import de.heckenmann.visualagent.agent.provider.ServerTrustManagerProvider
import de.heckenmann.visualagent.agent.provider.resolveTrustManager
import io.netty.channel.ChannelOption
import io.netty.handler.ssl.SslProvider
import org.springframework.ai.ollama.OllamaChatModel
import org.springframework.ai.ollama.api.OllamaApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import org.springframework.web.client.RestClient
import org.springframework.web.reactive.function.client.ClientRequest
import org.springframework.web.reactive.function.client.ExchangeFilterFunction
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.publisher.SignalType
import reactor.core.publisher.Sinks
import reactor.netty.http.Http11SslContextSpec
import java.net.http.HttpClient
import java.time.Duration
import javax.net.ssl.SSLContext
import reactor.netty.http.client.HttpClient as ReactorHttpClient

/**
 * Creates authenticated Ollama API clients for synchronous and streaming endpoints.
 *
 * [RestClient] serves synchronous Ollama API calls, while [WebClient] serves
 * [OllamaApi.streamingChat]. Authentication reads the current key for every request.
 */
@Configuration(proxyBeanMethods = false)
class OllamaApiConfiguration(
    private val appConfig: ProviderRuntimeConfig,
    private val serverTrustManagerProvider: ServerTrustManagerProvider? = null,
) {
    /**
     * Creates the shared Ollama API client.
     *
     * Authentication reads the current key for every request, so saving a changed key does not require a restart.
     *
     * @return Ollama API client configured with the persisted endpoint and optional bearer token
     */
    @Bean
    fun ollamaApi(): OllamaApi = createOllamaApi(appConfig, serverTrustManagerProvider)

    /** Creates the fallback model from the same authenticated, managed-TLS API client. */
    @Bean
    fun ollamaChatModel(ollamaApi: OllamaApi): OllamaChatModel = OllamaChatModel.builder().ollamaApi(ollamaApi).build()
}

internal fun createOllamaApi(
    config: ProviderRuntimeConfig,
    serverTrustManagerProvider: ServerTrustManagerProvider? = null,
): OllamaApi =
    createOllamaApi(
        baseUrl = config.ollamaLocalUrl,
        timeoutSeconds = config.timeoutSeconds,
        apiKey = { config.ollamaApiKey },
        serverTrustManagerProvider = serverTrustManagerProvider,
    )

internal fun createOllamaApi(
    profile: ProviderProfile,
    appConfig: ProviderRuntimeConfig,
    serverTrustManagerProvider: ServerTrustManagerProvider? = null,
): OllamaApi =
    createOllamaApi(
        baseUrl = profile.baseUrl,
        timeoutSeconds = profile.options["timeoutSeconds"]?.toIntOrNull() ?: appConfig.timeoutSeconds,
        apiKey = { profile.apiKey },
        serverTrustManagerProvider = serverTrustManagerProvider,
    )

private fun createOllamaApi(
    baseUrl: String,
    timeoutSeconds: Int,
    apiKey: () -> String,
    serverTrustManagerProvider: ServerTrustManagerProvider? = null,
): OllamaApi {
    val effectiveTimeout = timeoutSeconds.coerceIn(MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS)
    val trustManager = serverTrustManagerProvider.resolveTrustManager()
    val sslContext = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }
    val httpClient =
        HttpClient
            .newBuilder()
            .connectTimeout(Duration.ofMillis(CONNECT_TIMEOUT_MILLIS.toLong()))
            .followRedirects(HttpClient.Redirect.NEVER)
            .sslContext(sslContext)
            .build()
    val readTimeout = Duration.ofSeconds(effectiveTimeout.toLong())
    val restConnector = JdkClientHttpRequestFactory(httpClient).apply { setReadTimeout(readTimeout) }
    val webConnector =
        ReactorClientHttpConnector(
            ReactorHttpClient
                .create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MILLIS)
                .responseTimeout(readTimeout)
                .proxyWithSystemProperties()
                .secure { spec ->
                    spec.sslContext(
                        Http11SslContextSpec.forClient().configure { it.sslProvider(SslProvider.JDK).trustManager(trustManager) },
                    )
                },
        )
    return OllamaApi
        .builder()
        .baseUrl(baseUrl.ifBlank { "http://localhost:11434" }.trimEnd('/'))
        .restClientBuilder(
            RestClient
                .builder()
                .requestFactory(restConnector)
                .requestInterceptor { request, body, execution ->
                    applyOllamaAuthentication(request.headers, apiKey())
                    execution.execute(request, body)
                },
        ).webClientBuilder(
            WebClient
                .builder()
                .clientConnector(webConnector)
                .filter { request, next ->
                    Mono.deferContextual { context ->
                        val response = next.exchange(request)
                        if (!context.hasKey(OLLAMA_STREAM_CANCELLATION)) {
                            response
                        } else {
                            val cancelled = context.get<Mono<Boolean>>(OLLAMA_STREAM_CANCELLATION)
                            response
                                .takeUntilOther(cancelled)
                                .map { it.mutate().body { body -> body.takeUntilOther(cancelled) }.build() }
                        }
                    }
                }.filter(
                    ExchangeFilterFunction.ofRequestProcessor { request ->
                        val authenticatedRequest =
                            ClientRequest
                                .from(request)
                                .headers { headers -> applyOllamaAuthentication(headers, apiKey()) }
                                .build()
                        reactor.core.publisher.Mono
                            .just(authenticatedRequest)
                    },
                ),
        ).build()
}

// Cancel the HTTP exchange before Spring AI's chunk grouping can retain the subscription.
internal fun <T : Any> Flux<T>.cancellableOllamaStream(): Flux<T> =
    Flux.defer {
        val cancelled = Sinks.one<Boolean>()
        doFinally { if (it == SignalType.CANCEL) cancelled.tryEmitValue(true) }
            .contextWrite { it.put(OLLAMA_STREAM_CANCELLATION, cancelled.asMono()) }
    }

private const val OLLAMA_STREAM_CANCELLATION = "visual-agent.ollama.stream-cancellation"

internal fun applyOllamaAuthentication(
    headers: HttpHeaders,
    apiKey: String,
) {
    apiKey.trim().takeIf { it.isNotEmpty() }?.let(headers::setBearerAuth)
}

private const val MIN_TIMEOUT_SECONDS = 30
private const val MAX_TIMEOUT_SECONDS = 600
private const val CONNECT_TIMEOUT_MILLIS = 10_000
