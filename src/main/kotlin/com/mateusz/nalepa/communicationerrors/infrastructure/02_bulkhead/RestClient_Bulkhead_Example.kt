package com.mateusz.nalepa.communicationerrors.infrastructure.`02_bulkhead`

import com.mateusz.nalepa.communicationerrors.util.ApacheRequestFactoryConfig
import com.mateusz.nalepa.communicationerrors.util.RestClientConfig
import com.mateusz.nalepa.communicationerrors.util.SimpleRestClientFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Duration.ofMillis

@Component
class RestClient_Bulkhead_Example(
    simpleRestClientFactory: SimpleRestClientFactory,
    @Value("\${offer-store.base-url:http://offer-store}") offerStoreBaseUrl: String,
) {

    private val personalizedOffersClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "personalized-offers",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(
                    maxConnections = 1,
                    connectionFromPoolTimeout = ofMillis(20),
                    readTimeout = ofMillis(500),
                ),
            )
        )
    private val mostRecentOffersClient =
        simpleRestClientFactory.create(
            RestClientConfig(
                clientName = "most-recent-offers",
                baseUrl = offerStoreBaseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(
                    maxConnections = 1,
                    connectionFromPoolTimeout = ofMillis(20),
                    readTimeout = ofMillis(200),
                ),
            )
        )

    fun fetchPersonalizedOffers(): String = fetchOffers(personalizedOffersClient, "/personalized-offers")

    fun fetchMostRecentOffers(): String = fetchOffers(mostRecentOffersClient, "/most-recent-offers")

    private fun fetchOffers(restClient: RestClient, path: String): String {
        return restClient
            .get()
            .uri(path)
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .body(String::class.java)!!
    }

}
