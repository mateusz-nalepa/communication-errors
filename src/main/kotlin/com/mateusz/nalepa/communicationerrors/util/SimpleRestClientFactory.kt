package com.mateusz.nalepa.communicationerrors.util

import io.micrometer.core.instrument.MeterRegistry
import org.apache.hc.client5.http.observation.MetricConfig
import org.apache.hc.client5.http.observation.binder.ConnPoolMeters
import org.apache.hc.core5.util.TimeValue
import org.apache.hc.core5.util.Timeout
import org.springframework.boot.http.client.HttpComponentsClientHttpRequestFactoryBuilder
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Duration
import java.util.function.UnaryOperator

// simplify configuration of a RestClient
// injecting restClientBuilder && httpComponentsClientHttpRequestFactoryBuilder so global customizers will work
@Component
class SimpleRestClientFactory(
    private val restClientBuilder: RestClient.Builder,
    private val httpComponentsClientHttpRequestFactoryBuilder: HttpComponentsClientHttpRequestFactoryBuilder,
    private val meterRegistry: MeterRegistry,
) {

    fun create(restClientConfig: RestClientConfig): RestClient {
        val apacheRequestFactory = configureHttpComponentsClientHttpRequestFactory(
            restClientConfig.clientName,
            restClientConfig.apacheRequestFactoryConfig,
        )
        return restClientBuilder
            .clone() // because restClientBuilder is @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
            .observationConvention(NamedClientRequestObservationConvention(restClientConfig.clientName))
            .also { builder ->
                restClientConfig.baseUrl?.let { builder.baseUrl(it) }
            }
            .requestFactory(apacheRequestFactory)
            .build()
    }

    private fun configureHttpComponentsClientHttpRequestFactory(
        clientName: String,
        apacheRequestFactoryConfig: ApacheRequestFactoryConfig,
    ): HttpComponentsClientHttpRequestFactory {
        val requestFactoryBuilder = httpComponentsClientHttpRequestFactoryBuilder
            .withSocketConfigCustomizer {
                it.setTcpNoDelay(apacheRequestFactoryConfig.tcpNoDelay)
            }
            .withConnectionConfigCustomizer {
                it.setConnectTimeout(Timeout.ofMilliseconds(apacheRequestFactoryConfig.newConnectionTimeout.toMillis()))
            }
            .withDefaultRequestConfigCustomizer {
                it.setConnectionRequestTimeout(Timeout.ofMilliseconds(apacheRequestFactoryConfig.connectionFromPoolTimeout.toMillis()))
                it.setResponseTimeout(Timeout.ofMilliseconds(apacheRequestFactoryConfig.readTimeout.toMillis()))
                it.setConnectionKeepAlive(TimeValue.ofMilliseconds(apacheRequestFactoryConfig.keepAlive.toMillis()))
            }
            .withConnectionManagerCustomizer {
                // Few years passed, I've never used different limit for those two properties
                it.setMaxConnTotal(apacheRequestFactoryConfig.maxConnections)
                it.setMaxConnPerRoute(apacheRequestFactoryConfig.maxConnections)
            }
            .withHttpClientCustomizer { builder ->
                if (apacheRequestFactoryConfig.disableAutomaticRetries) {
                    builder.disableAutomaticRetries()
                }
            }
            .withHttpClientCustomizer { builder ->
                ConnPoolMeters.bindTo(
                    builder,
                    meterRegistry,
                    MetricConfig.builder().addCommonTag("client.name", clientName).build(),
                )
            }

        return apacheRequestFactoryConfig
            .customizers.fold(requestFactoryBuilder) { builder, customizer ->
                builder.with(customizer)
            }
            .build()
    }

}

data class RestClientConfig(
    val clientName: String,
    val baseUrl: String? = null,
    // TODO: add customizers list if needed
    val apacheRequestFactoryConfig: ApacheRequestFactoryConfig = ApacheRequestFactoryConfig(),
)

/**
 * Most common http-client(database also) properties
 */
data class ApacheRequestFactoryConfig(
    val maxConnections: Int = 200,
    val newConnectionTimeout: Duration = Duration.ofMillis(100),
    // used, when all connection are actually busy
    // set to something higher than 1ms, when waiting for a connection from connection pool is acceptable
    // 0 is tricky, cause it may mean infinite waiting XD
    val connectionFromPoolTimeout: Duration = Duration.ofMillis(1),
    val readTimeout: Duration = Duration.ofMillis(200),
    val disableAutomaticRetries: Boolean = true,
    val keepAlive: Duration = Duration.ofMinutes(10),
    val tcpNoDelay: Boolean = true,
    val customizers: List<UnaryOperator<HttpComponentsClientHttpRequestFactoryBuilder>> = emptyList(),
)
