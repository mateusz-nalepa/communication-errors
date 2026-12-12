package com.mateusz.nalepa.communicationerrors.`07_typical_prod_client`

import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.okJson
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`07_typical_prod_client`.domain.OfferStoreClient
import com.mateusz.nalepa.communicationerrors.infrastructure.`07_typical_prod_client`.infrastructure.OfferStoreProperties
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.ResourceAccessException
import java.net.SocketTimeoutException
import java.time.Duration

@TestPropertySource(
    properties = [
        "clients.offer-store-client.name=offer-store-test",
        "clients.offer-store-client.base-url=http://localhost:" + WireMockRunner.wireMockPort,
        "clients.offer-store-client.connect-timeout=750ms",
        "clients.offer-store-client.read-timeout=300ms",
    ]
)
class OfferStoreClientIntegrationTest @Autowired constructor(
    private val offerStoreClient: OfferStoreClient,
    private val properties: OfferStoreProperties,
) : BaseTest() {

    @Test
    fun `should use configured read timeout when offer-store responds too slowly`() {
        // given
        properties.name shouldBe "offer-store-test"
        properties.connectTimeout shouldBe Duration.ofMillis(750)
        properties.readTimeout shouldBe Duration.ofMillis(300)
        WireMockRunner.start()
        val offers = """[{"id":"offer-1","name":"Bike"}]"""

        // warm up the same singleton client before measuring its timeout
        wireMockServer.stubFor(get(urlEqualTo("/offers")).willReturn(okJson(offers)))
        offerStoreClient.fetchOffers() shouldBe offers
        wireMockServer.resetRequests()
        val responseDelay = properties.readTimeout.multipliedBy(3)
        wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(okJson(offers).withFixedDelay(responseDelay.toMillis().toInt()))
        )

        // when
        val started = System.nanoTime()
        val exception = assertThrows<ResourceAccessException> {
            offerStoreClient.fetchOffers()
        }
        val elapsed = Duration.ofNanos(System.nanoTime() - started)

        // then the configured 300 ms budget, not the factory's default 200 ms, is used
        exception.rootCause.shouldBeInstanceOf<SocketTimeoutException>()
        elapsed.toMillis() shouldBeGreaterThanOrEqual properties.readTimeout.toMillis()
        wireMockServer.verify(
            1,
            getRequestedFor(urlEqualTo("/offers")).withHeader("Accept", equalTo("application/json"))
        )
    }
}
