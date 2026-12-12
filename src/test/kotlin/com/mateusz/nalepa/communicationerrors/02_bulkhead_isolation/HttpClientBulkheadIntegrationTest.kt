package com.mateusz.nalepa.communicationerrors.`02_bulkhead_isolation`

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.*
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2
import com.github.tomakehurst.wiremock.http.ResponseDefinition
import com.github.tomakehurst.wiremock.stubbing.ServeEvent
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`02_bulkhead`.RestClient_Bulkhead_Example
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.apache.hc.core5.http.ConnectionRequestTimeoutException
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.ResourceAccessException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class HttpClientBulkheadIntegrationTest @Autowired constructor(
    private val offerStoreClient: RestClient_Bulkhead_Example,
) : BaseTest() {

    private val personalizedOffers = """[{"id":"personalized-offer"}]"""
    private val mostRecentOffers = """[{"id":"recent-offer"}]"""
    private val personalizedRequestStarted = CountDownLatch(1)
    private val releasePersonalizedResponse = CountDownLatch(1)
    protected override val wireMockServer = WireMockServer(
        options()
            .port(WireMockRunner.wireMockPort)
            .extensions(object : ResponseDefinitionTransformerV2 {
                override fun getName() = "block-personalized-response"

                override fun applyGlobally() = false

                override fun transform(serveEvent: ServeEvent): ResponseDefinition {
                    personalizedRequestStarted.countDown()
                    check(releasePersonalizedResponse.await(5, TimeUnit.SECONDS)) {
                        "Test did not release the personalized response"
                    }
                    return serveEvent.responseDefinition
                }
            })
    )

    @BeforeAll
    fun startOfferStore() {
        wireMockServer.start()
    }

    @AfterAll
    fun releaseBlockedResponse() {
        releasePersonalizedResponse.countDown()
    }

    @Test
    fun `different services has different clients`() {
        // given
        stubOffers(personalizedDelay = 300, mostRecentDelay = 100)

        // when / then
        offerStoreClient.fetchPersonalizedOffers() shouldBe personalizedOffers
        offerStoreClient.fetchMostRecentOffers() shouldBe mostRecentOffers
        verifyOfferRequests("/personalized-offers", 1)
        verifyOfferRequests("/most-recent-offers", 1)
    }

    // Nalepa Note:
    // Usually I'm not writing test like that, just making sure in the code, that every service integration has a dedicated restClient
    @Test
    fun `busy personalized offers connection pool does not block most recent offers`() {
        // given: warm up both clients before holding a connection
        stubOffers()
        offerStoreClient.fetchPersonalizedOffers() shouldBe personalizedOffers
        offerStoreClient.fetchMostRecentOffers() shouldBe mostRecentOffers
        wireMockServer.resetRequests()
        wireMockServer.stubFor(
            get(urlEqualTo("/personalized-offers"))
                .willReturn(okJson(personalizedOffers).withTransformers("block-personalized-response"))
        )

        Executors.newFixedThreadPool(2).use { personalizedExecutor ->
            Executors.newSingleThreadExecutor().use { mostRecentExecutor ->
                val slowRequest = personalizedExecutor.submit<String> { offerStoreClient.fetchPersonalizedOffers() }
                try {
                    personalizedRequestStarted.await(2, TimeUnit.SECONDS) shouldBe true

                    // a second worker reaches the full HTTP pool instead of waiting in the executor queue
                    val rejectedRequest = personalizedExecutor.submit<String> { offerStoreClient.fetchPersonalizedOffers() }
                    val exception = assertThrows<ExecutionException> {
                        rejectedRequest.get(2, TimeUnit.SECONDS)
                    }
                    exception.cause.shouldBeInstanceOf<ResourceAccessException>()
                        .rootCause.shouldBeInstanceOf<ConnectionRequestTimeoutException>()

                    // the other integration runs in its own executor and uses its own HTTP pool
                    val fastRequest = mostRecentExecutor.submit<String> { offerStoreClient.fetchMostRecentOffers() }
                    fastRequest.get(2, TimeUnit.SECONDS) shouldBe mostRecentOffers
                    slowRequest.isDone shouldBe false
                    verifyOfferRequests("/most-recent-offers", 1)
                } finally {
                    releasePersonalizedResponse.countDown()
                }
                slowRequest.get(2, TimeUnit.SECONDS) shouldBe personalizedOffers

                // and the personalized pool can be used again after releasing the connection
                personalizedExecutor.submit<String> { offerStoreClient.fetchPersonalizedOffers() }
                    .get(2, TimeUnit.SECONDS) shouldBe personalizedOffers
                verifyOfferRequests("/personalized-offers", 2)
            }
        }
    }

    private fun stubOffers(personalizedDelay: Int = 0, mostRecentDelay: Int = 0) {
        wireMockServer.stubFor(
            get(urlEqualTo("/personalized-offers"))
                .willReturn(okJson(personalizedOffers).withFixedDelay(personalizedDelay))
        )
        wireMockServer.stubFor(
            get(urlEqualTo("/most-recent-offers"))
                .willReturn(okJson(mostRecentOffers).withFixedDelay(mostRecentDelay))
        )
    }

    private fun verifyOfferRequests(path: String, count: Int) {
        wireMockServer.verify(
            count,
            getRequestedFor(urlEqualTo(path))
                .withHeader("Accept", equalTo("application/json"))
        )
    }
}
