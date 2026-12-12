package com.mateusz.nalepa.communicationerrors.infrastructure.`05_circuit_breaker`

import com.mateusz.nalepa.communicationerrors.util.ApacheRequestFactoryConfig
import com.mateusz.nalepa.communicationerrors.util.RestClientConfig
import com.mateusz.nalepa.communicationerrors.util.SimpleRestClientFactory
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class RestClient_CircuitBreaker_Example(
    simpleRestClientFactory: SimpleRestClientFactory,
    @Value("\${offer-store.base-url:http://offer-store}") offerStoreBaseUrl: String,
) {

    private val restClient = simpleRestClientFactory.create(
        RestClientConfig(
            clientName = "offer-store-circuit-breaker",
            baseUrl = offerStoreBaseUrl,
            apacheRequestFactoryConfig = ApacheRequestFactoryConfig(),
        )
    )

    val circuitBreaker: CircuitBreaker = CircuitBreaker.of("offer-store", CIRCUIT_BREAKER_CONFIG).also {
        it.eventPublisher.onStateTransition { event ->
            LOGGER.info(
                "Circuit breaker changed from: {} to: {}",
                event.stateTransition.fromState,
                event.stateTransition.toState,
            )
        }
    }

    fun fetchOffers(): String = circuitBreaker.executeSupplier {
        restClient
            .get()
            .uri("/offers")
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .body(String::class.java)!!
    }

    private companion object {
        val LOGGER = LoggerFactory.getLogger(RestClient_CircuitBreaker_Example::class.java)

        val CIRCUIT_BREAKER_CONFIG = CircuitBreakerConfig.custom()
            .minimumNumberOfCalls(2)
            .waitDurationInOpenState(Duration.ofSeconds(1))
            .permittedNumberOfCallsInHalfOpenState(2)
            .build()
    }
}
