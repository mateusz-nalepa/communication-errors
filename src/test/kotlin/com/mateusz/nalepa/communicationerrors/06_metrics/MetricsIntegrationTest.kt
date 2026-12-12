package com.mateusz.nalepa.communicationerrors.`06_metrics`

import com.github.tomakehurst.wiremock.client.WireMock.*
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`06_metrics`.RestClient_Metrics_Example
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Tags
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import java.util.concurrent.TimeUnit

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
class MetricsIntegrationTest @Autowired constructor(
    private val offerStoreClient: RestClient_Metrics_Example,
    private val meterRegistry: MeterRegistry,
) : BaseTest() {

    @Test
    fun `should record HTTP client and connection pool metrics`() {
        // given
        WireMockRunner.start()
        val offer = """{"id":"123","name":"Bike"}"""
        wireMockServer.stubFor(get(urlEqualTo("/offer/123")).willReturn(okJson(offer)))

        val requestTags = Tags.of(
            "client.name", "offer-store-metrics",
            "method", "GET",
            "uri", "/offer/{offerId}",
            "status", "200",
        )
        val previousTimer = meterRegistry.find("http.client.requests").tags(requestTags).timer()
        val previousCount = previousTimer?.count() ?: 0L
        val previousTotalTime = previousTimer?.totalTime(TimeUnit.NANOSECONDS) ?: 0.0

        val available = meterRegistry.get("http.client.pool.available").tag("client.name", "offer-store-metrics").gauge()
        val leased = meterRegistry.get("http.client.pool.leased").tag("client.name", "offer-store-metrics").gauge()
        val pending = meterRegistry.get("http.client.pool.pending").tag("client.name", "offer-store-metrics").gauge()
        available.value() shouldBe 0.0
        leased.value() shouldBe 0.0
        pending.value() shouldBe 0.0

        // when
        val response = offerStoreClient.fetchOffer("123")

        // then
        response shouldBe offer
        val requestTimer = meterRegistry.get("http.client.requests").tags(requestTags).timer()
        requestTimer.count() shouldBe previousCount + 1
        requestTimer.totalTime(TimeUnit.NANOSECONDS) shouldBeGreaterThan previousTotalTime
        meterRegistry.find("http.client.requests")
            .tags("client.name", "offer-store-metrics", "uri", "/offer/123")
            .timer() shouldBe null

        // reading the response returns the actual connection to the monitored pool
        available.value() shouldBe 1.0
        leased.value() shouldBe 0.0
        pending.value() shouldBe 0.0
        wireMockServer.verify(1, getRequestedFor(urlEqualTo("/offer/123")))

        println("Client metrics: ${requestTimer.id}, count=${requestTimer.count()}, totalTimeMs=${requestTimer.totalTime(TimeUnit.MILLISECONDS)}")
        println("Pool metrics: available=${available.value()}, leased=${leased.value()}, pending=${pending.value()}")
    }
}
