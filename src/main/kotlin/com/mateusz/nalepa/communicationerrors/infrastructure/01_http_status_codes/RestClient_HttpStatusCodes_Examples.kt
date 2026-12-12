package com.mateusz.nalepa.communicationerrors.infrastructure.`01_http_status_codes`

import com.mateusz.nalepa.communicationerrors.util.ApacheRequestFactoryConfig
import com.mateusz.nalepa.communicationerrors.util.RestClientConfig
import com.mateusz.nalepa.communicationerrors.util.SimpleRestClientFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Component

@Component
class RestClient_HttpStatusCodes_Examples(
    simpleRestClientFactory: SimpleRestClientFactory,
    @Value("\${offer-store.base-url:http://offer-store}") offerStoreBaseUrl: String,
) {

    private val restClient = simpleRestClientFactory.create(
        RestClientConfig(
            clientName = "offer-store-http-status-codes",
            baseUrl = offerStoreBaseUrl,
            apacheRequestFactoryConfig = ApacheRequestFactoryConfig(),
        )
    )

    fun fetchOffers(): ResponseEntity<String> {
        return restClient
            .get()
            .uri("/offers")
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .toEntity(String::class.java)
    }
}
