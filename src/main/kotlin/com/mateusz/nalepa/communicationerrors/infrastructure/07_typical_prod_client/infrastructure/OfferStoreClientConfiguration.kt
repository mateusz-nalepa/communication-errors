package com.mateusz.nalepa.communicationerrors.infrastructure.`07_typical_prod_client`.infrastructure

import com.mateusz.nalepa.communicationerrors.util.ApacheRequestFactoryConfig
import com.mateusz.nalepa.communicationerrors.util.RestClientConfig
import com.mateusz.nalepa.communicationerrors.util.SimpleRestClientFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.client.RestClient
import java.time.Duration

@Configuration
@EnableConfigurationProperties(
    OfferStoreProperties::class
)
class SomeProductionClientConfiguration {

    @Bean
    fun offerStoreRestClient(
        offerStoreProperties: OfferStoreProperties,
        simpleRestClientFactory: SimpleRestClientFactory,
    ): RestClient {
        return simpleRestClientFactory.create(
            RestClientConfig(
                clientName = offerStoreProperties.name,
                baseUrl = offerStoreProperties.baseUrl,
                apacheRequestFactoryConfig = ApacheRequestFactoryConfig(
                    newConnectionTimeout = offerStoreProperties.connectTimeout,
                    readTimeout = offerStoreProperties.readTimeout,
                ),
            )
        )
    }
}


@ConfigurationProperties(prefix = "clients.offer-store-client")
data class OfferStoreProperties(
    val name: String,
    val baseUrl: String,
    val connectTimeout: Duration,
    val readTimeout: Duration,
)
