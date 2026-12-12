package com.mateusz.nalepa.communicationerrors.`04_retry`

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.*
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2
import com.github.tomakehurst.wiremock.http.ResponseDefinition
import com.github.tomakehurst.wiremock.stubbing.ServeEvent
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`04_retry`.RestClient_Retry_Example
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestClientResponseException
import java.util.concurrent.atomic.AtomicInteger

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class RetryIntegrationTest @Autowired constructor(
    private val offerStoreClient: RestClient_Retry_Example,
) : BaseTest() {

    private val offers = """[{"id":"offer-1","name":"Bike"}]"""
    private val attempts = AtomicInteger()
    protected override val wireMockServer = WireMockServer(
        options()
            .port(WireMockRunner.wireMockPort)
            .extensions(object : ResponseDefinitionTransformerV2 {
                override fun getName() = "fail-first-two"

                override fun applyGlobally() = false

                override fun transform(serveEvent: ServeEvent): ResponseDefinition {
                    return if (attempts.incrementAndGet() <= 2) {
                        aResponse().withStatus(503).build()
                    } else {
                        serveEvent.responseDefinition
                    }
                }
            })
    )

    @BeforeAll
    fun startOfferStore() {
        wireMockServer.start()
    }

    @BeforeEach
    fun resetAttempts() {
        attempts.set(0)
    }

    @Test
    fun `should fetch offers on third attempt without backoff`() {
        // given
        failTwiceThenReturnOffers()

        // when
        val response = offerStoreClient.fetchOffersWithImmediateRetry()

        // then
        response shouldBe offers
        verifyOfferRequests(3)
    }

    @Test
    fun `should retry with a fixed 100 ms delay`() {
        // given
        failTwiceThenReturnOffers()

        // when
        val response = offerStoreClient.fetchOffersWithFixedBackoff()

        // then
        response shouldBe offers
        verifyOfferRequests(3)
        val delays = requestIntervals()
        delays[0] shouldBeGreaterThanOrEqual 100
        delays[1] shouldBeGreaterThanOrEqual 100
    }

    @Test
    fun `should retry with exponential delays of 100 and 150 ms`() {
        // given
        failTwiceThenReturnOffers()

        // when
        val response = offerStoreClient.fetchOffersWithExponentialBackoff()

        // then
        response shouldBe offers
        verifyOfferRequests(3)
        val delays = requestIntervals()
        delays[0] shouldBeGreaterThanOrEqual 100
        delays[1] shouldBeGreaterThanOrEqual 150
    }

    @Test
    fun `should retry service unavailable responses`() {
        // given
        failTwiceThenReturnOffers()

        // when
        val response = offerStoreClient.fetchOffersRetryingOnlyServiceUnavailable()

        // then
        response shouldBe offers
        verifyOfferRequests(3)
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 500])
    fun `should not retry errors other than service unavailable`(status: Int) {
        // given
        wireMockServer.stubFor(
            get(urlEqualTo("/offers")).willReturn(aResponse().withStatus(status))
        )

        // when
        val exception = assertThrows<RestClientResponseException> {
            offerStoreClient.fetchOffersRetryingOnlyServiceUnavailable()
        }

        // then
        exception.statusCode.value() shouldBe status
        verifyOfferRequests(1)
    }

    @Test
    fun `should stop after 10 attempts when retries are exhausted`() {
        // given
        wireMockServer.stubFor(
            get(urlEqualTo("/offers")).willReturn(aResponse().withStatus(503))
        )

        // when
        assertThrows<HttpServerErrorException.ServiceUnavailable> {
            offerStoreClient.fetchOffersWithImmediateRetry()
        }

        // then
        verifyOfferRequests(10)
    }

    private fun failTwiceThenReturnOffers() {
        wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(okJson(offers).withTransformers("fail-first-two"))
        )
    }

    private fun verifyOfferRequests(count: Int) {
        wireMockServer.verify(
            count,
            getRequestedFor(urlEqualTo("/offers"))
                .withHeader("Accept", equalTo("application/json"))
        )
    }

    private fun requestIntervals(): List<Long> {
        return wireMockServer
            .findAll(getRequestedFor(urlEqualTo("/offers")))
            .map { it.loggedDate.time }
            .sorted()
            .zipWithNext { previous, next -> next - previous }
    }
}
