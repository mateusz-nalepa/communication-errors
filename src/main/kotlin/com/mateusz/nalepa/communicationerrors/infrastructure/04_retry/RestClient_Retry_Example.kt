package com.mateusz.nalepa.communicationerrors.infrastructure.`04_retry`

import com.mateusz.nalepa.communicationerrors.util.ApacheRequestFactoryConfig
import com.mateusz.nalepa.communicationerrors.util.RestClientConfig
import com.mateusz.nalepa.communicationerrors.util.SimpleRestClientFactory
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.retry.RetryPolicy
import org.springframework.core.retry.RetryTemplate
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestClientException
import java.time.Duration

@Component
class RestClient_Retry_Example(
    simpleRestClientFactory: SimpleRestClientFactory,
    @Value("\${offer-store.base-url:http://offer-store}") offerStoreBaseUrl: String,
) {

    private val logger = LoggerFactory.getLogger(RestClient_Retry_Example::class.java)
    private val restClient = simpleRestClientFactory.create(
        RestClientConfig(
            clientName = "offer-store-retry",
            baseUrl = offerStoreBaseUrl,
            apacheRequestFactoryConfig = ApacheRequestFactoryConfig(),
        )
    )

    fun fetchOffersWithImmediateRetry(): String = fetchOffers(IMMEDIATE_RETRY_POLICY)

    fun fetchOffersWithFixedBackoff(): String = fetchOffers(FIXED_BACKOFF_RETRY_POLICY)

    fun fetchOffersWithExponentialBackoff(): String = fetchOffers(EXPONENTIAL_BACKOFF_RETRY_POLICY)

    fun fetchOffersRetryingOnlyServiceUnavailable(): String = fetchOffers(SERVICE_UNAVAILABLE_RETRY_POLICY)

    private fun fetchOffers(retryPolicy: RetryPolicy): String {
        var attempt = 0
        return RetryTemplate(retryPolicy).invoke<String> {
            attempt++
            logger.info("GET /offers - attempt {} of {}", attempt, MAX_ATTEMPTS)
            restClient
                .get()
                .uri("/offers")
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(String::class.java)!!
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 10L

        // This is enough usually XD
        val IMMEDIATE_RETRY_POLICY =
            RetryPolicy.builder()
                .maxRetries(MAX_ATTEMPTS - 1) // retries exclude the initial attempt
                .delay(Duration.ZERO)
                .includes(RestClientException::class.java)
                .build()

        val FIXED_BACKOFF_RETRY_POLICY =
            RetryPolicy.builder()
                .maxRetries(MAX_ATTEMPTS - 1)
                .delay(Duration.ofMillis(100))
                .includes(RestClientException::class.java)
                .build()

        val EXPONENTIAL_BACKOFF_RETRY_POLICY =
            RetryPolicy.builder()
                .maxRetries(MAX_ATTEMPTS - 1)
                .delay(Duration.ofMillis(100))
                .multiplier(1.5) // 100 ms, 150 ms, 225 ms, ...
                .includes(RestClientException::class.java)
                .build()

        val SERVICE_UNAVAILABLE_RETRY_POLICY =
            RetryPolicy.builder()
                .maxRetries(MAX_ATTEMPTS - 1)
                .delay(Duration.ofMillis(100))
                .includes(HttpServerErrorException.ServiceUnavailable::class.java)
                .build()
    }
}
