package com.mateusz.nalepa.communicationerrors.infrastructure.`07_typical_prod_client`.infrastructure

import com.mateusz.nalepa.communicationerrors.infrastructure.`07_typical_prod_client`.domain.OfferStoreClient
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

@Component
class OfferStoreHttpClient(
    private val offerStoreRestClient: RestClient,
) : OfferStoreClient {

    override fun fetchOffers(): String? {
        return offerStoreRestClient
            .get()
            .uri("/offers")
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .body<String>()!!
    }
}
