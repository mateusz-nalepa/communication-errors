package com.mateusz.nalepa.communicationerrors.infrastructure.`06_metrics`

import com.mateusz.nalepa.communicationerrors.util.ApacheRequestFactoryConfig
import com.mateusz.nalepa.communicationerrors.util.RestClientConfig
import com.mateusz.nalepa.communicationerrors.util.SimpleRestClientFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Component

@Component
class RestClient_Metrics_Example(
    simpleRestClientFactory: SimpleRestClientFactory,
    @Value("\${offer-store.base-url:http://offer-store}") offerStoreBaseUrl: String,
) {

    private val restClient = simpleRestClientFactory.create(
        RestClientConfig(
            clientName = "offer-store-metrics",
            baseUrl = offerStoreBaseUrl,
            apacheRequestFactoryConfig = ApacheRequestFactoryConfig(maxConnections = 1),
        )
    )

    fun fetchOffer(offerId: String): String {
        return restClient
            .get()
            // Keep the URI template so individual IDs do not create separate metric series.
            .uri("/offer/{offerId}", offerId)
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .body(String::class.java)!!
    }

}
