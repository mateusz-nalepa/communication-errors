package com.mateusz.nalepa.communicationerrors.`03_timeout`.queue

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.*
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2
import com.github.tomakehurst.wiremock.http.ResponseDefinition
import com.github.tomakehurst.wiremock.stubbing.ServeEvent
import com.mateusz.nalepa.communicationerrors.BaseTest
import com.mateusz.nalepa.communicationerrors.infrastructure.`03_timeout`.RestClient_Timeout_Example
import com.mateusz.nalepa.communicationerrors.wiremock.WireMockRunner
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler
import io.micrometer.observation.Observation
import org.apache.hc.core5.http.ConnectionRequestTimeoutException
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.ResourceAccessException
import java.time.Duration.ofMillis
import java.time.Duration.ofSeconds
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.DurationUnit
import kotlin.time.toDuration

@TestPropertySource(properties = ["offer-store.base-url=http://localhost:" + WireMockRunner.wireMockPort])
@Import(CustomMetricConfig::class)
class ConnectionRequestTimeoutWaitingInQueue @Autowired constructor(
    private val meterRegistry: MeterRegistry,
) : BaseTest() {

    @Autowired
    lateinit var timeoutExample: RestClient_Timeout_Example

    private val offers = """[{"id":"offer-1"}]"""
    private val firstRequestStarted = CountDownLatch(1)
    private val releaseFirstResponse = CountDownLatch(1)
    protected override val wireMockServer = WireMockServer(
        options()
            .port(WireMockRunner.wireMockPort)
            .extensions(object : ResponseDefinitionTransformerV2 {
                override fun getName() = "hold-offer-response"

                override fun applyGlobally() = false

                override fun transform(serveEvent: ServeEvent): ResponseDefinition {
                    firstRequestStarted.countDown()
                    check(releaseFirstResponse.await(5, TimeUnit.SECONDS)) {
                        "Test did not release the offer response"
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
        releaseFirstResponse.countDown()
    }

    @Test
    fun `connection request timeout happened`() {
        // given
        val responseTimeFromService = 50
        val givenNumberOfConnections = 2
        val givenNumberOfRequests = givenNumberOfConnections + 1

        wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(okJson(offers).withFixedDelay(responseTimeFromService))
        )

        // warmup
        timeoutExample.fetchOffersWithConnectionRequestTimeout() shouldBe offers
        println("WARMUP DONE")

        // when
        Executors.newFixedThreadPool(givenNumberOfRequests).use { executor ->
            val futures = (1..givenNumberOfRequests).map {
                executor.submit<String?> { timeoutExample.fetchOffersWithConnectionRequestTimeout() }
            }
            var successCount = 0
            var failuresCount = 0

            futures.forEach {
                try {
                    it.get(2, TimeUnit.SECONDS) shouldBe offers
                    successCount++
                } catch (ex: ExecutionException) {
                    // Future.get wraps the client's ResourceAccessException in ExecutionException.
                    ex.cause.shouldBeInstanceOf<ResourceAccessException>()
                        .rootCause.shouldBeInstanceOf<ConnectionRequestTimeoutException>()
                    failuresCount++
                }
            }

            // then
            successCount shouldBe givenNumberOfConnections
            failuresCount shouldBe givenNumberOfRequests - givenNumberOfConnections
        }
    }

    @Test
    // Spring's HTTP timer includes pool wait; the Apache interceptor measures its inner execution.
    fun `requests wait for a connection and both complete successfully`() {
        // given
        wireMockServer.stubFor(get(urlEqualTo("/offers")).willReturn(okJson(offers)))

        // warmup
        println("START CLIENT WARMUP")
        timeoutExample.fetchOffersWaitingForConnection() shouldBe offers
        println("WARMUP DONE")
        wireMockServer.resetRequests()
        wireMockServer.stubFor(
            get(urlEqualTo("/offers"))
                .willReturn(okJson(offers).withTransformers("hold-offer-response"))
        )

        val leased = meterRegistry.get("http.client.pool.leased")
            .tag("client.name", "offer-store-waiting-for-connection").gauge()
        val pending = meterRegistry.get("http.client.pool.pending")
            .tag("client.name", "offer-store-waiting-for-connection").gauge()
        val available = meterRegistry.get("http.client.pool.available")
            .tag("client.name", "offer-store-waiting-for-connection").gauge()
        val requestTimer = meterRegistry.get("http.client.requests").timer()
        val previousCount = requestTimer.count()

        // when
        Executors.newFixedThreadPool(2).use { executor ->
            val first = executor.submit<String?> { timeoutExample.fetchOffersWaitingForConnection() }
            try {
                firstRequestStarted.await(1, TimeUnit.SECONDS) shouldBe true
                val second = executor.submit<String?> { timeoutExample.fetchOffersWaitingForConnection() }

                // then the second request is actually queued behind the leased connection
                await().pollInterval(ofMillis(10)).atMost(ofSeconds(1)).untilAsserted {
                    leased.value() shouldBe 1.0
                    pending.value() shouldBe 1.0
                    first.isDone shouldBe false
                    second.isDone shouldBe false
                }
                println("Pool while waiting: leased=${leased.value()}, pending=${pending.value()}")

                releaseFirstResponse.countDown()
                first.get(2, TimeUnit.SECONDS) shouldBe offers
                second.get(2, TimeUnit.SECONDS) shouldBe offers
            } finally {
                releaseFirstResponse.countDown()
            }
        }

        // and both requests finish, return the connection and record their client metrics
        leased.value() shouldBe 0.0
        pending.value() shouldBe 0.0
        available.value() shouldBe 1.0
        requestTimer.count() shouldBe previousCount + 2
        wireMockServer.verify(2, getRequestedFor(urlEqualTo("/offers")))
    }

}

@TestConfiguration
class CustomMetricConfig(
    private val meterRegistry: MeterRegistry,
) {

    @Bean
    fun customDefaultMeterObservationHandler() =
        CustomDefaultMeterObservationHandler(meterRegistry)
}

class CustomDefaultMeterObservationHandler(private val meterRegistry: MeterRegistry) :
    DefaultMeterObservationHandler(meterRegistry) {

    override fun onStop(context: Observation.Context) {
        if (context.name == "http.client.requests") {
            val sample = context.getRequired<Timer.Sample>(Timer.Sample::class.java)
            val duration = sample.stop(Timer.builder(context.name!!).register(this.meterRegistry))
            println("Spring metric: http.client metric duration value: " + duration.toDuration(DurationUnit.NANOSECONDS))
        }
    }
}
