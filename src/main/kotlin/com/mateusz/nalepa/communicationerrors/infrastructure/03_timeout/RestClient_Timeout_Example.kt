package com.mateusz.nalepa.communicationerrors.infrastructure.`03_timeout`

import com.mateusz.nalepa.communicationerrors.util.ApacheRequestFactoryConfig
import com.mateusz.nalepa.communicationerrors.util.RestClientConfig
import com.mateusz.nalepa.communicationerrors.util.SimpleRestClientFactory
import org.apache.hc.client5.http.classic.ExecChainHandler
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.http.client.HttpComponentsClientHttpRequestFactoryBuilder
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Duration
import java.time.Duration.ofMillis
import java.time.Duration.ofSeconds
import java.util.function.UnaryOperator

@Component
class RestClient_Timeout_Example(
    simpleRestClientFactory: SimpleRestClientFactory,
    @Value("\${offer-store.base-url:http://offer-store}") offerStoreBaseUrl: String,
) {

    private val connectTimeoutClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "offer-store-connect-timeout",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(
                    newConnectionTimeout = ofMillis(100),
                    readTimeout = ofMillis(100),
                ),
            )
        )

    private val noReadTimeoutClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "offer-store-no-read-timeout",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(readTimeout = Duration.ZERO),
            )
        )

    private val readTimeoutClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "offer-store-read-timeout",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(readTimeout = ofMillis(100)),
            )
        )
    private val readTimeoutWithoutWarmupClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "offer-store-read-timeout-without-warmup",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(readTimeout = ofMillis(100)),
            )
        )

    private val connectionRequestTimeoutClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "offer-store-connection-request-timeout",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(
                    maxConnections = 2,
                    newConnectionTimeout = ofMillis(500),
                    connectionFromPoolTimeout = ofMillis(20),
                    readTimeout = ofMillis(500),
                ),
            )
        )

    private val waitingForConnectionClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "offer-store-waiting-for-connection",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(
                    maxConnections = 1,
                    connectionFromPoolTimeout = ofSeconds(2),
                    readTimeout = ofSeconds(5),
                    customizers = listOf(
                        UnaryOperator<HttpComponentsClientHttpRequestFactoryBuilder> { builder ->
                            builder.withHttpClientCustomizer {
                                it.addExecInterceptorLast("singleRequestHandler", SINGLE_REQUEST_HANDLER)
                            }
                        }
                    ),
                ),
            )
        )

    fun fetchOffersWithConnectTimeout(): String? = fetchOffers(connectTimeoutClient)

    fun fetchOffersWithoutReadTimeout(): String? = fetchOffers(noReadTimeoutClient)

    fun fetchOffersWithReadTimeout(): String? = fetchOffers(readTimeoutClient)

    fun fetchOffersWithReadTimeoutWithoutWarmup(): String? = fetchOffers(readTimeoutWithoutWarmupClient)

    fun fetchOffersWithConnectionRequestTimeout(): String? = fetchOffers(connectionRequestTimeoutClient)

    fun fetchOffersWaitingForConnection(): String? = fetchOffers(waitingForConnectionClient)

    private fun fetchOffers(restClient: RestClient): String? {
        return restClient
            .get()
            .uri("/offers")
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .body(String::class.java)
    }

    private companion object {
        val LOGGER = LoggerFactory.getLogger(RestClient_Timeout_Example::class.java)

        val SINGLE_REQUEST_HANDLER = ExecChainHandler { request, scope, chain ->
            val measureStart = System.nanoTime()
            chain.proceed(request, scope).also {
                val duration = Duration.ofNanos(System.nanoTime() - measureStart).toMillis()
                LOGGER.info("RequestFactory - Metric from ApacheClient. Single request took: {} ms", duration)
            }
        }

    }
}
