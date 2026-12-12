package com.mateusz.nalepa.communicationerrors.`05_circuitbreaker`

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`05_circuit_breaker`.RestClient_CircuitBreaker_Example
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.HttpServerErrorException

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class CircuitBreakerIntegrationTest @Autowired constructor(
    private val offerStoreClient: RestClient_CircuitBreaker_Example,
) : BaseTest() {

    private val offers = """[{"id":"offer-1","name":"Bike"}]"""

    @BeforeAll
    fun startOfferStore() {
        wireMockServer.start()
    }

    @BeforeEach
    fun resetCircuitBreaker() {
        offerStoreClient.circuitBreaker.reset()
    }

    @Test
    fun `should open circuit breaker`() {
        // given
        offerStoreUnavailable()

        // when
        openCircuitBreaker()

        // then
        repeat(2) {
            assertThrows<CallNotPermittedException> {
                offerStoreClient.fetchOffers()
            }
        }
        offerStoreClient.circuitBreaker.state shouldBe State.OPEN
        verifyOfferRequests(2)
    }

    @Test
    fun `should open, halfOpen and then close circuit breaker`() {
        // given
        offerStoreUnavailable()
        openCircuitBreaker()

        // when offer-store recovers and the open-state cooldown expires
        offerStoreHealthy()
        Thread.sleep(1100)

        // then the first probe leaves the circuit half-open
        offerStoreClient.fetchOffers() shouldBe offers
        offerStoreClient.circuitBreaker.state shouldBe State.HALF_OPEN
        verifyOfferRequests(3)

        // and the second successful probe closes it
        offerStoreClient.fetchOffers() shouldBe offers
        offerStoreClient.circuitBreaker.state shouldBe State.CLOSED

        // and normal requests reach offer-store again
        offerStoreClient.fetchOffers() shouldBe offers
        verifyOfferRequests(5)
    }

    @Test
    fun `should open, halfOpen and open again circuit breaker`() {
        // given
        offerStoreUnavailable()
        openCircuitBreaker()

        // when offer-store is still unavailable after the cooldown
        Thread.sleep(1100)
        assertThrows<HttpServerErrorException.ServiceUnavailable> {
            offerStoreClient.fetchOffers()
        }
        offerStoreClient.circuitBreaker.state shouldBe State.HALF_OPEN

        assertThrows<HttpServerErrorException.ServiceUnavailable> {
            offerStoreClient.fetchOffers()
        }

        // then the circuit opens again without sending further requests
        offerStoreClient.circuitBreaker.state shouldBe State.OPEN
        assertThrows<CallNotPermittedException> {
            offerStoreClient.fetchOffers()
        }
        verifyOfferRequests(4)

        // and a later recovery can still close it
        offerStoreHealthy()
        Thread.sleep(1100)
        offerStoreClient.fetchOffers() shouldBe offers
        offerStoreClient.circuitBreaker.state shouldBe State.HALF_OPEN
        offerStoreClient.fetchOffers() shouldBe offers
        offerStoreClient.circuitBreaker.state shouldBe State.CLOSED
        verifyOfferRequests(6)
    }

    private fun openCircuitBreaker() {
        offerStoreClient.circuitBreaker.state shouldBe State.CLOSED
        assertThrows<HttpServerErrorException.ServiceUnavailable> {
            offerStoreClient.fetchOffers()
        }
        offerStoreClient.circuitBreaker.state shouldBe State.CLOSED

        assertThrows<HttpServerErrorException.ServiceUnavailable> {
            offerStoreClient.fetchOffers()
        }
        offerStoreClient.circuitBreaker.state shouldBe State.OPEN
    }

    private fun offerStoreUnavailable() {
        wireMockServer.stubFor(
            get(urlEqualTo("/offers")).willReturn(aResponse().withStatus(503))
        )
    }

    private fun offerStoreHealthy() {
        wireMockServer.stubFor(
            get(urlEqualTo("/offers")).willReturn(okJson(offers))
        )
    }

    private fun verifyOfferRequests(count: Int) {
        wireMockServer.verify(
            count,
            getRequestedFor(urlEqualTo("/offers"))
                .withHeader("Accept", equalTo("application/json"))
        )
    }
}
